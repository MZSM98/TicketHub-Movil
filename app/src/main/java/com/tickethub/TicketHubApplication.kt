package com.tickethub

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.tickethub.data.local.EncryptedSessionStore
import com.tickethub.data.local.KeystoreCipher
import com.tickethub.di.AppContainer
import com.tickethub.ui.tickets.TicketPdfExporter
import java.io.File

class TicketHubApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // noBackupFilesDir: app-private and never backed up (backup is disabled too).
        val sessionFile = File(noBackupFilesDir, "session.bin")
        container = AppContainer(
            baseUrl = BuildConfig.BASE_URL,
            sessionStore = EncryptedSessionStore(sessionFile, KeystoreCipher()),
            onClearLocalCache = { TicketPdfExporter.clearPrivateCache(this) },
        )
    }

    /** Coil loads posters (`posterUrl`, used as the API sends it) with the app's plain OkHttp client. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.publicHttpClient })) }
            .build()
}
