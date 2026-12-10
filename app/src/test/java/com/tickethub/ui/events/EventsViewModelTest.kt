package com.tickethub.ui.events

import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.EventCategory
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.events.FakeEventRepository.Companion.page
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EventsViewModelTest {
    private val repo = FakeEventRepository()
    private fun viewModel() = EventsViewModel(repo, Dispatchers.Unconfined)
    private val second = previewEvent.copy(id = 13, title = "Otro")

    @Test
    fun `shows the first page`() {
        repo.list = { page(listOf(previewEvent), totalPages = 2) }
        val list = (viewModel().state.list as LoadState.Content).value
        assertEquals(listOf(previewEvent), list.events)
        assertEquals(true, list.hasMore)
    }

    @Test
    fun `no events is the empty state`() {
        assertEquals(LoadState.Empty, viewModel().state.list)
    }

    @Test
    fun `load more appends the next page`() {
        repo.list = { f -> if (f.page == 1) page(listOf(previewEvent), 1, 2) else page(listOf(second), 2, 2) }
        val vm = viewModel()
        vm.onLoadMore()
        val list = (vm.state.list as LoadState.Content).value
        assertEquals(listOf(previewEvent, second), list.events)
        assertEquals(false, list.hasMore)
    }

    @Test
    fun `search sends trimmed q and starts at page 1`() {
        val vm = viewModel()
        vm.onQueryChange("  rock ")
        vm.onSearch()
        assertEquals("rock", repo.filters.last().q)
        assertEquals(1, repo.filters.last().page)
        assertNull(repo.filters.first().q)
    }

    @Test
    fun `503 shows a retry that reloads`() {
        repo.list = { throw ApiException(503, "SERVICE_UNAVAILABLE", "x") }
        val vm = viewModel()
        assertEquals(LoadState.Error(UiText.Res(R.string.error_service_unavailable), canRetry = true), vm.state.list)
        repo.list = { page(listOf(previewEvent)) }
        vm.onRetry()
        assertEquals(listOf(previewEvent), (vm.state.list as LoadState.Content).value.events)
    }

    @Test
    fun `no network shows the network error with retry`() {
        repo.list = { throw IOException() }
        assertEquals(LoadState.Error(UiText.Res(R.string.error_network), canRetry = true), viewModel().state.list)
    }

    @Test
    fun `a search while more pages load wins and the old page is dropped`() {
        val gate = CompletableDeferred<Unit>()
        repo.list = { f ->
            when {
                f.q == "jazz" -> page(listOf(second))
                f.page == 2 -> { gate.await(); page(listOf(previewEvent.copy(id = 99)), 2, 2) }
                else -> page(listOf(previewEvent), 1, 2)
            }
        }
        val vm = viewModel()
        vm.onLoadMore()
        vm.onQueryChange("jazz")
        vm.onSearch()
        gate.complete(Unit)
        assertEquals(listOf(second), (vm.state.list as LoadState.Content).value.events)
    }

    @Test
    fun `load more uses the applied search, not the text being typed`() {
        repo.list = { f -> page(listOf(previewEvent.copy(id = f.page.toLong())), f.page, 2) }
        val vm = viewModel()
        vm.onQueryChange("rock")
        vm.onSearch()
        vm.onQueryChange("jazz") // typed, not searched
        vm.onLoadMore()
        assertEquals("rock", repo.filters.last().q)
        assertEquals(2, repo.filters.last().page)
    }

    @Test
    fun `failed load more keeps the list, says why, and retry clears it`() {
        repo.list = { f -> if (f.page == 2) throw IOException() else page(listOf(previewEvent), 1, 2) }
        val vm = viewModel()
        vm.onLoadMore()
        val failed = (vm.state.list as LoadState.Content).value
        assertEquals(listOf(previewEvent), failed.events)
        assertEquals(UiText.Res(R.string.error_network), failed.loadMoreError)
        repo.list = { page(listOf(second), 2, 2) }
        vm.onLoadMore()
        val ok = (vm.state.list as LoadState.Content).value
        assertEquals(listOf(previewEvent, second), ok.events)
        assertNull(ok.loadMoreError)
    }

    @Test
    fun `category filter queries with selected category and preserves it on load more`() {
        repo.list = { f -> page(listOf(previewEvent.copy(id = f.page.toLong())), f.page, 2) }
        val vm = viewModel()
        vm.onCategorySelected(EventCategory.CONCERT)
        assertEquals(EventCategory.CONCERT, repo.filters.last().category)
        vm.onLoadMore()
        assertEquals(EventCategory.CONCERT, repo.filters.last().category)
        assertEquals(2, repo.filters.last().page)
    }
}
