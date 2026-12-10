package com.tickethub.ui.auth

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.repository.ROLE_NOT_SUPPORTED
import java.io.IOException

/** Text for the UI: a string resource, or a message that already comes in Spanish from the API. */
sealed interface UiText {
    data class Res(@param:StringRes val id: Int) : UiText
    data class Raw(val text: String) : UiText
}

@Composable
fun UiText.asString(): String = when (this) {
    is UiText.Res -> stringResource(id)
    is UiText.Raw -> text
}

/** Error codes from identity.yaml get their own text; any other API error shows the API message. */
internal fun Exception.toUiText(): UiText = when (this) {
    is ApiException -> when (code) {
        "INVALID_CREDENTIALS" -> UiText.Res(R.string.error_invalid_credentials)
        "ACCOUNT_SUSPENDED" -> UiText.Res(R.string.error_account_suspended)
        "EMAIL_ALREADY_REGISTERED" -> UiText.Res(R.string.error_email_taken)
        "INVALID_RESET_CODE" -> UiText.Res(R.string.error_code_invalid)
        ROLE_NOT_SUPPORTED -> UiText.Res(R.string.error_role_not_supported)
        else -> UiText.Raw(message)
    }
    is IOException -> UiText.Res(R.string.error_network)
    else -> throw this
}
