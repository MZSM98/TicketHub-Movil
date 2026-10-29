package com.tickethub

import android.app.Application
import com.tickethub.data.local.EncryptedSessionStore
import com.tickethub.data.local.KeystoreCipher
import com.tickethub.di.AppContainer
import java.io.File

class TicketHubApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // noBackupFilesDir: app-private and never backed up (backup is disabled too).
        val sessionFile = File(noBackupFilesDir, "session.bin")
        container = AppContainer(BuildConfig.BASE_URL, EncryptedSessionStore(sessionFile, KeystoreCipher()))
    }
}
