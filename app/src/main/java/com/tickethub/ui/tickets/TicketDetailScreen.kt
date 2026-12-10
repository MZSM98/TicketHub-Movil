package com.tickethub.ui.tickets

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.domain.model.Ticket
import com.tickethub.ui.auth.asString
import com.tickethub.ui.events.CenteredLoading
import com.tickethub.ui.events.ErrorMessage
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.formatEventDate
import com.tickethub.ui.theme.TicketHubTheme

@Composable
fun TicketDetailScreen(ticketId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as TicketHubApplication
    val viewModel = viewModel {
        TicketDetailViewModel(ticketId, app.container.ticketRepository, context.applicationContext)
    }
    val state = viewModel.state
    TicketDetailContent(
        state = state,
        onRetry = viewModel::onRetry,
        onRetryQr = viewModel::onRetryQr,
        onDownloadPdf = { viewModel.onDownloadPdf(context.applicationContext) },
        onOpenPdf = {
            val uri = state.pdfUri ?: return@TicketDetailContent
            if (!TicketPdfExporter.openPdf(context, uri)) {
                viewModel.onOpenPdfFailed()
            }
        },
        onSharePdf = {
            val uri = state.pdfUri ?: return@TicketDetailContent
            val title = (state.ticket as? LoadState.Content)?.value?.eventTitle ?: "TicketHub"
            TicketPdfExporter.sharePdf(context, uri, title)
        },
        onBack = onBack,
    )
}

@Composable
private fun TicketDetailContent(
    state: TicketDetailUiState,
    onRetry: () -> Unit,
    onRetryQr: () -> Unit,
    onDownloadPdf: () -> Unit,
    onOpenPdf: () -> Unit,
    onSharePdf: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = onBack) { Text("← ${stringResource(R.string.action_back)}") }
                Text(stringResource(R.string.ticket_detail_title), style = MaterialTheme.typography.headlineSmall)
            }
            when (val ticketState = state.ticket) {
                LoadState.Loading, LoadState.Empty -> CenteredLoading()
                is LoadState.Error -> ErrorMessage(ticketState, onRetry, onBack)
                is LoadState.Content -> TicketDetailBody(
                    ticket = ticketState.value,
                    state = state,
                    onRetryQr = onRetryQr,
                    onDownloadPdf = onDownloadPdf,
                    onOpenPdf = onOpenPdf,
                    onSharePdf = onSharePdf,
                )
            }
        }
    }
}

@Composable
private fun TicketDetailBody(
    ticket: Ticket,
    state: TicketDetailUiState,
    onRetryQr: () -> Unit,
    onDownloadPdf: () -> Unit,
    onOpenPdf: () -> Unit,
    onSharePdf: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                ticket.eventTitle,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            AssistChip(onClick = {}, label = { Text(ticketStatusLabel(ticket.status)) })
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(formatEventDate(ticket.eventStartsAt), style = MaterialTheme.typography.titleSmall)
                Text("${ticket.venueName}, ${ticket.city}", style = MaterialTheme.typography.bodyMedium)
                Text(ticket.zoneName, style = MaterialTheme.typography.titleMedium)
                val seatText = if (ticket.rowLabel != null && ticket.seatNumber != null) {
                    stringResource(R.string.ticket_seat_format, ticket.rowLabel, ticket.seatNumber)
                } else {
                    stringResource(R.string.ticket_general_admission)
                }
                Text(seatText, style = MaterialTheme.typography.bodyMedium)
                ticket.accessGate?.takeIf { it.isNotBlank() }?.let { gate ->
                    Text(stringResource(R.string.ticket_access_gate, gate), style = MaterialTheme.typography.bodyMedium)
                }
                Text(stringResource(R.string.ticket_id_label, ticket.id), style = MaterialTheme.typography.bodySmall)
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            QrPreviewBox(state, onRetryQr)
        }

        if (state.pdfSavedNotice) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(R.string.ticket_pdf_saved),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }

        Button(
            onClick = onDownloadPdf,
            enabled = !state.exportingPdf,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(
                    if (state.exportingPdf) R.string.confirmation_downloading_pdf else R.string.ticket_download_pdf,
                ),
            )
        }

        if (state.pdfUri != null) {
            OutlinedButton(onClick = onOpenPdf, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ticket_open_pdf))
            }
            OutlinedButton(onClick = onSharePdf, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ticket_share_pdf))
            }
        }
    }
}

@Composable
private fun QrPreviewBox(state: TicketDetailUiState, onRetryQr: () -> Unit) {
    val bitmap = remember(state.qrBytes) {
        state.qrBytes?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
    }
    when {
        bitmap != null -> Box(
            Modifier
                .background(Color.White)
                .padding(12.dp),
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                filterQuality = FilterQuality.None,
                modifier = Modifier.size(220.dp),
            )
        }
        state.qrLoading -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator()
            Text(stringResource(R.string.ticket_qr_loading), style = MaterialTheme.typography.bodySmall)
        }
        state.qrError -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.ticket_qr_error), color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onRetryQr) { Text(stringResource(R.string.action_retry)) }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TicketDetailPreview() {
    TicketHubTheme {
        TicketDetailContent(
            TicketDetailUiState(ticket = LoadState.Content(previewTicket), pdfSavedNotice = true),
            {}, {}, {}, {}, {}, {},
        )
    }
}
