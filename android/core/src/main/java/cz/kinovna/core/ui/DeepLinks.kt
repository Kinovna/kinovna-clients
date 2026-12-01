package cz.kinovna.core.ui

import android.content.Intent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Deep links (`kinovna://item/{id}`, `kinovna://play/{id}`) received by a running activity
 * (`onNewIntent` with `singleTask`). Navigation handles them via `NavController.handleDeepLink`;
 * a link at app launch is handled by the NavHost itself.
 */
object DeepLinks {
    private val _intents = MutableSharedFlow<Intent>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val intents: SharedFlow<Intent> = _intents.asSharedFlow()

    fun deliver(intent: Intent) {
        if (intent.data?.scheme == SCHEME) _intents.tryEmit(intent)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun consumed() = _intents.resetReplayCache()

    const val SCHEME = "kinovna"
}
