# EVO Browser — Project Obsidian

**The Ultimate Android Power Browser.**  
*Built to Evolve. Your web, on your terms.*

A fast, privacy-focused Android browser built with Kotlin, XML Views, Room, WorkManager, and frosted glass chrome powered by `BlurView`.

**Design language:** Red × Obsidian — True AMOLED black (`#09090B`) with EVO Crimson (`#FF1744`) accents. Minimal by default. Powerful on demand.

## Highlights

- **Edge-to-Edge Compact Layout**: Floating glass bottom controls with separate Back capsule, centered URL/search capsule, and Menu (`...`) button.
- **Backdrop Blur & System Theme**: Follows system Light/Dark mode using `BlurView` (20–25dp blur on API 31+) with solid translucent fallback on API < 31 and low-RAM devices.
- **Privacy & Content Blockers**: Multi-layer EasyList, EasyPrivacy, and filter blocking with per-site shields and Privacy Report.
- **Tab Switcher**: 2-column grid of rounded preview cards with favicon + title below each card, Private mode toggle, and Title/Website sorting.
- **Built-in Tools**: Reader Mode, Find on Page, Page Source, Full-Page Screenshot, Bookmarks, History, High-Speed Download Manager, and Custom Start Page.

## Project Obsidian — 2.0 Roadmap

See [`docs/OBSIDIAN_ROADMAP.md`](docs/OBSIDIAN_ROADMAP.md) for the full 20-section vision (UI/UX, Tabs, Spaces, Shield, Intelligence, Downloads, Media, Focus, Dev, Extensions, Motion, Vault, Sync, Performance, Studio, Search, Automation, Labs).

**Phase I — Foundation** (current): Obsidian theme, modular `obsidian/` architecture, browser core hardening, privacy, downloads, stability.  
**Phase II — Identity**: Motion engine, workspaces, gestures, customization.  
**Phase III — Power**: Dev tools, productivity, split view, automation.  
**Phase IV — Intelligence**: AI assistant, extensions, encrypted sync.

## Build

1. Open in Android Studio or build with Gradle (`gradle assembleDebug`).
2. Or download `Evo-v2.3.0.apk` from GitHub Releases.

Current dev version: `3.0.0-obsidian` (branch `arena/54ff45d7-secret`).
