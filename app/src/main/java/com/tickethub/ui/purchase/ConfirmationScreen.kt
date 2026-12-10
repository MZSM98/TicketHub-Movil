package com.tickethub.ui.purchase

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.domain.model.Currency
import com.tickethub.ui.auth.asString
import com.tickethub.ui.events.formatEventDate
import com.tickethub.ui.events.formatPrice
import com.tickethub.ui.theme.TicketHubLogo
import com.tickethub.ui.theme.TicketHubTheme
import com.tickethub.ui.tickets.TicketPdfExporter
import java.math.BigDecimal
import java.time.Instant

@Composable
fun ConfirmationScreen(
    confirmation: Confirmation,
    onMyTickets: () -> Unit,
    onEvents: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as TicketHubApplication
    val viewModel = viewModel {
        ConfirmationViewModel(
            confirmation,
            app.container.purchaseRepository,
            app.container.ticketRepository,
        )
    }
    ConfirmationContent(
        state = viewModel.state,
        onRefreshStatus = viewModel::onRefreshStatus,
        onDownloadPdfs = { viewModel.onDownloadPdfs(context.applicationContext) },
        onOpenFirstPdf = {
            val uri = viewModel.state.exportedPdfUris.firstOrNull() ?: return@ConfirmationContent
            if (!TicketPdfExporter.openPdf(context, uri)) {
                viewModel.onOpenPdfFailed()
            }
        },
        onMyTickets = onMyTickets,
        onEvents = onEvents,
    )
}

@Composable
private fun ConfirmationContent(
    state: ConfirmationUiState,
    onRefreshStatus: () -> Unit,
    onDownloadPdfs: () -> Unit,
    onOpenFirstPdf: () -> Unit,
    onMyTickets: () -> Unit,
    onEvents: () -> Unit,
) {
    val confirmation = state.confirmation
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TicketHubLogo(compact = true, modifier = Modifier.padding(bottom = 4.dp))
            Text(stringResource(R.string.confirmation_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.confirmation_id, confirmation.purchaseId))
            confirmation.eventTitle?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            Text(stringResource(R.string.confirmation_zone, confirmation.zones))
            Text(stringResource(R.string.confirmation_quantity, confirmation.quantity))
            Text(
                stringResource(R.string.confirmation_total, formatPrice(confirmation.total, Currency.valueOf(confirmation.currency))),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(R.string.confirmation_date, formatEventDate(confirmation.createdAt)))

            if (confirmation.ticketsPending) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.confirmation_tickets_pending),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        OutlinedButton(
                            onClick = onRefreshStatus,
                            enabled = !state.refreshing,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                stringResource(
                                    if (state.refreshing) R.string.confirmation_refreshing else R.string.confirmation_refresh_status,
                                ),
                            )
                        }
                    }
                }
            }

            state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }

            if (state.exportedPdfUris.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(R.string.confirmation_pdf_saved, state.exportedPdfUris.size),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        OutlinedButton(onClick = onOpenFirstPdf, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.confirmation_open_pdf))
                        }
                    }
                }
            }

            if (!confirmation.ticketsPending && confirmation.ticketIds.isNotEmpty()) {
                Button(
                    onClick = onDownloadPdfs,
                    enabled = state.canDownloadTickets,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Text(
                        stringResource(
                            if (state.downloadingPdf) R.string.confirmation_downloading_pdf else R.string.confirmation_download_pdf,
                        ),
                    )
                }
                OutlinedButton(onClick = onMyTickets, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.confirmation_view_tickets))
                }
            } else {
                OutlinedButton(onClick = onMyTickets, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(stringResource(R.string.confirmation_view_tickets))
                }
            }

            TextButton(onClick = onEvents, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.back_to_events))
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ConfirmationPreview() {
    TicketHubTheme {
        ConfirmationContent(
            ConfirmationUiState(
                Confirmation(
                    purchaseId = 8001,
                    eventId = 12,
                    eventTitle = "Noche de Rock Nacional",
                    zones = "VIP",
                    quantity = 2,
                    total = BigDecimal("5000.00"),
                    currency = "MXN",
                    createdAt = Instant.parse("2026-10-26T15:45:10Z"),
                    ticketIds = listOf("3f1c9a6e-6b2d-4c8e-9a51-2f0d7c1e4b10"),
                ),
            ),
            {}, {}, {}, {}, {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ConfirmationPendingPreview() {
    TicketHubTheme {
        ConfirmationContent(
            ConfirmationUiState(
                Confirmation(
                    purchaseId = 8001,
                    eventId = 12,
                    eventTitle = "Noche de Rock Nacional",
                    zones = "VIP",
                    quantity = 2,
                    total = BigDecimal("5000.00"),
                    currency = "MXN",
                    createdAt = Instant.parse("2026-10-26T15:45:10Z"),
                    ticketsPending = true,
                ),
            ),
            {}, {}, {}, {}, {},
        )
    }
}
