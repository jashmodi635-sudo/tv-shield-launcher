package com.tvshield.launcher.remote

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.tvshield.launcher.TvShieldApp
import java.io.IOException
import java.lang.ref.WeakReference

class RemoteServerManager(private val context: Context) {

    private var server: PhoneRemoteServer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var listenerRef: WeakReference<RemoteCommandListener>? = null
    private var activityRef: WeakReference<Activity>? = null

    @Volatile
    var boundPort: Int = 8080
        private set

    val isRunning: Boolean
        get() = server?.isAlive == true

    fun getRemoteUrl(): String {
        val ip = NetworkUtils.getLocalIpAddress()
        return "http://$ip:$boundPort"
    }

    fun attach(activity: Activity, listener: RemoteCommandListener) {
        activityRef = WeakReference(activity)
        listenerRef = WeakReference(listener)
        ensureStarted()
    }

    fun detach(activity: Activity) {
        if (activityRef?.get() === activity) {
            activityRef = null
            listenerRef = null
        }
    }

    @Synchronized
    fun ensureStarted() {
        if (server?.isAlive == true) return
        val candidatePorts = listOf(8080, 8081)
        for (port in candidatePorts) {
            try {
                val candidate = PhoneRemoteServer(context, port) { command ->
                    dispatchCommand(command)
                }
                candidate.startServer()
                server = candidate
                boundPort = port
                return
            } catch (_: IOException) {
                // Try fallback port
            }
        }
    }

    @Synchronized
    fun stop() {
        runCatching { server?.stop() }
        server = null
    }

    private fun dispatchCommand(command: RemoteCommand): PhoneRemoteServer.RemoteStatus {
        val app = context.applicationContext as? TvShieldApp
        val listener = listenerRef?.get()
        val activity = activityRef?.get()
        val globalShield = app?.browserPrefs?.isGlobalShieldEnabled() ?: true

        if (command is RemoteCommand.Action && command.name == "NOOP_STATUS") {
            return PhoneRemoteServer.RemoteStatus(
                ok = true,
                screen = listener?.screenName ?: "Home",
                shields = listener?.shieldsEnabled ?: globalShield
            )
        }

        // Toggle global shields synchronously so the phone button updates immediately
        if (command is RemoteCommand.Action && command.name == "SHIELDS" && app != null) {
            val next = !app.browserPrefs.isGlobalShieldEnabled()
            app.browserPrefs.setGlobalShieldEnabled(next)
            val dispatchAction = { listener?.onRemoteCommand(command) }
            if (activity != null && !activity.isFinishing) {
                activity.runOnUiThread { dispatchAction() }
            } else {
                mainHandler.post { dispatchAction() }
            }
            return PhoneRemoteServer.RemoteStatus(
                ok = true,
                screen = listener?.screenName ?: "Home",
                shields = next
            )
        }

        if (listener != null && activity != null && !activity.isFinishing) {
            // Marshal all UI actions with runOnUiThread
            activity.runOnUiThread {
                listener.onRemoteCommand(command)
            }
        } else if (listener != null) {
            mainHandler.post { listener.onRemoteCommand(command) }
        }

        return PhoneRemoteServer.RemoteStatus(
            ok = true,
            screen = listener?.screenName ?: "Home",
            shields = listener?.shieldsEnabled ?: globalShield
        )
    }
}
