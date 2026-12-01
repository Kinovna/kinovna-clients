package cz.kinovna.core.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import cz.kinovna.core.net.ServerUrl
import kotlinx.coroutines.flow.first
import okhttp3.HttpUrl

private val Context.kinovnaSettings: DataStore<Preferences> by preferencesDataStore(name = "kinovna_settings")

/**
 * Client settings (DataStore). The server address is also kept in memory for [cz.kinovna.core.net.BaseUrlInterceptor].
 */
class SettingsStore(context: Context) {
    private val store = context.kinovnaSettings

    @Volatile
    var server: HttpUrl? = null
        private set

    suspend fun load(): HttpUrl? {
        server = store.data.first()[SERVER]?.let(ServerUrl::normalize)
        return server
    }

    suspend fun setServer(url: HttpUrl?) {
        store.edit { prefs ->
            if (url == null) prefs.remove(SERVER) else prefs[SERVER] = url.toString()
            prefs.remove(CAPABILITY_HASH)
        }
        server = url
    }

    suspend fun capabilityHash(): String? = store.data.first()[CAPABILITY_HASH]

    suspend fun setCapabilityHash(hash: String?) {
        store.edit { prefs -> if (hash == null) prefs.remove(CAPABILITY_HASH) else prefs[CAPABILITY_HASH] = hash }
    }

    /** App version whose update offer the user postponed (the next release is shown again). */
    suspend fun dismissedUpdate(): String? = store.data.first()[DISMISSED_UPDATE]

    suspend fun setDismissedUpdate(version: String) {
        store.edit { prefs -> prefs[DISMISSED_UPDATE] = version }
    }

    /** Last chosen library sort (the sort key or `null` = title, `asc`/`desc` or `null` = default). */
    suspend fun librarySort(): Pair<String?, String?> {
        val prefs = store.data.first()
        return prefs[LIBRARY_SORT]?.takeIf { it.isNotEmpty() } to prefs[LIBRARY_ORDER]?.takeIf { it.isNotEmpty() }
    }

    suspend fun setLibrarySort(sort: String?, order: String?) {
        store.edit { prefs ->
            prefs[LIBRARY_SORT] = sort.orEmpty()
            prefs[LIBRARY_ORDER] = order.orEmpty()
        }
    }

    private companion object {
        val LIBRARY_SORT = stringPreferencesKey("library_sort")
        val LIBRARY_ORDER = stringPreferencesKey("library_order")
        val SERVER = stringPreferencesKey("server_url")
        val DISMISSED_UPDATE = stringPreferencesKey("dismissed_update")
        val CAPABILITY_HASH = stringPreferencesKey("capability_hash")
    }
}
