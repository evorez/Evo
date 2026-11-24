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
import android.net.http.SslError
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
import android.webkit.SslErrorHandler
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
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.drawerlayout.widget.DrawerLayout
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
        var isHome: Boolean = true,
        val isIncognito: Boolean = false,
        val parentTab: BrowserTab? = null
    )

    private data class HomeShortcut(
        val id: String,
        val title: String,
        val url: String,
        val isArenaApp: Boolean = false,
        val isCustom: Boolean = false,
        val isAddButton: Boolean = false
    )

    private data class DownloadEntry(
        val id: Long,
        val fileName: String,
        val mimeType: String,
        val timestamp: Long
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
        setupSidebar()
        setupBackNavigation()

        val initialUrl = intent.getStringExtra(EXTRA_URL)
        openNewTab(initialUrl, switchTo = true)
    }

    override fun onResume() {
        super.onResume()
        applyVisualTheme()
        refreshHomeStats()
        renderHomeShortcuts()
        renderSidebarDownloads()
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
        val isIncognito = activeTab()?.isIncognito == true
        val lifetime = if (isIncognito) prefs.totalBlockedLifetime else prefs.incrementTotalBlockedLifetime()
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
            binding.browserSidebar.updatePadding(top = bars.top + (14 * resources.displayMetrics.density).toInt(), bottom = bottomPad)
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
        if (activeTab()?.isIncognito == true) {
            return Color.parseColor("#C084FC")
        }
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
                if (dark) Color.argb(220, 7, 8, 12)
                else Color.argb(235, 255, 255, 255)
            )
            setStroke(
                (1.1f * density).toInt().coerceAtLeast(1),
                Color.argb(accentBorderAlpha, r, g, b)
            )
        }
    }

    private fun applyVisualTheme() {
        val isIncognito = activeTab()?.isIncognito == true
        val dark = isDarkUi() || isIncognito
        val bg = if (isIncognito) {
            Color.parseColor("#06040B")
        } else {
            getColor(if (dark) R.color.surface_bg_dark else R.color.surface_bg_light)
        }

        binding.browserDrawerLayout.setBackgroundColor(bg)
        binding.browserRoot.setBackgroundColor(bg)
        binding.browserHomeView.setBackgroundColor(bg)
        binding.browserSidebar.setBackgroundColor(if (dark) Color.parseColor("#050508") else Color.parseColor("#F8FAFC"))

        val accentColor = activeAccentColor()
        binding.homeTechGrid.configure(accentColor, dark, prefs.glossyBlurEnabled)

        binding.cardHomeStats.background = makeTechPanelDrawable(dark, accentColor, 16f, 92)
        binding.homeSearchBar.background = makeTechPanelDrawable(dark, accentColor, 14f, 84)
        binding.omniboxPill.background = makeTechPanelDrawable(dark, accentColor, 14f, 68)
        binding.browserBottomBar.background = makeTechPanelDrawable(dark, accentColor, 16f, 68)
        binding.btnHomeShieldStatus.background = makeTechPanelDrawable(dark, accentColor, 10f, 70)

        binding.btnSidebarIncognito.background = makeTechPanelDrawable(dark, Color.parseColor("#C084FC"), 14f, if (isIncognito) 160 else 72)
        binding.cardSidebarActions.background = makeTechPanelDrawable(dark, accentColor, 14f, 64)
        binding.sidebarDownloadsContainer.background = makeTechPanelDrawable(dark, accentColor, 14f, 64)

        binding.tvHomeBlockedCount.setTextColor(accentColor)
        binding.tvSearchPromptPrefix.setTextColor(accentColor)
        binding.browserProgress.setIndicatorColor(accentColor)
        binding.btnBrowserArena.imageTintList = ColorStateList.valueOf(accentColor)

        binding.tvHomeTechTitle.text = getString(
            if (isIncognito) R.string.browser_incognito_title else R.string.browser_home_tech_title
        )
        binding.tvSidebarModeBadge.text = if (isIncognito) "INCOGNITO" else "STD"
        binding.tvSidebarModeBadge.setTextColor(
            Color.parseColor(if (isIncognito) "#C084FC" else "#22C55E")
        )
        binding.btnSidebarDesktop.text = if (prefs.browserDesktopMode) {
            "${getString(R.string.browser_desktop_site)}: ON"
        } else {
            "${getString(R.string.browser_desktop_site)}: OFF"
        }

        val webBg = bg
        tabs.forEach { tab ->
            tab.webView.setBackgroundColor(webBg)
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(tab.webView.settings, dark)
            }
        }
        updateOmniboxSecurityIcon()
    }

    private fun updateOmniboxSecurityIcon() {
        val tab = activeTab()
        if (tab?.isIncognito == true) {
            binding.ivOmniboxIcon.setImageResource(R.drawable.ic_incognito)
            binding.ivOmniboxIcon.setColorFilter(Color.parseColor("#C084FC"))
            return
        }
        val url = tab?.webView?.url.orEmpty()
        if (tab?.isHome == false && url.startsWith("https://", ignoreCase = true)) {
            binding.ivOmniboxIcon.setImageResource(R.drawable.ic_lock)
            binding.ivOmniboxIcon.setColorFilter(Color.parseColor("#22C55E"))
        } else if (tab?.isHome == false && url.startsWith("http://", ignoreCase = true)) {
            binding.ivOmniboxIcon.setImageResource(R.drawable.ic_lock)
            binding.ivOmniboxIcon.setColorFilter(Color.parseColor("#F59E0B"))
        } else {
            binding.ivOmniboxIcon.setImageResource(R.drawable.ic_search)
            binding.ivOmniboxIcon.clearColorFilter()
        }
    }

    private fun buildCleanChromeUa(rawUa: String): String {
        val chromeMatch = Regex("Chrome/([\\d.]+)").find(rawUa)
        val chromeVer = chromeMatch?.groupValues?.getOrNull(1) ?: "130.0.0.0"
        return "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVer Mobile Safari/537.36"
    }

    private fun activeTab(): BrowserTab? = tabs.getOrNull(activeTabIndex)

    private fun activeWebView(): WebView? = activeTab()?.webView

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTabWebView(isIncognito: Boolean): WebView {
        val wv = WebView(this)
        wv.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        // Allow OAuth cookies by default so GitHub <-> Google login works seamlessly; user can enable strict blocking in Shields.
        cm.setAcceptThirdPartyCookies(wv, !prefs.adBlockBlockThirdPartyCookies)

        wv.addJavascriptInterface(adBlockBridge, "__arenaAdBlock")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv, documentStartScript, setOf("*"))
        }

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = !isIncognito
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            // Required for GitHub "Continue with Google" / OAuth popups; ungestured ad popups are still blocked in onCreateWindow.
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            // Strict HTTPS mixed-content protection so Google/sites don't flag insecure mixed content.
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = false
            if (isIncognito) {
                cacheMode = WebSettings.LOAD_NO_CACHE
            }

            if (defaultMobileUa.isEmpty()) {
                defaultMobileUa = buildCleanChromeUa(userAgentString)
            }
            userAgentString = if (prefs.browserDesktopMode) DESKTOP_UA else defaultMobileUa
        }

        // Prevent Android WebView from sending X-Requested-With: com.arenalauncher.app (which triggers Google's "browser may not be secure" warning).
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(wv.settings, emptySet())
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(wv.settings, true)
        }

        val dark = isDarkUi() || isIncognito
        wv.setBackgroundColor(getColor(if (dark) R.color.surface_bg_dark else R.color.surface_bg_light))
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, dark)
        }

        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val request = DownloadManager.Request(Uri.parse(url))
                val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
                request.setMimeType(resolvedMime)
                request.addRequestHeader("User-Agent", userAgent)
                val cookies = CookieManager.getInstance().getCookie(url)
                if (!cookies.isNullOrBlank()) {
                    request.addRequestHeader("Cookie", cookies)
                }
                val fileName = URLUtil.guessFileName(url, contentDisposition, resolvedMime)
                request.setTitle(fileName)
                request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val downloadId = dm.enqueue(request)
                recordDownloadEntry(downloadId, fileName, resolvedMime)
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
                    updateOmniboxSecurityIcon()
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
                    updateOmniboxSecurityIcon()
                    updateNavButtons()
                }
                AdBlockEngine.injectCosmeticRules(view, url, prefs)
                CookieManager.getInstance().flush()
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                handler?.cancel()
                val host = error?.url?.let { Uri.parse(it).host } ?: "this site"
                Toast.makeText(
                    this@BrowserActivity,
                    "Blocked unsafe SSL certificate on $host",
                    Toast.LENGTH_LONG
                ).show()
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
                val sourceTab = tabs.firstOrNull { it.webView == view }
                val newTab = openNewTab(
                    url = null,
                    switchTo = true,
                    openAsWebPage = true,
                    isIncognito = sourceTab?.isIncognito == true,
                    parentTab = sourceTab
                )
                transport.webView = newTab
                resultMsg.sendToTarget()
                return true
            }

            override fun onCloseWindow(window: WebView?) {
                val idx = tabs.indexOfFirst { it.webView == window }
                if (idx >= 0) {
                    val parent = tabs[idx].parentTab
                    closeTab(idx)
                    if (parent != null) {
                        val parentIdx = tabs.indexOf(parent)
                        if (parentIdx >= 0) {
                            switchToTab(parentIdx)
                        }
                    }
                }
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
        openAsWebPage: Boolean = !url.isNullOrBlank(),
        isIncognito: Boolean = activeTab()?.isIncognito == true && url == null && !openAsWebPage,
        parentTab: BrowserTab? = null
    ): WebView {
        val wv = createTabWebView(isIncognito)
        val tab = BrowserTab(
            webView = wv,
            isHome = !openAsWebPage,
            isIncognito = isIncognito,
            parentTab = parentTab
        )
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

        applyVisualTheme()
        renderHomeShortcuts()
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
        updateOmniboxSecurityIcon()
        updateNavButtons()
    }

    private fun leaveHomeOnTab(tab: BrowserTab) {
        tab.isHome = false
        if (tab == activeTab()) {
            binding.browserHomeView.visibility = View.GONE
            tab.webView.visibility = View.VISIBLE
        }
        updateOmniboxSecurityIcon()
        updateNavButtons()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        binding.webContainer.removeView(removed.webView)
        if (removed.isIncognito) {
            removed.webView.clearHistory()
            removed.webView.clearFormData()
            removed.webView.clearCache(true)
        }
        removed.webView.destroy()

        if (tabs.isEmpty()) {
            openNewTab(null, switchTo = true, isIncognito = false)
            return
        }
        val next = index.coerceAtMost(tabs.lastIndex)
        switchToTab(next)
    }

    private fun closeAllIncognitoTabs() {
        val incognitoIndices = tabs.indices.filter { tabs[it].isIncognito }.sortedDescending()
        for (idx in incognitoIndices) {
            val removed = tabs.removeAt(idx)
            binding.webContainer.removeView(removed.webView)
            removed.webView.clearHistory()
            removed.webView.clearFormData()
            removed.webView.clearCache(true)
            removed.webView.destroy()
        }
        CookieManager.getInstance().flush()
        if (tabs.isEmpty()) {
            openNewTab(null, switchTo = true, isIncognito = false)
        } else {
            switchToTab(activeTabIndex.coerceAtMost(tabs.lastIndex))
        }
        Toast.makeText(this, "Closed incognito session", Toast.LENGTH_SHORT).show()
    }

    private fun updateTabCount() {
        binding.tvTabCount.text = tabs.size.toString()
    }

    private fun updateNavButtons() {
        val tab = activeTab()
        val canBack = if (tab?.isHome == true) {
            !tab.webView.url.isNullOrBlank()
        } else {
            tab?.webView?.canGoBack() == true || tab != null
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

    private fun loadDownloadEntries(): MutableList<DownloadEntry> {
        val list = mutableListOf<DownloadEntry>()
        val raw = prefs.browserDownloadsJson
        if (raw.isBlank()) return list
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("id", -1L)
                val name = obj.optString("name")
                val mime = obj.optString("mime", "application/octet-stream")
                val ts = obj.optLong("ts", 0L)
                if (id >= 0L && name.isNotBlank()) {
                    list.add(DownloadEntry(id, name, mime, ts))
                }
            }
        } catch (_: Exception) {
            // Ignore malformed download metadata.
        }
        return list
    }

    private fun saveDownloadEntries(entries: List<DownloadEntry>) {
        val arr = JSONArray()
        entries.take(30).forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("name", entry.fileName)
                    put("mime", entry.mimeType)
                    put("ts", entry.timestamp)
                }
            )
        }
        prefs.browserDownloadsJson = arr.toString()
    }

    private fun recordDownloadEntry(id: Long, fileName: String, mimeType: String) {
        val list = loadDownloadEntries()
        list.add(0, DownloadEntry(id, fileName, mimeType, System.currentTimeMillis()))
        saveDownloadEntries(list)
        runOnUiThread { renderSidebarDownloads() }
    }

    private fun renderSidebarDownloads() {
        val container = binding.sidebarDownloadsContainer
        container.removeAllViews()

        val entries = loadDownloadEntries()
        val dark = isDarkUi() || activeTab()?.isIncognito == true
        val primary = if (dark) Color.WHITE else Color.parseColor("#0F172A")
        val secondary = if (dark) Color.parseColor("#94A3B8") else Color.parseColor("#475569")
        val density = resources.displayMetrics.density

        if (entries.isEmpty()) {
            val empty = TextView(this).apply {
                text = getString(R.string.browser_downloads_empty)
                textSize = 11.5f
                setTextColor(secondary)
                setPadding((8 * density).toInt(), (10 * density).toInt(), (8 * density).toInt(), (10 * density).toInt())
            }
            container.addView(empty)
            return
        }

        val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        entries.take(15).forEachIndexed { idx, entry ->
            var statusLabel = "Completed"
            var sizeLabel = ""
            try {
                val query = DownloadManager.Query().setFilterById(entry.id)
                dm.query(query)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                        val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                        val soFarIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                        val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else -1
                        val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
                        val soFar = if (soFarIdx >= 0) cursor.getLong(soFarIdx) else 0L

                        statusLabel = when (status) {
                            DownloadManager.STATUS_SUCCESSFUL -> "Ready · Tap to open"
                            DownloadManager.STATUS_RUNNING -> if (total > 0) "${(soFar * 100 / total)}%" else "Downloading…"
                            DownloadManager.STATUS_PENDING -> "Queued…"
                            DownloadManager.STATUS_PAUSED -> "Paused"
                            DownloadManager.STATUS_FAILED -> "Failed"
                            else -> "Saved"
                        }
                        if (total > 0) {
                            sizeLabel = if (total >= 1024 * 1024) {
                                String.format(" · %.1f MB", total / (1024f * 1024f))
                            } else {
                                " · ${total / 1024} KB"
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Keep fallback status.
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                isFocusable = true
                setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
                setOnClickListener {
                    openDownloadedFile(dm, entry)
                }
            }

            val tvName = TextView(this).apply {
                text = entry.fileName
                textSize = 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                setTextColor(primary)
                typeface = android.graphics.Typeface.MONOSPACE
            }

            val tvMeta = TextView(this).apply {
                text = "$statusLabel$sizeLabel"
                textSize = 10.5f
                setTextColor(secondary)
                setPadding(0, (2 * density).toInt(), 0, 0)
            }

            row.addView(tvName)
            row.addView(tvMeta)
            container.addView(row)

            if (idx < entries.take(15).lastIndex) {
                val divider = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        1
                    )
                    setBackgroundColor(if (dark) Color.parseColor("#18FFFFFF") else Color.parseColor("#140F172A"))
                }
                container.addView(divider)
            }
        }
    }

    private fun openDownloadedFile(dm: DownloadManager, entry: DownloadEntry) {
        try {
            val uri = dm.getUriForDownloadedFile(entry.id)
            if (uri == null) {
                Toast.makeText(this, "File not ready or moved from Downloads", Toast.LENGTH_SHORT).show()
                return
            }
            val openIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, entry.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(openIntent, entry.fileName))
        } catch (_: Exception) {
            Toast.makeText(this, "No app found to open ${entry.fileName}", Toast.LENGTH_SHORT).show()
        }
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

        val dark = isDarkUi() || activeTab()?.isIncognito == true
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
                    typeface = android.graphics.Typeface.create(
                        android.graphics.Typeface.MONOSPACE,
                        android.graphics.Typeface.BOLD
                    )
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

    private fun setupSidebar() {
        binding.browserDrawerLayout.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: View) {
                renderSidebarDownloads()
                applyVisualTheme()
            }
        })

        binding.btnSidebarIncognito.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            openNewTab(null, switchTo = true, isIncognito = true)
            Toast.makeText(this, "Incognito tab opened", Toast.LENGTH_SHORT).show()
        }

        binding.btnSidebarNewTab.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            openNewTab(null, switchTo = true, isIncognito = false)
        }

        binding.btnSidebarDesktop.setOnClickListener {
            prefs.browserDesktopMode = !prefs.browserDesktopMode
            val nextUa = if (prefs.browserDesktopMode) DESKTOP_UA else defaultMobileUa
            tabs.forEach { it.webView.settings.userAgentString = nextUa }
            applyVisualTheme()
            if (activeTab()?.isHome == false) {
                activeWebView()?.reload()
            }
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
        }

        binding.btnSidebarShields.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            showAdBlockShieldsDialog()
        }

        binding.btnSidebarArena.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            openArenaDirect()
        }

        binding.btnSidebarShare.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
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
        }

        binding.btnSidebarClear.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            tabs.forEach { it.webView.clearCache(true) }
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            Toast.makeText(this, "Browser cache & cookies cleared", Toast.LENGTH_SHORT).show()
        }

        binding.btnSidebarSettings.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            startActivity(Intent(this, SetupActivity::class.java))
        }

        binding.btnClearDownloads.setOnClickListener {
            saveDownloadEntries(emptyList())
            renderSidebarDownloads()
        }

        renderSidebarDownloads()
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

        binding.btnBrowserMenu.setOnClickListener {
            if (binding.browserDrawerLayout.isDrawerOpen(GravityCompat.END)) {
                binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            } else {
                binding.browserDrawerLayout.openDrawer(GravityCompat.END)
            }
        }
    }

    private fun handleBackStep(): Boolean {
        if (binding.browserDrawerLayout.isDrawerOpen(GravityCompat.END)) {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            return true
        }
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
            val modeTag = if (tab.isIncognito) "[Incognito] " else ""
            val title = if (tab.isHome) {
                if (tab.isIncognito) "Incognito Home" else getString(R.string.browser_home_title)
            } else {
                tab.webView.title?.takeIf { it.isNotBlank() } ?: (tab.webView.url ?: "Tab ${idx + 1}")
            }
            val prefix = if (idx == activeTabIndex) "● " else ""
            "$prefix$modeTag$title"
        }.toTypedArray()

        val hasIncognito = tabs.any { it.isIncognito }
        val builder = AlertDialog.Builder(this)
            .setTitle("Tabs (${tabs.size})")
            .setItems(items) { _, which ->
                switchToTab(which)
            }
            .setPositiveButton("New Tab") { _, _ ->
                openNewTab(null, switchTo = true, isIncognito = false)
            }
            .setNegativeButton("Incognito") { _, _ ->
                openNewTab(null, switchTo = true, isIncognito = true)
            }

        if (hasIncognito) {
            builder.setNeutralButton("Close Incognito") { _, _ ->
                closeAllIncognitoTabs()
            }
        } else {
            builder.setNeutralButton("Close Tab") { _, _ ->
                closeTab(activeTabIndex)
            }
        }
        builder.show()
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
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
    }
}
