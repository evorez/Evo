# Arena Launcher (Android App)

Turn **Arena.ai** into a real installable Android app in your app drawer and home screen, complete with a clean Material 3 **Setup & Settings UI**, adaptive icon, splash screen, home-screen shortcut pinning, and dual launch engines.

## Features

- **Real Android App & Adaptive Icon**: Installs into your Android launcher and home screen with a custom adaptive icon and native splash screen (`androidx.core.splashscreen`).
- **Clean Setup UI (`SetupActivity`)**:
  - **Dual Launch Engine**:
    - **Seamless Engine (Custom Tab — Recommended)**: Uses Chrome's Custom Tabs engine with a matching dark/light toolbar and hidden URL bar. Keeps Google Sign-In, Passkeys, Cloudflare checks, and saved sessions working reliably.
    - **Fullscreen App Shell (`ArenaWebViewActivity`)**: Edge-to-edge zero-browser-UI `WebView` with pull-to-refresh, file upload support, dark-mode rendering, and a subtle floating quick menu.
  - **Start Page Presets**: Launch straight into **Arena Chat** (`https://arena.ai`), **Leaderboard** (`https://arena.ai/leaderboard`), or any **Custom URL**.
  - **Auto-Launch Mode**: Skip the setup screen on future opens so tapping the app icon jumps straight into Arena.
  - **Long-Press App Shortcuts**: Long-press the Arena app icon on your home screen/drawer to jump straight to **Open Arena**, **Leaderboard**, or **Settings**.
  - **1-Tap Home Screen Pinning**: Pin a direct launch shortcut to your home screen right from the Setup UI.
  - **Theme & Display**: Choose **System**, **Dark**, or **Light** theme, toggle **Immersive Fullscreen**, and toggle **Keep Screen Awake**.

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
