package com.tickethub.ui.organizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.domain.model.Currency
import com.tickethub.domain.model.DaySales
import com.tickethub.domain.model.EventSales
import com.tickethub.domain.model.ZoneSales
import com.tickethub.ui.events.CenteredLoading
import com.tickethub.ui.events.ErrorMessage
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.formatPrice
import com.tickethub.ui.theme.TicketHubTheme
import java.math.BigDecimal
import java.util.Locale

@Composable
fun OrganizerSalesScreen(
    eventId: Long,
    eventTitle: String,
    onBack: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel { OrganizerSalesViewModel(eventId, app.container.purchaseRepository) }
    OrganizerSalesContent(
        eventTitle = eventTitle,
        state = viewModel.state,
        onRetry = viewModel::onRetry,
        onBack = onBack,
    )
}

@Composable
private fun OrganizerSalesContent(
    eventTitle: String,
    state: LoadState<EventSales>,
    onRetry: () -> Unit,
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
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.organizer_sales_title), style = MaterialTheme.typography.titleLarge)
                    Text(eventTitle, style = MaterialTheme.typography.bodySmall)
                }
            }

            when (state) {
                LoadState.Loading, LoadState.Empty -> CenteredLoading()
                is LoadState.Error -> ErrorMessage(state, onRetry, onBack)
                is LoadState.Content -> SalesDashboard(state.value)
            }
        }
    }
}

@Composable
private fun SalesDashboard(sales: EventSales) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KpiCard(
                label = stringResource(R.string.sales_kpi_purchases),
                value = sales.purchases.toString(),
                modifier = Modifier.weight(1f),
            )
            KpiCard(
                label = stringResource(R.string.sales_kpi_sold),
                value = "${sales.ticketsSold} / ${sales.capacity}",
                modifier = Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KpiCard(
                label = stringResource(R.string.sales_kpi_occupancy),
                value = "${String.format(Locale.US, "%.1f", sales.occupancyRate)}%",
                modifier = Modifier.weight(1f),
            )
            KpiCard(
                label = stringResource(R.string.sales_kpi_revenue),
                value = formatPrice(sales.grossRevenue, sales.currency),
                modifier = Modifier.weight(1f),
            )
        }

        Text(stringResource(R.string.sales_by_zone), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        if (sales.byZone.isEmpty()) {
            Text(stringResource(R.string.sales_empty_zones), style = MaterialTheme.typography.bodyMedium)
        } else {
            sales.byZone.forEach { zone -> ZoneSalesCard(zone, sales.currency) }
        }

        Text(stringResource(R.string.sales_by_day), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        if (sales.byDay.isEmpty()) {
            Text(stringResource(R.string.sales_empty_days), style = MaterialTheme.typography.bodyMedium)
        } else {
            sales.byDay.forEach { day -> DaySalesCard(day, sales.currency) }
        }
    }
}

@Composable
private fun KpiCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ZoneSalesCard(zone: ZoneSales, currency: Currency) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(zone.zoneName, style = MaterialTheme.typography.titleSmall)
                Text(formatPrice(zone.grossRevenue, currency), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            LinearProgressIndicator(
                progress = { (zone.occupancyRate / 100.0).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.sales_zone_sold, zone.ticketsSold, zone.capacity), style = MaterialTheme.typography.bodySmall)
                Text("${String.format(Locale.US, "%.1f", zone.occupancyRate)}%", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun DaySalesCard(day: DaySales, currency: Currency) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(day.date, style = MaterialTheme.typography.titleSmall)
                val detail = if (day.ticketsSold != null) {
                    stringResource(R.string.sales_day_detail, day.purchases, day.ticketsSold)
                } else {
                    pluralStringResource(R.plurals.sales_day_purchases, day.purchases, day.purchases)
                }
                Text(detail, style = MaterialTheme.typography.bodySmall)
            }
            Text(formatPrice(day.grossRevenue, currency), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun OrganizerSalesPreview() {
    TicketHubTheme {
        OrganizerSalesContent(
            eventTitle = "Noche de Rock Nacional",
            state = LoadState.Content(
                EventSales(
                    eventId = 12,
                    currency = Currency.MXN,
                    purchases = 42,
                    ticketsSold = 115,
                    capacity = 200,
                    occupancyRate = 57.5,
                    grossRevenue = BigDecimal("148500.00"),
                    byZone = listOf(
                        ZoneSales(31, "VIP", 50, 40, 80.0, BigDecimal("100000.00")),
                        ZoneSales(32, "General", 150, 75, 50.0, BigDecimal("48500.00")),
                    ),
                    byDay = listOf(
                        DaySales("2026-10-25", 18, null, BigDecimal("58500.00")),
                        DaySales("2026-10-26", 24, null, BigDecimal("90000.00")),
                    ),
                ),
            ),
            {}, {},
        )
    }
}
