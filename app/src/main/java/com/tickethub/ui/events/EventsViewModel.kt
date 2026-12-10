package com.tickethub.ui.events

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Event
import com.tickethub.domain.model.EventCategory
import com.tickethub.domain.model.EventFilter
import com.tickethub.domain.repository.EventRepository
import com.tickethub.ui.auth.UiText
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Loaded pages of `GET /events`, joined. */
data class EventList(
    val events: List<Event>,
    val page: Int,
    val totalPages: Int,
    /** The `q` these pages were loaded with; "Cargar más" keeps it even if the search box changed. */
    val query: String? = null,
    val category: EventCategory? = null,
    val loadingMore: Boolean = false,
    /** The last "Cargar más" failed; the list stays and the user can try again. */
    val loadMoreError: UiText? = null,
) {
    val hasMore: Boolean get() = page < totalPages
}

data class EventsUiState(
    val query: String = "",
    val selectedCategory: EventCategory? = null,
    val list: LoadState<EventList> = LoadState.Loading,
)

/** Published future events (the API filters them), with text search `q`, category filter and paging. */
class EventsViewModel(
    private val events: EventRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf(EventsUiState())
        private set

    /** The running list request; a new search cancels it so an older answer cannot overwrite it. */
    private var job: Job? = null

    init {
        load()
    }

    fun onQueryChange(value: String) {
        state = state.copy(query = value)
    }

    fun onCategorySelected(category: EventCategory?) {
        if (state.selectedCategory == category && state.list !is LoadState.Error) return
        state = state.copy(selectedCategory = category)
        load()
    }

    fun onSearch() = load()

    fun onRetry() = load()

    fun onLoadMore() {
        val shown = (state.list as? LoadState.Content)?.value ?: return
        if (!shown.hasMore || shown.loadingMore) return
        val current = shown.copy(loadMoreError = null)
        state = state.copy(list = LoadState.Content(current.copy(loadingMore = true, loadMoreError = null)))
        job = viewModelScope.launch(context) {
            val next = try {
                val page = events.listEvents(EventFilter(q = current.query, category = current.category, page = current.page + 1))
                current.copy(events = current.events + page.items, page = page.page, totalPages = page.totalPages)
            } catch (e: ApiException) {
                current.copy(loadMoreError = e.toLoadError().text)
            } catch (e: IOException) {
                current.copy(loadMoreError = e.toLoadError().text)
            }
            state = state.copy(list = LoadState.Content(next))
        }
    }

    private fun load() {
        job?.cancel()
        val category = state.selectedCategory
        state = state.copy(list = LoadState.Loading)
        job = viewModelScope.launch(context) {
            val query = state.query.trim().ifEmpty { null }
            val list = try {
                val page = events.listEvents(EventFilter(q = query, category = category, page = 1))
                if (page.items.isEmpty()) LoadState.Empty
                else LoadState.Content(EventList(page.items, page.page, page.totalPages, query, category))
            } catch (e: ApiException) {
                e.toLoadError()
            } catch (e: IOException) {
                e.toLoadError()
            }
            state = state.copy(list = list)
        }
    }
}
