package com.tickethub.ui.navigation

import com.tickethub.domain.repository.AuthRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/**
 * Emits whenever there is no session while the user is outside Login/Registro: at start (for example
 * an Activity restored on Inicio after the session ended in the background) and on every later end
 * (logout, or the server rejected the refresh). [onAuthScreen] is read at each emission.
 */
fun AuthRepository.loginNeeded(onAuthScreen: () -> Boolean): Flow<Unit> =
    isLoggedIn.filter { loggedIn -> !loggedIn && !onAuthScreen() }.map { }
