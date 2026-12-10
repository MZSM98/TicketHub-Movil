package com.tickethub.ui.purchase

import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.ReservationStatus
import com.tickethub.domain.model.TicketIssuance
import com.tickethub.domain.model.VerifyCheckoutResult
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.events.FakeEventRepository
import com.tickethub.ui.events.previewEvent
import java.io.IOException
import java.math.BigDecimal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckoutViewModelTest {
    private val reservations = FakeReservationRepository()
    private val purchases = FakePurchaseRepository()
    private val events = FakeEventRepository().apply { event = { previewEvent } }
    private var clock = 0L
    private fun viewModel() = CheckoutViewModel(
        5001,
        reservations,
        purchases,
        events,
        Dispatchers.Unconfined,
        elapsedMillis = { clock },
        maxAutoPollAttempts = 0,
    )

    private fun declined(left: Int) =
        ApiException(402, "PAYMENT_DECLINED", "Pago declinado", mapOf("attemptsRemaining" to left.toLong()))

    @Test
    fun `paying creates a Stripe checkout session and emits its url`() {
        val vm = viewModel()
        vm.onPay()
        assertEquals(listOf(5001L), purchases.createdSessions)
        assertEquals("https://checkout.stripe.com/c/pay/cs_test_a1b2c3", vm.state.pendingCheckoutUrl)
        vm.onCheckoutUrlLaunched()
        assertNull(vm.state.pendingCheckoutUrl)
        assertTrue(vm.state.checkoutLaunched)
    }

    @Test
    fun `returning to foreground after launching Stripe verifies session and opens confirmation`() {
        val vm = viewModel()
        vm.onPay()
        vm.onCheckoutUrlLaunched()
        vm.onForeground()
        assertEquals(listOf("cs_test_a1b2c3"), purchases.verifiedSessions)
        val c = vm.state.confirmation!!
        assertEquals(8001L, c.purchaseId)
        assertEquals(12L, c.eventId)
        assertEquals("Noche de Rock Nacional", c.eventTitle)
        assertEquals("General", c.zones)
        assertEquals(2, c.quantity)
        assertEquals(BigDecimal("1800.00"), c.total)
        assertEquals(listOf("3f1c9a6e-6b2d-4c8e-9a51-2f0d7c1e4b10"), c.ticketIds)
    }

    @Test
    fun `pending checkout session shows waiting notice and can be verified manually`() {
        purchases.verifySession = { VerifyCheckoutResult.Pending(8001L) }
        val vm = viewModel()
        vm.onPay()
        vm.onCheckoutUrlLaunched()
        vm.onForeground()
        assertTrue(vm.state.checkoutPending)
        assertNull(vm.state.confirmation)

        purchases.verifySession = { VerifyCheckoutResult.Completed(paid()) }
        vm.onVerifyPayment()
        assertFalse(vm.state.checkoutPending)
        assertEquals(8001L, vm.state.confirmation?.purchaseId)
    }

    @Test
    fun `pending ticket issuance is shown on the confirmation`() {
        val vm = viewModel()
        vm.onPay()
        vm.onCheckoutUrlLaunched()
        purchases.verifySession = {
            VerifyCheckoutResult.Completed(paid().copy(ticketIssuance = TicketIssuance.PENDING, ticketIds = emptyList()))
        }
        vm.onVerifyPayment()
        val c = vm.state.confirmation!!
        assertTrue(c.ticketsPending)
        assertTrue(c.ticketIds.isEmpty())
    }

    @Test
    fun `declined verify clears session, shows attempts left and allows another try`() {
        purchases.verifySession = { throw declined(2) }
        val vm = viewModel()
        vm.onPay()
        vm.onCheckoutUrlLaunched()
        vm.onVerifyPayment()
        assertNull(vm.state.checkoutSession)
        assertEquals(UiText.Res(R.string.error_payment_declined), vm.state.error)
        assertEquals(2, vm.state.attemptsRemaining)
        assertTrue(vm.state.canPay)
    }

    @Test
    fun `exhausted attempts end the checkout and block paying`() {
        purchases.createSession = { throw ApiException(402, "PAYMENT_ATTEMPTS_EXHAUSTED", "x", mapOf("attemptsRemaining" to 0L)) }
        val vm = viewModel()
        vm.onPay()
        assertEquals(UiText.Raw("x"), vm.state.finished)
        assertFalse(vm.state.canPay)
        vm.onPay()
        assertEquals(1, purchases.createdSessions.size)
    }

    @Test
    fun `the button is locked while creating a checkout session is in flight`() {
        val gate = CompletableDeferred<Unit>()
        purchases.createSession = { gate.await(); checkoutSession() }
        val vm = viewModel()
        vm.onPay()
        assertTrue(vm.state.paying)
        assertFalse(vm.state.canPay)
        vm.onPay()
        gate.complete(Unit)
        assertEquals(1, purchases.createdSessions.size)
        assertEquals("cs_test_a1b2c3", vm.state.checkoutSession?.checkoutSessionId)
    }

    @Test
    fun `gateway 503 can be retried with the same reservation`() {
        purchases.createSession = { throw ApiException(503, "PAYMENT_GATEWAY_UNAVAILABLE", "x") }
        val vm = viewModel()
        vm.onPay()
        assertEquals(UiText.Res(R.string.error_gateway), vm.state.error)
        purchases.createSession = { checkoutSession() }
        vm.onPay()
        assertEquals("cs_test_a1b2c3", vm.state.checkoutSession?.checkoutSessionId)
    }

    @Test
    fun `countdown follows the server seconds and a monotonic clock`() {
        reservations.get = { reservation(secondsRemaining = 90) }
        val vm = viewModel()
        assertEquals(90, vm.state.secondsRemaining)
        clock += 30_500
        vm.onTick()
        assertEquals(60, vm.state.secondsRemaining)
        clock += 60_000
        vm.onTick()
        assertTrue(vm.state.expired)
        vm.onPay()
        assertTrue(purchases.createdSessions.isEmpty())
    }

    @Test
    fun `coming back to the foreground resyncs the countdown with the server`() {
        reservations.get = { reservation(secondsRemaining = 300) }
        val vm = viewModel()
        clock += 10_000
        vm.onTick()
        assertEquals(290, vm.state.secondsRemaining)
        reservations.get = { reservation(secondsRemaining = 40) }
        vm.onForeground()
        assertEquals(40, vm.state.secondsRemaining)
        clock += 5_000
        vm.onTick()
        assertEquals(35, vm.state.secondsRemaining)
    }

    @Test
    fun `foreground reload that finds the reservation expired shows it`() {
        val vm = viewModel()
        reservations.get = { reservation(status = ReservationStatus.EXPIRED, secondsRemaining = 0) }
        vm.onForeground()
        assertTrue(vm.state.expired)
        assertFalse(vm.state.canPay)
    }

    @Test
    fun `failed foreground reload keeps the local countdown`() {
        reservations.get = { reservation(secondsRemaining = 300) }
        val vm = viewModel()
        clock += 10_000
        reservations.get = { throw IOException() }
        vm.onForeground()
        vm.onTick()
        assertEquals(290, vm.state.secondsRemaining)
        assertTrue(vm.state.reservation is com.tickethub.ui.events.LoadState.Content)
    }

    /** Holds the next GET /reservations/{id} until the returned gate completes. */
    private fun holdReload(): CompletableDeferred<Unit> {
        val gate = CompletableDeferred<Unit>()
        reservations.get = { gate.await(); reservation(secondsRemaining = 300) }
        return gate
    }

    @Test
    fun `late foreground reload does not reopen a finished checkout`() {
        val vm = viewModel()
        val gate = holdReload()
        vm.onForeground()
        purchases.createSession = { throw ApiException(402, "PAYMENT_ATTEMPTS_EXHAUSTED", "x", mapOf("attemptsRemaining" to 0L)) }
        vm.onPay()
        gate.complete(Unit)
        assertEquals(UiText.Raw("x"), vm.state.finished)
        assertFalse(vm.state.canPay)
    }

    @Test
    fun `late foreground reload does not revive an expired reservation`() {
        reservations.get = { reservation(secondsRemaining = 10) }
        val vm = viewModel()
        val gate = holdReload()
        vm.onForeground()
        clock += 11_000
        vm.onTick()
        assertTrue(vm.state.expired)
        gate.complete(Unit)
        assertTrue(vm.state.expired)
        assertFalse(vm.state.canPay)
    }

    @Test
    fun `late foreground reload does not undo a confirmation or a cancel in flight`() {
        val vm = viewModel()
        vm.onPay()
        vm.onCheckoutUrlLaunched()
        var gate = holdReload()
        vm.onForeground()
        vm.onVerifyPayment()
        gate.complete(Unit)
        assertEquals(8001L, vm.state.confirmation?.purchaseId)

        val vm2 = viewModel()
        gate = holdReload()
        vm2.onForeground()
        val cancelGate = CompletableDeferred<Unit>()
        reservations.cancel = { cancelGate.await(); reservation(status = ReservationStatus.CANCELLED) }
        vm2.onCancel()
        gate.complete(Unit)
        assertTrue(vm2.state.cancelling)
        assertFalse(vm2.state.canPay)
    }

    @Test
    fun `server says expired on pay`() {
        purchases.createSession = { throw ApiException(410, "RESERVATION_EXPIRED", "Tiempo agotado") }
        val vm = viewModel()
        vm.onPay()
        assertTrue(vm.state.expired)
    }

    @Test
    fun `a reservation already expired or paid is not payable`() {
        reservations.get = { reservation(status = ReservationStatus.EXPIRED, secondsRemaining = 0) }
        assertTrue(viewModel().state.expired)
        reservations.get = { reservation(status = ReservationStatus.CONFIRMED, secondsRemaining = 0) }
        assertEquals(UiText.Res(R.string.error_already_paid), viewModel().state.finished)
    }

    @Test
    fun `cancel calls the endpoint and leaves`() {
        val vm = viewModel()
        vm.onCancel()
        assertEquals(listOf(5001L), reservations.cancelled)
        assertTrue(vm.state.cancelled)
    }

    @Test
    fun `cancel of an expired reservation shows it expired`() {
        reservations.cancel = { throw ApiException(410, "RESERVATION_EXPIRED", "x") }
        val vm = viewModel()
        vm.onCancel()
        assertTrue(vm.state.expired)
        assertFalse(vm.state.cancelled)
    }

    @Test
    fun `already paid opens the confirmation of that purchase`() {
        purchases.createSession = { throw ApiException(409, "RESERVATION_ALREADY_PAID", "x", mapOf("purchaseId" to 8001L)) }
        val vm = viewModel()
        vm.onPay()
        assertEquals(listOf(8001L), purchases.fetched)
        assertEquals(8001L, vm.state.confirmation?.purchaseId)
        assertEquals(BigDecimal("1800.00"), vm.state.confirmation?.total)
        assertNull(vm.state.finished)
    }

    @Test
    fun `already paid without purchaseId keeps the notice`() {
        purchases.createSession = { throw ApiException(409, "RESERVATION_ALREADY_PAID", "x") }
        val vm = viewModel()
        vm.onPay()
        assertTrue(purchases.fetched.isEmpty())
        assertEquals(UiText.Res(R.string.error_already_paid), vm.state.finished)
        assertNull(vm.state.confirmation)
    }

    @Test
    fun `already paid keeps the notice when the purchase cannot be read`() {
        purchases.createSession = { throw ApiException(409, "RESERVATION_ALREADY_PAID", "x", mapOf("purchaseId" to 8001L)) }
        purchases.get = { throw IOException() }
        val vm = viewModel()
        vm.onPay()
        assertEquals(UiText.Res(R.string.error_already_paid), vm.state.finished)
        assertNull(vm.state.confirmation)
    }

    @Test
    fun `missing event title does not block the checkout`() {
        events.event = { throw IOException() }
        val vm = viewModel()
        assertNull(vm.state.eventTitle)
        assertTrue(vm.state.canPay)
    }

    @Test
    fun `exhausted attempts show the API message when the release is pending`() {
        val pending = "Pago declinado. Se agotaron los intentos; la liberación de los asientos está pendiente"
        purchases.createSession = { throw ApiException(402, "PAYMENT_ATTEMPTS_EXHAUSTED", pending, mapOf("attemptsRemaining" to 0L)) }
        val vm = viewModel()
        vm.onPay()
        assertEquals(UiText.Raw(pending), vm.state.finished)
    }

    @Test
    fun `exhausted attempts with a blank message use the app text`() {
        purchases.createSession = { throw ApiException(402, "PAYMENT_ATTEMPTS_EXHAUSTED", " ", mapOf("attemptsRemaining" to 0L)) }
        val vm = viewModel()
        vm.onPay()
        assertEquals(UiText.Res(R.string.error_attempts_exhausted), vm.state.finished)
        assertFalse(vm.state.canPay)
    }

    @Test
    fun `a confirmed reservation with purchaseId opens its confirmation`() {
        reservations.get = { reservation(status = ReservationStatus.CONFIRMED, secondsRemaining = 0, purchaseId = 8001) }
        val vm = viewModel()
        assertEquals(listOf(8001L), purchases.fetched)
        assertEquals(8001L, vm.state.confirmation?.purchaseId)
        assertEquals("Noche de Rock Nacional", vm.state.confirmation?.eventTitle)
        assertNull(vm.state.finished)
        assertFalse(vm.state.canPay)
    }

    @Test
    fun `a confirmed reservation without purchaseId keeps the notice and does not read purchases`() {
        reservations.get = { reservation(status = ReservationStatus.CONFIRMED, secondsRemaining = 0) }
        val vm = viewModel()
        assertTrue(purchases.fetched.isEmpty())
        assertEquals(UiText.Res(R.string.error_already_paid), vm.state.finished)
        assertNull(vm.state.confirmation)
    }

    @Test
    fun `a confirmed reservation keeps the notice when the purchase cannot be read`() {
        reservations.get = { reservation(status = ReservationStatus.CONFIRMED, secondsRemaining = 0, purchaseId = 8001) }
        purchases.get = { throw IOException() }
        val vm = viewModel()
        assertEquals(UiText.Res(R.string.error_already_paid), vm.state.finished)
        assertNull(vm.state.confirmation)
    }

    @Test
    fun `an active reservation does not read purchases`() {
        val vm = viewModel()
        assertTrue(purchases.fetched.isEmpty())
        assertNull(vm.state.confirmation)
        assertNull(vm.state.finished)
        assertTrue(vm.state.canPay)
    }

    @Test
    fun `reload in the foreground opens the confirmation when it was paid meanwhile`() {
        val vm = viewModel()
        reservations.get = { reservation(status = ReservationStatus.CONFIRMED, secondsRemaining = 0, purchaseId = 8001) }
        vm.onForeground()
        assertEquals(listOf(8001L), purchases.fetched)
        assertEquals(8001L, vm.state.confirmation?.purchaseId)
        assertNull(vm.state.finished)
    }
}
