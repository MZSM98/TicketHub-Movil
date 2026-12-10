package com.tickethub.ui.organizer

import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.CheckoutSession
import com.tickethub.domain.model.Currency
import com.tickethub.domain.model.Event
import com.tickethub.domain.model.EventAvailability
import com.tickethub.domain.model.EventFilter
import com.tickethub.domain.model.EventSales
import com.tickethub.domain.model.EventStatus
import com.tickethub.domain.model.Page
import com.tickethub.domain.model.Purchase
import com.tickethub.domain.model.Role
import com.tickethub.domain.model.SeatMap
import com.tickethub.domain.model.VerifyCheckoutResult
import com.tickethub.domain.repository.EventRepository
import com.tickethub.domain.repository.PurchaseRepository
import com.tickethub.ui.auth.FakeAuthRepository
import com.tickethub.ui.auth.user
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.previewEvent
import com.tickethub.ui.home.HomeTab
import com.tickethub.ui.home.HomeViewModel
import com.tickethub.ui.profile.ProfileViewModel
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeOrganizerEventRepository : EventRepository {
    val calls = mutableListOf<Pair<EventStatus?, Int>>()
    var pageFn: suspend (EventStatus?, Int) -> Page<Event> = { status, page ->
        Page(listOf(previewEvent.copy(id = page.toLong(), status = status ?: EventStatus.PUBLISHED)), page, 20, 1, 1)
    }

    override suspend fun listEvents(filter: EventFilter): Page<Event> = error("not used")
    override suspend fun getEvent(eventId: Long): Event = error("not used")
    override suspend fun getAvailability(eventId: Long): EventAvailability = error("not used")
    override suspend fun getSeatMap(zoneId: Long): SeatMap = error("not used")
    override suspend fun staffEvents(): List<Event> = error("not used")
    override suspend fun organizerEvents(status: EventStatus?, page: Int, pageSize: Int): Page<Event> {
        calls += status to page
        return pageFn(status, page)
    }
}

private class FakeOrganizerPurchaseRepository : PurchaseRepository {
    var salesFn: suspend (Long) -> EventSales = {
        EventSales(it, Currency.MXN, 10, 25, 100, 25.0, BigDecimal("25000.00"), emptyList(), emptyList())
    }

    override suspend fun createCheckoutSession(reservationId: Long): CheckoutSession = error("not used")
    override suspend fun verifyCheckoutSession(sessionId: String): VerifyCheckoutResult = error("not used")
    override suspend fun myPurchases(page: Int, pageSize: Int): Page<Purchase> = error("not used")
    override suspend fun getPurchase(purchaseId: Long): Purchase = error("not used")
    override suspend fun getEventSales(eventId: Long) = salesFn(eventId)
}

class OrganizerHomeAndProfileTest {
    @Test
    fun `organizer events filters by status and paginates`() {
        val repo = FakeOrganizerEventRepository()
        repo.pageFn = { status, page ->
            Page(listOf(previewEvent.copy(id = page.toLong(), status = status ?: EventStatus.PUBLISHED)), page, 20, 2, 2)
        }
        val vm = OrganizerEventsViewModel(repo, Dispatchers.Unconfined)
        val first = (vm.state.list as LoadState.Content).value
        assertEquals(listOf(1L), first.events.map { it.id })

        vm.onLoadMore()
        val second = (vm.state.list as LoadState.Content).value
        assertEquals(listOf(1L, 2L), second.events.map { it.id })

        vm.onStatusSelected(EventStatus.DRAFT)
        assertEquals(listOf(null to 1, null to 2, EventStatus.DRAFT to 1), repo.calls)
        val filtered = (vm.state.list as LoadState.Content).value
        assertEquals(EventStatus.DRAFT, filtered.events.single().status)
    }

    @Test
    fun `organizer sales loads KPIs and retries on error`() {
        val repo = FakeOrganizerPurchaseRepository()
        repo.salesFn = { throw ApiException(503, "SERVICE_UNAVAILABLE", "x") }
        val vm = OrganizerSalesViewModel(12L, repo, Dispatchers.Unconfined)
        assertTrue(vm.state is LoadState.Error)

        repo.salesFn = { EventSales(it, Currency.MXN, 12, 30, 60, 50.0, BigDecimal("30000.00"), emptyList(), emptyList()) }
        vm.onRetry()
        val sales = (vm.state as LoadState.Content).value
        assertEquals(12, sales.purchases)
        assertEquals(BigDecimal("30000.00"), sales.grossRevenue)
    }

    @Test
    fun `home view model picks default tab and navigation items by role`() {
        val auth = FakeAuthRepository()

        auth.meAnswer = { user(Role.BUYER) }
        val buyerVm = HomeViewModel(auth, Dispatchers.Unconfined)
        assertEquals(HomeTab.EXPLORE, buyerVm.state.selectedTab)
        assertEquals(listOf(HomeTab.EXPLORE, HomeTab.MY_TICKETS, HomeTab.PROFILE), HomeViewModel.tabsFor(Role.BUYER))

        auth.meAnswer = { user(Role.STAFF) }
        val staffVm = HomeViewModel(auth, Dispatchers.Unconfined)
        assertEquals(HomeTab.VALIDATE_QR, staffVm.state.selectedTab)
        assertEquals(listOf(HomeTab.VALIDATE_QR, HomeTab.PROFILE), HomeViewModel.tabsFor(Role.STAFF))

        auth.meAnswer = { user(Role.ORGANIZER) }
        val orgVm = HomeViewModel(auth, Dispatchers.Unconfined)
        assertEquals(HomeTab.MY_EVENTS, orgVm.state.selectedTab)
        assertEquals(listOf(HomeTab.MY_EVENTS, HomeTab.PROFILE), HomeViewModel.tabsFor(Role.ORGANIZER))
    }

    @Test
    fun `profile validates password change and calls logout`() {
        val auth = FakeAuthRepository()
        val vm = ProfileViewModel(auth, Dispatchers.Unconfined)
        vm.onTogglePasswordForm()
        vm.onCurrentPasswordChange("OldPass123!")
        vm.onNewPasswordChange("NewPass123!")
        vm.onConfirmPasswordChange("Different1!")
        vm.onSavePassword()
        assertEquals(R.string.profile_password_mismatch, vm.state.confirmPasswordError)

        vm.onConfirmPasswordChange("NewPass123!")
        vm.onSavePassword()
        assertTrue(vm.state.passwordUpdated)
        assertFalse(vm.state.passwordFormOpen)

        vm.onLogout()
        assertTrue(auth.calls.contains("logout"))
    }
}
