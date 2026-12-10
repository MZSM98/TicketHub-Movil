package com.tickethub.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tickethub.R
import com.tickethub.TicketHubApplication
import com.tickethub.domain.model.Event
import com.tickethub.domain.model.User
import com.tickethub.ui.events.CenteredLoading
import com.tickethub.ui.events.ErrorMessage
import com.tickethub.ui.events.EventsTab
import com.tickethub.ui.events.LoadState
import com.tickethub.ui.organizer.OrganizerEventsScreen
import com.tickethub.ui.profile.ProfileTab
import com.tickethub.ui.staff.StaffEventsTab
import com.tickethub.ui.tickets.MyTicketsTab

@Composable
fun HomeScreen(
    onEvent: (Long) -> Unit,
    onTicket: (String) -> Unit,
    onStaffEvent: (Event) -> Unit,
    onOrganizerEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    val app = LocalContext.current.applicationContext as TicketHubApplication
    val viewModel = viewModel { HomeViewModel(app.container.authRepository) }
    val state = viewModel.state

    when (val userState = state.user) {
        LoadState.Loading, LoadState.Empty -> Scaffold(modifier.fillMaxSize()) { innerPadding ->
            Box(Modifier.fillMaxSize().padding(innerPadding)) { CenteredLoading() }
        }
        is LoadState.Error -> Scaffold(modifier.fillMaxSize()) { innerPadding ->
            Box(Modifier.fillMaxSize().padding(innerPadding)) {
                ErrorMessage(userState, onRetry = viewModel::onRetry)
            }
        }
        is LoadState.Content -> HomeShell(
            user = userState.value,
            selectedTab = state.selectedTab,
            onTabSelected = viewModel::onTabSelected,
            onEvent = onEvent,
            onTicket = onTicket,
            onStaffEvent = onStaffEvent,
            onOrganizerEvent = onOrganizerEvent,
            modifier = modifier,
        )
    }
}

@Composable
private fun HomeShell(
    user: User,
    selectedTab: HomeTab,
    onTabSelected: (HomeTab) -> Unit,
    onEvent: (Long) -> Unit,
    onTicket: (String) -> Unit,
    onStaffEvent: (Event) -> Unit,
    onOrganizerEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = HomeViewModel.tabsFor(user.role)
    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == selectedTab,
                        onClick = { onTabSelected(tab) },
                        icon = { Icon(tabIcon(tab), contentDescription = null) },
                        label = { Text(stringResource(tabLabelRes(tab))) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when (selectedTab) {
                HomeTab.EXPLORE -> EventsTab(onEvent = onEvent)
                HomeTab.MY_TICKETS -> MyTicketsTab(onTicket = onTicket)
                HomeTab.VALIDATE_QR -> StaffEventsTab(onEventSelected = onStaffEvent)
                HomeTab.MY_EVENTS -> OrganizerEventsScreen(onEventSales = onOrganizerEvent)
                HomeTab.PROFILE -> ProfileTab(user = user)
            }
        }
    }
}

private fun tabIcon(tab: HomeTab): ImageVector = when (tab) {
    HomeTab.EXPLORE -> Icons.Default.Search
    HomeTab.MY_TICKETS -> Icons.Default.ConfirmationNumber
    HomeTab.VALIDATE_QR -> Icons.Default.QrCodeScanner
    HomeTab.MY_EVENTS -> Icons.Default.Event
    HomeTab.PROFILE -> Icons.Default.Person
}

private fun tabLabelRes(tab: HomeTab): Int = when (tab) {
    HomeTab.EXPLORE -> R.string.nav_explore
    HomeTab.MY_TICKETS -> R.string.nav_my_tickets
    HomeTab.VALIDATE_QR -> R.string.nav_validate_qr
    HomeTab.MY_EVENTS -> R.string.nav_my_events
    HomeTab.PROFILE -> R.string.nav_profile
}
