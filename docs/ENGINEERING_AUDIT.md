# Engineering Audit — EVO Browser (Pre-Obsidian)

**Date:** 2026-12-12  
**Branch:** `arena/54ff45d7-secret`  
**Base commit:** `51638992487ccdf9bf20060a0300f42bcd03d30c`  
**Auditor:** Agent (Arena) — Directive 02

---

## 1. Engine & Architecture

| Area | Finding |
|------|---------|
| **Engine** | Android WebView (Chromium) via `androidx.webkit:webkit:1.11.0`. No GeckoView / Chromium fork. |
| **Language** | Kotlin 1.9.24, JVM 17, compileSdk 34, minSdk 26 |
| **UI** | XML Views + ViewBinding, Material 3, BlurView (Dimezis), custom glass helpers |
| **Data** | Room 2.6.1 (Bookmarks, History, Downloads), SharedPreferences via `PrefsManager` (1939 LOC), `TabSessionStore` JSON + WebView state files |
| **Background** | WorkManager 2.9.1 (`DownloadWorker`, `AdBlockUpdateWorker`), foreground services (media, downloads) |
| **Security** | EncryptedSharedPreferences (`security-crypto`), Biometric, `PasswordVault` |
| **Custom Tabs** | `EvoCustomTabsService`, `CustomTabActivity`, `ExternalLinkDispatcherActivity` |
| **Media** | `MediaPlaybackService`, `MediaSession`, background audio, PiP hooks |
| **Network** | `SecureDnsEngine` (RFC 8484 DoH + loopback proxy via `ProxyController`), `AdBlockEngine` (1127 LOC) |
| **Downloads** | `FastDownloadEngine` (2019 LOC, multi-connection), `EvoDownloadHandler`, `DownloadWorker` |

**Total:** 52,710 LOC across ~95 Kotlin files. `BrowserActivity.kt` alone is **18,651 LOC** — monolith risk.

**CI:** `.github/workflows/build-apk.yml` — JDK 17, Gradle 8.7, `testDebugUnitTest` + `assembleDebug`, publishes GitHub Release APK. Already configured ✅

**Tests:** 4 unit test files (`TabCloseHelperTest`, media tests). No UI tests.

---

## 2. Feature Map (Phase I scope)

### Browser Core
| Feature | Status | Evidence |
|---------|--------|----------|
| Multi-tab | ✅ Implemented | `BrowserTab`, tab strip, ViewPager2 |
| Session restoration | ✅ Implemented | `TabSessionStore` (JSON + WebView state, MAX 20 tabs) |
| Crash recovery | ✅ Implemented (M3) | `WebViewClient.onRenderProcessGone` in `BrowserActivity` + `CustomTabActivity`: dead WebView destroyed, tab/URL/state preserved, active tab rebuilt via `ensureTabWebView` (commit `6320f37`) |
| Lazy tab loading | ✅ Verified | `ensureTabWebView` creates the WebView on demand and restores state/URL on switch |
| Background suspension | ✅ Verified | `syncWebViewRendererPriorities`: background tabs → `RENDERER_PRIORITY_BOUND` + waive-when-not-visible; active/media → `IMPORTANT` |
| Memory pressure | ✅ Implemented (M3) | `onTrimMemory` flushes session at `UI_HIDDEN`+ and drops regenerable thumbnails at `RUNNING_CRITICAL`+; `onLowMemory` same (commit `6320f37`) |
| Recently closed + undo | ✅ Verified | `PendingClosedTab` + undo banner with expiry (`finalizePendingClosedTab`) |
| Process-death recovery | ✅ Implemented | `persistTabsNow()` in `onStop` + early flush in `onTrimMemory`; `TabSessionStore` restore in `onCreate` |
| Permissions | ✅ Implemented | WebView permission handling in `BrowserActivity` |
| Navigation reliability | ✅ Implemented | Back/forward, pull-to-refresh, find-in-page |

### EVO Shield
| Feature | Status | Evidence |
|---------|--------|----------|
| Ad/tracker blocking | ✅ Implemented | `AdBlockEngine` (EasyList + EasyPrivacy + Via filters), ServiceWorker intercept |
| HTTPS-only | ✅ Verified (M4) | 3-layer enforcement: `shouldInterceptRequest` blocks `http://` subresources, `shouldOverrideUrlLoading` upgrades main frame + one-time `promptAllowInsecureHttpOnce` exception (`sessionAllowedHttpHosts`), omnibox input upgraded. Opt-in pref, default off |
| Tracking param removal | ✅ Implemented | `utm_*`, `fbclid`, `gclid` stripping in `BrowserActivity` |
| Per-site controls | ✅ Implemented | Per-site shield toggle, custom filter domains |
| Cookie management | ✅ Implemented | `CookieManager`, 3rd-party cookie block pref |
| Popup/redirect protection | ✅ Implemented | Popup blocker, external redirect prompt |
| Privacy stats | ✅ Verified (M4) | Real counts only: session `AtomicInteger` + lifetime pref, incremented exclusively in `recordBlockedRequest` (actual intercept hits). Panel telemetry reads real rule counts (`getTotalRuleCount`) and real update timestamps. "Saved" bytes is an arithmetic estimate (count × 4.3 KB avg), not a measured value |
| Secure DNS | ✅ Implemented | `SecureDnsEngine` DoH (AdGuard, Cloudflare, Google, Quad9) |
| Private browsing | ✅ Implemented | Incognito tabs, clear-on-exit |

### EVO Download
| Feature | Status | Evidence |
|---------|--------|----------|
| Persistent queue | ✅ Implemented | Room `DownloadEntity`, `FastDownloadEngine` queue |
| Pause/resume | ✅ Implemented | Range requests, multi-connection |
| Progress/speed/ETA | ✅ Implemented (M5) | Progress/speed in manager card + notification; real ETA via `DownloadItem.etaSeconds` (measured speed, null when unknown — never fabricated) |
| Auto retry | ✅ Implemented | Exponential backoff, adaptive throttling |
| Background | ✅ Implemented | `DownloadWorker` foreground service |
| SHA-256 | ✅ Verified (M5) | Hash computed during save (`saveTempToDownloads` streams into digest) and persisted per item; APK updates verified against published release checksums (`EvoUpdateChecker`, mismatch → failure); long-press a completed download copies the stored hash for manual verification |
| Process-death recovery | ✅ Implemented (M5) | Queue JSON load parks in-flight items as PAUSED; `resumeInterrupted` re-queues only process-death-interrupted items (user-paused/failed untouched), resumes from persisted byte offsets via Range, re-attaches `DownloadWorker` |

### Visual Overhaul
| Feature | Status | Evidence |
|---------|--------|----------|
| Edge-to-edge | ✅ Implemented | `configureWindow()`, transparent bars |
| Floating bottom bar | ✅ Implemented | Capsule + dock styles |
| Glassmorphism | ✅ Implemented | `EvoGlassHelper` (1778 LOC), `FrostedBackdropView` |
| Obsidian tokens | ✅ M2 → adjusted M7 | M2 wired tokens; per user direction M7 removed the Obsidian accent option (classic Red/Purple/Blue/Green/Mono remain, default back to Evo Blue), Dark theme = AMOLED `#000000`, Light = `#FFFFFF` |
| Typography/spacing | ⚠️ Partial | `FontManager`, `SettingsDesign` exist; Obsidian consistency needed |

---

## 3. Risks & Constraints

1. **BrowserActivity monolith (18.6k LOC)** — any change risks regression. No big-bang rewrite; incremental extraction only.
2. **WebView limits** — no GeckoView. Some Phase III/IV features (WebExtensions, WebGPU, advanced isolation) are engine-blocked. Must document, not fake.
3. **Stats honesty** — privacy/blocked counts must come from real `shouldInterceptRequest` hits. No fabricated numbers.
4. **No paid services** — AI/sync cloud costs need approval. Phase I stays local-first.
5. **Version regression** — `2.0.0-obsidian` regresses from `2.4.11`. Directive: use **`3.0.0-obsidian`**, monotonic versionCode.

---

## 4. Phase I Execution Plan (Milestones)

| Milestone | Scope | Status |
|-----------|-------|--------|
| **M1** | Audit + checkpoint + version `3.0.0-obsidian` | ✅ `17fcff0` |
| **M2** | Visual Overhaul — wire Obsidian tokens into `EvoThemeTokens`, accent default | ✅ `e5636ea` |
| **M3** | Core Hardening — renderer crash recovery, `onTrimMemory`, session flush | ✅ `6320f37` |
| **M4** | Shield — verification pass, remove fabricated `ShieldFacade` | ✅ `e63db97` |
| **M5** | Downloads — interrupted-download auto-resume, real ETA, SHA-256 copy | ✅ `3d57b49` |
| **M6** | CI verification — `assembleDebug`, tests, APK publish | ✅ run `48965267608` (success), APK `Evo-v3.0.0-obsidian-vc8438.apk` |
| **M7** | User-directed theme polish: Dark = AMOLED `#000000`, Light = `#FFFFFF`, Obsidian accent option removed | ✅ this commit |

Each milestone = separate commit. No placeholders. No dummy buttons.

M4 notes: removed `obsidian/shield/ShieldFacade.kt` — its hardcoded
`isEnabled() = true` and `defaultStatus()` (all flags true regardless of
prefs) were fabricated protection claims with no callers. The real Shield
path is the direct `AdBlockEngine`/`SecureDnsEngine`/`PrefsManager` calls
documented above.

---

## 5. Engine Limitations (Documented)

- **WebExtensions:** Android WebView does not support desktop WebExtensions. Phase IV needs GeckoView/Chromium evaluation.
- **Secure DNS:** DoH via loopback proxy works for WebView + HttpURLConnection, but not all system traffic. No VpnService (would need user consent + battery cost).
- **Background tabs:** WebView suspends background tabs aggressively; true hibernation needs custom renderer management.
- **AI/Sync:** Cloud costs + privacy review required. Phase I = local-first only.

---

*EVO — Project Obsidian. Built to Evolve.*
