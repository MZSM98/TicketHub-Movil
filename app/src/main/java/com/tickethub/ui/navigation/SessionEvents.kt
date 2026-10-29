package com.tickethub.ui.navigation

import com.tickethub.domain.repository.AuthRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/** Emits each time a session ends after collection started (logout, or the server rejected it). */
fun AuthRepository.sessionEnded(): Flow<Unit> =
    isLoggedIn.distinctUntilChanged().drop(1).filter { loggedIn -> !loggedIn }.map { }
