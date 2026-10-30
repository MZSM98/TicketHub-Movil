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
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.domain.model.Reservation
import com.tickethub.domain.model.ReservationItem
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.auth.asString
import com.tickethub.ui.events.CenteredLoading
import com.tickethub.ui.events.CenteredMessage
import com.tickethub.ui.events.ErrorMessage
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.formatPrice
import com.tickethub.ui.theme.TicketHubTheme
import kotlinx.coroutines.delay

@Composable
fun CheckoutScreen(reservationId: Long, seatsChanged: Boolean, onPaid: (Confirmation) -> Unit, onBack: () -> Unit, onEvents: () -> Unit) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel {
        CheckoutViewModel(
            reservationId,
            app.container.reservationRepository,
            app.container.purchaseRepository,
            app.container.eventRepository,
        )
    }
    val state = viewModel.state
    LaunchedEffect(state.reservation is LoadState.Content) {
        while (state.reservation is LoadState.Content) {
            delay(1_000)
            viewModel.onTick()
        }
    }
    // The device may have slept or the app sat in the background: resync with the server.
    LifecycleStartEffect(viewModel) {
        viewModel.onForeground()
        onStopOrDispose { }
    }
    LaunchedEffect(state.confirmation) { state.confirmation?.let(onPaid) }
    LaunchedEffect(state.cancelled) { if (state.cancelled) onBack() }
    CheckoutContent(
        state = state,
        seatsChanged = seatsChanged,
        onCard = viewModel::onCardSelected,
        onPay = viewModel::onPay,
        onCancel = viewModel::onCancel,
        onRetry = viewModel::onRetry,
        onBack = onBack,
        onEvents = onEvents,
    )
}

@Composable
private fun CheckoutContent(
    state: CheckoutUiState,
    seatsChanged: Boolean,
    onCard: (TestCard) -> Unit,
    onPay: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onEvents: () -> Unit,
) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            val finished = state.finished
            when {
                state.expired -> CenteredMessage(stringResource(R.string.reservation_expired), stringResource(R.string.action_back), onBack)
                finished != null -> CenteredMessage(finished.asString(), stringResource(R.string.back_to_events), onEvents)
                else -> when (val reservation = state.reservation) {
                    LoadState.Loading, LoadState.Empty -> CenteredLoading()
                    is LoadState.Error -> ErrorMessage(reservation, onRetry, onBack)
                    is LoadState.Content -> Summary(reservation.value, state, seatsChanged, onCard, onPay, onCancel)
                }
            }
        }
    }
}

@Composable
private fun Summary(
    reservation: Reservation,
    state: CheckoutUiState,
    seatsChanged: Boolean,
    onCard: (TestCard) -> Unit,
    onPay: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.checkout_title), style = MaterialTheme.typography.headlineSmall)
        if (seatsChanged) Text(stringResource(R.string.checkout_seats_changed), color = MaterialTheme.colorScheme.tertiary)
        state.eventTitle?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        Text(
            stringResource(R.string.checkout_time_left, state.secondsRemaining / 60, state.secondsRemaining % 60),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleMedium,
        )
        reservation.items.forEach { ItemRow(it, reservation) }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.checkout_total), style = MaterialTheme.typography.titleMedium)
            Text(formatPrice(reservation.total, reservation.currency), style = MaterialTheme.typography.titleMedium)
        }
        Text(stringResource(R.string.checkout_card), style = MaterialTheme.typography.titleSmall)
        TestCard.entries.forEach { card ->
            Row(
                Modifier.fillMaxWidth().selectable(selected = card == state.card, onClick = { onCard(card) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = card == state.card, onClick = null)
                Text(
                    stringResource(if (card == TestCard.APPROVED) R.string.card_approved else R.string.card_declined),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
        state.attemptsRemaining?.let { Text(stringResource(R.string.checkout_attempts_left, it)) }
        Button(onClick = onPay, enabled = state.canPay, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (state.paying) R.string.checkout_paying else R.string.checkout_pay))
        }
        OutlinedButton(onClick = onCancel, enabled = !state.paying && !state.cancelling, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.checkout_cancel))
        }
    }
}

@Composable
private fun ItemRow(item: ReservationItem, reservation: Reservation) {
    val seat = if (item.rowLabel != null && item.seatNumber != null) {
        " · " + stringResource(R.string.checkout_seat, item.rowLabel, item.seatNumber)
    } else {
        ""
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("${item.zoneName}$seat × ${item.quantity}")
        Text(formatPrice(item.unitPrice, reservation.currency))
    }
}

@Preview(showBackground = true)
@Composable
private fun CheckoutPreview() {
    TicketHubTheme {
        CheckoutContent(
            CheckoutUiState(
                reservation = LoadState.Content(previewReservation),
                eventTitle = "Noche de Rock Nacional",
                secondsRemaining = 534,
                error = UiText.Res(R.string.error_payment_declined),
                attemptsRemaining = 2,
            ),
            seatsChanged = true,
            {}, {}, {}, {}, {}, {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun CheckoutExpiredPreview() {
    TicketHubTheme { CheckoutContent(CheckoutUiState(expired = true), false, {}, {}, {}, {}, {}, {}) }
}
