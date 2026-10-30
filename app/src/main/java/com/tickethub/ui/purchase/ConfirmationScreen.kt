package com.tickethub.ui.purchase

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tickethub.R
import com.tickethub.domain.model.Currency
import com.tickethub.ui.events.formatEventDate
import com.tickethub.ui.events.formatPrice
import com.tickethub.ui.theme.TicketHubTheme
import java.math.BigDecimal
import java.time.Instant

/** "Compra exitosa". No tickets or QR here yet ("Mis boletos" is a later screen). */
@Composable
fun ConfirmationScreen(confirmation: Confirmation, onEvents: () -> Unit) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                Text(stringResource(R.string.confirmation_tickets_pending), color = MaterialTheme.colorScheme.tertiary)
            }
            Button(onClick = onEvents, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Text(stringResource(R.string.back_to_events))
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ConfirmationPreview() {
    TicketHubTheme {
        ConfirmationScreen(
            Confirmation(8001, "Noche de Rock Nacional", "VIP", 2, BigDecimal("5000.00"), "MXN", Instant.parse("2026-10-26T15:45:10Z")),
            onEvents = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ConfirmationPendingPreview() {
    TicketHubTheme {
        ConfirmationScreen(
            Confirmation(8001, "Noche de Rock Nacional", "VIP", 2, BigDecimal("5000.00"), "MXN", Instant.parse("2026-10-26T15:45:10Z"), ticketsPending = true),
            onEvents = {},
        )
    }
}
