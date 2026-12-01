package cz.kinovna.core.i18n

import android.content.Context
import androidx.annotation.StringRes
import cz.kinovna.core.R
import cz.kinovna.core.net.ApiException
import cz.kinovna.core.net.ServerUnreachableException

/** UI text: a translated resource, or text from the server (`detail`). */
sealed interface UiText {
    data class Res(@StringRes val id: Int) : UiText

    data class Raw(val text: String) : UiText

    fun resolve(context: Context): String = when (this) {
        is Res -> context.getString(id)
        is Raw -> text
    }
}

/** Server error codes (`Problem.code`) that the client has translated. */
object ErrorTexts {
    private val byCode = mapOf(
        "invalid_credentials" to R.string.error_invalid_credentials,
        "account_disabled" to R.string.error_account_disabled,
        "forbidden" to R.string.error_forbidden,
        "not_found" to R.string.error_not_found,
        "gone" to R.string.error_code_expired,
        "conflict" to R.string.error_conflict,
        "validation_failed" to R.string.error_validation,
        "refresh_token_reused" to R.string.signed_out_token_reused,
        "refresh_token_expired" to R.string.signed_out_expired,
        "invalid_refresh_token" to R.string.signed_out_expired,
        "token_expired" to R.string.signed_out_expired,
        "unavailable" to R.string.error_unavailable,
        "busy" to R.string.error_unavailable,
        "pin_required" to R.string.parental_locked_message,
    )

    fun forCode(code: String?): UiText? = code?.let(byCode::get)?.let(UiText::Res)

    fun from(error: Throwable): UiText = when (error) {
        is ServerUnreachableException -> UiText.Res(R.string.error_unreachable)
        is ApiException -> forCode(error.code)
            ?: error.problem?.detail?.let(UiText::Raw)
            ?: UiText.Res(R.string.error_generic)
        else -> UiText.Res(R.string.error_generic)
    }
}
