package com.streamcore.app

import android.app.Activity
import android.app.Application
import com.streamcore.app.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.streamcore.app.data.DownloadTracker
import com.streamcore.app.data.SettingsDataStore
import com.streamcore.app.engine.AddonRuntime
import com.streamcore.app.engine.AuthManager
import com.streamcore.app.engine.LocalStreamProxy
import com.streamcore.app.engine.RepositoryManager
import com.streamcore.app.engine.StreamEngine

class StreamCoreApp : Application() {
    var currentActivity: Activity? = null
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
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) { currentActivity = activity }
            override fun onActivityStarted(activity: Activity) { currentActivity = activity }
            override fun onActivityResumed(activity: Activity) { currentActivity = activity }
            override fun onActivityPaused(activity: Activity) { if (currentActivity == activity) currentActivity = null }
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: Activity) { if (currentActivity == activity) currentActivity = null }
        })
        LocalStreamProxy.start(this)
        database = AppDatabase.getInstance(this)
        repositoryManager = RepositoryManager(this)
        addonRuntime = AddonRuntime(this)
        settingsDataStore = SettingsDataStore(this)
        authManager = AuthManager(this)
        downloadTracker = DownloadTracker(this)
        // Fetch tbcpl.lol and w2w.lol in the background and merge newly found domains.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { StreamEngine(this@StreamCoreApp).refreshSources() }
        }
    }
}
