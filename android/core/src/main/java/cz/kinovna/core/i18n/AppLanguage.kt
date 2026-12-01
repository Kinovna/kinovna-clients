package cz.kinovna.core.i18n

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * App language: the user's choice from the server (`user.language`), otherwise the system language,
 * otherwise English (the default `values/`).
 */
object AppLanguage {
    val SUPPORTED = listOf("cs", "sk", "en")

    suspend fun apply(userLanguage: String?) = withContext(Dispatchers.Main) {
        val wanted = userLanguage?.takeIf { it in SUPPORTED }
        val locales = if (wanted == null) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(wanted)
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != locales.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }
}
