package com.tickethub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.tickethub.ui.navigation.TicketHubNavHost
import com.tickethub.ui.theme.TicketHubTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TicketHubTheme {
                TicketHubNavHost()
            }
        }
    }
}
