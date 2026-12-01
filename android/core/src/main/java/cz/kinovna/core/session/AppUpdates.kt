package cz.kinovna.core.session

import android.content.Context
import android.os.Build
import cz.kinovna.core.device.ClientInfo
import cz.kinovna.core.net.KinovnaApi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** A newer app release: version and a link to the package (APK) for this platform. */
data class AppUpdate(
    val version: String,
    val current: String,
    val downloadUrl: String,
    /** The user postponed the offer for this version (the bar is not shown, it stays in the profile). */
    val dismissed: Boolean,
)

/**
 * Checks for a new app version via `GET /clients/latest` (the server knows the latest GitHub release).
 * Apps from Google Play are updated through the store, so they are not shown the offer.
 */
@Singleton
class AppUpdates @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: KinovnaApi,
    private val client: ClientInfo,
    private val settings: SettingsStore,
) {
    private val _update = MutableStateFlow<AppUpdate?>(null)
    val update: StateFlow<AppUpdate?> = _update.asStateFlow()

    /** Finds the latest release; an error (older server, no network) just hides the offer. */
    suspend fun check() {
        if (installedFromStore()) return
        val release = runCatching { api.clients.latest().body() }.getOrNull() ?: return
        if (!isNewerVersion(release.version, client.appVersion)) {
            _update.value = null
            return
        }
        val asset = release.assets.firstOrNull { it.platform == client.platform } ?: return
        _update.value = AppUpdate(
            version = release.version,
            current = client.appVersion,
            downloadUrl = asset.url,
            dismissed = settings.dismissedUpdate() == release.version,
        )
    }

    /** Postpones the offer until the next release. */
    suspend fun dismiss() {
        val update = _update.value ?: return
        settings.setDismissedUpdate(update.version)
        _update.value = update.copy(dismissed = true)
    }

    private fun installedFromStore(): Boolean {
        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getInstallerPackageName(context.packageName)
            }
        }.getOrNull()
        return installer == PLAY_STORE
    }

    companion object {
        private const val PLAY_STORE = "com.android.vending"

        /** Is [latest] newer than [current]? Compares the numeric parts (`0.1.16-beta` → 0, 1, 16). */
        fun isNewerVersion(latest: String, current: String): Boolean {
            fun parts(v: String) = v.removePrefix("v").split('-', '+').first().split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(latest)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val diff = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
                if (diff != 0) return diff > 0
            }
            return false
        }
    }
}
