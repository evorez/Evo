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
| Crash recovery | ⚠️ Partial | `CrashLogger` exists; renderer crash recovery needs verification |
| Lazy tab loading | ⚠️ Partial | Lazy WebView restore mentioned in release notes; needs audit |
| Background suspension | ❌ Missing | No tab hibernation / freezing logic found |
| Memory pressure | ❌ Missing | No `onTrimMemory` handling in `BrowserActivity` |
| Recently closed + undo | ⚠️ Partial | `PendingClosedTab` exists; undo UX needs verification |
| Process-death recovery | ⚠️ Partial | `onSaveInstanceState` + `TabSessionStore`; needs hardening |
| Permissions | ✅ Implemented | WebView permission handling in `BrowserActivity` |
| Navigation reliability | ✅ Implemented | Back/forward, pull-to-refresh, find-in-page |

### EVO Shield
| Feature | Status | Evidence |
|---------|--------|----------|
| Ad/tracker blocking | ✅ Implemented | `AdBlockEngine` (EasyList + EasyPrivacy + Via filters), ServiceWorker intercept |
| HTTPS-only | ⚠️ Partial | `PrefsManager` has HTTPS pref; enforcement needs verification |
| Tracking param removal | ✅ Implemented | `utm_*`, `fbclid`, `gclid` stripping in `BrowserActivity` |
| Per-site controls | ✅ Implemented | Per-site shield toggle, custom filter domains |
| Cookie management | ✅ Implemented | `CookieManager`, 3rd-party cookie block pref |
| Popup/redirect protection | ✅ Implemented | Popup blocker, external redirect prompt |
| Privacy stats | ⚠️ Risk | `incrementTotalBlockedLifetimeBy` exists — must ensure stats are **real counts**, never fabricated |
| Secure DNS | ✅ Implemented | `SecureDnsEngine` DoH (AdGuard, Cloudflare, Google, Quad9) |
| Private browsing | ✅ Implemented | Incognito tabs, clear-on-exit |

### EVO Download
| Feature | Status | Evidence |
|---------|--------|----------|
| Persistent queue | ✅ Implemented | Room `DownloadEntity`, `FastDownloadEngine` queue |
| Pause/resume | ✅ Implemented | Range requests, multi-connection |
| Progress/speed/ETA | ✅ Implemented | `DownloadPerfLogger`, notification helper |
| Auto retry | ✅ Implemented | Exponential backoff, adaptive throttling |
| Background | ✅ Implemented | `DownloadWorker` foreground service |
| SHA-256 | ⚠️ Partial | `MessageDigest` imported; verification flow needs verification |
| Process-death recovery | ⚠️ Partial | Room persistence exists; resume-after-kill needs verification |

### Visual Overhaul
| Feature | Status | Evidence |
|---------|--------|----------|
| Edge-to-edge | ✅ Implemented | `configureWindow()`, transparent bars |
| Floating bottom bar | ✅ Implemented | Capsule + dock styles |
| Glassmorphism | ✅ Implemented | `EvoGlassHelper` (1778 LOC), `FrostedBackdropView` |
| Obsidian tokens | ❌ Missing | **This directive** — Red × Obsidian not yet wired into runtime |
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

| Milestone | Scope | Buildable |
|-----------|-------|-----------|
| **M1** | Audit + checkpoint + version `3.0.0-obsidian` | ✅ |
| **M2** | Visual Overhaul — wire Obsidian tokens into `EvoThemeTokens`, dark defaults, homepage minimal | ✅ |
| **M3** | Core Hardening — `onTrimMemory`, renderer crash recovery, recently-closed undo, process-death | ✅ |
| **M4** | Shield — real stats, HTTPS-only enforcement, per-site report | ✅ |
| **M5** | Downloads — SHA-256 verify, process-death resume, diagnostics | ✅ |
| **M6** | CI verification — `assembleDebug`, tests, APK publish | ✅ |

Each milestone = separate commit. No placeholders. No dummy buttons.

---

## 5. Engine Limitations (Documented)

- **WebExtensions:** Android WebView does not support desktop WebExtensions. Phase IV needs GeckoView/Chromium evaluation.
- **Secure DNS:** DoH via loopback proxy works for WebView + HttpURLConnection, but not all system traffic. No VpnService (would need user consent + battery cost).
- **Background tabs:** WebView suspends background tabs aggressively; true hibernation needs custom renderer management.
- **AI/Sync:** Cloud costs + privacy review required. Phase I = local-first only.

---

*EVO — Project Obsidian. Built to Evolve.*
