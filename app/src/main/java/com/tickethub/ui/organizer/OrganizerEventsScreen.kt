package com.tickethub.ui.organizer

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
import androidx.compose.material3.OutlinedButton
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
import com.tickethub.domain.model.EventStatus
import com.tickethub.ui.auth.asString
import com.tickethub.ui.events.CenteredLoading
import com.tickethub.ui.events.CenteredMessage
import com.tickethub.ui.events.ErrorMessage
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.Poster
import com.tickethub.ui.events.formatEventDate
import com.tickethub.ui.events.previewEvent
import com.tickethub.ui.theme.TicketHubTheme

@Composable
fun OrganizerEventsScreen(
    onEventSales: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel { OrganizerEventsViewModel(app.container.eventRepository) }
    OrganizerEventsContent(
        state = viewModel.state,
        onStatusSelected = viewModel::onStatusSelected,
        onRetry = viewModel::onRetry,
        onLoadMore = viewModel::onLoadMore,
        onEventSales = onEventSales,
        modifier = modifier,
    )
}

@Composable
private fun OrganizerEventsContent(
    state: OrganizerEventsUiState,
    onStatusSelected: (EventStatus?) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onEventSales: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.organizer_events_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        StatusFilterRow(state.selectedStatus, onStatusSelected)
        when (val list = state.list) {
            LoadState.Loading -> CenteredLoading()
            LoadState.Empty -> CenteredMessage(stringResource(R.string.organizer_events_empty))
            is LoadState.Error -> ErrorMessage(list, onRetry)
            is LoadState.Content -> OrganizerEventListView(list.value, onLoadMore, onEventSales)
        }
    }
}

@Composable
private fun StatusFilterRow(selected: EventStatus?, onSelect: (EventStatus?) -> Unit) {
    val options = listOf(
        null to R.string.organizer_status_all,
        EventStatus.PUBLISHED to R.string.organizer_status_published,
        EventStatus.DRAFT to R.string.organizer_status_draft,
        EventStatus.CANCELLED to R.string.organizer_status_cancelled,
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
private fun OrganizerEventListView(
    list: OrganizerEventList,
    onLoadMore: () -> Unit,
    onEventSales: (Event) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(list.events, key = { it.id }) { event ->
            OrganizerEventCard(event = event, onClick = { onEventSales(event) })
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
private fun OrganizerEventCard(event: Event, onClick: () -> Unit) {
    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable(onClick = onClick),
    ) {
        Poster(event.posterUrl, height = 96.dp)
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    event.title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                AssistChip(onClick = onClick, label = { Text(eventStatusLabel(event.status)) })
            }
            Text(formatEventDate(event.startsAt), style = MaterialTheme.typography.bodyMedium)
            Text("${event.venue.name}, ${event.venue.city}", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(stringResource(R.string.organizer_view_sales))
            }
        }
    }
}

@Composable
private fun eventStatusLabel(status: EventStatus): String = when (status) {
    EventStatus.PUBLISHED -> stringResource(R.string.organizer_status_published)
    EventStatus.DRAFT -> stringResource(R.string.organizer_status_draft)
    EventStatus.CANCELLED -> stringResource(R.string.organizer_status_cancelled)
}

@Preview(showBackground = true)
@Composable
private fun OrganizerEventsPreview() {
    TicketHubTheme {
        OrganizerEventsContent(
            OrganizerEventsUiState(list = LoadState.Content(OrganizerEventList(listOf(previewEvent), 1, 1, null))),
            {}, {}, {}, {},
        )
    }
}
