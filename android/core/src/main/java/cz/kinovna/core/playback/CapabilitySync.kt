package cz.kinovna.core.playback

import cz.kinovna.api.model.CapabilityProfile
import cz.kinovna.core.net.ApiFactory
import cz.kinovna.core.net.KinovnaApi
import cz.kinovna.core.net.apiCall
import cz.kinovna.core.net.bodyOrThrow
import cz.kinovna.core.session.SettingsStore
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Source of the device's real capabilities (implemented by `:player`: MediaCodecList, FFmpeg, HDMI). */
fun interface CapabilitySource {
    fun profile(): CapabilityProfile
}

/**
 * Uploads the capability profile (`PUT /devices/{id}/capabilities`) after login and on start,
 * but only if it has changed since the last upload (hash in DataStore).
 */
@Singleton
class CapabilitySync @Inject constructor(
    private val api: KinovnaApi,
    private val settings: SettingsStore,
    private val source: CapabilitySource,
) {
    suspend fun sync(deviceId: String) {
        val profile = source.profile()
        val json = ApiFactory.json.encodeToString(CapabilityProfile.serializer(), profile)
        val hash = sha256("$deviceId:$json")
        android.util.Log.i("Kinovna", "Capability profile: $json")
        if (settings.capabilityHash() == hash) return
        apiCall { api.playback.putCapabilities(UUID.fromString(deviceId), profile).bodyOrThrow() }
        settings.setCapabilityHash(hash)
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).joinToString("") { "%02x".format(it) }
}
