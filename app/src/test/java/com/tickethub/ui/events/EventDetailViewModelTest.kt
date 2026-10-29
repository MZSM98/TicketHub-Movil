package com.tickethub.ui.events

import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.EventAvailability
import com.tickethub.ui.auth.UiText
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test

class EventDetailViewModelTest {
    private val repo = FakeEventRepository().apply {
        event = { previewEvent }
        availability = { EventAvailability(it, soldOut = false, zones = emptyList()) }
    }
    private fun viewModel() = EventDetailViewModel(12, repo, Dispatchers.Unconfined)
    private fun error(id: Int, retry: Boolean) = LoadState.Error(UiText.Res(id), retry)

    @Test
    fun `loads the event with its availability`() {
        assertEquals(LoadState.Content(EventDetail(previewEvent, EventAvailability(12, false, emptyList()))), viewModel().state)
    }

    @Test
    fun `404 has no retry`() {
        repo.event = { throw ApiException(404, "EVENT_NOT_FOUND", "x") }
        assertEquals(error(R.string.error_event_not_found, false), viewModel().state)
    }

    @Test
    fun `410 cancelled or not available has no retry`() {
        repo.event = { throw ApiException(410, "EVENT_CANCELLED", "x") }
        assertEquals(error(R.string.error_event_unavailable, false), viewModel().state)
        repo.event = { previewEvent }
        repo.availability = { throw ApiException(410, "EVENT_NOT_AVAILABLE", "x") }
        assertEquals(error(R.string.error_event_unavailable, false), viewModel().state)
    }

    @Test
    fun `503 on availability retries until it loads`() {
        repo.availability = { throw ApiException(503, "SERVICE_UNAVAILABLE", "x") }
        val vm = viewModel()
        assertEquals(error(R.string.error_service_unavailable, true), vm.state)
        repo.availability = { EventAvailability(it, false, emptyList()) }
        vm.onRetry()
        assertEquals(true, vm.state is LoadState.Content)
    }
}
