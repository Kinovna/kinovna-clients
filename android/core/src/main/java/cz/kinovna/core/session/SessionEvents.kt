package cz.kinovna.core.session

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Session events that originate outside [SessionRepository] (e.g. a rejected refresh in the network layer). */
class SessionEvents {
    private val _signedOut = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** Logout reason code (`refresh_token_reused`, `refresh_token_expired`…). */
    val signedOut: SharedFlow<String> = _signedOut.asSharedFlow()

    fun signedOut(reason: String) {
        _signedOut.tryEmit(reason)
    }
}
