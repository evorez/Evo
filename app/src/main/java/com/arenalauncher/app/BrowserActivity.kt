package com.arenalauncher.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.util.Patterns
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
import android.widget.LinearLayout
import android.widget.PopupMenu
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
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicInteger

class BrowserActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBrowserBinding
    private lateinit var prefs: PrefsManager
    private val tabs = mutableListOf<WebView>()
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
                val count = totalBlockedCount.incrementAndGet()
                runOnUiThread { updateShieldUi(count) }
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
        setupControls()
        setupBackNavigation()

        val initialUrl = intent.getStringExtra(EXTRA_URL) ?: GOOGLE_HOME
        openNewTab(initialUrl, switchTo = true)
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
                                val count = totalBlockedCount.incrementAndGet()
                                runOnUiThread { updateShieldUi(count) }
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

        val dark = isDarkUi()
        val bg = getColor(if (dark) R.color.surface_bg_dark else R.color.surface_bg_light)
        binding.browserRoot.setBackgroundColor(bg)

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

    private fun activeWebView(): WebView? = tabs.getOrNull(activeTabIndex)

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
                if (view == activeWebView()) {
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
                if (view == activeWebView()) {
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
                    val count = totalBlockedCount.incrementAndGet()
                    runOnUiThread { updateShieldUi(count) }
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
                        val count = totalBlockedCount.incrementAndGet()
                        updateShieldUi(count)
                        return true
                    }
                    val cleaned = AdBlockEngine.stripTrackingParams(rawUrl, prefs)
                    if (cleaned != rawUrl) {
                        view?.loadUrl(cleaned)
                        return true
                    }
                    return false
                }

                // Block deceptive ad redirects unless user gesture
                if (prefs.adBlockEnabled && prefs.adBlockPopupEnabled && request?.hasGesture() == false) {
                    val count = totalBlockedCount.incrementAndGet()
                    updateShieldUi(count)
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
                if (view == activeWebView()) {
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
                    val count = totalBlockedCount.incrementAndGet()
                    updateShieldUi(count)
                    return false
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val newTab = openNewTab(null, switchTo = true)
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

    private fun openNewTab(url: String?, switchTo: Boolean): WebView {
        val wv = createTabWebView()
        tabs.add(wv)
        binding.webContainer.addView(wv, 0)
        if (switchTo) {
            switchToTab(tabs.lastIndex)
        } else {
            wv.visibility = View.GONE
            updateTabCount()
        }
        if (!url.isNullOrBlank()) {
            loadInputOrUrl(url, wv)
        }
        return wv
    }

    private fun switchToTab(index: Int) {
        if (index !in tabs.indices) return
        activeTabIndex = index
        tabs.forEachIndexed { i, view ->
            view.visibility = if (i == activeTabIndex) View.VISIBLE else View.GONE
        }
        val active = activeWebView()
        binding.etBrowserUrl.setText(active?.url ?: "")
        updateTabCount()
        updateNavButtons()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        binding.webContainer.removeView(removed)
        removed.destroy()

        if (tabs.isEmpty()) {
            openNewTab(GOOGLE_HOME, switchTo = true)
            return
        }
        val next = index.coerceAtMost(tabs.lastIndex)
        switchToTab(next)
    }

    private fun updateTabCount() {
        binding.tvTabCount.text = tabs.size.toString()
    }

    private fun updateNavButtons() {
        val active = activeWebView()
        binding.btnBrowserBack.alpha = if (active?.canGoBack() == true) 1f else 0.35f
        binding.btnBrowserForward.alpha = if (active?.canGoForward() == true) 1f else 0.35f
    }

    private fun updateShieldUi(count: Int = totalBlockedCount.get()) {
        if (prefs.adBlockEnabled) {
            binding.ivShield.setColorFilter(Color.parseColor("#22C55E"))
            if (count > 0) {
                binding.tvBlockedBadge.visibility = View.VISIBLE
                binding.tvBlockedBadge.text = if (count > 99) "99+" else count.toString()
            } else {
                binding.tvBlockedBadge.visibility = View.GONE
            }
        } else {
            binding.ivShield.setColorFilter(Color.parseColor("#94A3B8"))
            binding.tvBlockedBadge.visibility = View.GONE
        }
    }

    private fun loadInputOrUrl(rawInput: String, target: WebView? = activeWebView()) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        val finalUrl = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            !trimmed.contains(" ") && Patterns.WEB_URL.matcher(trimmed).matches() -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${URLEncoder.encode(trimmed, "UTF-8")}"
        }
        val cleaned = AdBlockEngine.stripTrackingParams(finalUrl, prefs)
        target?.loadUrl(cleaned)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etBrowserUrl.windowToken, 0)
        binding.etBrowserUrl.clearFocus()
    }

    private fun setupControls() {
        updateShieldUi()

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

        binding.btnBrowserReload.setOnClickListener {
            activeWebView()?.reload()
        }

        binding.btnBrowserBack.setOnClickListener {
            val active = activeWebView()
            if (active?.canGoBack() == true) {
                active.goBack()
            }
        }

        binding.btnBrowserForward.setOnClickListener {
            val active = activeWebView()
            if (active?.canGoForward() == true) {
                active.goForward()
            }
        }

        binding.btnBrowserHome.setOnClickListener {
            activeWebView()?.loadUrl(GOOGLE_HOME)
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
            popup.menu.add(0, MENU_SHARE, 2, getString(R.string.browser_share))
            popup.menu.add(0, MENU_CLEAR_DATA, 3, getString(R.string.browser_clear_cache))
            popup.menu.add(0, MENU_BACK_ARENA, 4, getString(R.string.browser_open_arena))
            popup.menu.add(0, MENU_SETTINGS, 5, getString(R.string.menu_settings))

            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_NEW_TAB -> {
                        openNewTab(GOOGLE_HOME, switchTo = true)
                        true
                    }
                    MENU_DESKTOP -> {
                        prefs.browserDesktopMode = !prefs.browserDesktopMode
                        val nextUa = if (prefs.browserDesktopMode) DESKTOP_UA else defaultMobileUa
                        tabs.forEach { it.settings.userAgentString = nextUa }
                        activeWebView()?.reload()
                        true
                    }
                    MENU_SHARE -> {
                        val url = activeWebView()?.url ?: GOOGLE_HOME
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
                    MENU_BACK_ARENA -> {
                        ArenaLauncherHelper.launch(this, prefs)
                        finish()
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

    private fun showTabsDialog() {
        val items = tabs.mapIndexed { idx, wv ->
            val title = wv.title?.takeIf { it.isNotBlank() } ?: (wv.url ?: "Tab ${idx + 1}")
            val prefix = if (idx == activeTabIndex) "● " else ""
            "$prefix$title"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Tabs (${tabs.size})")
            .setItems(items) { _, which ->
                switchToTab(which)
            }
            .setPositiveButton("New Tab") { _, _ ->
                openNewTab(GOOGLE_HOME, switchTo = true)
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
            .setTitle("Brave-Grade AdBlock (${totalBlockedCount.get()} blocked)")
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
                                .setAcceptThirdPartyCookies(it, !prefs.adBlockBlockThirdPartyCookies)
                        }
                    }
                    5 -> showCustomRulesDialog()
                }
                updateShieldUi()
                if (which in 0..4) {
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
                activeWebView()?.reload()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val active = activeWebView()
                    if (active?.canGoBack() == true) {
                        active.goBack()
                    } else if (tabs.size > 1) {
                        closeTab(activeTabIndex)
                    } else {
                        finish()
                    }
                }
            }
        )
    }

    override fun onDestroy() {
        fileUploadCallback?.onReceiveValue(null)
        fileUploadCallback = null
        tabs.forEach { it.destroy() }
        tabs.clear()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_url"
        private const val GOOGLE_HOME = "https://www.google.com"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private const val MENU_NEW_TAB = 1
        private const val MENU_DESKTOP = 2
        private const val MENU_SHARE = 3
        private const val MENU_CLEAR_DATA = 4
        private const val MENU_BACK_ARENA = 5
        private const val MENU_SETTINGS = 6
    }
}
