package com.tickethub.ui.tickets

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
import com.tickethub.domain.repository.TicketRepository
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.toLoadError
import com.tickethub.ui.purchase.toPurchaseText
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class TicketDetailUiState(
    val ticket: LoadState<Ticket> = LoadState.Loading,
    val qrBytes: ByteArray? = null,
    val qrLoading: Boolean = false,
    val qrError: Boolean = false,
    val pdfUri: Uri? = null,
    val exportingPdf: Boolean = false,
    val pdfSavedNotice: Boolean = false,
    val error: UiText? = null,
)

class TicketDetailViewModel(
    private val ticketId: String,
    private val tickets: TicketRepository,
    private val appContext: Context? = null,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf(TicketDetailUiState())
        private set

    init {
        val existingUri = appContext?.let { TicketPdfExporter.existingPdfUri(it, ticketId) }
        if (existingUri != null) {
            state = state.copy(pdfUri = existingUri)
        }
        load()
    }

    fun onRetry() = load()

    fun onRetryQr() = loadQr()

    fun onDownloadPdf(context: Context) {
        val ticket = (state.ticket as? LoadState.Content)?.value ?: return
        if (state.exportingPdf) return
        state = state.copy(exportingPdf = true, pdfSavedNotice = false, error = null)
        viewModelScope.launch(this.context) {
            try {
                val qrBytes = state.qrBytes ?: fetchQrBytes()
                val uri = TicketPdfExporter.export(context, ticket, qrBytes)
                state = state.copy(
                    qrBytes = qrBytes,
                    qrError = false,
                    exportingPdf = false,
                    pdfUri = uri,
                    pdfSavedNotice = true,
                )
            } catch (e: ApiException) {
                state = state.copy(exportingPdf = false, error = e.toPurchaseText())
            } catch (e: IOException) {
                state = state.copy(exportingPdf = false, error = e.toPurchaseText())
            } catch (_: Exception) {
                state = state.copy(exportingPdf = false, error = UiText.Res(R.string.ticket_pdf_error))
            }
        }
    }

    fun onOpenPdfFailed() {
        state = state.copy(error = UiText.Res(R.string.ticket_open_pdf_error))
    }

    private fun load() {
        state = state.copy(ticket = LoadState.Loading, error = null)
        viewModelScope.launch(context) {
            val ticket = try {
                tickets.getTicket(ticketId)
            } catch (e: ApiException) {
                state = state.copy(ticket = e.toLoadError())
                return@launch
            } catch (e: IOException) {
                state = state.copy(ticket = e.toLoadError())
                return@launch
            }
            state = state.copy(ticket = LoadState.Content(ticket))
            loadQr()
        }
    }

    private fun loadQr() {
        if (state.qrLoading) return
        state = state.copy(qrLoading = true, qrError = false)
        viewModelScope.launch(context) {
            try {
                val bytes = fetchQrBytes()
                state = state.copy(qrBytes = bytes, qrLoading = false, qrError = false)
            } catch (_: ApiException) {
                state = state.copy(qrLoading = false, qrError = true)
            } catch (_: IOException) {
                state = state.copy(qrLoading = false, qrError = true)
            }
        }
    }

    private suspend fun fetchQrBytes(): ByteArray =
        if (appContext != null) {
            TicketQrCache.getOrFetch(appContext, ticketId) { tickets.getTicketQr(it) }
        } else {
            tickets.getTicketQr(ticketId)
        }
}
