package com.tvshield.launcher.browser

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class BrowserPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isGlobalShieldEnabled(): Boolean = prefs.getBoolean(KEY_GLOBAL_SHIELD, true)

    fun setGlobalShieldEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GLOBAL_SHIELD, enabled).apply()
    }

    fun isDomainShieldEnabled(domain: String): Boolean {
        val normalized = domain.lowercase(Locale.ROOT)
        val disabledSet = prefs.getStringSet(KEY_DISABLED_DOMAINS, emptySet()) ?: emptySet()
        return !disabledSet.contains(normalized)
    }

    fun setDomainShieldEnabled(domain: String, enabled: Boolean) {
        val normalized = domain.lowercase(Locale.ROOT)
        val current = HashSet(prefs.getStringSet(KEY_DISABLED_DOMAINS, emptySet()) ?: emptySet())
        if (enabled) {
            current.remove(normalized)
        } else {
            current.add(normalized)
        }
        prefs.edit().putStringSet(KEY_DISABLED_DOMAINS, current).apply()
    }

    fun getUserAgentPreset(): UserAgentPreset {
        val saved = prefs.getString(KEY_USER_AGENT, UserAgentPreset.DESKTOP_TV.name)
        return UserAgentPreset.entries.firstOrNull { it.name == saved } ?: UserAgentPreset.DESKTOP_TV
    }

    fun setUserAgentPreset(preset: UserAgentPreset) {
        prefs.edit().putString(KEY_USER_AGENT, preset.name).apply()
    }

    fun getBookmarks(): List<BookmarkItem> {
        val raw = prefs.getString(KEY_BOOKMARKS_JSON, null) ?: return defaultBookmarks()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").ifBlank { obj.optString("url") }
                    val url = obj.optString("url")
                    if (url.isNotBlank()) add(BookmarkItem(title, url))
                }
            }
        }.getOrElse { defaultBookmarks() }
    }

    fun saveBookmarks(items: List<BookmarkItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("title", item.title)
                    .put("url", item.url)
            )
        }
        prefs.edit().putString(KEY_BOOKMARKS_JSON, arr.toString()).apply()
    }

    fun isBookmarked(url: String): Boolean {
        return getBookmarks().any { it.url == url }
    }

    fun toggleBookmark(title: String, url: String): Boolean {
        val list = getBookmarks().toMutableList()
        val existingIdx = list.indexOfFirst { it.url == url }
        return if (existingIdx >= 0) {
            list.removeAt(existingIdx)
            saveBookmarks(list)
            false
        } else {
            list.add(0, BookmarkItem(title.ifBlank { url }, url))
            saveBookmarks(list)
            true
        }
    }

    fun removeBookmark(url: String) {
        saveBookmarks(getBookmarks().filterNot { it.url == url })
    }

    private fun defaultBookmarks(): List<BookmarkItem> = listOf(
        BookmarkItem("DuckDuckGo", "https://duckduckgo.com"),
        BookmarkItem("YouTube TV", "https://www.youtube.com/tv"),
        BookmarkItem("Wikipedia", "https://en.wikipedia.org"),
        BookmarkItem("Internet Archive", "https://archive.org")
    )

    companion object {
        private const val PREFS_NAME = "tv_shield_browser_prefs"
        private const val KEY_GLOBAL_SHIELD = "global_shield_enabled"
        private const val KEY_DISABLED_DOMAINS = "disabled_shield_domains"
        private const val KEY_BOOKMARKS_JSON = "bookmarks_json"
        private const val KEY_USER_AGENT = "user_agent_preset"
    }
}
