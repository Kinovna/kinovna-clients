package cz.kinovna.core.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kinovna.core.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private val Context.displaySettings: DataStore<Preferences> by preferencesDataStore(name = "kinovna_display")

/** Size step of the display settings: [scale] multiplies the default size. */
enum class DisplaySize(val scale: Float, @StringRes val label: Int) {
    SMALLEST(0.6f, R.string.settings_size_smallest),
    SMALLER(0.8f, R.string.settings_size_smaller),
    NORMAL(1f, R.string.settings_size_normal),
    LARGER(1.2f, R.string.settings_size_larger),
}

/** Local display settings (on the device): text size and, separately, the size of title cards (#67). */
data class DisplayPreferences(
    val textSize: DisplaySize = DisplaySize.NORMAL,
    val cardSize: DisplaySize = DisplaySize.NORMAL,
) {
    companion object {
        /** Text sizes on offer (the smallest step would be unreadable from the couch). */
        val TEXT_SIZES = listOf(DisplaySize.SMALLER, DisplaySize.NORMAL, DisplaySize.LARGER)
        val CARD_SIZES = DisplaySize.entries.toList()
    }
}

@Singleton
class DisplaySettings @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.displaySettings

    val preferences: Flow<DisplayPreferences> = store.data.map { prefs ->
        DisplayPreferences(
            textSize = size(prefs[TEXT_SIZE], DisplayPreferences.TEXT_SIZES),
            cardSize = size(prefs[CARD_SIZE], DisplayPreferences.CARD_SIZES),
        )
    }

    suspend fun setTextSize(value: DisplaySize) {
        store.edit { it[TEXT_SIZE] = value.name }
    }

    suspend fun setCardSize(value: DisplaySize) {
        store.edit { it[CARD_SIZE] = value.name }
    }

    private fun size(stored: String?, allowed: List<DisplaySize>): DisplaySize =
        allowed.firstOrNull { it.name == stored } ?: DisplaySize.NORMAL

    private companion object {
        val TEXT_SIZE = stringPreferencesKey("text_size")
        val CARD_SIZE = stringPreferencesKey("card_size")
    }
}

@HiltViewModel
class DisplaySettingsViewModel @Inject constructor(
    private val settings: DisplaySettings,
) : ViewModel() {
    val preferences: StateFlow<DisplayPreferences> =
        settings.preferences.stateIn(viewModelScope, SharingStarted.Eagerly, DisplayPreferences())

    /** Next text size (Normal → Larger → Smaller → Normal). */
    fun cycleTextSize() = viewModelScope.launch {
        settings.setTextSize(next(preferences.value.textSize, DisplayPreferences.TEXT_SIZES))
    }

    /** Next title size (Normal → Larger → Smallest → Smaller → Normal). */
    fun cycleCardSize() = viewModelScope.launch {
        settings.setCardSize(next(preferences.value.cardSize, DisplayPreferences.CARD_SIZES))
    }

    private fun next(current: DisplaySize, sizes: List<DisplaySize>): DisplaySize =
        sizes[(sizes.indexOf(current) + 1) % sizes.size]
}
