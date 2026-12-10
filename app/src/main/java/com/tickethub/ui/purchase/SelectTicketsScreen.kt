package com.tickethub.ui.purchase

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.domain.model.Currency
import com.tickethub.domain.model.Seat
import com.tickethub.domain.model.SeatMap
import com.tickethub.domain.model.SeatRow
import com.tickethub.domain.model.SeatStatus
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
    LifecycleStartEffect(viewModel) {
        viewModel.onForeground()
        onStopOrDispose { }
    }
    LaunchedEffect(state.reservedId) {
        state.reservedId?.let {
            viewModel.onReservedHandled()
            onReserved(it, false)
        }
    }
    SelectTicketsContent(
        state = state,
        selectedSeatLabels = viewModel.selectedSeatLabels(),
        onZone = viewModel::onZoneSelected,
        onQuantity = viewModel::onQuantityChange,
        onSeatToggle = viewModel::onSeatToggled,
        onReserve = viewModel::onReserve,
        onRetryZones = viewModel::onRetryZones,
        onRetrySeatMap = viewModel::onRetrySeatMap,
        onResumeActive = viewModel::onResumeActive,
        onCancelActive = viewModel::onCancelActiveAndReserve,
        onBack = onBack,
    )
}

@Composable
private fun SelectTicketsContent(
    state: SelectTicketsUiState,
    selectedSeatLabels: List<String>,
    onZone: (Long) -> Unit,
    onQuantity: (Int) -> Unit,
    onSeatToggle: (Seat) -> Unit,
    onReserve: () -> Unit,
    onRetryZones: () -> Unit,
    onRetrySeatMap: () -> Unit,
    onResumeActive: () -> Unit,
    onCancelActive: () -> Unit,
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
                Text(stringResource(R.string.select_title), style = MaterialTheme.typography.headlineSmall)
            }
            when (val zones = state.zones) {
                LoadState.Loading -> CenteredLoading()
                LoadState.Empty -> CenteredMessage(stringResource(R.string.event_sold_out), stringResource(R.string.action_back), onBack)
                is LoadState.Error -> ErrorMessage(zones, onRetryZones, onBack)
                is LoadState.Content -> Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    zones.value.forEach { zone ->
                        ZoneOption(
                            zone = zone,
                            selected = zone.id == state.zoneId,
                            enabled = !state.submitting,
                            onClick = { onZone(zone.id) },
                        )
                    }

                    val selectedZone = state.zone
                    if (selectedZone != null) {
                        when (selectedZone.type) {
                            ZoneType.GENERAL -> QuantityPicker(state, selectedZone, onQuantity)
                            ZoneType.NUMBERED -> SeatMapSection(
                                zone = selectedZone,
                                seatMapState = state.seatMap,
                                selectedSeatIds = state.selectedSeatIds,
                                selectedLabels = selectedSeatLabels,
                                enabled = !state.submitting,
                                onSeatToggle = onSeatToggle,
                                onRetry = onRetrySeatMap,
                            )
                        }
                    }

                    state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
                    Button(
                        onClick = onReserve,
                        enabled = state.canReserve,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    ) {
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
}

@Composable
private fun ZoneOption(zone: ZoneAvailability, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val typeLabel = stringResource(if (zone.type == ZoneType.NUMBERED) R.string.zone_numbered else R.string.zone_general)
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column(Modifier.padding(start = 8.dp)) {
            Text("${zone.name} · ${formatPrice(zone.price, zone.currency)}", style = MaterialTheme.typography.titleSmall)
            Text(
                "$typeLabel · ${stringResource(R.string.zone_available, zone.available, zone.capacity)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun QuantityPicker(state: SelectTicketsUiState, zone: ZoneAvailability, onQuantity: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.select_quantity))
            OutlinedButton(onClick = { onQuantity(state.quantity - 1) }, enabled = !state.submitting && state.quantity > 1) { Text("−") }
            Text(state.quantity.toString(), style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { onQuantity(state.quantity + 1) }, enabled = !state.submitting && state.quantity < state.maxQuantity) { Text("+") }
        }
        Text(stringResource(R.string.select_max, state.maxQuantity), style = MaterialTheme.typography.bodySmall)
        Text(
            stringResource(
                R.string.select_total_estimate,
                formatPrice(zone.price.multiply(state.quantity.toBigDecimal()), zone.currency),
            ),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.secondary,
        )
    }
}

@Composable
private fun SeatMapSection(
    zone: ZoneAvailability,
    seatMapState: LoadState<SeatMap>?,
    selectedSeatIds: Set<Long>,
    selectedLabels: List<String>,
    enabled: Boolean,
    onSeatToggle: (Seat) -> Unit,
    onRetry: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.select_seats_title), style = MaterialTheme.typography.titleSmall)
        when (seatMapState) {
            null, LoadState.Loading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            LoadState.Empty -> Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(R.string.select_seats_empty),
                    modifier = Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            is LoadState.Error -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(seatMapState.text.asString(), color = MaterialTheme.colorScheme.error)
                if (seatMapState.canRetry) {
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                }
            }
            is LoadState.Content -> {
                SeatMapGrid(
                    seatMap = seatMapState.value,
                    selectedSeatIds = selectedSeatIds,
                    enabled = enabled,
                    onSeatToggle = onSeatToggle,
                )
                if (selectedLabels.isEmpty()) {
                    Text(
                        stringResource(R.string.select_seats_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                stringResource(R.string.select_seats_summary, selectedLabels.size, selectedLabels.joinToString(", ")),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                stringResource(
                                    R.string.select_total_estimate,
                                    formatPrice(zone.price.multiply(selectedLabels.size.toBigDecimal()), zone.currency),
                                ),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeatMapGrid(
    seatMap: SeatMap,
    selectedSeatIds: Set<Long>,
    enabled: Boolean,
    onSeatToggle: (Seat) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(R.string.select_stage),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                LegendChip(color = MaterialTheme.colorScheme.surfaceVariant, border = MaterialTheme.colorScheme.secondary, label = stringResource(R.string.seat_legend_available))
                LegendChip(color = MaterialTheme.colorScheme.primary, border = MaterialTheme.colorScheme.primary, label = stringResource(R.string.seat_legend_selected))
                LegendChip(color = MaterialTheme.colorScheme.outlineVariant, border = MaterialTheme.colorScheme.outlineVariant, label = stringResource(R.string.seat_legend_unavailable))
            }
            seatMap.rows.forEach { row ->
                SeatRowStrip(row = row, selectedSeatIds = selectedSeatIds, enabled = enabled, onSeatToggle = onSeatToggle)
            }
        }
    }
}

@Composable
private fun LegendChip(color: Color, border: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier
                .size(12.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
                .border(1.dp, border, RoundedCornerShape(3.dp)),
        )
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun SeatRowStrip(
    row: SeatRow,
    selectedSeatIds: Set<Long>,
    enabled: Boolean,
    onSeatToggle: (Seat) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.select_row_label, row.rowLabel),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(end = 4.dp),
        )
        Row(
            Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            row.seats.forEach { seat ->
                val isSelected = seat.id in selectedSeatIds
                val isAvailable = seat.status == SeatStatus.AVAILABLE
                val bgColor = when {
                    isSelected -> MaterialTheme.colorScheme.primary
                    isAvailable -> MaterialTheme.colorScheme.surfaceVariant
                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                }
                val textColor = when {
                    isSelected -> Color.White
                    isAvailable -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                }
                val borderStroke = when {
                    isSelected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary)
                    isAvailable -> BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f))
                    else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                }
                Surface(
                    color = bgColor,
                    shape = RoundedCornerShape(6.dp),
                    border = borderStroke,
                    modifier = Modifier
                        .size(width = 36.dp, height = 34.dp)
                        .clickable(enabled = enabled && isAvailable) { onSeatToggle(seat) },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = seat.seatNumber.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = textColor,
                        )
                    }
                }
            }
        }
    }
}

private val previewZones = listOf(
    ZoneAvailability(31, "VIP", ZoneType.NUMBERED, BigDecimal("2500.00"), Currency.MXN, 24, 12, false),
    ZoneAvailability(33, "General", ZoneType.GENERAL, BigDecimal("900.00"), Currency.MXN, 2000, 300, false),
)

private val previewSeatMap = SeatMap(
    zoneId = 31,
    eventId = 12,
    name = "VIP",
    price = BigDecimal("2500.00"),
    currency = Currency.MXN,
    rows = listOf(
        SeatRow(
            "A",
            (1..8).map {
                Seat(9000L + it, it, if (it == 3) SeatStatus.SOLD else SeatStatus.AVAILABLE)
            },
        ),
        SeatRow(
            "B",
            (1..8).map {
                Seat(9100L + it, it, if (it in 4..5) SeatStatus.RESERVED else SeatStatus.AVAILABLE)
            },
        ),
    ),
)

@Preview(showBackground = true)
@Composable
private fun SelectTicketsPreview() {
    TicketHubTheme {
        SelectTicketsContent(
            SelectTicketsUiState(
                zones = LoadState.Content(previewZones),
                zoneId = 31,
                seatMap = LoadState.Content(previewSeatMap),
                selectedSeatIds = setOf(9002L, 9004L),
            ),
            listOf("A-2", "A-4"),
            {}, {}, {}, {}, {}, {}, {}, {}, {},
        )
    }
}
