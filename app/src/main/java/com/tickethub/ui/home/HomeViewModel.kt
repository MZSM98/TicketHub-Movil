package com.tickethub.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickethub.R
import com.tickethub.domain.model.ApiException
import com.tickethub.domain.model.Role
import com.tickethub.domain.model.User
import com.tickethub.domain.repository.AuthRepository
import com.tickethub.domain.repository.ROLE_NOT_SUPPORTED
import com.tickethub.ui.auth.UiText
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.events.toLoadError
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

enum class HomeTab {
    EXPLORE,
    MY_TICKETS,
    VALIDATE_QR,
    MY_EVENTS,
    PROFILE,
}

data class HomeUiState(
    val user: LoadState<User> = LoadState.Loading,
    val selectedTab: HomeTab = HomeTab.EXPLORE,
)

class HomeViewModel(
    private val auth: AuthRepository,
    private val context: CoroutineContext = Dispatchers.Main.immediate,
) : ViewModel() {
    var state by mutableStateOf(HomeUiState())
        private set

    init {
        loadUser()
    }

    fun onRetry() = loadUser()

    fun onTabSelected(tab: HomeTab) {
        state = state.copy(selectedTab = tab)
    }

    private fun loadUser() {
        state = state.copy(user = LoadState.Loading)
        viewModelScope.launch(context) {
            state = try {
                val user = auth.me()
                if (user.role == Role.ADMIN) {
                    auth.logout()
                    state.copy(user = LoadState.Error(UiText.Res(R.string.error_role_not_supported), canRetry = false))
                } else {
                    val defaultTab = when (user.role) {
                        Role.BUYER -> HomeTab.EXPLORE
                        Role.STAFF -> HomeTab.VALIDATE_QR
                        Role.ORGANIZER -> HomeTab.MY_EVENTS
                        Role.ADMIN -> HomeTab.PROFILE
                    }
                    val allowed = tabsFor(user.role)
                    val tab = if (state.selectedTab in allowed) state.selectedTab else defaultTab
                    state.copy(user = LoadState.Content(user), selectedTab = tab)
                }
            } catch (e: ApiException) {
                if (e.code == ROLE_NOT_SUPPORTED) {
                    LoadState.Error(UiText.Res(R.string.error_role_not_supported), canRetry = false).let {
                        state.copy(user = it)
                    }
                } else {
                    state.copy(user = e.toLoadError())
                }
            } catch (e: IOException) {
                state.copy(user = e.toLoadError())
            }
        }
    }

    companion object {
        fun tabsFor(role: Role): List<HomeTab> = when (role) {
            Role.BUYER -> listOf(HomeTab.EXPLORE, HomeTab.MY_TICKETS, HomeTab.PROFILE)
            Role.STAFF -> listOf(HomeTab.VALIDATE_QR, HomeTab.PROFILE)
            Role.ORGANIZER -> listOf(HomeTab.MY_EVENTS, HomeTab.PROFILE)
            Role.ADMIN -> emptyList()
        }
    }
}
