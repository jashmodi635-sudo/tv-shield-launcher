package com.tvshield.launcher.ui

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.Window
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.tvshield.launcher.R
import com.tvshield.launcher.TvShieldApp
import com.tvshield.launcher.browser.BrowserTab
import com.tvshield.launcher.databinding.DialogBrowserManagerBinding
import com.tvshield.launcher.databinding.DialogQrRemoteBinding
import com.tvshield.launcher.databinding.DialogSearchBinding
import com.tvshield.launcher.databinding.DialogSettingsBinding
import com.tvshield.launcher.remote.QrCodeGenerator

object TvDialogs {

    fun showQrRemoteDialog(context: Context) {
        val app = context.applicationContext as TvShieldApp
        app.remoteServerManager.ensureStarted()
        val url = app.remoteServerManager.getRemoteUrl()

        val binding = DialogQrRemoteBinding.inflate(LayoutInflater.from(context))
        val dialog = Dialog(context, R.style.Theme_TvShield_Dialog).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(binding.root)
        }

        binding.tvRemoteUrl.text = url
        val qrBitmap = QrCodeGenerator.generate(url, 512)
        if (qrBitmap != null) {
            binding.ivQrCode.setImageBitmap(qrBitmap)
        } else {
            binding.tvRemoteHint.text = "Unable to generate QR code. Open URL manually."
        }
        binding.btnCloseQr.setOnClickListener { dialog.dismiss() }
        dialog.show()
        binding.btnCloseQr.requestFocus()
    }

    fun showSearchDialog(
        context: Context,
        installedApps: List<AppInfo>,
        onLaunchApp: (AppInfo) -> Unit,
        onSearchWeb: (String) -> Unit
    ) {
        val binding = DialogSearchBinding.inflate(LayoutInflater.from(context))
        val dialog = Dialog(context, R.style.Theme_TvShield_Dialog).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(binding.root)
        }

        var filtered = installedApps
        val adapter = ArrayAdapter(
            context,
            android.R.layout.simple_list_item_1,
            filtered.map { it.label }.toMutableList()
        )
        binding.lvSearchResults.adapter = adapter

        binding.etSearchQuery.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                filtered = if (q.isEmpty()) {
                    installedApps
                } else {
                    installedApps.filter {
                        it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                    }
                }
                adapter.clear()
                adapter.addAll(filtered.map { it.label })
                adapter.notifyDataSetChanged()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        binding.lvSearchResults.setOnItemClickListener { _, _, position, _ ->
            filtered.getOrNull(position)?.let { app ->
                dialog.dismiss()
                onLaunchApp(app)
            }
        }

        val launchWeb = {
            val q = binding.etSearchQuery.text?.toString()?.trim().orEmpty()
            dialog.dismiss()
            onSearchWeb(q)
        }

        binding.btnSearchWeb.setOnClickListener { launchWeb() }
        binding.btnSearchCancel.setOnClickListener { dialog.dismiss() }
        binding.etSearchQuery.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_GO) {
                launchWeb()
                true
            } else {
                false
            }
        }

        dialog.show()
        binding.etSearchQuery.requestFocus()
    }

    fun showSettingsDialog(
        context: Context,
        onRefreshApps: () -> Unit,
        onClearBrowserData: () -> Unit,
        onStateChanged: () -> Unit
    ) {
        val app = context.applicationContext as TvShieldApp
        val binding = DialogSettingsBinding.inflate(LayoutInflater.from(context))
        val dialog = Dialog(context, R.style.Theme_TvShield_Dialog).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(binding.root)
        }

        fun updateShieldButton() {
            val enabled = app.browserPrefs.isGlobalShieldEnabled()
            binding.btnToggleGlobalShield.text =
                if (enabled) "Global Ad Shields: ON" else "Global Ad Shields: OFF"
            val color = if (enabled) R.color.shield_green else R.color.shield_red
            binding.btnToggleGlobalShield.setTextColor(ContextCompat.getColor(context, color))
            binding.tvSettingsStats.text =
                "Loaded ${app.adBlockEngine.domainCount} offline ad/tracker domains • Remote: ${app.remoteServerManager.getRemoteUrl()}"
        }

        updateShieldButton()

        binding.btnToggleGlobalShield.setOnClickListener {
            val next = !app.browserPrefs.isGlobalShieldEnabled()
            app.browserPrefs.setGlobalShieldEnabled(next)
            updateShieldButton()
            onStateChanged()
        }

        binding.btnSetDefaultHome.setOnClickListener {
            val opened = runCatching {
                context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            }.isSuccess
            if (!opened) {
                runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
        }

        binding.btnOpenSystemSettings.setOnClickListener {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }

        binding.btnRefreshApps.setOnClickListener {
            onRefreshApps()
            Toast.makeText(context, "Refreshing apps…", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        binding.btnClearBrowserData.setOnClickListener {
            onClearBrowserData()
            Toast.makeText(context, "Browser cache & cookies cleared", Toast.LENGTH_SHORT).show()
        }

        binding.btnCloseSettings.setOnClickListener { dialog.dismiss() }
        dialog.show()
        binding.btnToggleGlobalShield.requestFocus()
    }

    fun showBrowserManagerDialog(
        context: Context,
        currentUrl: String,
        currentTitle: String,
        currentDomain: String?,
        tabs: List<BrowserTab>,
        activeTabIndex: Int,
        cursorEnabled: Boolean,
        onToggleGlobalShield: () -> Unit,
        onToggleSiteShield: (String) -> Unit,
        onOpenUrl: (String) -> Unit,
        onNewTab: () -> Unit,
        onSelectTab: (Int) -> Unit,
        onCloseTab: (Int) -> Unit,
        onCycleUserAgent: () -> String,
        onToggleCursor: () -> Boolean,
        onClearAllData: () -> Unit
    ) {
        val app = context.applicationContext as TvShieldApp
        val prefs = app.browserPrefs
        val binding = DialogBrowserManagerBinding.inflate(LayoutInflater.from(context))
        val dialog = Dialog(context, R.style.Theme_TvShield_Dialog).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(binding.root)
        }

        fun refreshLabels() {
            val globalOn = prefs.isGlobalShieldEnabled()
            binding.btnMgrGlobalShield.text = if (globalOn) "Global: ON" else "Global: OFF"
            binding.btnMgrGlobalShield.setTextColor(
                ContextCompat.getColor(context, if (globalOn) R.color.shield_green else R.color.shield_red)
            )

            if (!currentDomain.isNullOrBlank()) {
                val siteOn = prefs.isDomainShieldEnabled(currentDomain)
                binding.tvManagerDomain.text = "Current site: $currentDomain"
                binding.btnMgrSiteShield.isEnabled = true
                binding.btnMgrSiteShield.text = if (siteOn) "This Site: ON" else "This Site: OFF"
                binding.btnMgrSiteShield.setTextColor(
                    ContextCompat.getColor(context, if (siteOn) R.color.shield_green else R.color.shield_red)
                )
            } else {
                binding.tvManagerDomain.text = "No active site domain"
                binding.btnMgrSiteShield.isEnabled = false
                binding.btnMgrSiteShield.text = "This Site: N/A"
            }

            val bookmarked = currentUrl.isNotBlank() && prefs.isBookmarked(currentUrl)
            binding.btnMgrBookmarkToggle.text = if (bookmarked) "Remove Bookmark" else "Add Bookmark"
            binding.btnMgrTabs.text = "Tabs (${tabs.size})"
            binding.btnMgrUserAgent.text = "User-Agent: ${prefs.getUserAgentPreset().label}"
            binding.btnMgrToggleCursor.text =
                if (cursorEnabled) "Virtual Mouse Cursor: ON" else "Virtual Mouse Cursor: OFF"
        }

        refreshLabels()

        binding.btnMgrGlobalShield.setOnClickListener {
            onToggleGlobalShield()
            refreshLabels()
        }

        binding.btnMgrSiteShield.setOnClickListener {
            if (!currentDomain.isNullOrBlank()) {
                onToggleSiteShield(currentDomain)
                refreshLabels()
            }
        }

        binding.btnMgrBookmarkToggle.setOnClickListener {
            if (currentUrl.isNotBlank()) {
                val added = prefs.toggleBookmark(currentTitle, currentUrl)
                Toast.makeText(
                    context,
                    if (added) "Bookmark saved" else "Bookmark removed",
                    Toast.LENGTH_SHORT
                ).show()
                refreshLabels()
            }
        }

        binding.btnMgrViewBookmarks.setOnClickListener {
            dialog.dismiss()
            showBookmarksListDialog(context, onOpenUrl)
        }

        binding.btnMgrNewTab.setOnClickListener {
            dialog.dismiss()
            onNewTab()
        }

        binding.btnMgrTabs.setOnClickListener {
            dialog.dismiss()
            showTabsDialog(context, tabs, activeTabIndex, onSelectTab, onCloseTab, onNewTab)
        }

        binding.btnMgrUserAgent.setOnClickListener {
            val label = onCycleUserAgent()
            binding.btnMgrUserAgent.text = "User-Agent: $label"
            Toast.makeText(context, "User-Agent set to $label", Toast.LENGTH_SHORT).show()
        }

        binding.btnMgrToggleCursor.setOnClickListener {
            val enabled = onToggleCursor()
            binding.btnMgrToggleCursor.text =
                if (enabled) "Virtual Mouse Cursor: ON" else "Virtual Mouse Cursor: OFF"
        }

        binding.btnMgrClearAll.setOnClickListener {
            onClearAllData()
            Toast.makeText(context, "Cache, cookies & history cleared", Toast.LENGTH_SHORT).show()
        }

        binding.btnMgrClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
        binding.btnMgrGlobalShield.requestFocus()
    }

    fun showBookmarksListDialog(context: Context, onOpenUrl: (String) -> Unit) {
        val prefs = (context.applicationContext as TvShieldApp).browserPrefs
        val bookmarks = prefs.getBookmarks()
        if (bookmarks.isEmpty()) {
            Toast.makeText(context, "No bookmarks yet", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = bookmarks.map { "${it.title}\n${it.url}" }.toTypedArray()
        AlertDialog.Builder(context, R.style.Theme_TvShield_Dialog)
            .setTitle("Bookmarks")
            .setItems(labels) { _, idx ->
                bookmarks.getOrNull(idx)?.let { onOpenUrl(it.url) }
            }
            .setNeutralButton("Delete First") { _, _ ->
                bookmarks.firstOrNull()?.let { prefs.removeBookmark(it.url) }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    fun showTabsDialog(
        context: Context,
        tabs: List<BrowserTab>,
        activeTabIndex: Int,
        onSelectTab: (Int) -> Unit,
        onCloseTab: (Int) -> Unit,
        onNewTab: () -> Unit
    ) {
        val labels = tabs.mapIndexed { idx, tab ->
            val marker = if (idx == activeTabIndex) "● " else "○ "
            val title = tab.title.ifBlank { tab.url.ifBlank { "New Tab" } }
            "$marker$title"
        }.toTypedArray()

        AlertDialog.Builder(context, R.style.Theme_TvShield_Dialog)
            .setTitle("Open Tabs (${tabs.size})")
            .setItems(labels) { _, idx -> onSelectTab(idx) }
            .setPositiveButton("New Tab") { _, _ -> onNewTab() }
            .setNeutralButton("Close Current") { _, _ -> onCloseTab(activeTabIndex) }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
