package com.tickethub.ui.organizer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Event
import com.tickethub.domain.model.EventStatus
import com.tickethub.domain.repository.EventRepository
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.toLoadError
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class OrganizerEventList(
    val events: List<Event>,
    val page: Int,
    val totalPages: Int,
    val status: EventStatus?,
    val loadingMore: Boolean = false,
    val loadMoreError: UiText? = null,
) {
    val hasMore: Boolean get() = page < totalPages
}

data class OrganizerEventsUiState(
    val selectedStatus: EventStatus? = null,
    val list: LoadState<OrganizerEventList> = LoadState.Loading,
)

class OrganizerEventsViewModel(
    private val events: EventRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf(OrganizerEventsUiState())
        private set

    private var job: Job? = null

    init {
        load()
    }

    fun onStatusSelected(status: EventStatus?) {
        if (state.selectedStatus == status && state.list !is LoadState.Error) return
        state = state.copy(selectedStatus = status)
        load()
    }

    fun onRetry() = load()

    fun onLoadMore() {
        val shown = (state.list as? LoadState.Content)?.value ?: return
        if (!shown.hasMore || shown.loadingMore) return
        val current = shown.copy(loadMoreError = null)
        state = state.copy(list = LoadState.Content(current.copy(loadingMore = true, loadMoreError = null)))
        job = viewModelScope.launch(context) {
            val next = try {
                val page = events.organizerEvents(status = current.status, page = current.page + 1)
                current.copy(
                    events = current.events + page.items,
                    page = page.page,
                    totalPages = page.totalPages,
                )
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
        val filterStatus = state.selectedStatus
        state = state.copy(list = LoadState.Loading)
        job = viewModelScope.launch(context) {
            val list = try {
                val page = events.organizerEvents(status = filterStatus, page = 1)
                if (page.items.isEmpty()) {
                    LoadState.Empty
                } else {
                    LoadState.Content(OrganizerEventList(page.items, page.page, page.totalPages, filterStatus))
                }
            } catch (e: ApiException) {
                e.toLoadError()
            } catch (e: IOException) {
                e.toLoadError()
            }
            state = state.copy(list = list)
        }
    }
}
