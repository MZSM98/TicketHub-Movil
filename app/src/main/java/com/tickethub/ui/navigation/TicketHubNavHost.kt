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
import com.tickethub.ui.auth.LoginScreen
import com.tickethub.ui.auth.RegisterScreen
import com.tickethub.ui.events.EventDetailScreen
import com.tickethub.ui.events.EventsScreen
import com.tickethub.ui.home.HomeScreen
import com.tickethub.ui.purchase.CheckoutScreen
import com.tickethub.ui.purchase.Confirmation
import com.tickethub.ui.purchase.ConfirmationScreen
import com.tickethub.ui.purchase.SelectTicketsScreen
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
object EventsRoute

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
    val eventTitle: String?,
    val zones: String,
    val quantity: Int,
    val total: String,
    val currency: String,
    val createdAt: String,
    val ticketsPending: Boolean,
) {
    constructor(c: Confirmation) : this(
        c.purchaseId, c.eventTitle, c.zones, c.quantity, c.total.toPlainString(), c.currency, c.createdAt.toString(), c.ticketsPending,
    )

    fun toConfirmation() = Confirmation(purchaseId, eventTitle, zones, quantity, BigDecimal(total), currency, Instant.parse(createdAt), ticketsPending)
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
            destination == null || destination.hasRoute<LoginRoute>() || destination.hasRoute<RegisterRoute>()
        }
        app.container.authRepository.loginNeeded(onAuthScreen).collect {
            navController.navigate(LoginRoute) { popUpTo(navController.graph.id) { inclusive = true } }
        }
    }
    val backToEvents: () -> Unit = { navController.popBackStack<EventsRoute>(inclusive = false) }
    NavHost(navController = navController, startDestination = start) {
        composable<LoginRoute> { LoginScreen(onLoggedIn = goHome, onRegister = { navController.navigate(RegisterRoute) }) }
        composable<RegisterRoute> { RegisterScreen(onLoggedIn = goHome, onBackToLogin = { navController.popBackStack() }) }
        composable<HomeRoute> { HomeScreen(onEvents = { navController.navigate(EventsRoute) }) }
        composable<EventsRoute> { EventsScreen(onEvent = { navController.navigate(EventDetailRoute(it)) }) }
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
                    // Leaves only Events under the confirmation: the purchase flow cannot be reopened with Back.
                    navController.navigate(ConfirmationRoute(confirmation)) { popUpTo<EventsRoute>() }
                },
                onBack = { navController.popBackStack() },
                onEvents = backToEvents,
            )
        }
        composable<ConfirmationRoute> { entry ->
            ConfirmationScreen(entry.toRoute<ConfirmationRoute>().toConfirmation(), onEvents = backToEvents) }
    }
}
