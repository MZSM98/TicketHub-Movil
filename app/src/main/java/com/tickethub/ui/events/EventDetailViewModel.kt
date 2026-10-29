package com.tickethub.ui.events

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Event
import com.tickethub.domain.model.EventAvailability
import com.tickethub.domain.repository.EventRepository
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class EventDetail(val event: Event, val availability: EventAvailability)

/** `GET /events/{id}` plus `GET /events/{id}/availability` (zones with price and seats left). */
class EventDetailViewModel(
    private val eventId: Long,
    private val events: EventRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf<LoadState<EventDetail>>(LoadState.Loading)
        private set

    init {
        load()
    }

    fun onRetry() = load()

    private fun load() {
        state = LoadState.Loading
        viewModelScope.launch(context) {
            state = try {
                LoadState.Content(EventDetail(events.getEvent(eventId), events.getAvailability(eventId)))
            } catch (e: ApiException) {
                e.toLoadError()
            } catch (e: IOException) {
                e.toLoadError()
            }
        }
    }
}
