package com.tickethub.ui.events

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Event
import com.tickethub.domain.model.EventAvailability
import com.tickethub.domain.model.Role
import com.tickethub.domain.repository.AuthRepository
import com.tickethub.domain.repository.EventRepository
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The event always shows once loaded; its zones load (and can fail and retry) on their own (RNF-03). */
data class EventDetail(val event: Event, val availability: LoadState<EventAvailability>)

/** `GET /events/{id}` plus `GET /events/{id}/availability` (zones with price and seats left). */
class EventDetailViewModel(
    private val eventId: Long,
    private val events: EventRepository,
    private val auth: AuthRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf<LoadState<EventDetail>>(LoadState.Loading)
        private set

    /**
     * Comprar is only for buyers. The session keeps no role, so it comes from `GET /users/me`. Until
     * that answers (or if it fails) the button stays: the API rejects a STAFF purchase with 403 anyway.
     */
    var showBuy by mutableStateOf(true)
        private set

    private var job: Job? = null

    init {
        load()
        viewModelScope.launch(context) {
            showBuy = try {
                auth.me().role == Role.BUYER
            } catch (_: ApiException) {
                true
            } catch (_: IOException) {
                true
            }
        }
    }

    fun onRetry() = load()

    /** Reloads availability silently when returning from ticket selection or checkout. */
    fun onForeground() {
        val detail = (state as? LoadState.Content)?.value ?: return
        viewModelScope.launch(context) {
            loadAvailability(detail.event)
        }
    }

    /** Reloads only the zones; the event stays on screen. */
    fun onRetryAvailability() {
        val detail = (state as? LoadState.Content)?.value ?: return
        state = LoadState.Content(detail.copy(availability = LoadState.Loading))
        job = viewModelScope.launch(context) { loadAvailability(detail.event) }
    }

    private fun load() {
        job?.cancel()
        state = LoadState.Loading
        job = viewModelScope.launch(context) {
            val event = try {
                events.getEvent(eventId)
            } catch (e: ApiException) {
                state = e.toLoadError()
                return@launch
            } catch (e: IOException) {
                state = e.toLoadError()
                return@launch
            }
            state = LoadState.Content(EventDetail(event, LoadState.Loading))
            loadAvailability(event)
        }
    }

    private suspend fun loadAvailability(event: Event) {
        val availability = try {
            LoadState.Content(events.getAvailability(eventId))
        } catch (e: ApiException) {
            e.toLoadError()
        } catch (e: IOException) {
            e.toLoadError()
        }
        state = LoadState.Content(EventDetail(event, availability))
    }
}
