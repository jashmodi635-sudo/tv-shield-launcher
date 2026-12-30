package com.tvshield.launcher

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.tvshield.launcher.browser.BrowserTab
import com.tvshield.launcher.browser.VirtualCursorView
import com.tvshield.launcher.databinding.ActivityBrowserBinding
import com.tvshield.launcher.remote.RemoteCommand
import com.tvshield.launcher.remote.RemoteCommandListener
import com.tvshield.launcher.ui.TvDialogs
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicLong

class BrowserActivity : AppCompatActivity(), RemoteCommandListener {

    private lateinit var binding: ActivityBrowserBinding
    private val tabs = mutableListOf<BrowserTab>()
    private var activeTabIndex = 0
    private val nextTabId = AtomicLong(1L)

    private var customFullscreenView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private var cursorModeEnabled = true
    private var toolbarVisible = true
    private var backLongPressHandled = false
    private val hintHandler = Handler(Looper.getMainLooper())
    private val hideHintRunnable = Runnable { binding.tvBrowserHint.visibility = View.GONE }

    private val tvApp: TvShieldApp
        get() = application as TvShieldApp

    override val screenName: String
        get() = "Browser"

    override val shieldsEnabled: Boolean
        get() = tvApp.adBlockEngine.isShieldEnabledForPage(activeTab?.url)

    private val activeTab: BrowserTab?
        get() = tabs.getOrNull(activeTabIndex)

    private val activeWebView: WebView?
        get() = activeTab?.webView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBrowserBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyImmersiveMode()
        setupBackHandling()
        setupToolbar()

        val initialTarget = resolveInitialUrl(intent) ?: getString(R.string.default_home_url)
        createNewTab(initialTarget, switchToTab = true)
        showHint("Cursor ON • Long-press BACK or MENU for toolbar")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val url = resolveInitialUrl(intent, fallback = null)
        if (!url.isNullOrBlank()) {
            loadInputInActiveTab(url)
        }
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
        tvApp.remoteServerManager.attach(this, this)
        activeWebView?.onResume()
        activeWebView?.resumeTimers()
        updateToolbarUi()
    }

    override fun onPause() {
        activeWebView?.onPause()
        tvApp.remoteServerManager.detach(this)
        super.onPause()
    }

    override fun onDestroy() {
        hintHandler.removeCallbacksAndMessages(null)
        exitFullscreenVideo()
        tabs.forEach { tab ->
            detachAndDestroyWebView(tab.webView)
        }
        tabs.clear()
        super.onDestroy()
    }

    private fun detachAndDestroyWebView(webView: WebView) {
        runCatching {
            webView.stopLoading()
            webView.webChromeClient = null
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.clearHistory()
            webView.removeAllViews()
            webView.destroy()
        }
    }

    private fun applyImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, binding.browserRoot)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleShortBack()
            }
        })
    }

    private fun handleShortBack() {
        if (customFullscreenView != null) {
            exitFullscreenVideo()
            return
        }
        val wv = activeWebView
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            finish()
        }
    }

    private fun setupToolbar() {
        binding.btnNavBack.setOnClickListener {
            activeWebView?.let { if (it.canGoBack()) it.goBack() }
        }
        binding.btnNavForward.setOnClickListener {
            activeWebView?.let { if (it.canGoForward()) it.goForward() }
        }
        binding.btnNavReload.setOnClickListener {
            activeWebView?.reload()
        }
        binding.etUrlBar.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                loadInputInActiveTab(binding.etUrlBar.text?.toString().orEmpty())
                binding.webViewContainer.requestFocus()
                true
            } else {
                false
            }
        }
        binding.btnShieldToggle.setOnClickListener {
            val host = tvApp.adBlockEngine.extractHost(activeTab?.url)
            if (!host.isNullOrBlank() && tvApp.browserPrefs.isGlobalShieldEnabled()) {
                val next = !tvApp.browserPrefs.isDomainShieldEnabled(host)
                tvApp.browserPrefs.setDomainShieldEnabled(host, next)
                showHint("Shields ${if (next) "ON" else "OFF"} for $host")
            } else {
                val next = !tvApp.browserPrefs.isGlobalShieldEnabled()
                tvApp.browserPrefs.setGlobalShieldEnabled(next)
                showHint("Global Shields ${if (next) "ON" else "OFF"}")
            }
            updateToolbarUi()
            activeWebView?.reload()
        }
        binding.btnCursorToggle.setOnClickListener {
            toggleCursorMode()
        }
        binding.btnTabs.setOnClickListener {
            TvDialogs.showTabsDialog(
                context = this,
                tabs = tabs,
                activeTabIndex = activeTabIndex,
                onSelectTab = ::switchToTab,
                onCloseTab = ::closeTab,
                onNewTab = { createNewTab(getString(R.string.default_home_url), true) }
            )
        }
        binding.btnRemoteQrBrowser.setOnClickListener {
            TvDialogs.showQrRemoteDialog(this)
        }
        binding.btnBrowserMenu.setOnClickListener {
            openBrowserManager()
        }
        binding.btnGoHome.setOnClickListener {
            finish()
        }
    }

    private fun openBrowserManager() {
        val tab = activeTab
        val domain = tvApp.adBlockEngine.extractHost(tab?.url)
        TvDialogs.showBrowserManagerDialog(
            context = this,
            currentUrl = tab?.url.orEmpty(),
            currentTitle = tab?.title.orEmpty(),
            currentDomain = domain,
            tabs = tabs,
            activeTabIndex = activeTabIndex,
            cursorEnabled = cursorModeEnabled,
            onToggleGlobalShield = {
                val next = !tvApp.browserPrefs.isGlobalShieldEnabled()
                tvApp.browserPrefs.setGlobalShieldEnabled(next)
                updateToolbarUi()
                activeWebView?.reload()
            },
            onToggleSiteShield = { host ->
                val next = !tvApp.browserPrefs.isDomainShieldEnabled(host)
                tvApp.browserPrefs.setDomainShieldEnabled(host, next)
                updateToolbarUi()
                activeWebView?.reload()
            },
            onOpenUrl = { url -> loadInputInActiveTab(url) },
            onNewTab = { createNewTab(getString(R.string.default_home_url), true) },
            onSelectTab = ::switchToTab,
            onCloseTab = ::closeTab,
            onCycleUserAgent = {
                val nextPreset = tvApp.browserPrefs.getUserAgentPreset().next()
                tvApp.browserPrefs.setUserAgentPreset(nextPreset)
                tabs.forEach { applyUserAgent(it.webView) }
                activeWebView?.reload()
                nextPreset.label
            },
            onToggleCursor = {
                toggleCursorMode()
                cursorModeEnabled
            },
            onClearAllData = ::clearAllBrowserData
        )
    }

    private fun toggleCursorMode() {
        cursorModeEnabled = !cursorModeEnabled
        binding.virtualCursor.cursorVisible = cursorModeEnabled
        showHint(if (cursorModeEnabled) "Virtual mouse cursor ON" else "Virtual mouse cursor OFF")
    }

    private fun toggleToolbar() {
        toolbarVisible = !toolbarVisible
        binding.browserToolbar.visibility = if (toolbarVisible) View.VISIBLE else View.GONE
        if (toolbarVisible) {
            binding.etUrlBar.requestFocus()
        } else {
            activeWebView?.requestFocus()
        }
    }

    private fun resolveInitialUrl(intent: Intent?, fallback: String? = getString(R.string.default_home_url)): String? {
        val fromExtra = intent?.getStringExtra(EXTRA_INITIAL_URL)?.trim()
        if (!fromExtra.isNullOrBlank()) return normalizeUrlOrQuery(fromExtra)
        val fromData = intent?.dataString?.trim()
        if (!fromData.isNullOrBlank()) return normalizeUrlOrQuery(fromData)
        return fallback
    }

    private fun normalizeUrlOrQuery(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            return trimmed
        }
        val looksLikeDomain = !trimmed.contains(' ') && trimmed.contains('.')
        return if (looksLikeDomain) {
            "https://$trimmed"
        } else {
            "https://duckduckgo.com/?q=${URLEncoder.encode(trimmed, "UTF-8")}"
        }
    }

    private fun loadInputInActiveTab(raw: String) {
        if (raw.isBlank()) return
        val normalized = normalizeUrlOrQuery(raw)
        activeTab?.blockedCount = 0
        activeWebView?.loadUrl(normalized)
        binding.etUrlBar.setText(normalized)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebViewSettings(webView: WebView) {
        webView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        webView.setBackgroundColor(0xFF000000.toInt())
        webView.isFocusable = true
        webView.isFocusableInTouchMode = true

        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true)
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        applyUserAgent(webView)
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
    }

    private fun applyUserAgent(webView: WebView) {
        val preset = tvApp.browserPrefs.getUserAgentPreset()
        if (preset.userAgent != null) {
            webView.settings.userAgentString = preset.userAgent
        } else {
            webView.settings.userAgentString = WebSettings.getDefaultUserAgent(this)
        }
    }

    private fun exitFullscreenVideo() {
        val view = customFullscreenView ?: return
        binding.fullscreenContainer.removeView(view)
        binding.fullscreenContainer.visibility = View.GONE
        customFullscreenView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        binding.browserToolbar.visibility = if (toolbarVisible) View.VISIBLE else View.GONE
        applyImmersiveMode()
    }

    private fun createNewTab(url: String, switchToTab: Boolean) {
        val id = nextTabId.getAndIncrement()
        val webView = WebView(this)
        configureWebViewSettings(webView)
        val tab = BrowserTab(id = id, webView = webView, url = url)
        bindTabClients(tab)
        tabs.add(tab)
        webView.loadUrl(url)

        if (switchToTab) {
            switchToTab(tabs.lastIndex)
        } else {
            updateToolbarUi()
        }
    }

    private fun bindTabClients(tab: BrowserTab) {
        val webView = tab.webView
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString()
                if (tvApp.adBlockEngine.shouldSkipScheme(reqUrl)) {
                    return super.shouldInterceptRequest(view, request)
                }
                val pageUrl = tab.url.ifBlank { reqUrl }
                if (tvApp.adBlockEngine.isBlockedRequest(reqUrl, pageUrl)) {
                    tab.blockedCount++
                    if (tab === activeTab) {
                        runOnUiThread {
                            binding.tvBlockedCount.text = tab.blockedCount.toString()
                        }
                    }
                    return tvApp.adBlockEngine.emptyBlockedResponse()
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()
                return when (scheme) {
                    "http", "https", "about", "data", "blob" -> false
                    "intent", "market" -> {
                        runOnUiThread { showHint("Blocked forced $scheme:// redirect") }
                        true
                    }
                    else -> true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                tab.url = url.orEmpty()
                tab.blockedCount = 0
                if (tab === activeTab) updateToolbarUi()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                tab.url = url.orEmpty()
                tab.title = view?.title.orEmpty().ifBlank { url.orEmpty() }
                if (view != null && tvApp.adBlockEngine.isShieldEnabledForPage(url)) {
                    view.evaluateJavascript(tvApp.adBlockEngine.cosmeticFilterScript(), null)
                }
                if (tab === activeTab) updateToolbarUi()
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean = false

            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (tab === activeTab) {
                    binding.progressBar.progress = newProgress
                    binding.progressBar.visibility =
                        if (newProgress in 1..99) View.VISIBLE else View.GONE
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                tab.title = title.orEmpty()
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null || customFullscreenView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customFullscreenView = view
                customViewCallback = callback
                binding.browserToolbar.visibility = View.GONE
                binding.fullscreenContainer.visibility = View.VISIBLE
                binding.fullscreenContainer.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                applyImmersiveMode()
            }

            override fun onHideCustomView() {
                exitFullscreenVideo()
            }
        }
    }

    private fun switchToTab(index: Int) {
        if (index !in tabs.indices) return
        activeWebView?.onPause()
        activeTabIndex = index
        val target = tabs[index].webView
        binding.webViewContainer.removeAllViews()
        (target.parent as? ViewGroup)?.removeView(target)
        binding.webViewContainer.addView(target)
        target.onResume()
        target.requestFocus()
        updateToolbarUi()
    }

    private fun closeTab(index: Int) {
        if (tabs.size <= 1) {
            tabs.firstOrNull()?.webView?.loadUrl(getString(R.string.default_home_url))
            return
        }
        val removed = tabs.removeAt(index)
        detachAndDestroyWebView(removed.webView)
        val newIndex = index.coerceAtMost(tabs.lastIndex)
        activeTabIndex = newIndex
        switchToTab(newIndex)
    }

    private fun clearAllBrowserData() {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        tabs.forEach {
            it.webView.clearCache(true)
            it.webView.clearHistory()
            it.blockedCount = 0
        }
        updateToolbarUi()
    }

    private fun updateToolbarUi() {
        val tab = activeTab
        if (!binding.etUrlBar.hasFocus() && tab != null) {
            binding.etUrlBar.setText(tab.url)
        }
        binding.tvTabCount.text = tabs.size.toString()
        val shielded = tvApp.adBlockEngine.isShieldEnabledForPage(tab?.url)
        binding.ivShieldIcon.setImageResource(
            if (shielded) R.drawable.ic_shield else R.drawable.ic_shield_off
        )
        binding.tvBlockedCount.text = (tab?.blockedCount ?: 0).toString()
        binding.tvBlockedCount.setTextColor(
            ContextCompat.getColor(this, if (shielded) R.color.shield_green else R.color.shield_red)
        )
    }

    private fun showHint(message: String) {
        binding.tvBrowserHint.text = message
        binding.tvBrowserHint.visibility = View.VISIBLE
        hintHandler.removeCallbacks(hideHintRunnable)
        hintHandler.postDelayed(hideHintRunnable, 2200L)
    }

    private fun dispatchVirtualTapAtCursor() {
        val cursorX = binding.virtualCursor.cursorX
        val cursorY = binding.virtualCursor.cursorY
        binding.virtualCursor.triggerClickRipple()

        val webView = activeWebView ?: return
        val wvLoc = IntArray(2)
        val curLoc = IntArray(2)
        webView.getLocationOnScreen(wvLoc)
        binding.virtualCursor.getLocationOnScreen(curLoc)

        val localX = (cursorX + curLoc[0] - wvLoc[0]).coerceIn(0f, webView.width.toFloat())
        val localY = (cursorY + curLoc[1] - wvLoc[1]).coerceIn(0f, webView.height.toFloat())

        // If cursor is over the toolbar area, dispatch to root view; otherwise directly to WebView
        val targetView: View = if (localY < 0f && toolbarVisible) binding.browserRoot else webView
        val dispatchX = if (targetView === binding.browserRoot) cursorX else localX
        val dispatchY = if (targetView === binding.browserRoot) cursorY else localY

        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, dispatchX, dispatchY, 0)
        val up = MotionEvent.obtain(downTime, downTime + 45L, MotionEvent.ACTION_UP, dispatchX, dispatchY, 0)
        targetView.dispatchTouchEvent(down)
        targetView.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    private fun moveVirtualCursor(dx: Float, dy: Float) {
        val edge = binding.virtualCursor.moveBy(dx, dy)
        val webView = activeWebView ?: return
        when (edge) {
            VirtualCursorView.EdgeScrollZone.TOP -> webView.scrollBy(0, -48)
            VirtualCursorView.EdgeScrollZone.BOTTOM -> webView.scrollBy(0, 48)
            VirtualCursorView.EdgeScrollZone.NONE -> Unit
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode

        // Long-press BACK toggles toolbar; short-press BACK exits fullscreen -> goBack -> exit
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (event.repeatCount == 0) {
                    backLongPressHandled = false
                    event.startTracking()
                } else if (!backLongPressHandled && event.isLongPress) {
                    backLongPressHandled = true
                    toggleToolbar()
                    showHint(if (toolbarVisible) "Toolbar shown" else "Toolbar hidden")
                    return true
                }
                return true
            } else if (event.action == KeyEvent.ACTION_UP) {
                if (!backLongPressHandled && !event.isCanceled) {
                    handleShortBack()
                }
                backLongPressHandled = false
                return true
            }
        }

        if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_MENU) {
            toggleToolbar()
            return true
        }

        // Virtual mouse cursor mode when user isn't typing in URL bar or navigating toolbar buttons
        val focusInToolbar = binding.browserToolbar.hasFocus()
        if (cursorModeEnabled && customFullscreenView == null && !focusInToolbar) {
            val accel = (1 + (event.repeatCount / 6).coerceAtMost(3)) * 22f
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        moveVirtualCursor(0f, -accel)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        moveVirtualCursor(0f, accel)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        moveVirtualCursor(-accel, 0f)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        moveVirtualCursor(accel, 0f)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        dispatchVirtualTapAtCursor()
                        return true
                    }
                }
            }
        }

        return super.dispatchKeyEvent(event)
    }

    override fun onRemoteCommand(command: RemoteCommand) {
        when (command) {
            is RemoteCommand.CursorMove -> {
                if (!cursorModeEnabled) {
                    cursorModeEnabled = true
                    binding.virtualCursor.cursorVisible = true
                }
                moveVirtualCursor(command.dx, command.dy)
            }
            RemoteCommand.CursorClick -> dispatchVirtualTapAtCursor()
            is RemoteCommand.Scroll -> {
                activeWebView?.scrollBy(0, command.dy)
            }
            is RemoteCommand.TextInput -> {
                loadInputInActiveTab(command.value)
            }
            is RemoteCommand.Key -> {
                when (command.code) {
                    "UP" -> moveVirtualCursor(0f, -28f)
                    "DOWN" -> moveVirtualCursor(0f, 28f)
                    "LEFT" -> moveVirtualCursor(-28f, 0f)
                    "RIGHT" -> moveVirtualCursor(28f, 0f)
                    "OK", "ENTER" -> dispatchVirtualTapAtCursor()
                    "BACK" -> handleShortBack()
                    "HOME" -> finish()
                    "MENU" -> openBrowserManager()
                }
            }
            is RemoteCommand.Action -> {
                when (command.name) {
                    "PLAY_PAUSE" -> {
                        activeWebView?.evaluateJavascript(
                            "(function(){const v=document.querySelector('video,audio');if(v){v.paused?v.play():v.pause();}})();",
                            null
                        )
                    }
                    "RELOAD" -> activeWebView?.reload()
                    "SHIELDS" -> {
                        updateToolbarUi()
                        activeWebView?.reload()
                    }
                    "CURSOR" -> toggleCursorMode()
                    "BROWSER" -> toggleToolbar()
                }
            }
        }
    }

    companion object {
        const val EXTRA_INITIAL_URL = "extra_initial_url"
    }
}
