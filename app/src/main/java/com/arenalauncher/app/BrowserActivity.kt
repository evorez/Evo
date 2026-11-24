package com.arenalauncher.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.text.TextUtils
import android.util.Patterns
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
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
import android.widget.ProgressBar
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
        val parentTab: BrowserTab? = null,
        var thumbnail: Bitmap? = null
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
    private var shieldsDirtyReload = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var customVideoView: View? = null
    private var customVideoCallback: WebChromeClient.CustomViewCallback? = null

    private val downloadsListener: () -> Unit = {
        runOnUiThread {
            if (!isFinishing && !isDestroyed) {
                renderSidebarDownloads()
            }
        }
    }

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
        setupTabSwitcherOverlay()
        setupShieldsOverlay()
        setupBackNavigation()

        FastDownloadEngine.addListener(downloadsListener)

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
            if (binding.shieldsOverlay.visibility == View.VISIBLE) {
                updateShieldsTelemetryText()
            }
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
            // Safe fallback if ServiceWorkerController is unavailable.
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

        ViewCompat.setOnApplyWindowInsetsListener(binding.browserFrameWrapper) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottomPad = maxOf(bars.bottom, ime.bottom)
            view.updatePadding(top = bars.top, bottom = bottomPad)
            binding.browserSidebar.updatePadding(
                top = bars.top + (14 * resources.displayMetrics.density).toInt(),
                bottom = bottomPad
            )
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
        accentBorderAlpha: Int = 78,
        fillAlpha: Int = 228
    ): GradientDrawable {
        val density = resources.displayMetrics.density
        val r = Color.red(accentColor)
        val g = Color.green(accentColor)
        val b = Color.blue(accentColor)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerDp * density
            setColor(
                if (dark) Color.argb(fillAlpha, 8, 9, 14)
                else Color.argb(242, 255, 255, 255)
            )
            setStroke(
                (1.15f * density).toInt().coerceAtLeast(1),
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
        binding.tabSwitcherOverlay.setBackgroundColor(
            if (dark) Color.parseColor("#F2050508") else Color.parseColor("#F2F8FAFC")
        )

        val accentColor = activeAccentColor()
        binding.homeTechGrid.configure(accentColor, dark, prefs.glossyBlurEnabled)

        binding.cardHomeStats.background = makeTechPanelDrawable(dark, accentColor, 16f, 92)
        binding.omniboxPill.background = makeTechPanelDrawable(dark, accentColor, 14f, 68)
        binding.browserBottomBar.background = makeTechPanelDrawable(dark, accentColor, 16f, 68)
        binding.btnHomeShieldStatus.background = makeTechPanelDrawable(dark, accentColor, 10f, 70)
        binding.tabSwipeHud.background = makeTechPanelDrawable(dark, accentColor, 18f, 165, 240)
        binding.tabSwipeHud.setTextColor(if (dark) Color.WHITE else Color.parseColor("#0F172A"))

        binding.btnSidebarIncognito.background = makeTechPanelDrawable(
            dark,
            Color.parseColor("#C084FC"),
            14f,
            if (isIncognito) 160 else 72
        )
        binding.cardSidebarActions.background = makeTechPanelDrawable(dark, accentColor, 14f, 64)
        binding.sidebarDownloadsContainer.background = makeTechPanelDrawable(dark, accentColor, 14f, 64)

        binding.shieldsCard.background = makeTechPanelDrawable(dark, accentColor, 20f, 110, 246)
        binding.btnShieldsCustomRules.background = makeTechPanelDrawable(dark, accentColor, 12f, 85)
        binding.btnTabsDone.background = makeTechPanelDrawable(dark, accentColor, 10f, 90)
        binding.btnTabsClosePrivate.background = makeTechPanelDrawable(dark, Color.parseColor("#C084FC"), 10f, 100)
        binding.btnTabsAddNormal.background = makeTechPanelDrawable(dark, accentColor, 14f, 82)
        binding.btnTabsAddIncognito.background = makeTechPanelDrawable(dark, Color.parseColor("#C084FC"), 14f, 95)

        val switchThumbTint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(accentColor, Color.parseColor("#94A3B8"))
        )
        val r = Color.red(accentColor)
        val g = Color.green(accentColor)
        val b = Color.blue(accentColor)
        val switchTrackTint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Color.argb(110, r, g, b), Color.argb(65, 148, 163, 184))
        )
        listOf(
            binding.swShieldsMaster,
            binding.swShieldsCosmetic,
            binding.swShieldsPopups,
            binding.swShieldsTracking,
            binding.swShieldsCookies
        ).forEach { sw ->
            sw.thumbTintList = switchThumbTint
            sw.trackTintList = switchTrackTint
        }

        binding.tvHomeBlockedCount.setTextColor(accentColor)
        binding.browserProgress.setIndicatorColor(accentColor)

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

        tabs.forEach { tab ->
            tab.webView.setBackgroundColor(bg)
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
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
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

        // High-speed 1DM-style parallel multi-connection downloader
        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
            val fileName = URLUtil.guessFileName(url, contentDisposition, resolvedMime)
            if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                val item = FastDownloadEngine.enqueue(
                    context = this,
                    url = url,
                    fileName = fileName,
                    mimeType = resolvedMime,
                    userAgent = userAgent
                )
                renderSidebarDownloads()
                Toast.makeText(
                    this,
                    "1DM Turbo Download started: ${item.fileName}",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                // Fallback for blob:/data: URIs
                try {
                    val request = DownloadManager.Request(Uri.parse(url))
                    request.setMimeType(resolvedMime)
                    request.setTitle(fileName)
                    request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                    val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                    dm.enqueue(request)
                    Toast.makeText(this, "Downloading $fileName", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this, "Unsupported download URL", Toast.LENGTH_SHORT).show()
                }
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
                tabs.firstOrNull { it.webView == view }?.let { captureTabThumbnail(it) }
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

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) {
                    callback?.onCustomViewHidden()
                    return
                }
                if (customVideoView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                enterFullscreenVideo(view, callback)
            }

            override fun onHideCustomView() {
                exitFullscreenVideo()
            }
        }

        return wv
    }

    private fun enterFullscreenVideo(view: View, callback: WebChromeClient.CustomViewCallback?) {
        customVideoView = view
        customVideoCallback = callback
        binding.fullscreenVideoContainer.removeAllViews()
        binding.fullscreenVideoContainer.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        binding.fullscreenVideoContainer.visibility = View.VISIBLE
        binding.fullscreenVideoContainer.bringToFront()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        hideSystemBars()
    }

    private fun exitFullscreenVideo() {
        val view = customVideoView ?: return
        binding.fullscreenVideoContainer.removeView(view)
        binding.fullscreenVideoContainer.visibility = View.GONE
        customVideoView = null
        val cb = customVideoCallback
        customVideoCallback = null
        try {
            cb?.onCustomViewHidden()
        } catch (_: Exception) {
            // Safe ignore if callback already released.
        }
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (!prefs.keepScreenOn) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        if (!prefs.immersiveMode) {
            WindowCompat.getInsetsController(window, window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun captureTabThumbnail(tab: BrowserTab) {
        if (tab.isHome || tab.webView.width <= 0 || tab.webView.height <= 0) return
        try {
            val targetW = 300
            val targetH = ((targetW.toFloat() / tab.webView.width) * tab.webView.height)
                .toInt()
                .coerceIn(180, 420)
            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.RGB_565)
            val canvas = Canvas(bmp)
            val scale = targetW.toFloat() / tab.webView.width.toFloat()
            canvas.scale(scale, scale)
            canvas.translate(-tab.webView.scrollX.toFloat(), -tab.webView.scrollY.toFloat())
            tab.webView.draw(canvas)
            tab.thumbnail?.recycle()
            tab.thumbnail = bmp
        } catch (_: Exception) {
            // Safe ignore if hardware canvas is unavailable.
        }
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
        // Add beneath browserHomeView so homepage stays cleanly layered when isHome == true
        binding.webContainer.addView(wv, 0)
        if (switchTo) {
            switchToTab(tabs.lastIndex)
        } else {
            wv.visibility = View.INVISIBLE
            wv.isClickable = false
            wv.isFocusable = false
            updateTabCount()
        }
        if (!url.isNullOrBlank()) {
            loadInputOrUrl(url, tab)
        }
        return wv
    }

    private fun switchToTab(index: Int) {
        if (index !in tabs.indices) return
        activeTab()?.let { prev ->
            if (!prev.isHome) captureTabThumbnail(prev)
        }
        activeTabIndex = index
        val active = activeTab() ?: return

        // Keep background tabs alive with View.INVISIBLE instead of GONE/onPause so they never reload
        tabs.forEachIndexed { i, tab ->
            val isActiveWeb = (i == activeTabIndex && !tab.isHome)
            tab.webView.visibility = if (isActiveWeb) View.VISIBLE else View.INVISIBLE
            tab.webView.isClickable = isActiveWeb
            tab.webView.isFocusable = isActiveWeb
            if (isActiveWeb) {
                tab.webView.bringToFront()
            }
        }

        if (active.isHome) {
            binding.browserHomeView.visibility = View.VISIBLE
            binding.browserHomeView.bringToFront()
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
        if (!tab.isHome) captureTabThumbnail(tab)
        tab.isHome = true
        tab.webView.visibility = View.INVISIBLE
        tab.webView.isClickable = false
        tab.webView.isFocusable = false
        binding.browserHomeView.visibility = View.VISIBLE
        binding.browserHomeView.bringToFront()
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
            tab.webView.isClickable = true
            tab.webView.isFocusable = true
            tab.webView.bringToFront()
        }
        updateOmniboxSecurityIcon()
        updateNavButtons()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        removed.thumbnail?.recycle()
        removed.thumbnail = null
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
            removed.thumbnail?.recycle()
            removed.thumbnail = null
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
            binding.ivShieldsPanelIcon.setColorFilter(green)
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
            binding.ivShieldsPanelIcon.setColorFilter(muted)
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

    private fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "…"
        return when {
            bytes >= 1024L * 1024L * 1024L -> String.format("%.2f GB", bytes / (1024f * 1024f * 1024f))
            bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024f * 1024f))
            bytes >= 1024L -> "${bytes / 1024L} KB"
            else -> "$bytes B"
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

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etBrowserUrl.windowToken, 0)
        binding.etBrowserUrl.clearFocus()
    }

    private fun renderSidebarDownloads() {
        val container = binding.sidebarDownloadsContainer
        container.removeAllViews()

        val entries = FastDownloadEngine.getItems(this)
        val dark = isDarkUi() || activeTab()?.isIncognito == true
        val primary = if (dark) Color.WHITE else Color.parseColor("#0F172A")
        val secondary = if (dark) Color.parseColor("#94A3B8") else Color.parseColor("#475569")
        val accent = activeAccentColor()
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

        entries.take(15).forEachIndexed { idx, entry ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                isFocusable = true
                setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
                setOnClickListener {
                    when (entry.status) {
                        FastDownloadEngine.Status.COMPLETED -> openDownloadedItem(entry)
                        FastDownloadEngine.Status.DOWNLOADING,
                        FastDownloadEngine.Status.PROBING -> FastDownloadEngine.pause(this@BrowserActivity, entry.id)
                        FastDownloadEngine.Status.PAUSED,
                        FastDownloadEngine.Status.FAILED -> FastDownloadEngine.resume(this@BrowserActivity, entry.id)
                        FastDownloadEngine.Status.CANCELED -> FastDownloadEngine.resume(this@BrowserActivity, entry.id)
                    }
                }
            }

            val topLine = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvName = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = entry.fileName
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                setTextColor(primary)
                typeface = android.graphics.Typeface.MONOSPACE
            }

            val tvAction = TextView(this).apply {
                textSize = 10f
                typeface = android.graphics.Typeface.MONOSPACE
                setPadding((6 * density).toInt(), (2 * density).toInt(), (2 * density).toInt(), (2 * density).toInt())
                when (entry.status) {
                    FastDownloadEngine.Status.DOWNLOADING,
                    FastDownloadEngine.Status.PROBING -> {
                        text = "PAUSE"
                        setTextColor(accent)
                    }
                    FastDownloadEngine.Status.PAUSED,
                    FastDownloadEngine.Status.FAILED -> {
                        text = "RESUME"
                        setTextColor(Color.parseColor("#22C55E"))
                    }
                    FastDownloadEngine.Status.COMPLETED -> {
                        text = "OPEN"
                        setTextColor(Color.parseColor("#22C55E"))
                    }
                    FastDownloadEngine.Status.CANCELED -> {
                        text = "RETRY"
                        setTextColor(secondary)
                    }
                }
            }

            topLine.addView(tvName)
            topLine.addView(tvAction)
            row.addView(topLine)

            val pct = if (entry.totalBytes > 0L) {
                ((entry.downloadedBytes * 100L) / entry.totalBytes).toInt().coerceIn(0, 100)
            } else {
                0
            }

            if (entry.status == FastDownloadEngine.Status.DOWNLOADING ||
                entry.status == FastDownloadEngine.Status.PROBING ||
                entry.status == FastDownloadEngine.Status.PAUSED
            ) {
                val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (4 * density).toInt()
                    ).apply {
                        topMargin = (5 * density).toInt()
                    }
                    max = 100
                    isIndeterminate = entry.status == FastDownloadEngine.Status.PROBING || entry.totalBytes <= 0L
                    progress = pct
                    progressTintList = ColorStateList.valueOf(accent)
                }
                row.addView(bar)
            }

            val metaLine = when (entry.status) {
                FastDownloadEngine.Status.PROBING -> "Probing parallel streams…"
                FastDownloadEngine.Status.DOWNLOADING -> {
                    val speedText = if (entry.speedBytesPerSec > 0) "${formatBytes(entry.speedBytesPerSec)}/s" else "…"
                    val sizeText = if (entry.totalBytes > 0) {
                        "${formatBytes(entry.downloadedBytes)} / ${formatBytes(entry.totalBytes)} ($pct%)"
                    } else {
                        formatBytes(entry.downloadedBytes)
                    }
                    "${entry.threadsUsed}x · $speedText · $sizeText"
                }
                FastDownloadEngine.Status.PAUSED -> "Paused · ${formatBytes(entry.downloadedBytes)} · Tap to resume"
                FastDownloadEngine.Status.COMPLETED -> "${formatBytes(entry.totalBytes)} · ${entry.threadsUsed}x Turbo · Tap to open"
                FastDownloadEngine.Status.FAILED -> "Failed · Tap to retry"
                FastDownloadEngine.Status.CANCELED -> "Canceled"
            }

            val tvMeta = TextView(this).apply {
                text = metaLine
                textSize = 10f
                setTextColor(secondary)
                setPadding(0, (3 * density).toInt(), 0, 0)
            }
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

    private fun openDownloadedItem(entry: FastDownloadEngine.DownloadItem) {
        if (entry.contentUri.isBlank()) {
            Toast.makeText(this, "File URI unavailable", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val uri = Uri.parse(entry.contentUri)
            val openIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, entry.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(openIntent, entry.fileName))
        } catch (_: Exception) {
            Toast.makeText(this, "No app found to open ${entry.fileName}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupSidebar() {
        // Sidebar opens ONLY via tapping the 3-dots menu button (never via edge swipe)
        binding.browserDrawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
        binding.browserDrawerLayout.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: View) {
                binding.browserDrawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
                renderSidebarDownloads()
                applyVisualTheme()
            }

            override fun onDrawerClosed(drawerView: View) {
                binding.browserDrawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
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
            openShieldsPanel()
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
            FastDownloadEngine.clearHistory(this)
            renderSidebarDownloads()
        }

        renderSidebarDownloads()
    }

    private fun setupTabSwitcherOverlay() {
        binding.btnTabsDone.setOnClickListener {
            binding.tabSwitcherOverlay.visibility = View.GONE
        }

        binding.btnTabsAddNormal.setOnClickListener {
            binding.tabSwitcherOverlay.visibility = View.GONE
            openNewTab(null, switchTo = true, isIncognito = false)
        }

        binding.btnTabsAddIncognito.setOnClickListener {
            binding.tabSwitcherOverlay.visibility = View.GONE
            openNewTab(null, switchTo = true, isIncognito = true)
        }

        binding.btnTabsClosePrivate.setOnClickListener {
            closeAllIncognitoTabs()
            if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
                renderTabCards()
            }
        }
    }

    private fun openTabSwitcher() {
        activeTab()?.let { if (!it.isHome) captureTabThumbnail(it) }
        applyVisualTheme()
        renderTabCards()
        binding.tabSwitcherOverlay.visibility = View.VISIBLE
        binding.tabSwitcherOverlay.bringToFront()
    }

    private fun renderTabCards() {
        val container = binding.tabCardsContainer
        container.removeAllViews()

        val hasIncognito = tabs.any { it.isIncognito }
        binding.btnTabsClosePrivate.visibility = if (hasIncognito) View.VISIBLE else View.GONE
        binding.tvTabSwitcherTitle.text = "${getString(R.string.browser_tabs_header)} (${tabs.size})"

        val dark = isDarkUi() || activeTab()?.isIncognito == true
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density
        val gap = (10 * density).toInt()

        val pairs = tabs.withIndex().chunked(2)
        pairs.forEachIndexed { rowIdx, rowTabs ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (rowIdx > 0) topMargin = gap
                }
            }

            for (col in 0 until 2) {
                val indexed = rowTabs.getOrNull(col)
                if (indexed == null) {
                    val spacer = View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply {
                            marginStart = gap
                        }
                    }
                    row.addView(spacer)
                    continue
                }
                val card = buildTabCard(indexed.index, indexed.value, dark, accent, density)
                card.layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    if (col > 0) marginStart = gap
                }
                row.addView(card)
            }
            container.addView(row)
        }
    }

    private fun buildTabCard(
        index: Int,
        tab: BrowserTab,
        dark: Boolean,
        accent: Int,
        density: Float
    ): View {
        val isActive = index == activeTabIndex
        val cardColor = if (tab.isIncognito) Color.parseColor("#C084FC") else accent
        val cardRadius = 16f * density
        val borderWidth = if (isActive) (2.0f * density).toInt() else (1.0f * density).toInt()
        val r = Color.red(cardColor)
        val g = Color.green(cardColor)
        val b = Color.blue(cardColor)

        val cardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cardRadius
            setColor(
                when {
                    tab.isIncognito -> Color.parseColor("#110B1C")
                    dark -> Color.parseColor("#0D0F16")
                    else -> Color.WHITE
                }
            )
            setStroke(
                borderWidth,
                if (isActive) cardColor else Color.argb(72, r, g, b)
            )
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            clipToOutline = true
            isClickable = true
            isFocusable = true
            setOnClickListener {
                binding.tabSwitcherOverlay.visibility = View.GONE
                switchToTab(index)
            }
        }

        val primaryText = if (dark || tab.isIncognito) Color.WHITE else Color.parseColor("#0F172A")
        val secondaryText = if (dark || tab.isIncognito) Color.parseColor("#94A3B8") else Color.parseColor("#475569")

        // Card header bar with title + close X
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * density).toInt(), (8 * density).toInt(), (6 * density).toInt(), (6 * density).toInt())
        }

        val titleText = when {
            tab.isHome && tab.isIncognito -> "Incognito Home"
            tab.isHome -> "Arena Browser"
            else -> tab.webView.title?.takeIf { it.isNotBlank() }
                ?: Uri.parse(tab.webView.url ?: "").host
                ?: "Tab ${index + 1}"
        }

        val tvTitle = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            text = titleText
            textSize = 11.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(primaryText)
            typeface = android.graphics.Typeface.MONOSPACE
        }

        val btnClose = ImageView(this).apply {
            val size = (24 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size)
            val pad = (5 * density).toInt()
            setPadding(pad, pad, pad, pad)
            setImageResource(R.drawable.ic_close)
            setColorFilter(secondaryText)
            setOnClickListener {
                closeTab(index)
                renderTabCards()
            }
        }

        header.addView(tvTitle)
        header.addView(btnClose)
        card.addView(header)

        // Card visual preview pane
        val previewBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (128 * density).toInt()
            )
            setBackgroundColor(
                when {
                    tab.isIncognito -> Color.parseColor("#090612")
                    dark -> Color.parseColor("#07080D")
                    else -> Color.parseColor("#F1F5F9")
                }
            )
        }

        val bmp = tab.thumbnail
        if (!tab.isHome && bmp != null && !bmp.isRecycled) {
            val iv = ImageView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageBitmap(bmp)
            }
            previewBox.addView(iv)
        } else {
            val badge = LinearLayout(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }
            val icon = ImageView(this).apply {
                val sz = (26 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                setImageResource(if (tab.isIncognito) R.drawable.ic_incognito else R.drawable.ic_brand_mark)
                imageTintList = ColorStateList.valueOf(cardColor)
            }
            val sub = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6 * density).toInt() }
                text = if (tab.isIncognito) "PRIVATE" else if (tab.isHome) "HUD HOME" else "LOADING"
                textSize = 9.5f
                typeface = android.graphics.Typeface.MONOSPACE
                setTextColor(cardColor)
            }
            badge.addView(icon)
            badge.addView(sub)
            previewBox.addView(badge)
        }

        if (tab.isIncognito) {
            val privPill = TextView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.START
                ).apply {
                    val m = (6 * density).toInt()
                    setMargins(m, m, m, m)
                }
                text = "INCOGNITO"
                textSize = 8.5f
                typeface = android.graphics.Typeface.MONOSPACE
                setTextColor(Color.parseColor("#C084FC"))
                setPadding((6 * density).toInt(), (2 * density).toInt(), (6 * density).toInt(), (2 * density).toInt())
                setBackgroundColor(Color.parseColor("#CC0A0614"))
            }
            previewBox.addView(privPill)
        }

        card.addView(previewBox)

        // Card domain footer
        val domainText = when {
            tab.isHome -> "arena://home"
            else -> Uri.parse(tab.webView.url ?: "").host ?: (tab.webView.url ?: "")
        }
        val tvDomain = TextView(this).apply {
            text = domainText
            textSize = 10f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(if (isActive) cardColor else secondaryText)
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (8 * density).toInt())
        }
        card.addView(tvDomain)

        return card
    }

    private fun setupShieldsOverlay() {
        binding.shieldsOverlay.setOnClickListener {
            closeShieldsPanel()
        }
        binding.shieldsCard.setOnClickListener {
            // Consume clicks inside the card so tapping the panel doesn't dismiss it.
        }
        binding.btnShieldsClose.setOnClickListener {
            closeShieldsPanel()
        }
        binding.btnShieldsCustomRules.setOnClickListener {
            showCustomRulesDialog()
        }
    }

    private fun openShieldsPanel() {
        shieldsDirtyReload = false
        applyVisualTheme()
        updateShieldsTelemetryText()

        // Detach listeners before setting checked state
        binding.swShieldsMaster.setOnCheckedChangeListener(null)
        binding.swShieldsCosmetic.setOnCheckedChangeListener(null)
        binding.swShieldsPopups.setOnCheckedChangeListener(null)
        binding.swShieldsTracking.setOnCheckedChangeListener(null)
        binding.swShieldsCookies.setOnCheckedChangeListener(null)

        binding.swShieldsMaster.isChecked = prefs.adBlockEnabled
        binding.swShieldsCosmetic.isChecked = prefs.adBlockCosmeticEnabled
        binding.swShieldsPopups.isChecked = prefs.adBlockPopupEnabled
        binding.swShieldsTracking.isChecked = prefs.adBlockTrackerStripEnabled
        binding.swShieldsCookies.isChecked = prefs.adBlockBlockThirdPartyCookies

        binding.swShieldsMaster.setOnCheckedChangeListener { _, isChecked ->
            prefs.adBlockEnabled = isChecked
            shieldsDirtyReload = true
            updateShieldUi()
            updateShieldsTelemetryText()
        }
        binding.swShieldsCosmetic.setOnCheckedChangeListener { _, isChecked ->
            prefs.adBlockCosmeticEnabled = isChecked
            shieldsDirtyReload = true
        }
        binding.swShieldsPopups.setOnCheckedChangeListener { _, isChecked ->
            prefs.adBlockPopupEnabled = isChecked
            shieldsDirtyReload = true
        }
        binding.swShieldsTracking.setOnCheckedChangeListener { _, isChecked ->
            prefs.adBlockTrackerStripEnabled = isChecked
            shieldsDirtyReload = true
        }
        binding.swShieldsCookies.setOnCheckedChangeListener { _, isChecked ->
            prefs.adBlockBlockThirdPartyCookies = isChecked
            tabs.forEach {
                CookieManager.getInstance()
                    .setAcceptThirdPartyCookies(it.webView, !prefs.adBlockBlockThirdPartyCookies)
            }
            shieldsDirtyReload = true
        }

        binding.shieldsOverlay.visibility = View.VISIBLE
        binding.shieldsOverlay.bringToFront()
    }

    private fun closeShieldsPanel() {
        binding.shieldsOverlay.visibility = View.GONE
        if (shieldsDirtyReload && activeTab()?.isHome == false) {
            activeWebView()?.reload()
        }
        shieldsDirtyReload = false
    }

    private fun updateShieldsTelemetryText() {
        val stateLabel = if (prefs.adBlockEnabled) "L1+L2+L3 ACTIVE" else "SHIELDS PAUSED"
        binding.tvShieldsTelemetry.text =
            "${totalBlockedCount.get()} session · ${prefs.totalBlockedLifetime} total · $stateLabel"
        binding.tvShieldsTelemetry.setTextColor(
            Color.parseColor(if (prefs.adBlockEnabled) "#22C55E" else "#94A3B8")
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTabGestureOnFolderButton() {
        val swipeThresholdPx = 38f * resources.displayMetrics.density
        var downX = 0f
        var anchorX = 0f
        var longPressTriggered = false

        val longPressRunnable = Runnable {
            longPressTriggered = true
            binding.btnBrowserTabs.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            val label = if (tabs.size <= 1) {
                "SINGLE TAB (1/1)"
            } else {
                "← SWIPE TO SWITCH (${activeTabIndex + 1}/${tabs.size}) →"
            }
            binding.tabSwipeHud.text = label
            binding.tabSwipeHud.visibility = View.VISIBLE
            binding.tabSwipeHud.bringToFront()
        }

        binding.btnBrowserTabs.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    anchorX = downX
                    longPressTriggered = false
                    v.isPressed = true
                    mainHandler.postDelayed(longPressRunnable, 260L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!longPressTriggered && kotlin.math.abs(event.rawX - downX) > 24f * resources.displayMetrics.density) {
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    if (longPressTriggered && tabs.size > 1) {
                        val dx = event.rawX - anchorX
                        if (dx >= swipeThresholdPx) {
                            // Swiped right -> previous tab
                            val nextIdx = (activeTabIndex - 1 + tabs.size) % tabs.size
                            switchToTab(nextIdx)
                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            anchorX = event.rawX
                            val title = activeTab()?.let {
                                if (it.isHome) "Home" else (it.webView.title ?: "Tab ${nextIdx + 1}")
                            } ?: ""
                            binding.tabSwipeHud.text = "← [${nextIdx + 1}/${tabs.size}] ${title.take(18)}"
                        } else if (dx <= -swipeThresholdPx) {
                            // Swiped left -> next tab
                            val nextIdx = (activeTabIndex + 1) % tabs.size
                            switchToTab(nextIdx)
                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            anchorX = event.rawX
                            val title = activeTab()?.let {
                                if (it.isHome) "Home" else (it.webView.title ?: "Tab ${nextIdx + 1}")
                            } ?: ""
                            binding.tabSwipeHud.text = "[${nextIdx + 1}/${tabs.size}] ${title.take(18)} →"
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    v.isPressed = false
                    binding.tabSwipeHud.visibility = View.GONE
                    if (!longPressTriggered && event.actionMasked == MotionEvent.ACTION_UP) {
                        v.performClick()
                    }
                    true
                }
                else -> false
            }
        }

        binding.btnBrowserTabs.setOnClickListener {
            openTabSwitcher()
        }
    }

    private fun setupControls() {
        updateShieldUi()
        refreshHomeStats()
        renderHomeShortcuts()
        setupTabGestureOnFolderButton()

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

        binding.cardHomeStats.setOnClickListener {
            openShieldsPanel()
        }

        binding.btnHomeShieldStatus.setOnClickListener {
            openShieldsPanel()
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

        binding.btnShield.setOnClickListener {
            openShieldsPanel()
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
        if (customVideoView != null) {
            exitFullscreenVideo()
            return true
        }
        if (binding.shieldsOverlay.visibility == View.VISIBLE) {
            closeShieldsPanel()
            return true
        }
        if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
            binding.tabSwitcherOverlay.visibility = View.GONE
            return true
        }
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
                shieldsDirtyReload = true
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
        exitFullscreenVideo()
        FastDownloadEngine.removeListener(downloadsListener)
        mainHandler.removeCallbacksAndMessages(null)
        fileUploadCallback?.onReceiveValue(null)
        fileUploadCallback = null
        tabs.forEach {
            it.thumbnail?.recycle()
            it.thumbnail = null
            it.webView.destroy()
        }
        tabs.clear()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_url"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
    }
}
