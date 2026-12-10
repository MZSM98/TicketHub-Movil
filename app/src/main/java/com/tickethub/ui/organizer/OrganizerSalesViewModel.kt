package com.tickethub.ui.organizer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.EventSales
import com.tickethub.domain.repository.PurchaseRepository
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.toLoadError
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class OrganizerSalesViewModel(
    private val eventId: Long,
    private val purchases: PurchaseRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf<LoadState<EventSales>>(LoadState.Loading)
        private set

    init {
        load()
    }

    fun onRetry() = load()

    private fun load() {
        state = LoadState.Loading
        viewModelScope.launch(context) {
            state = try {
                LoadState.Content(purchases.getEventSales(eventId))
            } catch (e: ApiException) {
                e.toLoadError()
            } catch (e: IOException) {
                e.toLoadError()
            }
        }
    }
}
