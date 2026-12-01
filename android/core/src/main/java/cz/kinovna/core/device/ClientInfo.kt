package cz.kinovna.core.device

import android.os.Build
import cz.kinovna.api.model.DeviceInfo
import cz.kinovna.api.model.Platform

/**
 * Client identity. Supplied by the app (`:mobile` → `android`, `:tv` → `androidtv`).
 */
data class ClientInfo(
    val platform: Platform,
    val appVersion: String,
    val deviceName: String = defaultDeviceName(),
) {
    val isTv: Boolean get() = platform == Platform.ANDROIDTV

    fun toDeviceInfo() = DeviceInfo(name = deviceName, platform = platform, appVersion = appVersion)

    val userAgent: String get() = "Kinovna-${platform.value}/$appVersion (Android ${Build.VERSION.RELEASE})"

    companion object {
        fun defaultDeviceName(): String {
            val maker = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
            val model = Build.MODEL.orEmpty()
            return when {
                model.isEmpty() -> maker.ifEmpty { "Android" }
                model.startsWith(maker, ignoreCase = true) -> model
                else -> "$maker $model"
            }
        }
    }
}
