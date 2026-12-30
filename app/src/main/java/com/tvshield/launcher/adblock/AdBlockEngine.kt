package com.tvshield.launcher.adblock

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import com.tvshield.launcher.browser.BrowserPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class AdBlockEngine(
    private val context: Context,
    private val prefs: BrowserPrefs
) {
    private val blockedHosts: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val loaded = AtomicBoolean(false)

    val domainCount: Int
        get() = blockedHosts.size

    suspend fun loadHostsAsync() = withContext(Dispatchers.IO) {
        if (loaded.get()) return@withContext
        val parsed = HashSet<String>(512)
        runCatching {
            context.assets.open("hosts.txt").bufferedReader().useLines { lines ->
                lines.forEach { rawLine ->
                    val cleaned = rawLine
                        .substringBefore('#')
                        .trim()
                        .lowercase(Locale.ROOT)
                    if (cleaned.isEmpty()) return@forEach

                    val parts = cleaned.split(Regex("\\s+"))
                    val domain = if (parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1")) {
                        parts[1]
                    } else {
                        parts[0]
                    }
                    if (domain.contains('.') && !domain.equals("localhost", ignoreCase = true)) {
                        parsed.add(domain)
                    }
                }
            }
        }
        blockedHosts.addAll(parsed)
        loaded.set(true)
    }

    fun shouldSkipScheme(url: String?): Boolean {
        if (url.isNullOrBlank()) return true
        val lower = url.lowercase(Locale.ROOT)
        return lower.startsWith("data:") ||
            lower.startsWith("blob:") ||
            lower.startsWith("about:") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("file:")
    }

    fun isShieldEnabledForPage(pageUrl: String?): Boolean {
        if (!prefs.isGlobalShieldEnabled()) return false
        val host = extractHost(pageUrl) ?: return true
        return prefs.isDomainShieldEnabled(host)
    }

    fun isBlockedRequest(requestUrl: String?, pageUrl: String?): Boolean {
        if (shouldSkipScheme(requestUrl)) return false
        if (!isShieldEnabledForPage(pageUrl)) return false
        val host = extractHost(requestUrl) ?: return false
        return matchesBlocklist(host)
    }

    private fun matchesBlocklist(rawHost: String): Boolean {
        var host = rawHost.lowercase(Locale.ROOT).trimEnd('.')
        if (host.startsWith("www.")) host = host.removePrefix("www.")

        var current = host
        while (true) {
            if (blockedHosts.contains(current)) return true
            val dot = current.indexOf('.')
            if (dot == -1 || dot == current.lastIndexOf('.')) return false
            current = current.substring(dot + 1)
        }
    }

    fun emptyBlockedResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            204,
            "No Content",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(ByteArray(0))
        )
    }

    fun extractHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return runCatching { Uri.parse(url).host?.lowercase(Locale.ROOT) }.getOrNull()
    }

    fun cosmeticFilterScript(): String = COSMETIC_AND_POPUP_JS

    companion object {
        private val COSMETIC_AND_POPUP_JS = """
            (function() {
              try {
                // Neutralize pop-under / unwanted window.open calls
                const blockedOpen = function() { return null; };
                Object.defineProperty(window, 'open', {
                  configurable: true,
                  writable: true,
                  value: blockedOpen
                });

                // Inject safe CSS rules to hide common banner, sticky & overlay ads
                const styleId = '__tv_shield_cosmetic__';
                if (!document.getElementById(styleId)) {
                  const style = document.createElement('style');
                  style.id = styleId;
                  style.textContent = `
                    ins.adsbygoogle,
                    iframe[src*="doubleclick"],
                    iframe[src*="googlesyndication"],
                    iframe[id^="google_ads"],
                    div[id^="google_ads_"],
                    div[id^="div-gpt-ad"],
                    [class*="ad-banner"],
                    [class*="ad_banner"],
                    [class*="ad-overlay"],
                    [class*="sticky-ad"],
                    [class*="sticky_ad"],
                    [class*="bottom-ad"],
                    [class*="popup-ad"],
                    [class*="taboola"],
                    [class*="outbrain"],
                    [data-ad-slot],
                    [data-google-query-id] {
                      display: none !important;
                      visibility: hidden !important;
                      height: 0 !important;
                      min-height: 0 !important;
                      pointer-events: none !important;
                    }
                  `;
                  (document.head || document.documentElement).appendChild(style);
                }

                // Remove obvious fixed full-screen ad backdrop overlays without breaking video players
                const vh = window.innerHeight || 0;
                const vw = window.innerWidth || 0;
                if (vw > 0 && vh > 0) {
                  const nodes = document.querySelectorAll('div[style*="z-index"], aside[style*="z-index"]');
                  for (let i = 0; i < nodes.length && i < 60; i++) {
                    const el = nodes[i];
                    if (el.querySelector('video, input, form, [role="dialog"]')) continue;
                    const cs = window.getComputedStyle(el);
                    if (cs.position === 'fixed' || cs.position === 'sticky') {
                      const z = parseInt(cs.zIndex, 10) || 0;
                      const rect = el.getBoundingClientRect();
                      const looksLikeAd = /ad|promo|banner|popunder|interstitial/i.test((el.id + ' ' + el.className));
                      if (looksLikeAd && z >= 999 && rect.width > vw * 0.25 && rect.height > 40) {
                        el.style.setProperty('display', 'none', 'important');
                      }
                    }
                  }
                }
              } catch (e) {}
            })();
        """.trimIndent()
    }
}
