package com.tickethub.ui.staff

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.TicketValidation
import com.tickethub.domain.repository.TicketRepository
import com.tickethub.ui.auth.UiText
import java.io.IOException
import java.time.Instant
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

sealed interface ScanOutcome {
    data object Scanning : ScanOutcome
    data object Validating : ScanOutcome
    data class Granted(val validation: TicketValidation) : ScanOutcome
    data class Denied(
        val invalidTicket: Boolean,
        val message: UiText,
        val alreadyUsedAt: Instant? = null,
    ) : ScanOutcome
}

data class QrScannerUiState(
    val eventTitle: String,
    val outcome: ScanOutcome = ScanOutcome.Scanning,
    val manualInputOpen: Boolean = false,
    val manualToken: String = "",
)

class QrScannerViewModel(
    private val eventId: Long,
    eventTitle: String,
    private val tickets: TicketRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf(QrScannerUiState(eventTitle = eventTitle))
        private set

    fun onQrDetected(rawToken: String) {
        val token = rawToken.trim()
        if (token.isEmpty() || state.outcome !is ScanOutcome.Scanning) return
        validate(token)
    }

    fun onToggleManualInput() {
        val next = !state.manualInputOpen
        state = state.copy(manualInputOpen = next, manualToken = if (next) state.manualToken else "")
    }

    fun onManualTokenChange(value: String) {
        state = state.copy(manualToken = value)
    }

    fun onSubmitManualToken() {
        val token = state.manualToken.trim()
        if (token.isEmpty() || state.outcome !is ScanOutcome.Scanning) return
        validate(token)
    }

    fun onScanNext() {
        state = state.copy(outcome = ScanOutcome.Scanning)
    }

    private fun validate(token: String) {
        state = state.copy(outcome = ScanOutcome.Validating)
        viewModelScope.launch(context) {
            val outcome = try {
                val validation = tickets.validateTicket(eventId, token)
                ScanOutcome.Granted(validation)
            } catch (e: ApiException) {
                val invalid = e.code == "INVALID_SIGNATURE" || e.code == "WRONG_EVENT"
                val usedAt = (e.details?.get("usedAt") as? String)?.let {
                    runCatching { Instant.parse(it) }.getOrNull()
                }
                val text = if (e.message.isNotBlank()) {
                    UiText.Raw(e.message)
                } else {
                    UiText.Res(if (invalid) R.string.scanner_ticket_invalid else R.string.scanner_access_denied)
                }
                ScanOutcome.Denied(invalidTicket = invalid, message = text, alreadyUsedAt = usedAt)
            } catch (_: IOException) {
                ScanOutcome.Denied(invalidTicket = false, message = UiText.Res(R.string.error_network))
            }
            state = state.copy(outcome = outcome, manualToken = "")
        }
    }
}
