package com.tickethub.ui.purchase

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Ticket
import com.tickethub.domain.repository.PurchaseRepository
import com.tickethub.domain.repository.TicketRepository
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.tickets.TicketPdfExporter
import com.tickethub.ui.tickets.TicketQrCache
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class ConfirmationUiState(
    val confirmation: Confirmation,
    val refreshing: Boolean = false,
    val downloadingPdf: Boolean = false,
    val exportedPdfUris: List<Uri> = emptyList(),
    val error: UiText? = null,
) {
    val canDownloadTickets: Boolean
        get() = !confirmation.ticketsPending && confirmation.ticketIds.isNotEmpty() && !downloadingPdf
}

class ConfirmationViewModel(
    initial: Confirmation,
    private val purchases: PurchaseRepository,
    private val tickets: TicketRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf(ConfirmationUiState(confirmation = initial))
        private set

    private val loadedTickets = mutableMapOf<String, Ticket>()

    init {
        if (initial.ticketIds.isEmpty()) {
            onRefreshStatus()
        }
    }

    fun onRefreshStatus() {
        if (state.refreshing) return
        state = state.copy(refreshing = true, error = null)
        viewModelScope.launch(context) {
            try {
                // Ensure purchase record is accessible and check issued tickets for this purchase.
                purchases.getPurchase(state.confirmation.purchaseId)
                val page = tickets.myTickets(eventId = state.confirmation.eventId, page = 1, pageSize = 50)
                val matching = page.items.filter { it.purchaseId == state.confirmation.purchaseId }
                matching.forEach { loadedTickets[it.id] = it }
                state = if (matching.isNotEmpty()) {
                    state.copy(
                        refreshing = false,
                        confirmation = state.confirmation.copy(
                            ticketsPending = false,
                            ticketIds = matching.map { it.id },
                        ),
                    )
                } else {
                    state.copy(refreshing = false)
                }
            } catch (e: ApiException) {
                state = state.copy(refreshing = false, error = e.toPurchaseText())
            } catch (e: IOException) {
                state = state.copy(refreshing = false, error = e.toPurchaseText())
            }
        }
    }

    fun onDownloadPdfs(appContext: Context) {
        val ids = state.confirmation.ticketIds
        if (ids.isEmpty() || state.downloadingPdf) return
        state = state.copy(downloadingPdf = true, error = null)
        viewModelScope.launch(context) {
            try {
                val uris = ids.map { ticketId ->
                    val ticket = loadedTickets[ticketId] ?: tickets.getTicket(ticketId).also { loadedTickets[ticketId] = it }
                    val qrBytes = TicketQrCache.getOrFetch(appContext, ticketId) { tickets.getTicketQr(it) }
                    TicketPdfExporter.export(appContext, ticket, qrBytes)
                }
                state = state.copy(downloadingPdf = false, exportedPdfUris = uris)
            } catch (e: ApiException) {
                state = state.copy(downloadingPdf = false, error = e.toPurchaseText())
            } catch (e: IOException) {
                state = state.copy(downloadingPdf = false, error = e.toPurchaseText())
            } catch (_: Exception) {
                state = state.copy(downloadingPdf = false, error = UiText.Res(R.string.ticket_pdf_error))
            }
        }
    }

    fun onOpenPdfFailed() {
        state = state.copy(error = UiText.Res(R.string.ticket_open_pdf_error))
    }
}
