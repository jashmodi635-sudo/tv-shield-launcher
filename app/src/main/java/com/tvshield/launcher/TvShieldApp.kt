package com.tvshield.launcher

import android.app.Application
import com.tvshield.launcher.adblock.AdBlockEngine
import com.tvshield.launcher.browser.BrowserPrefs
import com.tvshield.launcher.remote.RemoteServerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TvShieldApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var browserPrefs: BrowserPrefs
        private set

    lateinit var adBlockEngine: AdBlockEngine
        private set

    lateinit var remoteServerManager: RemoteServerManager
        private set

    override fun onCreate() {
        super.onCreate()
        browserPrefs = BrowserPrefs(this)
        adBlockEngine = AdBlockEngine(this, browserPrefs)
        remoteServerManager = RemoteServerManager(this)

        appScope.launch(Dispatchers.IO) {
            adBlockEngine.loadHostsAsync()
        }
        remoteServerManager.ensureStarted()
    }

    override fun onTerminate() {
        remoteServerManager.stop()
        super.onTerminate()
    }
}
