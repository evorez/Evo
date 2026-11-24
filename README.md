# Evo (Android Browser)

A fast, privacy-focused Android browser built with Kotlin, XML Views, Room, WorkManager, and frosted glass chrome powered by `BlurView`.

## Highlights

- **Edge-to-Edge Compact Layout**: Floating glass bottom controls with separate Back capsule, centered URL/search capsule, and Menu (`...`) button.
- **Backdrop Blur & System Theme**: Follows system Light/Dark mode using `BlurView` (20–25dp blur on API 31+) with solid translucent fallback on API < 31 and low-RAM devices.
- **Privacy & Content Blockers**: Multi-layer EasyList, EasyPrivacy, and filter blocking with per-site shields and Privacy Report.
- **Tab Switcher**: 2-column grid of rounded preview cards with favicon + title below each card, Private mode toggle, and Title/Website sorting.
- **Built-in Tools**: Reader Mode, Find on Page, Page Source, Full-Page Screenshot, Bookmarks, History, High-Speed Download Manager, and Custom Start Page.

## Build

1. Open in Android Studio or build with Gradle (`gradle assembleDebug`).
2. Or download `Evo-v2.3.0.apk` from GitHub Releases.
