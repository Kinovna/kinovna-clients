package cz.kinovna.core.ui

import cz.kinovna.core.i18n.ErrorTexts
import cz.kinovna.core.i18n.UiText
import cz.kinovna.core.net.ServerUnreachableException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Screen content loading state. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>

    data class Failed(val message: UiText, val offline: Boolean) : Load<Nothing>

    /** [refreshing] = content is being refreshed in the background (old data stays visible). */
    data class Ready<T>(val value: T, val refreshing: Boolean = false) : Load<T>

    val valueOrNull: T? get() = (this as? Ready<T>)?.value
}

/**
 * Loads data into [state]. On a [silent] refresh (after a content change) the old data stays visible
 * and an error is not shown if something is already displayed.
 */
suspend fun <T> MutableStateFlow<Load<T>>.loadFrom(silent: Boolean = false, block: suspend () -> T) {
    val previous = value.valueOrNull
    value = when {
        previous != null -> Load.Ready(previous, refreshing = true)
        silent -> value
        else -> Load.Loading
    }
    value = try {
        Load.Ready(block())
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e !is cz.kinovna.core.net.ApiException && e !is ServerUnreachableException) {
            android.util.Log.w("Kinovna", "Load failed", e)
        }
        if (previous != null) {
            Load.Ready(previous)
        } else {
            Load.Failed(ErrorTexts.from(e), offline = e is ServerUnreachableException)
        }
    }
}

/** Modifies the value if it is loaded. */
fun <T> MutableStateFlow<Load<T>>.updateReady(transform: (T) -> T) = update { state ->
    if (state is Load.Ready) state.copy(value = transform(state.value)) else state
}
