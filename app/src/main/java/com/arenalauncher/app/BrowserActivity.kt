package com.arenalauncher.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.text.TextUtils
import android.util.Patterns
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.arenalauncher.app.databinding.ActivityBrowserBinding
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicInteger

class BrowserActivity : AppCompatActivity() {

    private data class BrowserTab(
        val webView: WebView,
        var isHome: Boolean = true
    )

    private data class HomeShortcut(
        val id: String,
        val title: String,
        val url: String,
        val isArenaApp: Boolean = false,
        val isCustom: Boolean = false,
        val isAddButton: Boolean = false
    )

    private lateinit var binding: ActivityBrowserBinding
    private lateinit var prefs: PrefsManager
    private val tabs = mutableListOf<BrowserTab>()
    private var activeTabIndex = 0
    private val totalBlockedCount = AtomicInteger(0)
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var defaultMobileUa: String = ""

    private inner class AdBlockJsBridge {
        @JavascriptInterface
        fun shouldBlock(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val blocked = AdBlockEngine.shouldBlockRequest(url, isMainFrame = false, prefs = prefs)
            if (blocked) {
                recordBlockedRequest()
            }
            return blocked
        }

        @JavascriptInterface
        fun cosmeticEnabled(): Boolean {
            return prefs.adBlockEnabled && prefs.adBlockCosmeticEnabled
        }
    }

    private val adBlockBridge by lazy { AdBlockJsBridge() }
    private val documentStartScript by lazy { AdBlockEngine.buildDocumentStartScript() }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            ?: if (result.resultCode == Activity.RESULT_OK && result.data?.data != null) {
                arrayOf(result.data!!.data!!)
            } else {
                null
            }
        fileUploadCallback?.onReceiveValue(uris)
        fileUploadCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBrowserBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        configureServiceWorkerAdBlock()
        configureWindow()
        applyVisualTheme()
        setupControls()
        setupBackNavigation()

        val initialUrl = intent.getStringExtra(EXTRA_URL)
        openNewTab(initialUrl, switchTo = true)
    }

    override fun onResume() {
        super.onResume()
        applyVisualTheme()
        refreshHomeStats()
        renderHomeShortcuts()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && prefs.immersiveMode) {
            hideSystemBars()
        }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    private fun recordBlockedRequest() {
        val count = totalBlockedCount.incrementAndGet()
        val lifetime = prefs.incrementTotalBlockedLifetime()
        runOnUiThread {
            updateShieldUi(count)
            updateHomeStatsUi(lifetime)
        }
    }

    private fun configureServiceWorkerAdBlock() {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE) &&
                WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST)
            ) {
                ServiceWorkerControllerCompat.getInstance().setServiceWorkerClient(
                    object : ServiceWorkerClientCompat() {
                        override fun shouldInterceptRequest(
                            request: WebResourceRequest
                        ): WebResourceResponse? {
                            val reqUrl = request.url?.toString()
                            val isMain = request.isForMainFrame
                            if (AdBlockEngine.shouldBlockRequest(reqUrl, isMain, prefs)) {
                                recordBlockedRequest()
                                return AdBlockEngine.emptyBlockedResponse()
                            }
                            return null
                        }
                    }
                )
            }
        } catch (_: Exception) {
            // Safe fallback if ServiceWorkerController is unavailable on older WebView builds.
        }
    }

    private fun configureWindow() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        if (prefs.keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.browserRoot) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottomPad = maxOf(bars.bottom, ime.bottom)
            view.updatePadding(top = bars.top, bottom = bottomPad)
            insets
        }

        if (prefs.immersiveMode) {
            hideSystemBars()
        }
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun isDarkUi(): Boolean {
        return when (prefs.themeMode) {
            PrefsManager.ThemeMode.DARK -> true
            PrefsManager.ThemeMode.LIGHT -> false
            PrefsManager.ThemeMode.SYSTEM ->
                (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun activeAccentColor(): Int {
        val dark = isDarkUi()
        return when (prefs.accentTheme) {
            PrefsManager.AccentTheme.BLACK_RED -> Color.parseColor(if (dark) "#FF5C5C" else "#DC2626")
            PrefsManager.AccentTheme.BLACK_GREEN -> Color.parseColor(if (dark) "#34D399" else "#16A34A")
            PrefsManager.AccentTheme.BLACK_PURPLE -> Color.parseColor(if (dark) "#C084FC" else "#9333EA")
            PrefsManager.AccentTheme.BLACK_BLUE -> Color.parseColor(if (dark) "#60A5FA" else "#2563EB")
            PrefsManager.AccentTheme.BLACK_WHITE -> Color.parseColor(if (dark) "#FFFFFF" else "#0F172A")
        }
    }

    private fun makeTechPanelDrawable(
        dark: Boolean,
        accentColor: Int,
        cornerDp: Float,
        accentBorderAlpha: Int = 78
    ): GradientDrawable {
        val density = resources.displayMetrics.density
        val r = Color.red(accentColor)
        val g = Color.green(accentColor)
        val b = Color.blue(accentColor)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerDp * density
            setColor(
                if (dark) Color.argb(215, 7, 8, 12)
                else Color.argb(232, 255, 255, 255)
            )
            setStroke(
                (1.1f * density).toInt().coerceAtLeast(1),
                Color.argb(accentBorderAlpha, r, g, b)
            )
        }
    }

    private fun applyVisualTheme() {
        val dark = isDarkUi()
        val bg = getColor(if (dark) R.color.surface_bg_dark else R.color.surface_bg_light)
        binding.browserRoot.setBackgroundColor(bg)
        binding.browserHomeView.setBackgroundColor(bg)

        val accentColor = activeAccentColor()
        binding.homeTechGrid.configure(accentColor, dark, prefs.glossyBlurEnabled)

        binding.cardHomeStats.background = makeTechPanelDrawable(dark, accentColor, 16f, 92)
        binding.homeSearchBar.background = makeTechPanelDrawable(dark, accentColor, 14f, 84)
        binding.omniboxPill.background = makeTechPanelDrawable(dark, accentColor, 14f, 68)
        binding.browserBottomBar.background = makeTechPanelDrawable(dark, accentColor, 16f, 68)
        binding.btnHomeShieldStatus.background = makeTechPanelDrawable(dark, accentColor, 10f, 70)

        binding.tvHomeBlockedCount.setTextColor(accentColor)
        binding.tvSearchPromptPrefix.setTextColor(accentColor)
        binding.browserProgress.setIndicatorColor(accentColor)
        binding.btnBrowserArena.imageTintList = ColorStateList.valueOf(accentColor)

        val webBg = getColor(if (dark) R.color.surface_bg_dark else R.color.surface_bg_light)
        tabs.forEach { tab ->
            tab.webView.setBackgroundColor(webBg)
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(tab.webView.settings, dark)
            }
        }
    }

    private fun activeTab(): BrowserTab? = tabs.getOrNull(activeTabIndex)

    private fun activeWebView(): WebView? = activeTab()?.webView

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTabWebView(): WebView {
        val wv = WebView(this)
        wv.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(wv, !prefs.adBlockBlockThirdPartyCookies)

        wv.addJavascriptInterface(adBlockBridge, "__arenaAdBlock")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv, documentStartScript, setOf("*"))
        }

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true)
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            mediaPlaybackRequiresUserGesture = false

            if (defaultMobileUa.isEmpty()) {
                defaultMobileUa = userAgentString
                    .replace("; wv)", ")")
                    .replace("Version/4.0 ", "")
            }
            userAgentString = if (prefs.browserDesktopMode) DESKTOP_UA else defaultMobileUa
        }

        val dark = isDarkUi()
        wv.setBackgroundColor(getColor(if (dark) R.color.surface_bg_dark else R.color.surface_bg_light))
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, dark)
        }

        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val request = DownloadManager.Request(Uri.parse(url))
                request.setMimeType(mimeType)
                request.addRequestHeader("User-Agent", userAgent)
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                request.setTitle(fileName)
                request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.enqueue(request)
                Toast.makeText(this, "Downloading $fileName", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(this, "Could not start download", Toast.LENGTH_SHORT).show()
            }
        }

        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    view?.evaluateJavascript(documentStartScript, null)
                }
                AdBlockEngine.injectCosmeticRules(view, url, prefs)
                if (view == activeWebView() && activeTab()?.isHome == false) {
                    binding.browserProgress.visibility = View.VISIBLE
                    if (!url.isNullOrBlank() && !binding.etBrowserUrl.hasFocus()) {
                        binding.etBrowserUrl.setText(url)
                    }
                    updateNavButtons()
                }
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                AdBlockEngine.injectCosmeticRules(view, url, prefs)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (view == activeWebView() && activeTab()?.isHome == false) {
                    binding.browserProgress.visibility = View.GONE
                    if (!url.isNullOrBlank() && !binding.etBrowserUrl.hasFocus()) {
                        binding.etBrowserUrl.setText(url)
                    }
                    updateNavButtons()
                }
                AdBlockEngine.injectCosmeticRules(view, url, prefs)
                CookieManager.getInstance().flush()
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString()
                val isMain = request?.isForMainFrame == true
                if (AdBlockEngine.shouldBlockRequest(reqUrl, isMain, prefs)) {
                    recordBlockedRequest()
                    return AdBlockEngine.emptyBlockedResponse()
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val rawUrl = uri.toString()
                val scheme = uri.scheme?.lowercase().orEmpty()

                if (scheme == "http" || scheme == "https") {
                    if (prefs.adBlockEnabled && AdBlockEngine.isHostBlocked(uri.host, prefs.customAdBlockRules)) {
                        recordBlockedRequest()
                        return true
                    }
                    val cleaned = AdBlockEngine.stripTrackingParams(rawUrl, prefs)
                    if (cleaned != rawUrl) {
                        view?.loadUrl(cleaned)
                        return true
                    }
                    return false
                }

                if (prefs.adBlockEnabled && prefs.adBlockPopupEnabled && request?.hasGesture() == false) {
                    recordBlockedRequest()
                    return true
                }

                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                } catch (_: Exception) {
                    true
                }
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (view == activeWebView() && activeTab()?.isHome == false) {
                    binding.browserProgress.progress = newProgress
                    if (newProgress >= 100) {
                        binding.browserProgress.visibility = View.GONE
                    }
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                if (prefs.adBlockEnabled && prefs.adBlockPopupEnabled && !isUserGesture) {
                    recordBlockedRequest()
                    return false
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val newTab = openNewTab(null, switchTo = true, openAsWebPage = true)
                transport.webView = newTab
                resultMsg.sendToTarget()
                return true
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                fileUploadCallback?.onReceiveValue(null)
                fileUploadCallback = filePathCallback
                return try {
                    val intent = fileChooserParams?.createIntent() ?: return false
                    fileChooserLauncher.launch(intent)
                    true
                } catch (_: ActivityNotFoundException) {
                    fileUploadCallback = null
                    false
                }
            }
        }

        return wv
    }

    private fun openNewTab(
        url: String?,
        switchTo: Boolean,
        openAsWebPage: Boolean = !url.isNullOrBlank()
    ): WebView {
        val wv = createTabWebView()
        val tab = BrowserTab(webView = wv, isHome = !openAsWebPage)
        tabs.add(tab)
        binding.webContainer.addView(wv, 0)
        if (switchTo) {
            switchToTab(tabs.lastIndex)
        } else {
            wv.visibility = View.GONE
            updateTabCount()
        }
        if (!url.isNullOrBlank()) {
            loadInputOrUrl(url, tab)
        }
        return wv
    }

    private fun switchToTab(index: Int) {
        if (index !in tabs.indices) return
        activeTabIndex = index
        val active = activeTab() ?: return

        tabs.forEachIndexed { i, tab ->
            tab.webView.visibility =
                if (i == activeTabIndex && !tab.isHome) View.VISIBLE else View.GONE
        }

        if (active.isHome) {
            binding.browserHomeView.visibility = View.VISIBLE
            binding.browserProgress.visibility = View.GONE
            binding.etBrowserUrl.setText("")
            refreshHomeStats()
        } else {
            binding.browserHomeView.visibility = View.GONE
            binding.etBrowserUrl.setText(active.webView.url ?: "")
        }

        updateTabCount()
        updateNavButtons()
    }

    private fun showHomeOnActiveTab() {
        val tab = activeTab() ?: return
        tab.isHome = true
        tab.webView.visibility = View.GONE
        binding.browserHomeView.visibility = View.VISIBLE
        binding.browserProgress.visibility = View.GONE
        binding.etBrowserUrl.setText("")
        hideKeyboard()
        refreshHomeStats()
        updateNavButtons()
    }

    private fun leaveHomeOnTab(tab: BrowserTab) {
        tab.isHome = false
        if (tab == activeTab()) {
            binding.browserHomeView.visibility = View.GONE
            tab.webView.visibility = View.VISIBLE
        }
        updateNavButtons()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        binding.webContainer.removeView(removed.webView)
        removed.webView.destroy()

        if (tabs.isEmpty()) {
            openNewTab(null, switchTo = true)
            return
        }
        val next = index.coerceAtMost(tabs.lastIndex)
        switchToTab(next)
    }

    private fun updateTabCount() {
        binding.tvTabCount.text = tabs.size.toString()
    }

    private fun updateNavButtons() {
        val tab = activeTab()
        val canBack = if (tab?.isHome == true) {
            !tab.webView.url.isNullOrBlank()
        } else {
            tab?.webView?.canGoBack() == true || tab?.webView != null
        }
        val canFwd = tab?.isHome == false && tab.webView.canGoForward()
        binding.btnBrowserBack.alpha = if (canBack) 1f else 0.35f
        binding.btnBrowserForward.alpha = if (canFwd) 1f else 0.35f
    }

    private fun updateShieldUi(count: Int = totalBlockedCount.get()) {
        if (prefs.adBlockEnabled) {
            val green = Color.parseColor("#22C55E")
            binding.ivShield.setColorFilter(green)
            binding.ivHomeShieldIcon.setColorFilter(green)
            binding.tvHomeShieldLabel.text = getString(R.string.browser_shields_on)
            binding.tvHomeShieldLabel.setTextColor(green)
            binding.tvHomeEngineMode.text = getString(R.string.browser_hud_layers_val)
            binding.tvHomeEngineMode.setTextColor(green)
            if (count > 0) {
                binding.tvBlockedBadge.visibility = View.VISIBLE
                binding.tvBlockedBadge.text = if (count > 99) "99+" else count.toString()
            } else {
                binding.tvBlockedBadge.visibility = View.GONE
            }
        } else {
            val muted = Color.parseColor("#94A3B8")
            binding.ivShield.setColorFilter(muted)
            binding.ivHomeShieldIcon.setColorFilter(muted)
            binding.tvHomeShieldLabel.text = getString(R.string.browser_shields_off)
            binding.tvHomeShieldLabel.setTextColor(muted)
            binding.tvHomeEngineMode.text = getString(R.string.browser_hud_layers_off)
            binding.tvHomeEngineMode.setTextColor(muted)
            binding.tvBlockedBadge.visibility = View.GONE
        }
    }

    private fun refreshHomeStats() {
        updateHomeStatsUi(prefs.totalBlockedLifetime)
    }

    private fun updateHomeStatsUi(lifetimeBlocked: Long) {
        binding.tvHomeBlockedCount.text = formatCompactCount(lifetimeBlocked)
        val estimatedKb = lifetimeBlocked * 42L
        binding.tvHomeDataSaved.text = when {
            estimatedKb >= 1024L * 1024L -> String.format("%.1f GB", estimatedKb / (1024f * 1024f))
            estimatedKb >= 1024L -> String.format("%.1f MB", estimatedKb / 1024f)
            else -> "$estimatedKb KB"
        }
    }

    private fun formatCompactCount(value: Long): String {
        return when {
            value >= 1_000_000L -> String.format("%.1fM", value / 1_000_000f)
            value >= 10_000L -> String.format("%.1fK", value / 1_000f)
            else -> value.toString()
        }
    }

    private fun loadInputOrUrl(rawInput: String, targetTab: BrowserTab? = activeTab()) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || targetTab == null) return

        val finalUrl = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            !trimmed.contains(" ") && Patterns.WEB_URL.matcher(trimmed).matches() -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${URLEncoder.encode(trimmed, "UTF-8")}"
        }
        val cleaned = AdBlockEngine.stripTrackingParams(finalUrl, prefs)
        leaveHomeOnTab(targetTab)
        targetTab.webView.loadUrl(cleaned)
    }

    private fun openArenaDirect(url: String = "https://arena.ai") {
        ArenaLauncherHelper.launch(this, prefs, urlOverride = url)
    }

    private fun focusOmniboxWithKeyboard() {
        binding.etBrowserUrl.requestFocus()
        binding.etBrowserUrl.selectAll()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(binding.etBrowserUrl, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etBrowserUrl.windowToken, 0)
        binding.etBrowserUrl.clearFocus()
    }

    private fun loadCustomShortcuts(): MutableList<HomeShortcut> {
        val result = mutableListOf<HomeShortcut>()
        val raw = prefs.customShortcutsJson
        if (raw.isBlank()) return result
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val title = obj.optString("title")
                val url = obj.optString("url")
                if (id.isNotBlank() && title.isNotBlank() && url.isNotBlank()) {
                    result.add(HomeShortcut(id = id, title = title, url = url, isCustom = true))
                }
            }
        } catch (_: Exception) {
            // Ignore malformed custom shortcut entry.
        }
        return result
    }

    private fun saveCustomShortcuts(list: List<HomeShortcut>) {
        val arr = JSONArray()
        list.filter { it.isCustom }.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("url", item.url)
                }
            )
        }
        prefs.customShortcutsJson = arr.toString()
    }

    private fun renderHomeShortcuts() {
        val container = binding.homeShortcutsContainer
        container.removeAllViews()

        val shortcuts = mutableListOf(
            HomeShortcut("arena", "Arena.ai", "https://arena.ai", isArenaApp = true),
            HomeShortcut("leaderboard", "Leaderboard", "https://arena.ai/leaderboard", isArenaApp = true),
            HomeShortcut("google", "Google", "https://www.google.com"),
            HomeShortcut("youtube", "YouTube", "https://m.youtube.com"),
            HomeShortcut("github", "GitHub", "https://github.com"),
            HomeShortcut("adblock", "AdBlock Test", "https://adblock.turtlecute.org/")
        )
        shortcuts.addAll(loadCustomShortcuts())
        shortcuts.add(HomeShortcut("add", getString(R.string.browser_add_shortcut), "", isAddButton = true))

        val dark = isDarkUi()
        val accentColor = activeAccentColor()
        val density = resources.displayMetrics.density
        val tileGap = (8 * density).toInt()
        val rowGap = (12 * density).toInt()
        val columns = 4

        val rows = shortcuts.chunked(columns)
        rows.forEachIndexed { rowIdx, rowItems ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (rowIdx > 0) topMargin = rowGap
                }
            }

            for (col in 0 until columns) {
                val item = rowItems.getOrNull(col)
                if (item == null) {
                    val spacer = View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply {
                            if (col > 0) marginStart = tileGap
                        }
                    }
                    row.addView(spacer)
                    continue
                }

                val tile = buildShortcutTile(item, dark, accentColor, density)
                tile.layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    if (col > 0) marginStart = tileGap
                }
                row.addView(tile)
            }
            container.addView(row)
        }
    }

    private fun buildShortcutTile(
        item: HomeShortcut,
        dark: Boolean,
        accentColor: Int,
        density: Float
    ): View {
        val tileWrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            isFocusable = true
            setPadding((2 * density).toInt(), (4 * density).toInt(), (2 * density).toInt(), (4 * density).toInt())
        }

        val iconBoxSize = (54 * density).toInt()
        val cornerRadius = 13 * density
        val r = Color.red(accentColor)
        val g = Color.green(accentColor)
        val b = Color.blue(accentColor)
        val tileBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            this.cornerRadius = cornerRadius
            if (item.isArenaApp && item.id == "arena") {
                setColor(
                    if (dark) Color.argb(42, r, g, b)
                    else Color.argb(28, r, g, b)
                )
                setStroke((1.3f * density).toInt().coerceAtLeast(1), accentColor)
            } else if (item.isAddButton) {
                setColor(if (dark) Color.parseColor("#CC080A0E") else Color.parseColor("#CCE2E8F0"))
                setStroke((1 * density).toInt().coerceAtLeast(1), Color.argb(56, r, g, b))
            } else {
                setColor(if (dark) Color.parseColor("#D9090B10") else Color.parseColor("#EEFFFFFF"))
                setStroke((1 * density).toInt().coerceAtLeast(1), Color.argb(72, r, g, b))
            }
        }

        val iconFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(iconBoxSize, iconBoxSize)
            background = tileBg
        }

        val primaryText = if (dark) Color.WHITE else Color.parseColor("#0F172A")
        val secondaryText = if (dark) Color.parseColor("#A1A1AA") else Color.parseColor("#475569")

        when {
            item.isArenaApp -> {
                val logo = ImageView(this).apply {
                    val pad = (15 * density).toInt()
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setPadding(pad, pad, pad, pad)
                    setImageResource(R.drawable.ic_brand_mark)
                    imageTintList = ColorStateList.valueOf(
                        if (item.id == "arena") accentColor else primaryText
                    )
                }
                iconFrame.addView(logo)
            }
            item.isAddButton -> {
                val plus = ImageView(this).apply {
                    val pad = (16 * density).toInt()
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setPadding(pad, pad, pad, pad)
                    setImageResource(R.drawable.ic_plus)
                    imageTintList = ColorStateList.valueOf(secondaryText)
                }
                iconFrame.addView(plus)
            }
            else -> {
                val letter = item.title.firstOrNull()?.uppercaseChar()?.toString() ?: "W"
                val badge = TextView(this).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    gravity = Gravity.CENTER
                    text = letter
                    textSize = 18f
                    setTextColor(primaryText)
                    typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
                }
                iconFrame.addView(badge)
            }
        }

        val label = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (6 * density).toInt()
            }
            gravity = Gravity.CENTER
            text = item.title
            textSize = 11.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(if (item.isArenaApp && item.id == "arena") primaryText else secondaryText)
        }

        tileWrapper.addView(iconFrame)
        tileWrapper.addView(label)

        tileWrapper.setOnClickListener {
            when {
                item.isAddButton -> showAddShortcutDialog()
                item.isArenaApp -> openArenaDirect(item.url)
                else -> loadInputOrUrl(item.url)
            }
        }

        if (item.isCustom) {
            tileWrapper.setOnLongClickListener {
                AlertDialog.Builder(this)
                    .setTitle(item.title)
                    .setMessage(getString(R.string.browser_remove_shortcut_msg))
                    .setPositiveButton(R.string.browser_remove) { _, _ ->
                        val updated = loadCustomShortcuts().filterNot { it.id == item.id }
                        saveCustomShortcuts(updated)
                        renderHomeShortcuts()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                true
            }
        }

        return tileWrapper
    }

    private fun showAddShortcutDialog() {
        val pad = (18 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        val etName = EditText(this).apply {
            hint = getString(R.string.browser_shortcut_name_hint)
            setSingleLine()
        }
        val etUrl = EditText(this).apply {
            hint = getString(R.string.browser_shortcut_url_hint)
            setSingleLine()
        }
        container.addView(etName)
        container.addView(etUrl)

        AlertDialog.Builder(this)
            .setTitle(R.string.browser_add_shortcut_title)
            .setView(container)
            .setPositiveButton(R.string.browser_add) { _, _ ->
                val rawTitle = etName.text?.toString()?.trim().orEmpty()
                val rawUrl = etUrl.text?.toString()?.trim().orEmpty()
                if (rawUrl.isBlank()) return@setPositiveButton
                val normalizedUrl = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                    rawUrl
                } else {
                    "https://$rawUrl"
                }
                val title = rawTitle.ifBlank { Uri.parse(normalizedUrl).host ?: normalizedUrl }
                val list = loadCustomShortcuts()
                list.add(
                    HomeShortcut(
                        id = "custom_${System.currentTimeMillis()}",
                        title = title,
                        url = normalizedUrl,
                        isCustom = true
                    )
                )
                saveCustomShortcuts(list)
                renderHomeShortcuts()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun setupControls() {
        updateShieldUi()
        refreshHomeStats()
        renderHomeShortcuts()

        binding.etBrowserUrl.setOnEditorActionListener { _, actionId, event ->
            val isEnter = actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_SEARCH ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isEnter) {
                loadInputOrUrl(binding.etBrowserUrl.text?.toString().orEmpty())
                hideKeyboard()
                true
            } else {
                false
            }
        }

        binding.homeSearchBar.setOnClickListener {
            focusOmniboxWithKeyboard()
        }

        binding.cardHomeStats.setOnClickListener {
            showAdBlockShieldsDialog()
        }

        binding.btnHomeShieldStatus.setOnClickListener {
            showAdBlockShieldsDialog()
        }

        binding.btnBrowserReload.setOnClickListener {
            val tab = activeTab() ?: return@setOnClickListener
            if (tab.isHome) {
                refreshHomeStats()
                renderHomeShortcuts()
            } else {
                tab.webView.reload()
            }
        }

        binding.btnBrowserBack.setOnClickListener {
            handleBackStep()
        }

        binding.btnBrowserForward.setOnClickListener {
            val tab = activeTab() ?: return@setOnClickListener
            if (!tab.isHome && tab.webView.canGoForward()) {
                tab.webView.goForward()
            }
        }

        binding.btnBrowserHome.setOnClickListener {
            showHomeOnActiveTab()
        }

        binding.btnBrowserNewTab.setOnClickListener {
            openNewTab(null, switchTo = true)
        }

        binding.btnBrowserArena.setOnClickListener {
            openArenaDirect()
        }

        binding.btnBrowserTabs.setOnClickListener {
            showTabsDialog()
        }

        binding.btnShield.setOnClickListener {
            showAdBlockShieldsDialog()
        }

        binding.btnBrowserMenu.setOnClickListener { anchor ->
            val popup = PopupMenu(this, anchor)
            popup.menu.add(0, MENU_NEW_TAB, 0, getString(R.string.browser_new_tab))
            popup.menu.add(
                0,
                MENU_DESKTOP,
                1,
                if (prefs.browserDesktopMode) getString(R.string.browser_mobile_site)
                else getString(R.string.browser_desktop_site)
            )
            popup.menu.add(0, MENU_SHIELDS, 2, getString(R.string.browser_adblock_shields))
            popup.menu.add(0, MENU_BACK_ARENA, 3, getString(R.string.browser_open_arena))
            popup.menu.add(0, MENU_SHARE, 4, getString(R.string.browser_share))
            popup.menu.add(0, MENU_CLEAR_DATA, 5, getString(R.string.browser_clear_cache))
            popup.menu.add(0, MENU_SETTINGS, 6, getString(R.string.menu_settings))

            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_NEW_TAB -> {
                        openNewTab(null, switchTo = true)
                        true
                    }
                    MENU_DESKTOP -> {
                        prefs.browserDesktopMode = !prefs.browserDesktopMode
                        val nextUa = if (prefs.browserDesktopMode) DESKTOP_UA else defaultMobileUa
                        tabs.forEach { it.webView.settings.userAgentString = nextUa }
                        if (activeTab()?.isHome == false) {
                            activeWebView()?.reload()
                        }
                        true
                    }
                    MENU_SHIELDS -> {
                        showAdBlockShieldsDialog()
                        true
                    }
                    MENU_BACK_ARENA -> {
                        openArenaDirect()
                        true
                    }
                    MENU_SHARE -> {
                        val url = activeWebView()?.url ?: "https://arena.ai"
                        startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, url)
                                },
                                getString(R.string.browser_share)
                            )
                        )
                        true
                    }
                    MENU_CLEAR_DATA -> {
                        activeWebView()?.clearCache(true)
                        CookieManager.getInstance().removeAllCookies(null)
                        Toast.makeText(this, "Browser cache & cookies cleared", Toast.LENGTH_SHORT).show()
                        true
                    }
                    MENU_SETTINGS -> {
                        startActivity(Intent(this, SetupActivity::class.java))
                        true
                    }
                    else -> false
                }
            }
            popup.show()
        }
    }

    private fun handleBackStep(): Boolean {
        val tab = activeTab() ?: return false
        if (tab.isHome) {
            if (!tab.webView.url.isNullOrBlank()) {
                leaveHomeOnTab(tab)
                binding.etBrowserUrl.setText(tab.webView.url ?: "")
                return true
            }
            if (tabs.size > 1) {
                closeTab(activeTabIndex)
                return true
            }
            return false
        }

        if (tab.webView.canGoBack()) {
            tab.webView.goBack()
            return true
        }
        showHomeOnActiveTab()
        return true
    }

    private fun showTabsDialog() {
        val items = tabs.mapIndexed { idx, tab ->
            val title = if (tab.isHome) {
                getString(R.string.browser_home_title)
            } else {
                tab.webView.title?.takeIf { it.isNotBlank() } ?: (tab.webView.url ?: "Tab ${idx + 1}")
            }
            val prefix = if (idx == activeTabIndex) "● " else ""
            "$prefix$title"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Tabs (${tabs.size})")
            .setItems(items) { _, which ->
                switchToTab(which)
            }
            .setPositiveButton("New Tab") { _, _ ->
                openNewTab(null, switchTo = true)
            }
            .setNeutralButton("Close Current") { _, _ ->
                closeTab(activeTabIndex)
            }
            .show()
    }

    private fun showAdBlockShieldsDialog() {
        val options = arrayOf(
            "AdBlock Engine (${if (prefs.adBlockEnabled) "ON" else "OFF"})",
            "Cosmetic & YouTube Ad Hiding (${if (prefs.adBlockCosmeticEnabled) "ON" else "OFF"})",
            "Popup & Redirect Blocker (${if (prefs.adBlockPopupEnabled) "ON" else "OFF"})",
            "Strip Tracking URL Params (${if (prefs.adBlockTrackerStripEnabled) "ON" else "OFF"})",
            "Block 3rd-Party Cookies (${if (prefs.adBlockBlockThirdPartyCookies) "ON" else "OFF"})",
            "Edit Custom Filter Domains"
        )

        AlertDialog.Builder(this)
            .setTitle("Brave-Grade Shields (${totalBlockedCount.get()} session · ${prefs.totalBlockedLifetime} total)")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> prefs.adBlockEnabled = !prefs.adBlockEnabled
                    1 -> prefs.adBlockCosmeticEnabled = !prefs.adBlockCosmeticEnabled
                    2 -> prefs.adBlockPopupEnabled = !prefs.adBlockPopupEnabled
                    3 -> prefs.adBlockTrackerStripEnabled = !prefs.adBlockTrackerStripEnabled
                    4 -> {
                        prefs.adBlockBlockThirdPartyCookies = !prefs.adBlockBlockThirdPartyCookies
                        tabs.forEach {
                            CookieManager.getInstance()
                                .setAcceptThirdPartyCookies(it.webView, !prefs.adBlockBlockThirdPartyCookies)
                        }
                    }
                    5 -> showCustomRulesDialog()
                }
                updateShieldUi()
                if (which in 0..4 && activeTab()?.isHome == false) {
                    activeWebView()?.reload()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showCustomRulesDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (18 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
        }
        val input = EditText(this).apply {
            hint = "One domain per line (e.g. ads.example.com)"
            setText(prefs.customAdBlockRules)
            minLines = 4
        }
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle("Custom AdBlock Rules")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                prefs.customAdBlockRules = input.text?.toString().orEmpty()
                if (activeTab()?.isHome == false) {
                    activeWebView()?.reload()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!handleBackStep()) {
                        finish()
                    }
                }
            }
        )
    }

    override fun onDestroy() {
        fileUploadCallback?.onReceiveValue(null)
        fileUploadCallback = null
        tabs.forEach { it.webView.destroy() }
        tabs.clear()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_url"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private const val MENU_NEW_TAB = 1
        private const val MENU_DESKTOP = 2
        private const val MENU_SHIELDS = 3
        private const val MENU_BACK_ARENA = 4
        private const val MENU_SHARE = 5
        private const val MENU_CLEAR_DATA = 6
        private const val MENU_SETTINGS = 7
    }
}
