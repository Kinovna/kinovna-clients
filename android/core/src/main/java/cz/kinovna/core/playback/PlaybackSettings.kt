package cz.kinovna.core.playback

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.playbackSettings: DataStore<Preferences> by preferencesDataStore(name = "kinovna_playback")

/** Player buffer: automatic based on device memory, or smaller / larger. */
enum class BufferSize { AUTO, SMALLER, LARGER }

/** Local playback settings (on the device, not on the server). */
data class PlaybackPreferences(
    /** Start the next episode after one ends (with a countdown). */
    val autoplayNext: Boolean = true,
    /** Switch the display refresh rate to match the video (TV, API 30+ even without a mode switch). */
    val matchFrameRate: Boolean = true,
    val bufferSize: BufferSize = BufferSize.AUTO,
)

@Singleton
class PlaybackSettings @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.playbackSettings

    val preferences: Flow<PlaybackPreferences> = store.data.map { prefs ->
        PlaybackPreferences(
            autoplayNext = prefs[AUTOPLAY_NEXT] ?: true,
            matchFrameRate = prefs[MATCH_FRAME_RATE] ?: true,
            bufferSize = BufferSize.entries.firstOrNull { it.name == prefs[BUFFER_SIZE] } ?: BufferSize.AUTO,
        )
    }

    suspend fun current(): PlaybackPreferences = preferences.first()

    suspend fun setAutoplayNext(value: Boolean) {
        store.edit { it[AUTOPLAY_NEXT] = value }
    }

    suspend fun setMatchFrameRate(value: Boolean) {
        store.edit { it[MATCH_FRAME_RATE] = value }
    }

    suspend fun setBufferSize(value: BufferSize) {
        store.edit { it[BUFFER_SIZE] = value.name }
    }

    private companion object {
        val AUTOPLAY_NEXT = booleanPreferencesKey("autoplay_next")
        val MATCH_FRAME_RATE = booleanPreferencesKey("match_frame_rate")
        val BUFFER_SIZE = stringPreferencesKey("buffer_size")
    }
}
