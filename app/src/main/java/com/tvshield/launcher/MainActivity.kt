package com.tvshield.launcher

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.tvshield.launcher.databinding.ActivityMainBinding
import com.tvshield.launcher.remote.RemoteCommand
import com.tvshield.launcher.remote.RemoteCommandListener
import com.tvshield.launcher.ui.AppCardAdapter
import com.tvshield.launcher.ui.AppInfo
import com.tvshield.launcher.ui.AppLoader
import com.tvshield.launcher.ui.TvDialogs
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity(), RemoteCommandListener {

    private lateinit var binding: ActivityMainBinding
    private lateinit var appAdapter: AppCardAdapter
    private var installedApps: List<AppInfo> = emptyList()

    private val tvApp: TvShieldApp
        get() = application as TvShieldApp

    override val screenName: String
        get() = "Home"

    override val shieldsEnabled: Boolean
        get() = tvApp.browserPrefs.isGlobalShieldEnabled()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyImmersiveMode()
        setupBackHandling()
        setupTopBar()
        setupAppsRow()
        refreshStatusMeta()
        loadApps()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
        tvApp.remoteServerManager.attach(this, this)
        refreshStatusMeta()
    }

    override fun onPause() {
        tvApp.remoteServerManager.detach(this)
        super.onPause()
    }

    private fun applyImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, binding.root)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun setupBackHandling() {
        // Launcher root stays on home screen when BACK is pressed
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.rvApps.adapter?.itemCount ?: 0 > 0) {
                    binding.rvApps.requestFocus()
                }
            }
        })
    }

    private fun setupTopBar() {
        binding.btnSearch.setOnClickListener {
            TvDialogs.showSearchDialog(
                context = this,
                installedApps = installedApps,
                onLaunchApp = ::launchApp,
                onSearchWeb = ::openBrowserWithInput
            )
        }

        binding.btnBrowser.setOnClickListener {
            openBrowserWithInput(null)
        }

        binding.btnRemoteQr.setOnClickListener {
            TvDialogs.showQrRemoteDialog(this)
        }

        binding.btnSettings.setOnClickListener {
            TvDialogs.showSettingsDialog(
                context = this,
                onRefreshApps = ::loadApps,
                onClearBrowserData = ::clearBrowserData,
                onStateChanged = ::refreshStatusMeta
            )
        }
    }

    private fun setupAppsRow() {
        appAdapter = AppCardAdapter(
            onAppClick = ::launchApp,
            onAppFocused = { app ->
                binding.tvHeroTitle.text = app.label
                binding.tvHeroSubtitle.text = app.packageName
            }
        )
        binding.rvApps.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.rvApps.adapter = appAdapter
    }

    private fun loadApps() {
        lifecycleScope.launch {
            val apps = AppLoader.loadLaunchableApps(this@MainActivity)
            installedApps = apps
            appAdapter.submitList(apps)
            binding.tvAppCount.text = apps.size.toString()
            binding.tvEmptyApps.visibility = if (apps.isEmpty()) View.VISIBLE else View.GONE
            if (apps.isNotEmpty()) {
                binding.rvApps.post {
                    binding.rvApps.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
                }
            }
            refreshStatusMeta()
        }
    }

    private fun launchApp(app: AppInfo) {
        val intent = AppLoader.getLaunchIntent(this, app.packageName)
        if (intent == null) {
            Toast.makeText(this, "Cannot launch ${app.label}", Toast.LENGTH_SHORT).show()
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
            .onFailure {
                Toast.makeText(this, "Failed to open ${app.label}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun openBrowserWithInput(input: String?) {
        val intent = Intent(this, BrowserActivity::class.java)
        if (!input.isNullOrBlank()) {
            intent.putExtra(BrowserActivity.EXTRA_INITIAL_URL, input)
        }
        startActivity(intent)
    }

    private fun clearBrowserData() {
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            WebView(this).apply {
                clearCache(true)
                clearHistory()
                destroy()
            }
        }
    }

    private fun refreshStatusMeta() {
        val shieldState = if (tvApp.browserPrefs.isGlobalShieldEnabled()) "Shields ON" else "Shields OFF"
        val domains = tvApp.adBlockEngine.domainCount
        val remoteUrl = tvApp.remoteServerManager.getRemoteUrl()
        binding.tvStatusMeta.text = "$shieldState  •  $domains rules  •  Remote: $remoteUrl"
    }

    override fun onRemoteCommand(command: RemoteCommand) {
        when (command) {
            is RemoteCommand.Key -> {
                val keyCode = when (command.code) {
                    "UP" -> KeyEvent.KEYCODE_DPAD_UP
                    "DOWN" -> KeyEvent.KEYCODE_DPAD_DOWN
                    "LEFT" -> KeyEvent.KEYCODE_DPAD_LEFT
                    "RIGHT" -> KeyEvent.KEYCODE_DPAD_RIGHT
                    "OK", "ENTER" -> KeyEvent.KEYCODE_DPAD_CENTER
                    "BACK" -> KeyEvent.KEYCODE_BACK
                    "HOME" -> KeyEvent.KEYCODE_HOME
                    "MENU" -> KeyEvent.KEYCODE_MENU
                    else -> null
                }
                if (keyCode == KeyEvent.KEYCODE_HOME) {
                    refreshStatusMeta()
                } else if (keyCode == KeyEvent.KEYCODE_MENU) {
                    binding.btnSettings.performClick()
                } else if (keyCode != null) {
                    dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                    dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
                }
            }
            is RemoteCommand.TextInput -> openBrowserWithInput(command.value)
            is RemoteCommand.Action -> {
                when (command.name) {
                    "BROWSER" -> openBrowserWithInput(null)
                    "SHIELDS" -> refreshStatusMeta()
                    "RELOAD" -> loadApps()
                }
            }
            is RemoteCommand.CursorMove,
            RemoteCommand.CursorClick,
            is RemoteCommand.Scroll -> Unit
        }
    }
}
