package com.tickethub.ui.tickets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.domain.model.Ticket
import com.tickethub.domain.model.TicketStatus
import com.tickethub.domain.model.ZoneType
import com.tickethub.ui.auth.asString
import com.tickethub.ui.events.CenteredLoading
import com.tickethub.ui.events.CenteredMessage
import com.tickethub.ui.events.ErrorMessage
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.formatEventDate
import com.tickethub.ui.theme.TicketHubTheme
import java.time.Instant

@Composable
fun MyTicketsScreen(
    onTicket: (String) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        MyTicketsContent(
            onTicket = onTicket,
            onBack = onBack,
            showBack = true,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
fun MyTicketsTab(
    onTicket: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    MyTicketsContent(
        onTicket = onTicket,
        onBack = null,
        showBack = false,
        modifier = modifier,
    )
}

@Composable
private fun MyTicketsContent(
    onTicket: (String) -> Unit,
    onBack: (() -> Unit)?,
    showBack: Boolean,
    modifier: Modifier = Modifier,
) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel { MyTicketsViewModel(app.container.ticketRepository) }
    MyTicketsBody(
        state = viewModel.state,
        onStatusSelected = viewModel::onStatusSelected,
        onRetry = viewModel::onRetry,
        onLoadMore = viewModel::onLoadMore,
        onTicket = onTicket,
        onBack = onBack,
        showBack = showBack,
        modifier = modifier,
    )
}

@Composable
private fun MyTicketsBody(
    state: MyTicketsUiState,
    onStatusSelected: (TicketStatus?) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onTicket: (String) -> Unit,
    onBack: (() -> Unit)?,
    showBack: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = if (showBack) 8.dp else 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showBack && onBack != null) {
                TextButton(onClick = onBack) { Text("← ${stringResource(R.string.action_back)}") }
            }
            Text(
                stringResource(R.string.my_tickets_title),
                style = if (showBack) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
            )
        }
        StatusFilterRow(state.selectedStatus, onStatusSelected)
        when (val list = state.list) {
            LoadState.Loading -> CenteredLoading()
            LoadState.Empty -> CenteredMessage(stringResource(R.string.my_tickets_empty))
            is LoadState.Error -> ErrorMessage(list, onRetry, onBack)
            is LoadState.Content -> TicketListView(list.value, onLoadMore, onTicket)
        }
    }
}

@Composable
private fun StatusFilterRow(selected: TicketStatus?, onSelect: (TicketStatus?) -> Unit) {
    val options = listOf(
        null to R.string.ticket_filter_all,
        TicketStatus.VALID to R.string.ticket_filter_valid,
        TicketStatus.USED to R.string.ticket_filter_used,
        TicketStatus.CANCELLED to R.string.ticket_filter_cancelled,
    )
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (status, labelRes) ->
            FilterChip(
                selected = selected == status,
                onClick = { onSelect(status) },
                label = { Text(stringResource(labelRes)) },
            )
        }
    }
}

@Composable
private fun TicketListView(
    list: TicketList,
    onLoadMore: () -> Unit,
    onTicket: (String) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(list.tickets, key = { it.id }) { ticket ->
            TicketCard(ticket = ticket, onClick = { onTicket(ticket.id) })
        }
        if (list.hasMore) {
            item {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val error = list.loadMoreError
                    when {
                        list.loadingMore -> CircularProgressIndicator()
                        error != null -> {
                            Text(error.asString(), color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = onLoadMore) { Text(stringResource(R.string.action_retry)) }
                        }
                        else -> TextButton(onClick = onLoadMore) { Text(stringResource(R.string.events_load_more)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TicketCard(ticket: Ticket, onClick: () -> Unit) {
    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    ticket.eventTitle,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                AssistChip(
                    onClick = onClick,
                    label = { Text(ticketStatusLabel(ticket.status)) },
                )
            }
            Text(formatEventDate(ticket.eventStartsAt), style = MaterialTheme.typography.bodyMedium)
            Text("${ticket.venueName}, ${ticket.city}", style = MaterialTheme.typography.bodySmall)
            val seatText = if (ticket.rowLabel != null && ticket.seatNumber != null) {
                stringResource(R.string.ticket_seat_format, ticket.rowLabel, ticket.seatNumber)
            } else {
                stringResource(R.string.ticket_general_admission)
            }
            Text("${ticket.zoneName} · $seatText", style = MaterialTheme.typography.bodyMedium)
            ticket.accessGate?.takeIf { it.isNotBlank() }?.let { gate ->
                Text(stringResource(R.string.ticket_access_gate, gate), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun ticketStatusLabel(status: TicketStatus): String = when (status) {
    TicketStatus.VALID -> stringResource(R.string.ticket_status_valid)
    TicketStatus.USED -> stringResource(R.string.ticket_status_used)
    TicketStatus.CANCELLED -> stringResource(R.string.ticket_status_cancelled)
}

internal val previewTicket = Ticket(
    id = "3f1c9a6e-6b2d-4c8e-9a51-2f0d7c1e4b10",
    purchaseId = 8001,
    status = TicketStatus.VALID,
    usedAt = null,
    signedToken = "eyJ.preview.token",
    accessGate = "Puerta Norte B",
    eventId = 12,
    eventTitle = "Noche de Rock Nacional",
    eventStartsAt = Instant.parse("2026-12-05T02:00:00Z"),
    venueName = "Auditorio Telmex",
    city = "Zapopan",
    zoneName = "VIP",
    zoneType = ZoneType.NUMBERED,
    rowLabel = "A",
    seatNumber = 2,
    issuedAt = Instant.parse("2026-10-26T15:45:12Z"),
)

@Preview(showBackground = true)
@Composable
private fun MyTicketsPreview() {
    TicketHubTheme {
        MyTicketsBody(
            MyTicketsUiState(list = LoadState.Content(TicketList(listOf(previewTicket), 1, 1, null))),
            {}, {}, {}, {}, {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun MyTicketsEmptyPreview() {
    TicketHubTheme { MyTicketsBody(MyTicketsUiState(list = LoadState.Empty), {}, {}, {}, {}, {}) }
}
