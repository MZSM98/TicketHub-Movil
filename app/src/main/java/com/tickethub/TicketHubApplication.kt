package com.tickethub

import android.app.Application
import com.tickethub.di.AppContainer

class TicketHubApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(BuildConfig.BASE_URL)
    }
}
