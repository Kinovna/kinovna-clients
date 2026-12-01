package cz.kinovna.core.session

import cz.kinovna.api.model.CreateProfile
import cz.kinovna.api.model.ProfileDto
import cz.kinovna.api.model.ProfilesDto
import cz.kinovna.api.model.UnlockRequest
import cz.kinovna.core.net.ApiException
import cz.kinovna.core.net.KinovnaApi
import cz.kinovna.core.net.apiCall
import cz.kinovna.core.net.bodyOrThrow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Profile avatar colors (same as on the web). */
object ProfileColors {
    val PALETTE: List<Long> = listOf(
        0xFFE8A33D, 0xFFE5484D, 0xFF30A46C, 0xFF0090FF, 0xFF8E4EC6, 0xFFD6409F, 0xFF12A594, 0xFF6E6E7A,
    )

    /** Avatar color (ARGB): custom `#rrggbb`, otherwise derived from the id as on the web. */
    fun of(id: String, avatarColor: String?): Long {
        avatarColor?.removePrefix("#")?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { return 0xFF000000 or it }
        var hash = 0L
        for (ch in id) hash = (hash * 31 + ch.code) and 0xFFFFFFFFL
        return PALETTE[(hash % PALETTE.size).toInt()]
    }

    /** Initial of the name for the avatar. */
    fun initial(name: String): String = name.trim().firstOrNull()?.uppercase() ?: "?"
}

/** Result of unlocking a title with the account PIN. */
enum class UnlockResult { OK, WRONG_PIN, NO_PIN, TOO_MANY }

/** Account profiles and parental lock. Switching profiles is in [SessionRepository.switchProfile]. */
@Singleton
class ProfilesRepository @Inject constructor(
    private val api: KinovnaApi,
) {
    suspend fun list(): ProfilesDto = apiCall { api.profiles.listProfiles().bodyOrThrow() }

    /** A new account profile with just a name (color based on the id, the parental lock is set up on the web). */
    suspend fun create(name: String): ProfileDto = apiCall { api.profiles.createProfile(CreateProfile(name = name)).bodyOrThrow() }

    /** Unlocks a locked title (the whole movie or series, for 4 h). */
    suspend fun unlock(itemId: String, pin: String): UnlockResult = try {
        apiCall { api.profiles.unlockTitle(UnlockRequest(itemId = UUID.fromString(itemId), pin = pin)).bodyOrThrow() }
        UnlockResult.OK
    } catch (e: ApiException) {
        when (e.status) {
            422 -> UnlockResult.WRONG_PIN
            409 -> UnlockResult.NO_PIN
            503 -> UnlockResult.TOO_MANY
            else -> throw e
        }
    }

    companion object {
        const val PIN_MIN = 4
        const val PIN_MAX = 8

        /** Playback plan error code for a title locked for the profile. */
        const val PIN_REQUIRED = "pin_required"
    }
}

/** The title is locked by the profile's parental lock (unlocked with a PIN). */
fun Throwable.isPinRequired(): Boolean = this is ApiException && code == ProfilesRepository.PIN_REQUIRED
