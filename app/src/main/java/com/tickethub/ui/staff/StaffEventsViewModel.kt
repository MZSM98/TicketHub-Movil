package com.tickethub.ui.staff

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Event
import com.tickethub.domain.repository.EventRepository
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.toLoadError
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class StaffEventsViewModel(
    private val events: EventRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf<LoadState<List<Event>>>(LoadState.Loading)
        private set

    init {
        load()
    }

    fun onRetry() = load()

    private fun load() {
        state = LoadState.Loading
        viewModelScope.launch(context) {
            state = try {
                val list = events.staffEvents()
                if (list.isEmpty()) LoadState.Empty else LoadState.Content(list)
            } catch (e: ApiException) {
                if (e.httpStatus == 403) {
                    LoadState.Error(UiText.Res(R.string.staff_events_forbidden), canRetry = false)
                } else {
                    e.toLoadError()
                }
            } catch (e: IOException) {
                e.toLoadError()
            }
        }
    }
}
