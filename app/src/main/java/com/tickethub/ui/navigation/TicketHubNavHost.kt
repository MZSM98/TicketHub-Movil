package com.tickethub.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.tickethub.TicketHubApplication
import com.tickethub.ui.auth.LoginScreen
import com.tickethub.ui.auth.RegisterScreen
import com.tickethub.ui.events.EventDetailScreen
import com.tickethub.ui.events.EventsScreen
import com.tickethub.ui.home.HomeScreen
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

@Composable
fun TicketHubNavHost() {
    val navController = rememberNavController()
    val app = LocalContext.current.applicationContext as TicketHubApplication
    // A session saved by an earlier login skips the login screen.
    val start: Any = remember { if (app.container.authRepository.hasSession()) HomeRoute else LoginRoute }
    val goHome: () -> Unit = {
        navController.navigate(HomeRoute) { popUpTo(LoginRoute) { inclusive = true } }
    }
    // When the session ends anywhere (logout, refresh rejected), go back to login with an empty back stack.
    LaunchedEffect(navController) {
        app.container.authRepository.sessionEnded().collect {
            navController.navigate(LoginRoute) { popUpTo(navController.graph.id) { inclusive = true } }
        }
    }
    NavHost(navController = navController, startDestination = start) {
        composable<LoginRoute> { LoginScreen(onLoggedIn = goHome, onRegister = { navController.navigate(RegisterRoute) }) }
        composable<RegisterRoute> { RegisterScreen(onLoggedIn = goHome, onBackToLogin = { navController.popBackStack() }) }
        composable<HomeRoute> { HomeScreen(onEvents = { navController.navigate(EventsRoute) }) }
        composable<EventsRoute> { EventsScreen(onEvent = { navController.navigate(EventDetailRoute(it)) }) }
        composable<EventDetailRoute> { entry ->
            EventDetailScreen(entry.toRoute<EventDetailRoute>().eventId, onBack = { navController.popBackStack() }) }
    }
}
