package com.tickethub.ui.events

import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.EventAvailability
import com.tickethub.domain.model.Role
import com.tickethub.ui.auth.FakeAuthRepository
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.auth.user
import java.io.IOException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test

class EventDetailViewModelTest {
    private val repo = FakeEventRepository().apply {
        event = { previewEvent }
        availability = { EventAvailability(it, soldOut = false, zones = emptyList()) }
    }
    private val auth = FakeAuthRepository()
    private fun viewModel() = EventDetailViewModel(12, repo, auth, Dispatchers.Unconfined)
    private fun error(id: Int, retry: Boolean) = LoadState.Error(UiText.Res(id), retry)

    @Test
    fun `loads the event with its availability`() {
        assertEquals(LoadState.Content(EventDetail(previewEvent, LoadState.Content(EventAvailability(12, false, emptyList())))), viewModel().state)
    }

    @Test
    fun `buyers see Comprar and staff does not`() {
        assertTrue(viewModel().showBuy)
        auth.meAnswer = { user(Role.STAFF) }
        assertFalse(viewModel().showBuy)
    }

    @Test
    fun `Comprar stays when the role cannot be read`() {
        auth.meAnswer = { throw IOException() }
        assertTrue(viewModel().showBuy)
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
        assertEquals(LoadState.Content(EventDetail(previewEvent, error(R.string.error_event_unavailable, false))), viewModel().state)
    }

    @Test
    fun `503 on availability keeps the event and retries only the zones`() {
        repo.availability = { throw ApiException(503, "SERVICE_UNAVAILABLE", "x") }
        val vm = viewModel()
        assertEquals(LoadState.Content(EventDetail(previewEvent, error(R.string.error_service_unavailable, true))), vm.state)
        var eventCalls = 0
        repo.event = { eventCalls++; previewEvent }
        repo.availability = { EventAvailability(it, false, emptyList()) }
        vm.onRetryAvailability()
        assertEquals(LoadState.Content(EventDetail(previewEvent, LoadState.Content(EventAvailability(12, false, emptyList())))), vm.state)
        assertEquals(0, eventCalls)
    }
}
