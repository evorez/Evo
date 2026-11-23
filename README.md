# Arena Launcher (Android App)

Turn **Arena.ai** into a real installable Android app in your app drawer and home screen, complete with a clean Material 3 **Setup & Settings UI**, adaptive icon, splash screen, home-screen shortcut pinning, and dual launch engines.

## Features

- **Real Android App & Adaptive Icon**: Installs into your Android launcher and home screen with a custom adaptive icon and native splash screen (`androidx.core.splashscreen`).
- **Clean Setup UI (`SetupActivity`)**:
  - **Dual Launch Engine**:
    - **Standalone App (Built-in — Recommended)**: Runs `arena.ai` directly inside this app with zero browser bars, draws edge-to-edge behind punch-hole camera cutouts, keeps all web redirects and OAuth popups inside the app (never redirects to Brave/Chrome), disables pull-to-refresh, and places a minimal **AI Tools Hub** + **Settings** pill cluster in the top-right corner (`30px` from the right edge).
    - **Top-Right AI Tools Hub**: One-tap switcher right beside Settings for **Arena.ai**, **Google Gemini**, **Google AI Studio**, **ChatGPT**, **Claude**, **Perplexity**, **Grok**, **DeepSeek**, **Mistral Le Chat**, and **Poe** — all running inside the app.
    - **External Browser Tab (Brave / Chrome)**: Optional fallback that uses your phone's default browser tab if needed.
  - **Start Page Presets**: Launch straight into **Arena Chat** (`https://arena.ai`), **Leaderboard** (`https://arena.ai/leaderboard`), or any **Custom URL**.
  - **Auto-Launch Mode**: Skip the setup screen on future opens so tapping the app icon jumps straight into Arena.
  - **Long-Press App Shortcuts**: Long-press the Arena app icon on your home screen/drawer to jump straight to **Open Arena**, **Leaderboard**, or **Settings**.
  - **1-Tap Home Screen Pinning**: Pin a direct launch shortcut to your home screen right from the Setup UI.
  - **AMOLED Black & Liquid Glass Gradient Themes**: Pure `#000000` AMOLED black dark mode with an atmospheric top radial gradient and 3 selectable palettes (**Black · Red**, **Black · Green**, **Black · White**), rounded dark glass cards, floating liquid-glass capsules for tabs and the chat composer, and a matching floating-dock Setup UI. Supports System/Dark/Light options, **Immersive Fullscreen** (behind punch-hole camera cutouts), and **Keep Screen Awake**.
  - **Consistent In-Place Updates**: Uses a persistent `app/debug.keystore` signing key starting from `v1.7.0` so future releases update cleanly over existing installs.

## How to Build & Install the `.apk`

### Option A: GitHub Actions (No Android Studio needed)
1. Push this branch/repo to GitHub.
2. Open the **Actions** tab -> **Build Android APK**.
3. Download the **`ArenaLauncher-debug-apk`** artifact, extract `app-debug.apk`, transfer it to your Android phone, and install it.

### Option B: Android Studio / Local Gradle
1. Open this folder in **Android Studio** (Jellyfish or newer) with JDK 17 and Android SDK 34.
2. Click **Run** or **Build -> Build Bundle(s) / APK(s) -> Build APK(s)**.

## Note on Logging In
If you choose **Fullscreen App Shell (WebView)** and Google Sign-In blocks embedded WebViews on your account, tap the small floating **Settings** button in the bottom-right corner and select **Open in Seamless Engine (for Login)**—or switch your default engine to **Seamless Engine** in Settings.
