# TV Shield Launcher

Ad-free Google TV–style Android TV launcher with a built-in ad-blocking WebView browser and dual remote control (TV D-pad virtual mouse cursor + local Wi-Fi phone remote).

**100% local & offline-capable** — zero Firebase, zero analytics, zero cloud SDKs.

## Features

- **Minimalist Dark TV Home Screen (`MainActivity`)**
  - Top bar with live Clock, Search, Browser, Phone Remote QR, and Settings.
  - Horizontal `RecyclerView` of installed launchable apps (`LEANBACK_LAUNCHER` + `LAUNCHER`) with smooth D-pad focus zoom & border highlights.
  - Fullscreen landscape TV layout with 320×180 banner.
- **Built-In Ad-Free Browser (`BrowserActivity`)**
  - Offline `assets/hosts.txt` blocklist loaded asynchronously (`Dispatchers.IO`) into `ConcurrentHashMap.newKeySet<String>()`.
  - Blocks ad & tracker domains in `shouldInterceptRequest` (safely skips `data:`, `blob:`, `about:`).
  - Blocks pop-unders (`onCreateWindow` returns `false`) and forced `intent://` / `market://` redirects.
  - Injects safe cosmetic JS on `onPageFinished` to hide sticky/overlay ads and neutralize `window.open`.
  - Fullscreen HTML5 video playback (`onShowCustomView` / `onHideCustomView`), `MIXED_CONTENT_COMPATIBILITY_MODE`, JS & DOM storage enabled, autoplay allowed.
  - **Browser Manager** menu: clear cache/cookies/history, global & per-domain Shields toggles, JSON bookmarks in `SharedPreferences`, multi-tab switcher, User-Agent presets, and virtual cursor toggle.
- **Dual Remote Control**
  - **Standard TV Remote:** Smooth virtual mouse cursor overlay moved with D-pad arrows (auto-scroll at top/bottom 10%), OK/ENTER dispatches real `MotionEvent` taps, long-press BACK or MENU toggles the toolbar, short-press BACK exits fullscreen → `goBack()` → exits browser.
  - **Phone Remote (Local Wi-Fi):** Embedded `NanoHTTPD` (`2.3.1`) server on port `8080` (fallback `8081`) + local ZXing Core QR code pointing to `http://<local-ip>:<port>`. Single-file dark mobile HTML/JS controller with trackpad, scroll strip, D-pad, OK/Back/Home/Menu, text/URL input bar, and Play/Pause/Reload/Shields/Cursor buttons. All UI actions are marshaled with `runOnUiThread`.

## Cloud Build (GitHub Actions)

Every push to `main` (or manual `workflow_dispatch`) compiles the APK automatically using `.github/workflows/build-apk.yml`.

To download on your phone:
1. Open the **Actions** tab on GitHub.
2. Tap the latest green **Build Debug APK** run.
3. Scroll to **Artifacts** and download **app-debug.apk**.

## Local Build

```bash
chmod +x ./gradlew
./gradlew assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`
