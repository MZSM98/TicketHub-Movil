package com.tickethub.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.tickethub.ui.home.HomeScreen
import kotlinx.serialization.Serializable

/** Type-safe routes. Add one object or data class per screen. */
@Serializable
object HomeRoute

@Composable
fun TicketHubNavHost() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = HomeRoute) {
        composable<HomeRoute> { HomeScreen() }
    }
}
