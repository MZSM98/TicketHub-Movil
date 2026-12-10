package com.tickethub.ui.staff

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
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
import com.tickethub.domain.model.Event
import com.tickethub.ui.events.CenteredLoading
import com.tickethub.ui.events.CenteredMessage
import com.tickethub.ui.events.ErrorMessage
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.formatEventDate
import com.tickethub.ui.events.previewEvent
import com.tickethub.ui.theme.TicketHubTheme

@Composable
fun StaffEventsScreen(
    onEventSelected: (Event) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        StaffEventsBody(
            onEventSelected = onEventSelected,
            onBack = onBack,
            showBack = true,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
fun StaffEventsTab(
    onEventSelected: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    StaffEventsBody(
        onEventSelected = onEventSelected,
        onBack = null,
        showBack = false,
        modifier = modifier,
    )
}

@Composable
private fun StaffEventsBody(
    onEventSelected: (Event) -> Unit,
    onBack: (() -> Unit)?,
    showBack: Boolean,
    modifier: Modifier = Modifier,
) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel { StaffEventsViewModel(app.container.eventRepository) }
    StaffEventsContent(
        state = viewModel.state,
        onRetry = viewModel::onRetry,
        onEventSelected = onEventSelected,
        onBack = onBack,
        showBack = showBack,
        modifier = modifier,
    )
}

@Composable
private fun StaffEventsContent(
    state: LoadState<List<Event>>,
    onRetry: () -> Unit,
    onEventSelected: (Event) -> Unit,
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
                stringResource(R.string.staff_events_title),
                style = if (showBack) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
            )
        }
        Text(
            stringResource(R.string.staff_events_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        when (state) {
            LoadState.Loading -> CenteredLoading()
            LoadState.Empty -> CenteredMessage(stringResource(R.string.staff_events_empty))
            is LoadState.Error -> ErrorMessage(state, onRetry, onBack)
            is LoadState.Content -> LazyColumn(
                Modifier.fillMaxSize().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.value, key = { it.id }) { event ->
                    StaffEventCard(event = event, onClick = { onEventSelected(event) })
                }
            }
        }
    }
}

@Composable
private fun StaffEventCard(event: Event, onClick: () -> Unit) {
    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(event.title, style = MaterialTheme.typography.titleMedium)
            Text(formatEventDate(event.startsAt), style = MaterialTheme.typography.bodyMedium)
            Text("${event.venue.name}, ${event.venue.city}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun StaffEventsPreview() {
    TicketHubTheme {
        StaffEventsContent(LoadState.Content(listOf(previewEvent)), {}, {}, {})
    }
}
