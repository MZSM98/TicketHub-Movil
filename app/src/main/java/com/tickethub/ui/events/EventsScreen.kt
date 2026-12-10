package com.tickethub.ui.events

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.domain.model.Event
import com.tickethub.domain.model.EventCategory
import com.tickethub.domain.model.EventStatus
import com.tickethub.domain.model.Venue
import com.tickethub.ui.auth.asString
import com.tickethub.ui.theme.TicketHubLogo
import com.tickethub.ui.theme.TicketHubTheme
import java.time.Instant

@Composable
fun EventsScreen(onEvent: (Long) -> Unit) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        EventsTab(onEvent = onEvent, modifier = Modifier.padding(innerPadding))
    }
}

@Composable
fun EventsTab(onEvent: (Long) -> Unit, modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel { EventsViewModel(app.container.eventRepository) }
    EventsContent(
        state = viewModel.state,
        onQueryChange = viewModel::onQueryChange,
        onCategorySelected = viewModel::onCategorySelected,
        onSearch = viewModel::onSearch,
        onRetry = viewModel::onRetry,
        onLoadMore = viewModel::onLoadMore,
        onEvent = onEvent,
        modifier = modifier,
    )
}

@Composable
private fun EventsContent(
    state: EventsUiState,
    onQueryChange: (String) -> Unit,
    onCategorySelected: (EventCategory?) -> Unit,
    onSearch: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onEvent: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.events_title),
                style = MaterialTheme.typography.headlineMedium,
            )
            TicketHubLogo(compact = true)
        }
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            label = { Text(stringResource(R.string.events_search)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            trailingIcon = { TextButton(onClick = onSearch) { Text(stringResource(R.string.events_search_action)) } },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        CategoryFilterRow(state.selectedCategory, onCategorySelected)
        when (val list = state.list) {
            LoadState.Loading -> CenteredLoading()
            LoadState.Empty -> CenteredMessage(stringResource(R.string.events_empty))
            is LoadState.Error -> ErrorMessage(list, onRetry)
            is LoadState.Content -> EventList(list.value, onLoadMore, onEvent)
        }
    }
}

@Composable
private fun CategoryFilterRow(selected: EventCategory?, onSelect: (EventCategory?) -> Unit) {
    val options = listOf(
        null to R.string.category_all,
        EventCategory.CONCERT to R.string.category_concert,
        EventCategory.RECITAL to R.string.category_recital,
        EventCategory.FESTIVAL to R.string.category_festival,
        EventCategory.THEATER to R.string.category_theater,
        EventCategory.SPORTS to R.string.category_sports,
        EventCategory.OTHER to R.string.category_other,
    )
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (category, labelRes) ->
            FilterChip(
                selected = selected == category,
                onClick = { onSelect(category) },
                label = { Text(stringResource(labelRes)) },
            )
        }
    }
}

@Composable
private fun EventList(list: EventList, onLoadMore: () -> Unit, onEvent: (Long) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list.events, key = { it.id }) { event -> EventCard(event, onClick = { onEvent(event.id) }) }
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
private fun EventCard(event: Event, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable(onClick = onClick)) {
        Poster(event.posterUrl, height = 96.dp)
        Column(Modifier.padding(12.dp)) {
            Text(event.title, style = MaterialTheme.typography.titleMedium)
            Text(formatEventDate(event.startsAt), style = MaterialTheme.typography.bodyMedium)
            Text("${event.venue.name}, ${event.venue.city}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

internal val previewEvent = Event(
    id = 12,
    title = "Noche de Rock Nacional",
    description = "Concierto con bandas invitadas.",
    category = EventCategory.CONCERT,
    startsAt = Instant.parse("2026-12-05T02:00:00Z"),
    status = EventStatus.PUBLISHED,
    posterUrl = null,
    venue = Venue(3, "Auditorio Telmex", "Av. Obreros de Cananea 1500", "Zapopan"),
)

@Preview(showBackground = true)
@Composable
private fun EventsContentPreview() {
    TicketHubTheme {
        EventsContent(
            EventsUiState(list = LoadState.Content(EventList(listOf(previewEvent), page = 1, totalPages = 2))),
            {}, {}, {}, {}, {}, {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun EventsEmptyPreview() {
    TicketHubTheme { EventsContent(EventsUiState(list = LoadState.Empty), {}, {}, {}, {}, {}, {}) }
}
