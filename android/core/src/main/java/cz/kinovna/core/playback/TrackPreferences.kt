package cz.kinovna.core.playback

import cz.kinovna.api.model.TrackPreferences
import cz.kinovna.core.net.KinovnaApi
import cz.kinovna.core.net.apiCall
import cz.kinovna.core.net.bodyOrThrow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The user's default audio and subtitle languages (`/me/track-preferences`). Apply on all devices;
 * the server uses them in the playback plan, a choice for a specific title takes precedence.
 */
@Singleton
class TrackPreferencesRepository @Inject constructor(
    private val api: KinovnaApi,
) {
    suspend fun get(): TrackPreferences = apiCall { api.me.trackPreferences().bodyOrThrow() }

    /** Saves and returns the normalized settings (language codes as per the server). */
    suspend fun save(preferences: TrackPreferences): TrackPreferences =
        apiCall { api.me.setTrackPreferences(preferences).bodyOrThrow() }
}
