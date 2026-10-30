package com.tickethub.ui.purchase

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.domain.model.Currency
import com.tickethub.domain.model.ZoneAvailability
import com.tickethub.domain.model.ZoneType
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.auth.asString
import com.tickethub.ui.events.CenteredLoading
import com.tickethub.ui.events.CenteredMessage
import com.tickethub.ui.events.ErrorMessage
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.formatPrice
import com.tickethub.ui.theme.TicketHubTheme
import java.math.BigDecimal

@Composable
fun SelectTicketsScreen(eventId: Long, onReserved: (Long, Boolean) -> Unit, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel {
        SelectTicketsViewModel(eventId, app.container.eventRepository, app.container.reservationRepository)
    }
    val state = viewModel.state
    LaunchedEffect(state.reservedId) {
        state.reservedId?.let {
            val changed = state.seatsChanged
            viewModel.onReservedHandled()
            onReserved(it, changed)
        }
    }
    SelectTicketsContent(
        state = state,
        onZone = viewModel::onZoneSelected,
        onQuantity = viewModel::onQuantityChange,
        onReserve = viewModel::onReserve,
        onRetryZones = viewModel::onRetryZones,
        onResumeActive = viewModel::onResumeActive,
        onCancelActive = viewModel::onCancelActiveAndReserve,
        onAcceptApart = viewModel::onAcceptSeatsApart,
        onDismissApart = viewModel::onDismissSeatsApart,
        onBack = onBack,
    )
}

@Composable
private fun SelectTicketsContent(
    state: SelectTicketsUiState,
    onZone: (Long) -> Unit,
    onQuantity: (Int) -> Unit,
    onReserve: () -> Unit,
    onRetryZones: () -> Unit,
    onResumeActive: () -> Unit,
    onCancelActive: () -> Unit,
    onAcceptApart: () -> Unit,
    onDismissApart: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            Text(stringResource(R.string.select_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(16.dp))
            when (val zones = state.zones) {
                LoadState.Loading -> CenteredLoading()
                LoadState.Empty -> CenteredMessage(stringResource(R.string.event_sold_out), stringResource(R.string.action_back), onBack)
                is LoadState.Error -> ErrorMessage(zones, onRetryZones, onBack)
                is LoadState.Content -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    zones.value.forEach { zone -> ZoneOption(zone, selected = zone.id == state.zoneId, enabled = !state.submitting) { onZone(zone.id) } }
                    if (state.zone != null) QuantityPicker(state, onQuantity)
                    state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
                    Button(onClick = onReserve, enabled = state.canReserve, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (state.submitting) R.string.select_reserving else R.string.select_reserve))
                    }
                }
            }
        }
    }
    if (state.activeReservationId != null) {
        AlertDialog(
            onDismissRequest = onResumeActive,
            title = { Text(stringResource(R.string.active_reservation_title)) },
            text = { Text(stringResource(R.string.active_reservation_text)) },
            confirmButton = { TextButton(onClick = onResumeActive) { Text(stringResource(R.string.active_reservation_resume)) } },
            dismissButton = { TextButton(onClick = onCancelActive) { Text(stringResource(R.string.active_reservation_replace)) } },
        )
    }
    state.seatsApart?.let { apart ->
        AlertDialog(
            onDismissRequest = onDismissApart,
            text = { Text(pluralStringResource(R.plurals.seats_apart_text, apart.quantity, apart.quantity)) },
            confirmButton = { TextButton(onClick = onAcceptApart) { Text(stringResource(R.string.seats_apart_continue)) } },
            dismissButton = { TextButton(onClick = onDismissApart) { Text(stringResource(R.string.seats_apart_change)) } },
        )
    }
}

@Composable
private fun ZoneOption(zone: ZoneAvailability, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, enabled = enabled, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column(Modifier.padding(start = 8.dp)) {
            Text("${zone.name} · ${formatPrice(zone.price, zone.currency)}", style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.zone_available, zone.available, zone.capacity), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun QuantityPicker(state: SelectTicketsUiState, onQuantity: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.select_quantity))
        OutlinedButton(onClick = { onQuantity(state.quantity - 1) }, enabled = !state.submitting && state.quantity > 1) { Text("−") }
        Text(state.quantity.toString(), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { onQuantity(state.quantity + 1) }, enabled = !state.submitting && state.quantity < state.maxQuantity) { Text("+") }
    }
    Text(stringResource(R.string.select_max, state.maxQuantity), style = MaterialTheme.typography.bodySmall)
}

private val previewZones = listOf(
    ZoneAvailability(31, "VIP", ZoneType.NUMBERED, BigDecimal("2500.00"), Currency.MXN, 100, 12, false),
    ZoneAvailability(33, "General", ZoneType.GENERAL, BigDecimal("900.00"), Currency.MXN, 2000, 300, false),
)

@Preview(showBackground = true)
@Composable
private fun SelectTicketsPreview() {
    TicketHubTheme {
        SelectTicketsContent(SelectTicketsUiState(LoadState.Content(previewZones), zoneId = 31, quantity = 2), {}, {}, {}, {}, {}, {}, {}, {}, {})
    }
}

@Preview(showBackground = true)
@Composable
private fun SelectTicketsActivePreview() {
    TicketHubTheme {
        val state = SelectTicketsUiState(
            LoadState.Content(previewZones),
            zoneId = 33,
            error = UiText.Res(R.string.error_active_reservation),
            activeReservationId = 4990,
        )
        SelectTicketsContent(state, {}, {}, {}, {}, {}, {}, {}, {}, {})
    }
}

@Preview(showBackground = true)
@Composable
private fun SelectTicketsSeatsApartPreview() {
    TicketHubTheme {
        val state = SelectTicketsUiState(
            LoadState.Content(previewZones),
            zoneId = 31,
            quantity = 3,
            seatsApart = SeatsApart(31, 3, emptyList()),
        )
        SelectTicketsContent(state, {}, {}, {}, {}, {}, {}, {}, {}, {})
    }
}
