# EVO Browser — Project Obsidian

**Version:** 3.0.0-obsidian  
**Developer:** EVOREZ  
**Philosophy:** Built to Evolve.  
**Design language:** Red × Obsidian  
**Vision:** Speed, Privacy, Intelligence, Productivity & Customization.

> *EVO — Not just a browser. Your web, on your terms.*

---

## Visual Identity

| Token | Hex | Usage |
|-------|-----|-------|
| Pure Obsidian | `#09090B` | Background |
| Deep Graphite | `#121214` | Surface |
| Elevated Surface | `#1C1C20` | Card / Elevated |
| EVO Crimson | `#FF1744` | Primary accent |
| Blood Red | `#B30024` | Pressed / Deep accent |
| Primary Text | `#F5F5F5` | Text |
| Secondary Text | `#A1A1AA` | Secondary text |

**Design philosophy:** Minimal by default. Powerful on demand.  
Default homepage clean rahega. Advanced features menus, workspaces, command palette aur contextual controls ke andar accessible honge.

---

## Development Phases

### Phase I — Foundation (Current)
- [x] Obsidian design tokens + theme system
- [x] Version 3.0.0-obsidian
- [x] Modular `obsidian/` package structure
- [ ] Browser core hardening (multi-tab, session restore, crash recovery)
- [ ] True AMOLED black + glassmorphism polish
- [ ] Privacy: adblock, tracker blocking, HTTPS-only, Secure DNS
- [ ] Download engine hardening
- [ ] Stability: modular architecture, error handling, session backup

### Phase II — Identity
- [ ] Motion engine (spring, physics, predictive back, haptics)
- [ ] EVO Spaces (workspaces)
- [ ] Gestures (swipe, radial menu, custom mapping)
- [ ] Studio customization (themes, fonts, toolbar layout)

### Phase III — Power
- [ ] Dev toolkit (source viewer, console, network monitor)
- [ ] Focus productivity (reader, notes, reading list)
- [ ] Split view, floating windows
- [ ] Automation workflows

### Phase IV — Intelligence
- [ ] AI assistant (BYO API key, on-device optional)
- [ ] Extensions / user-scripts
- [ ] Encrypted sync (self-hosted option)

---

## Technical Reality Check

Ye master wishlist hai, implemented features ki list nahi. Android WebView alone se saari capabilities implement nahi ho sakti. GeckoView / Chromium evaluation Phase IV mein hogi. Cloud AI aur sync mein recurring costs aa sakte hain.

**Jeetne ke liye chaar cheezein exceptional honi chahiye:** Speed, Stability, Fluidity, Identity.

---

## Architecture

```
com.evo.evorez.obsidian/
├── theme/     # ObsidianTheme, colors, typography, motion tokens
├── core/      # Config, feature flags, diagnostics
├── tabs/      # Tab lifecycle, groups, suspension (Phase I/II)
├── spaces/    # Workspaces (Phase II)
├── shield/    # Privacy engine facade (Phase I)
└── ui/        # Shared Obsidian UI components
```

Existing code (`BrowserActivity`, `PrefsManager`, etc.) remains as Phase I core. Obsidian modules wrap and evolve it — no big-bang rewrite.
