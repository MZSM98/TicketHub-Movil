package com.tickethub.ui.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.domain.model.AgeRestriction
import com.tickethub.domain.model.Currency
import com.tickethub.domain.model.EventAvailability
import com.tickethub.domain.model.ZoneAvailability
import com.tickethub.domain.model.ZoneType
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.auth.asString
import com.tickethub.ui.theme.TicketHubTheme
import java.math.BigDecimal

@Composable
fun EventDetailScreen(eventId: Long, onBuy: (Long) -> Unit, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel { EventDetailViewModel(eventId, app.container.eventRepository, app.container.authRepository) }
    LifecycleStartEffect(viewModel) {
        viewModel.onForeground()
        onStopOrDispose { }
    }
    EventDetailContent(
        viewModel.state,
        showBuy = viewModel.showBuy,
        onRetry = viewModel::onRetry,
        onRetryZones = viewModel::onRetryAvailability,
        onBuy = { onBuy(eventId) },
        onBack = onBack,
    )
}

@Composable
private fun EventDetailContent(
    state: LoadState<EventDetail>,
    showBuy: Boolean,
    onRetry: () -> Unit,
    onRetryZones: () -> Unit,
    onBuy: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            when (state) {
                LoadState.Loading -> CenteredLoading()
                LoadState.Empty -> Unit // a detail is never empty
                is LoadState.Error -> ErrorMessage(state, onRetry, onBack)
                is LoadState.Content -> Detail(state.value, showBuy, onRetryZones, onBuy)
            }
        }
    }
}

@Composable
private fun Detail(detail: EventDetail, showBuy: Boolean, onRetryZones: () -> Unit, onBuy: () -> Unit) {
    val event = detail.event
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Poster(event.posterUrl, height = 180.dp)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(event.title, style = MaterialTheme.typography.headlineSmall)
            event.ageRestriction?.let { restriction ->
                AssistChip(onClick = {}, label = { Text(ageRestrictionLabel(restriction)) })
            }
            Text(formatEventDate(event.startsAt), style = MaterialTheme.typography.titleSmall)
            event.doorsOpenAt?.let {
                Text(stringResource(R.string.event_doors_open, formatEventDate(it)), style = MaterialTheme.typography.bodySmall)
            }
            Text("${event.venue.name}, ${event.venue.address}, ${event.venue.city}", style = MaterialTheme.typography.bodyMedium)
            event.venue.accessNotes?.takeIf { it.isNotBlank() }?.let {
                Text(
                    stringResource(R.string.event_venue_notes, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(event.description, style = MaterialTheme.typography.bodyMedium)
            event.lineup?.takeIf { it.isNotBlank() }?.let {
                Text(stringResource(R.string.event_lineup, it), style = MaterialTheme.typography.bodyMedium)
            }
            event.accessPolicy?.takeIf { it.isNotBlank() }?.let { policy ->
                Text(stringResource(R.string.event_access_policy), style = MaterialTheme.typography.titleSmall)
                Text(policy, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(stringResource(R.string.event_zones), style = MaterialTheme.typography.titleMedium)
            when (val zones = detail.availability) {
                LoadState.Loading -> CircularProgressIndicator()
                LoadState.Empty -> Unit
                is LoadState.Error -> {
                    Text(zones.text.asString(), color = MaterialTheme.colorScheme.error)
                    if (zones.canRetry) TextButton(onClick = onRetryZones) { Text(stringResource(R.string.action_retry)) }
                }
                is LoadState.Content -> {
                    if (zones.value.soldOut) Text(stringResource(R.string.event_sold_out), color = MaterialTheme.colorScheme.error)
                    zones.value.zones.forEach { ZoneRow(it) }
                }
            }
            val zones = detail.availability
            val canBuy = zones is LoadState.Content && !zones.value.soldOut
            // STAFF sees the event but does not buy.
            if (showBuy) {
                Button(onClick = onBuy, enabled = canBuy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.event_buy)) }
            }
        }
    }
}

@Composable
private fun ZoneRow(zone: ZoneAvailability) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(zone.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(if (zone.type == ZoneType.NUMBERED) R.string.zone_numbered else R.string.zone_general),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Column {
                Text(formatPrice(zone.price, zone.currency), style = MaterialTheme.typography.titleSmall)
                Text(
                    if (zone.soldOut) stringResource(R.string.zone_sold_out)
                    else stringResource(R.string.zone_available, zone.available, zone.capacity),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ageRestrictionLabel(restriction: AgeRestriction): String = when (restriction) {
    AgeRestriction.ALL_AGES -> stringResource(R.string.age_all_ages)
    AgeRestriction.AGE_13_PLUS -> stringResource(R.string.age_13_plus)
    AgeRestriction.AGE_16_PLUS -> stringResource(R.string.age_16_plus)
    AgeRestriction.AGE_18_PLUS -> stringResource(R.string.age_18_plus)
}

@Preview(showBackground = true)
@Composable
private fun EventDetailPreview() {
    val zones = listOf(
        ZoneAvailability(31, "VIP", ZoneType.NUMBERED, BigDecimal("2500.00"), Currency.MXN, 100, 12, false),
        ZoneAvailability(32, "General", ZoneType.GENERAL, BigDecimal("900.00"), Currency.MXN, 2000, 0, true),
    )
    TicketHubTheme {
        EventDetailContent(LoadState.Content(EventDetail(previewEvent, LoadState.Content(EventAvailability(12, false, zones)))), true, {}, {}, {}, {})
    }
}

@Preview(showBackground = true)
@Composable
private fun EventDetailCancelledPreview() {
    TicketHubTheme {
        EventDetailContent(LoadState.Error(UiText.Res(R.string.error_event_unavailable), false), true, {}, {}, {}, {})
    }
}

@Preview(showBackground = true)
@Composable
private fun EventDetailZonesErrorPreview() {
    TicketHubTheme {
        val zonesError = LoadState.Error(UiText.Res(R.string.error_service_unavailable), canRetry = true)
        EventDetailContent(LoadState.Content(EventDetail(previewEvent, zonesError)), true, {}, {}, {}, {})
    }
}
