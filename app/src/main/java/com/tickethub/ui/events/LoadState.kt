package com.tickethub.ui.events

import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.ui.auth.UiText
import java.io.IOException

/** What an event screen shows. */
sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>
    data object Empty : LoadState<Nothing>
    data class Content<T>(val value: T) : LoadState<T>
    /** [canRetry] is false when retrying cannot help (event missing or no longer on sale). */
    data class Error(val text: UiText, val canRetry: Boolean) : LoadState<Nothing>
}

/** Maps catalog/inventory errors; anything that is not an API or network error is a bug and rethrows. */
internal fun Exception.toLoadError(): LoadState.Error = when {
    this is IOException -> LoadState.Error(UiText.Res(R.string.error_network), canRetry = true)
    this !is ApiException -> throw this
    httpStatus == 404 -> LoadState.Error(UiText.Res(R.string.error_event_not_found), canRetry = false)
    httpStatus == 410 -> LoadState.Error(UiText.Res(R.string.error_event_unavailable), canRetry = false)
    httpStatus == 503 -> LoadState.Error(UiText.Res(R.string.error_service_unavailable), canRetry = true)
    else -> LoadState.Error(UiText.Raw(message), canRetry = true)
}
