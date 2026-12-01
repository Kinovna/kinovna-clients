package cz.kinovna.core.playback

import cz.kinovna.api.model.SubtitleEdge
import cz.kinovna.api.model.SubtitleStyle
import cz.kinovna.core.di.ApplicationScope
import cz.kinovna.core.net.KinovnaApi
import cz.kinovna.core.net.apiCall
import cz.kinovna.core.net.bodyOrThrow
import cz.kinovna.core.session.SessionRepository
import cz.kinovna.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Look of the user's text subtitles (`/me/subtitle-style`), the same in all apps.
 * All fields filled in (missing from the server = default). ASS subtitles keep their own styles.
 */
data class SubtitleLook(
    /** Multiple of the default size. */
    val scale: Float = 1f,
    /** Font color `#rrggbb`. */
    val color: String = "#ffffff",
    val edge: SubtitleEdge = SubtitleEdge.OUTLINE,
    /** Vertical position as a percentage of the picture height (100 = the usual place at the bottom, 50 = roughly the middle). */
    val position: Int = 100,
    val bold: Boolean = false,
) {
    /** Font color as ARGB (invalid = white). */
    val colorArgb: Int
        get() = runCatching { android.graphics.Color.parseColor(color) }.getOrDefault(android.graphics.Color.WHITE)

    /** Gap between subtitles and the bottom edge (fraction of the picture height), same as on the web. */
    val bottomFraction: Float get() = (8f + (100 - position) * 0.84f) / 100f

    /** Height above the usual place in percent (as shown by the web). */
    val raisedPercent: Int get() = 100 - position

    val isDefault: Boolean get() = this == DEFAULT

    fun isScale(value: Float): Boolean = kotlin.math.abs(scale - value) < 0.01f

    fun lower(): SubtitleLook = copy(position = (position + POSITION_STEP).coerceAtMost(MAX_POSITION))

    fun higher(): SubtitleLook = copy(position = (position - POSITION_STEP).coerceAtLeast(MIN_POSITION))

    val canLower: Boolean get() = position < MAX_POSITION

    val canRaise: Boolean get() = position > MIN_POSITION

    fun toDto() = SubtitleStyle(bold = bold, color = color, edge = edge, position = position, scale = scale)

    companion object {
        val DEFAULT = SubtitleLook()

        /** Offered sizes (75–250 %). */
        val SIZES = listOf(0.75f, 1f, 1.3f, 1.6f, 2f, 2.5f)

        /** Offered font colors. */
        val COLORS = listOf("#ffffff", "#fff27a", "#f5b83d", "#7ee2ff", "#9dff8a", "#ff9de2")

        val EDGES = listOf(SubtitleEdge.OUTLINE, SubtitleEdge.SHADOW, SubtitleEdge.BOX, SubtitleEdge.NONE)

        const val POSITION_STEP = 5
        const val MIN_POSITION = 50
        const val MAX_POSITION = 100

        private val HEX = Regex("^#[0-9a-fA-F]{6}$")

        fun from(dto: SubtitleStyle) = SubtitleLook(
            scale = dto.scale?.coerceIn(0.5f, 3f) ?: DEFAULT.scale,
            color = dto.color?.takeIf { HEX.matches(it) }?.lowercase() ?: DEFAULT.color,
            edge = dto.edge ?: DEFAULT.edge,
            position = dto.position?.coerceIn(MIN_POSITION, MAX_POSITION) ?: DEFAULT.position,
            bold = dto.bold ?: DEFAULT.bold,
        )
    }
}

/**
 * Subtitle look of the logged-in user. Loaded after login (and again when the player opens,
 * so a change from another device applies); changes take effect immediately ([look]) and are saved shortly after
 * the last one.
 */
@Singleton
class SubtitleStyleRepository @Inject constructor(
    private val api: KinovnaApi,
    session: SessionRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _look = MutableStateFlow(SubtitleLook.DEFAULT)
    val look: StateFlow<SubtitleLook> = _look.asStateFlow()

    private val _saveErrors = MutableSharedFlow<Throwable>(extraBufferCapacity = 1)

    /** Save errors (shown by the open settings screen). */
    val saveErrors: SharedFlow<Throwable> = _saveErrors.asSharedFlow()

    @Volatile
    private var pendingSave: Job? = null

    init {
        scope.launch {
            // User (id) after login, "" after logout; a network outage does not change the look.
            session.state
                .mapNotNull {
                    when (it) {
                        is SessionState.SignedIn -> it.me.user.id.toString()
                        is SessionState.SignedOut, SessionState.NoServer -> ""
                        else -> null
                    }
                }
                .distinctUntilChanged()
                .collect { user ->
                    if (user.isEmpty()) {
                        pendingSave?.cancel()
                        _look.value = SubtitleLook.DEFAULT
                    } else {
                        refresh()
                    }
                }
        }
    }

    /** Loads the look from the server; an error (offline) keeps the current one. Unsaved changes take precedence. */
    fun refresh() {
        scope.launch {
            if (pendingSave?.isActive == true) return@launch
            val loaded = runCatching { apiCall { api.me.subtitleStyle().bodyOrThrow() } }.getOrNull() ?: return@launch
            if (pendingSave?.isActive != true) _look.value = SubtitleLook.from(loaded)
        }
    }

    fun update(transform: (SubtitleLook) -> SubtitleLook) {
        _look.update(transform)
        pendingSave?.cancel()
        pendingSave = scope.launch {
            delay(SAVE_DELAY_MS)
            try {
                apiCall { api.me.setSubtitleStyle(_look.value.toDto()).bodyOrThrow() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _saveErrors.tryEmit(e)
            }
        }
    }

    fun reset() = update { SubtitleLook.DEFAULT }

    private companion object {
        const val SAVE_DELAY_MS = 600L
    }
}
