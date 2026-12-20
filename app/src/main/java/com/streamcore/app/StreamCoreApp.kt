package com.streamcore.app

import android.app.Application
import com.streamcore.app.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.streamcore.app.data.DownloadTracker
import com.streamcore.app.data.SettingsDataStore
import com.streamcore.app.engine.AddonRuntime
import com.streamcore.app.engine.AuthManager
import com.streamcore.app.engine.RepositoryManager

class StreamCoreApp : Application() {
    lateinit var database: AppDatabase
        private set

    lateinit var repositoryManager: RepositoryManager
        private set

    lateinit var addonRuntime: AddonRuntime
        private set

    lateinit var settingsDataStore: SettingsDataStore
        private set

    lateinit var authManager: AuthManager
        private set

    lateinit var downloadTracker: DownloadTracker
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        repositoryManager = RepositoryManager(this)
        addonRuntime = AddonRuntime(this)
        settingsDataStore = SettingsDataStore(this)
        authManager = AuthManager(this)
        downloadTracker = DownloadTracker(this)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { repositoryManager.bootstrapDefaults() }
        }
    }
}
