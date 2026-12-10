package com.tickethub.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import com.tickethub.TicketHubApplication
import com.tickethub.ui.auth.ForgotPasswordScreen
import com.tickethub.ui.auth.LoginScreen
import com.tickethub.ui.auth.RegisterScreen
import com.tickethub.ui.events.EventDetailScreen
import com.tickethub.ui.events.EventsScreen
import com.tickethub.ui.home.HomeScreen
import com.tickethub.ui.organizer.OrganizerSalesScreen
import com.tickethub.ui.purchase.CheckoutScreen
import com.tickethub.ui.purchase.Confirmation
import com.tickethub.ui.purchase.ConfirmationScreen
import com.tickethub.ui.purchase.SelectTicketsScreen
import com.tickethub.ui.staff.QrScannerScreen
import com.tickethub.ui.staff.StaffEventsScreen
import com.tickethub.ui.tickets.MyTicketsScreen
import com.tickethub.ui.tickets.TicketDetailScreen
import java.math.BigDecimal
import java.time.Instant
import kotlinx.serialization.Serializable

/** Type-safe routes. Add one object or data class per screen. */
@Serializable
object HomeRoute

@Serializable
object LoginRoute

@Serializable
object RegisterRoute

@Serializable
data class ForgotPasswordRoute(val initialEmail: String = "")

@Serializable
object EventsRoute

@Serializable
object MyTicketsRoute

@Serializable
data class TicketDetailRoute(val ticketId: String)

@Serializable
object StaffEventsRoute

@Serializable
data class QrScannerRoute(val eventId: Long, val eventTitle: String)

@Serializable
data class OrganizerSalesRoute(val eventId: Long, val eventTitle: String)

@Serializable
data class EventDetailRoute(val eventId: Long)

@Serializable
data class SelectTicketsRoute(val eventId: Long)

@Serializable
data class CheckoutRoute(val reservationId: Long, val seatsChanged: Boolean = false)

/** Values of the confirmation; amounts as decimal strings and the date as ISO-8601, as the API sends them. */
@Serializable
data class ConfirmationRoute(
    val purchaseId: Long,
    val eventId: Long,
    val eventTitle: String?,
    val zones: String,
    val quantity: Int,
    val total: String,
    val currency: String,
    val createdAt: String,
    val ticketsPending: Boolean,
    val ticketIds: List<String> = emptyList(),
) {
    constructor(c: Confirmation) : this(
        c.purchaseId,
        c.eventId,
        c.eventTitle,
        c.zones,
        c.quantity,
        c.total.toPlainString(),
        c.currency,
        c.createdAt.toString(),
        c.ticketsPending,
        c.ticketIds,
    )

    fun toConfirmation() = Confirmation(
        purchaseId = purchaseId,
        eventId = eventId,
        eventTitle = eventTitle,
        zones = zones,
        quantity = quantity,
        total = BigDecimal(total),
        currency = currency,
        createdAt = Instant.parse(createdAt),
        ticketsPending = ticketsPending,
        ticketIds = ticketIds,
    )
}

@Composable
fun TicketHubNavHost() {
    val navController = rememberNavController()
    val app = LocalContext.current.applicationContext as TicketHubApplication
    // A session saved by an earlier login skips the login screen.
    val start: Any = remember { if (app.container.authRepository.hasSession()) HomeRoute else LoginRoute }
    val goHome: () -> Unit = {
        navController.navigate(HomeRoute) { popUpTo(LoginRoute) { inclusive = true } }
    }
    // No session outside Login/Registro (also right after a restore): back to login, empty back stack.
    LaunchedEffect(navController) {
        val onAuthScreen = {
            val destination = navController.currentDestination
            destination == null || destination.hasRoute<LoginRoute>() ||
                destination.hasRoute<RegisterRoute>() || destination.hasRoute<ForgotPasswordRoute>()
        }
        app.container.authRepository.loginNeeded(onAuthScreen).collect {
            navController.navigate(LoginRoute) { popUpTo(navController.graph.id) { inclusive = true } }
        }
    }
    val backToHome: () -> Unit = { navController.popBackStack<HomeRoute>(inclusive = false) }
    NavHost(navController = navController, startDestination = start) {
        composable<LoginRoute> {
            LoginScreen(
                onLoggedIn = goHome,
                onRegister = { navController.navigate(RegisterRoute) },
                onForgotPassword = { email -> navController.navigate(ForgotPasswordRoute(email)) },
            )
        }
        composable<RegisterRoute> { RegisterScreen(onLoggedIn = goHome, onBackToLogin = { navController.popBackStack() }) }
        composable<ForgotPasswordRoute> { entry ->
            ForgotPasswordScreen(
                initialEmail = entry.toRoute<ForgotPasswordRoute>().initialEmail,
                onBackToLogin = { navController.popBackStack() },
            )
        }
        composable<HomeRoute> {
            HomeScreen(
                onEvent = { navController.navigate(EventDetailRoute(it)) },
                onTicket = { navController.navigate(TicketDetailRoute(it)) },
                onStaffEvent = { event -> navController.navigate(QrScannerRoute(event.id, event.title)) },
                onOrganizerEvent = { event -> navController.navigate(OrganizerSalesRoute(event.id, event.title)) },
            )
        }
        composable<StaffEventsRoute> {
            StaffEventsScreen(
                onEventSelected = { event -> navController.navigate(QrScannerRoute(event.id, event.title)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable<QrScannerRoute> { entry ->
            val route = entry.toRoute<QrScannerRoute>()
            QrScannerScreen(
                eventId = route.eventId,
                eventTitle = route.eventTitle,
                onBack = { navController.popBackStack() },
            )
        }
        composable<OrganizerSalesRoute> { entry ->
            val route = entry.toRoute<OrganizerSalesRoute>()
            OrganizerSalesScreen(
                eventId = route.eventId,
                eventTitle = route.eventTitle,
                onBack = { navController.popBackStack() },
            )
        }
        composable<EventsRoute> { EventsScreen(onEvent = { navController.navigate(EventDetailRoute(it)) }) }
        composable<MyTicketsRoute> {
            MyTicketsScreen(
                onTicket = { navController.navigate(TicketDetailRoute(it)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable<TicketDetailRoute> { entry ->
            TicketDetailScreen(
                ticketId = entry.toRoute<TicketDetailRoute>().ticketId,
                onBack = { navController.popBackStack() },
            )
        }
        composable<EventDetailRoute> { entry ->
            EventDetailScreen(
                entry.toRoute<EventDetailRoute>().eventId,
                onBuy = { navController.navigate(SelectTicketsRoute(it)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable<SelectTicketsRoute> { entry ->
            SelectTicketsScreen(entry.toRoute<SelectTicketsRoute>().eventId, onReserved = { id, seatsChanged ->
                    // Back from checkout returns to the event, not to the zone picker.
                    navController.navigate(CheckoutRoute(id, seatsChanged)) { popUpTo<SelectTicketsRoute> { inclusive = true } }
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable<CheckoutRoute> { entry ->
            val route = entry.toRoute<CheckoutRoute>()
            CheckoutScreen(
                route.reservationId,
                seatsChanged = route.seatsChanged,
                onPaid = { confirmation ->
                    // Leaves Home under the confirmation: the purchase flow cannot be reopened with Back.
                    navController.navigate(ConfirmationRoute(confirmation)) { popUpTo<HomeRoute>() }
                },
                onBack = { navController.popBackStack() },
                onEvents = backToHome,
            )
        }
        composable<ConfirmationRoute> { entry ->
            ConfirmationScreen(
                confirmation = entry.toRoute<ConfirmationRoute>().toConfirmation(),
                onMyTickets = { navController.navigate(MyTicketsRoute) },
                onEvents = backToHome,
            )
        }
    }
}
