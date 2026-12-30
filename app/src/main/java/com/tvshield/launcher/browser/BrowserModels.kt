package com.tvshield.launcher.browser

import android.webkit.WebView

data class BookmarkItem(
    val title: String,
    val url: String
)

enum class UserAgentPreset(val label: String, val userAgent: String?) {
    DESKTOP_TV(
        "Desktop TV",
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    ),
    ANDROID_TV(
        "Android TV",
        "Mozilla/5.0 (Linux; Android 13; SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    ),
    MOBILE(
        "Mobile",
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    ),
    SYSTEM_DEFAULT(
        "System WebView",
        null
    );

    fun next(): UserAgentPreset {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }
}

class BrowserTab(
    val id: Long,
    val webView: WebView,
    var title: String = "New Tab",
    var url: String = "",
    var blockedCount: Int = 0
)
