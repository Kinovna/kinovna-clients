package cz.kinovna.core.session

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import cz.kinovna.core.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * After the network recovers, an app in the "Server unavailable" state tries to reconnect by itself
 * (the user does not have to tap Try again).
 */
@Singleton
class NetworkRecovery @Inject constructor(
    @ApplicationContext private val context: Context,
    private val session: SessionRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private var started = false

    fun start() {
        if (started) return
        started = true
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (session.state.value is SessionState.Unreachable) scope.launch { session.refreshMe() }
                }
            })
        }
    }
}
