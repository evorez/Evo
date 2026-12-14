package com.evo.evorez

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import com.evo.evorez.video.VideoJsBridge
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.evo.evorez.customtabs.CustomTabIntentHelper
import com.evo.evorez.databinding.ActivityCustomTabBinding
import com.evo.evorez.downloads.EvoDownloadHandler
import com.evo.evorez.profiles.ProfileManager
import com.evo.evorez.ui.EvoToast
import com.evo.evorez.ui.EvoWebView
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.SettingsDesign
import java.util.Locale

/**
 * Lightweight Chrome / Brave-style Custom Tab WebView activity.
 * Opens external / Custom Tab links inside the calling app's task with Evo's AdBlock,
 * HTTPS protections, and one-tap options to open in the full Evo browser or a native app.
 */
class CustomTabActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCustomTabBinding
    private lateinit var prefs: PrefsManager
    private lateinit var webView: EvoWebView

    private var activeProfileId: String = ProfileManager.DEFAULT_PROFILE_ID
    private var currentUrl: String = ""
    private var currentTitle: String = ""
    private var currentHost: String = ""
    private var isDesktopMode: Boolean = false
    private var shieldsEnabledForSession: Boolean = true
    private var blockedCount: Int = 0
    private var isLoadingPage: Boolean = false

    private var defaultSystemUa: String = ""
    private var defaultSystemUserAgentMetadata: UserAgentMetadata? = null
    private var desktopUserAgentCache: String = ""

    private var customVideoView: View? = null
    private var customVideoCallback: WebChromeClient.CustomViewCallback? = null
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private val sessionAllowedHttpHosts = HashSet<String>()
    private val recentlyUpgradedHttpsHosts = HashSet<String>()
    private var cachedBrowserPackages: Set<String>? = null

    private var customToolbarColor: Int? = null
    private var shareState: Int = CustomTabsIntent.SHARE_STATE_DEFAULT
    private var requestedColorScheme: Int = CustomTabsIntent.COLOR_SCHEME_SYSTEM

    private val customTabBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (binding.customTabMenuOverlay.visibility == View.VISIBLE) {
                closeOverflowMenu()
                return
            }
            if (customVideoView != null) {
                exitFullscreenVideo()
                return
            }
            if (::webView.isInitialized && webView.canGoBack()) {
                webView.goBack()
                updateBackNavigationState()
                return
            }
            isEnabled = false
            finish()
        }
    }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val d = result.data!!
            val clip = d.clipData
            if (clip != null && clip.itemCount > 0) {
                Array(clip.itemCount) { idx -> clip.getItemAt(idx).uri }
            } else {
                d.data?.let { arrayOf(it) }
            }
        } else {
            null
        }
        fileUploadCallback?.onReceiveValue(uris)
        fileUploadCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        prefs = PrefsManager(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityCustomTabBinding.inflate(layoutInflater)
        setContentView(binding.root)

        activeProfileId = ProfileManager.getActiveProfileId(this)
        isDesktopMode = prefs.browserDesktopMode
        shieldsEnabledForSession = prefs.adBlockEnabled
        AdBlockEngine.init(applicationContext)

        readCustomTabExtras(intent)
        setupInsets()
        setupWebView()
        setupControls()
        applyVisualTheme()

        onBackPressedDispatcher.addCallback(this, customTabBackCallback)

        val restoredWebState = savedInstanceState?.getBundle(STATE_WEBVIEW_BUNDLE)
        val restoredUrl = savedInstanceState?.getString(STATE_CURRENT_URL)?.let { sanitizeExternalHttpUrl(it) }
        val restoredTitle = savedInstanceState?.getString(STATE_CURRENT_TITLE).orEmpty()
        if (restoredWebState != null && restoredUrl != null) {
            currentUrl = restoredUrl
            currentHost = extractHost(restoredUrl)
            currentTitle = restoredTitle.ifBlank { currentHost }
            val result = runCatching { webView.restoreState(restoredWebState) }.getOrNull()
            if (result != null && result.size > 0) {
                updateToolbarText()
                updateMenuStates()
                updateBackNavigationState()
                return
            }
        }

        val initialUrl = sanitizeExternalHttpUrl(runCatching { intent?.dataString }.getOrNull())
        if (initialUrl == null) {
            EvoToast.show(this,R.string.unsupported_or_unsafe_link_scheme_blocked, Toast.LENGTH_SHORT)
            finish()
            return
        }
        loadInitialUrl(initialUrl)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::webView.isInitialized) {
            val webBundle = Bundle()
            if (runCatching { webView.saveState(webBundle) }.getOrNull() != null && !webBundle.isEmpty) {
                outState.putBundle(STATE_WEBVIEW_BUNDLE, webBundle)
            }
        }
        if (currentUrl.isNotBlank()) {
            outState.putString(STATE_CURRENT_URL, currentUrl)
        }
        if (currentTitle.isNotBlank()) {
            outState.putString(STATE_CURRENT_TITLE, currentTitle)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyVisualTheme()
        ViewCompat.requestApplyInsets(binding.customTabRoot)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (binding.customTabMenuOverlay.visibility == View.VISIBLE) {
            closeOverflowMenu()
        }
        if (customVideoView != null) {
            exitFullscreenVideo()
        }
        readCustomTabExtras(intent)
        applyVisualTheme()
        val nextUrl = sanitizeExternalHttpUrl(runCatching { intent.dataString }.getOrNull())
        if (nextUrl != null) {
            loadInitialUrl(nextUrl)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            webView.onResume()
        }
        updateBackNavigationState()
        FontManager.applyToViewTree(window.decorView, this, "CustomTabActivity")
    }

    override fun onPause() {
        super.onPause()
        runCatching { ProfileManager.getCookieManager(activeProfileId).flush() }
        if (::webView.isInitialized) {
            webView.onPause()
        }
    }

    override fun onDestroy() {
        exitFullscreenVideo()
        fileUploadCallback?.onReceiveValue(null)
        fileUploadCallback = null
        if (::webView.isInitialized) {
            webView.setDownloadListener(null)
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            webView.stopLoading()
            webView.onPause()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.removeAllViews()
            webView.destroy()
        }
        super.onDestroy()
    }

    private fun readCustomTabExtras(incoming: Intent?) {
        if (incoming == null) return
        shareState = runCatching {
            incoming.getIntExtra(
                CustomTabsIntent.EXTRA_SHARE_STATE,
                CustomTabsIntent.SHARE_STATE_DEFAULT
            )
        }.getOrDefault(CustomTabsIntent.SHARE_STATE_DEFAULT)
        requestedColorScheme = runCatching {
            incoming.getIntExtra(
                CustomTabsIntent.EXTRA_COLOR_SCHEME,
                CustomTabsIntent.COLOR_SCHEME_SYSTEM
            )
        }.getOrDefault(CustomTabsIntent.COLOR_SCHEME_SYSTEM)
        customToolbarColor = runCatching {
            if (incoming.hasExtra(CustomTabsIntent.EXTRA_TOOLBAR_COLOR)) {
                incoming.getIntExtra(CustomTabsIntent.EXTRA_TOOLBAR_COLOR, Color.TRANSPARENT)
                    .takeIf { it != Color.TRANSPARENT }
            } else {
                null
            }
        }.getOrNull()
        binding.btnCustomTabShare.visibility =
            if (shareState == CustomTabsIntent.SHARE_STATE_OFF) View.GONE else View.VISIBLE
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.customTabRoot) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            binding.customTabHeaderCard.updatePadding(top = sysBars.top)
            binding.customTabWebContainer.updatePadding(bottom = maxOf(sysBars.bottom, imeBottom))
            (binding.customTabMenuCard.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                val density = resources.displayMetrics.density
                lp.topMargin = sysBars.top + (6 * density).toInt()
                binding.customTabMenuCard.layoutParams = lp
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.customTabRoot)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView = EvoWebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        binding.customTabWebContainer.addView(webView)

        val cookieMgr = ProfileManager.getCookieManager(activeProfileId)
        cookieMgr.setAcceptCookie(true)
        cookieMgr.setAcceptThirdPartyCookies(webView, !prefs.adBlockBlockThirdPartyCookies)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            @Suppress("DEPRECATION")
            saveFormData = prefs.autofillPasswordsEnabled
            allowContentAccess = true
            allowFileAccess = false
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = false
            textZoom = prefs.fontSizePercent
            blockNetworkImage = prefs.dataSaverEnabled
            applyDesktopModeSettings(this, isDesktopMode)
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(webView.settings, emptySet())
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(webView.settings, true)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
            WebSettingsCompat.setWebAuthenticationSupport(
                webView.settings,
                WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_BROWSER
            )
        }
        applyWebViewColorScheme(isDarkUi())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            runCatching {
                WebViewCompatAddScriptCompat.addDocumentStart(webView, AdBlockEngine.buildDocumentStartScript())
            }
        }

        EvoDownloadHandler.attachBlobBridge(
            context = this,
            webView = webView,
            isIncognitoProvider = { false },
            profileIdProvider = { activeProfileId }
        ) { _, fileName ->
            EvoToast.show(this,this.getString(R.string.downloading_filename, fileName), Toast.LENGTH_SHORT)
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            EvoDownloadHandler.handleDownload(
                context = this,
                webView = webView,
                url = url,
                userAgent = userAgent,
                contentDisposition = contentDisposition,
                mimeType = mimeType,
                isIncognito = false,
                profileId = activeProfileId,
                onExternalScheme = { raw ->
                    launchExternalUri(raw)
                },
                onDownloadStarted = { _, fileName ->
                    EvoToast.show(this,this.getString(R.string.downloading_filename, fileName), Toast.LENGTH_SHORT)
                }
            )
        }

        webView.webViewClient = object : WebViewClient() {
            // M3 — renderer crash recovery: rebuild this Custom Tab's WebView
            // and reload the current URL. Returning true keeps the process
            // alive (see WebViewClient.onRenderProcessGone).
            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                val dead = view ?: return true
                runCatching { binding.customTabWebContainer.removeView(dead) }
                val isCurrent = ::webView.isInitialized && dead === webView
                if (isCurrent && (isFinishing || isDestroyed)) {
                    // Activity is going away: onDestroy() destroys this WebView
                    // itself — destroying it here would break that cleanup path.
                    return true
                }
                Handler(Looper.getMainLooper()).post { runCatching { dead.destroy() } }
                if (isCurrent) {
                    setupWebView()
                    val reload = currentUrl
                    if (reload.isNotBlank()) {
                        runCatching { webView.loadUrl(reload) }
                        val reason =
                            if (detail?.didCrash() == true) "Page crashed — reloading"
                            else "Page was unloaded — reloading"
                        EvoToast.show(this@CustomTabActivity, reason, Toast.LENGTH_SHORT)
                    }
                }
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                isLoadingPage = true
                if (!url.isNullOrBlank()) {
                    currentUrl = url
                    currentHost = extractHost(url)
                }
                updateToolbarText()
                updateMenuStates()
                updateBackNavigationState()
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (!url.isNullOrBlank()) {
                    currentUrl = url
                    currentHost = extractHost(url)
                    updateToolbarText()
                }
                updateMenuStates()
                updateBackNavigationState()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                isLoadingPage = false
                if (!url.isNullOrBlank()) {
                    currentUrl = url
                    currentHost = extractHost(url)
                }
                val pageTitle = view?.title?.trim().orEmpty()
                if (pageTitle.isNotBlank() && pageTitle != "about:blank") {
                    currentTitle = pageTitle
                }
                if (shieldsEnabledForSession) {
                    AdBlockEngine.injectCosmeticRules(view, url, prefs)
                }
                binding.customTabProgress.visibility = View.GONE
                updateToolbarText()
                updateMenuStates()
                updateBackNavigationState()
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    isLoadingPage = false
                    binding.customTabProgress.visibility = View.GONE
                    updateMenuStates()
                }
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): android.webkit.WebResourceResponse? {
                if (!shieldsEnabledForSession) return super.shouldInterceptRequest(view, request)
                val isMain = request?.isForMainFrame == true
                val reqUrl = request?.url?.toString()
                if (prefs.httpsOnlyMode && !isMain && reqUrl?.startsWith("http://", ignoreCase = true) == true) {
                    val reqHost = request.url?.host?.lowercase(Locale.US).orEmpty()
                    if (reqHost !in sessionAllowedHttpHosts && currentHost !in sessionAllowedHttpHosts) {
                        return AdBlockEngine.emptyBlockedResponse()
                    }
                }
                if (AdBlockEngine.shouldBlockRequest(reqUrl, isMain, prefs, currentHost)) {
                    blockedCount++
                    runOnUiThread {
                        if (binding.customTabMenuOverlay.visibility == View.VISIBLE) {
                            updateMenuStates()
                        }
                    }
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
                val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()

                if (scheme == "http" && request?.isForMainFrame == true) {
                    val host = uri.host?.lowercase(Locale.US).orEmpty()
                    if (prefs.httpsOnlyMode && host !in sessionAllowedHttpHosts) {
                        if (host.isNotBlank() && !recentlyUpgradedHttpsHosts.add(host)) {
                            sessionAllowedHttpHosts.add(host)
                            return false
                        }
                        view?.loadUrl(rawUrl.replaceFirst("http://", "https://", ignoreCase = true))
                        return true
                    } else if (prefs.httpsUpgradeEnabled) {
                        view?.loadUrl(rawUrl.replaceFirst("http://", "https://", ignoreCase = true))
                        return true
                    }
                }

                if (scheme == "http" || scheme == "https") {
                    if (shieldsEnabledForSession &&
                        AdBlockEngine.isHostBlocked(uri.host, prefs.customAdBlockRules)
                    ) {
                        blockedCount++
                        return true
                    }
                    val cleaned = AdBlockEngine.stripTrackingParams(rawUrl, prefs)
                    if (cleaned != rawUrl) {
                        view?.loadUrl(cleaned)
                        return true
                    }
                    return false
                }

                // Non-http schemes (intent://, tel:, mailto:, market://, app deep links)
                if (request?.isForMainFrame == true) {
                    return launchExternalUri(rawUrl, webViewFallback = view)
                }
                return true
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                if (newProgress in 1..99) {
                    binding.customTabProgress.visibility = View.VISIBLE
                    binding.customTabProgress.progress = newProgress
                } else {
                    binding.customTabProgress.visibility = View.GONE
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                super.onReceivedTitle(view, title)
                val clean = title?.trim().orEmpty()
                if (clean.isNotBlank() && clean != "about:blank") {
                    currentTitle = clean
                    updateToolbarText()
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val tempWebView = WebView(this@CustomTabActivity)
                tempWebView.webViewClient = object : WebViewClient() {
                    // M3 — dead popup-transport WebView: discard it and keep
                    // the process alive; the popup request itself is lost.
                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: RenderProcessGoneDetail?
                    ): Boolean {
                        runCatching { view?.destroy() }
                        return true
                    }

                    override fun shouldOverrideUrlLoading(
                        popupView: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val targetUrl = request?.url?.toString()
                        val safe = sanitizeExternalHttpUrl(targetUrl)
                        if (safe != null) {
                            webView.loadUrl(safe)
                        } else if (!targetUrl.isNullOrBlank()) {
                            launchExternalUri(targetUrl, webViewFallback = webView)
                        }
                        popupView?.destroy()
                        return true
                    }
                }
                transport.webView = tempWebView
                resultMsg.sendToTarget()
                return true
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
                customVideoView = view
                customVideoCallback = callback
                binding.customTabFullscreenContainer.removeAllViews()
                binding.customTabFullscreenContainer.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                binding.customTabFullscreenContainer.visibility = View.VISIBLE
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    hide(WindowInsetsCompat.Type.systemBars())
                }
                updateBackNavigationState()
            }

            override fun onHideCustomView() {
                exitFullscreenVideo()
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@CustomTabActivity.fileUploadCallback?.onReceiveValue(null)
                this@CustomTabActivity.fileUploadCallback = filePathCallback
                val chooserIntent = try {
                    fileChooserParams?.createIntent()
                        ?: Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                } catch (_: Exception) {
                    Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                }
                return try {
                    fileChooserLauncher.launch(Intent.createChooser(chooserIntent, "Choose file"))
                    true
                } catch (_: Exception) {
                    this@CustomTabActivity.fileUploadCallback = null
                    false
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                callback?.invoke(origin, false, false)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.deny()
            }
        }
    }

    private fun setupControls() {
        binding.btnCustomTabClose.setOnClickListener { finish() }

        binding.customTabTitleColumn.setOnClickListener {
            copyCurrentUrl()
        }

        binding.btnCustomTabShare.setOnClickListener {
            shareCurrentUrl()
        }

        binding.btnCustomTabOpenInEvo.setOnClickListener {
            openCurrentUrlInMainEvoBrowser()
        }

        binding.btnCustomTabMore.setOnClickListener {
            if (binding.customTabMenuOverlay.visibility == View.VISIBLE) {
                closeOverflowMenu()
            } else {
                openOverflowMenu()
            }
        }

        binding.customTabMenuOverlay.setOnClickListener { closeOverflowMenu() }
        binding.customTabMenuCard.setOnClickListener { /* consume */ }

        binding.btnMenuBack.setOnClickListener {
            closeOverflowMenu()
            if (::webView.isInitialized && webView.canGoBack()) {
                webView.goBack()
            }
        }
        binding.btnMenuForward.setOnClickListener {
            closeOverflowMenu()
            if (::webView.isInitialized && webView.canGoForward()) {
                webView.goForward()
            }
        }
        binding.btnMenuReload.setOnClickListener {
            closeOverflowMenu()
            if (::webView.isInitialized) {
                if (isLoadingPage) webView.stopLoading() else webView.reload()
            }
        }
        binding.btnMenuCopyLink.setOnClickListener {
            closeOverflowMenu()
            copyCurrentUrl()
        }

        binding.rowMenuOpenInEvo.setOnClickListener {
            closeOverflowMenu()
            openCurrentUrlInMainEvoBrowser()
        }

        binding.rowMenuOpenExternalApp.setOnClickListener {
            closeOverflowMenu()
            openCurrentUrlInExternalNativeApp()
        }

        binding.rowMenuShare.setOnClickListener {
            closeOverflowMenu()
            shareCurrentUrl()
        }

        binding.rowMenuDesktopSite.setOnClickListener {
            closeOverflowMenu()
            isDesktopMode = !isDesktopMode
            if (::webView.isInitialized) {
                applyDesktopModeSettings(webView.settings, isDesktopMode)
                webView.reload()
            }
            updateMenuStates()
            EvoToast.show(
                this,
                if (isDesktopMode) "Desktop site enabled" else "Mobile site enabled",
                Toast.LENGTH_SHORT
            )
        }

        binding.rowMenuShields.setOnClickListener {
            shieldsEnabledForSession = !shieldsEnabledForSession
            if (::webView.isInitialized) {
                webView.reload()
            }
            updateMenuStates()
            EvoToast.show(
                this,
                if (shieldsEnabledForSession) "Evo Shields enabled" else "Evo Shields paused for this view",
                Toast.LENGTH_SHORT
            )
        }
    }

    private fun loadInitialUrl(url: String) {
        val cleaned = AdBlockEngine.stripTrackingParams(url, prefs)
        currentUrl = cleaned
        currentHost = extractHost(cleaned)
        currentTitle = currentHost.ifBlank { "Loading…" }
        updateToolbarText()
        updateMenuStates()
        updateBackNavigationState()
        if (::webView.isInitialized) {
            webView.loadUrl(cleaned)
        }
    }

    private fun openOverflowMenu() {
        updateMenuStates()
        binding.customTabMenuOverlay.visibility = View.VISIBLE
        binding.customTabMenuOverlay.bringToFront()
        updateBackNavigationState()
    }

    private fun closeOverflowMenu() {
        binding.customTabMenuOverlay.visibility = View.GONE
        updateBackNavigationState()
    }

    private fun updateBackNavigationState() {
        val hasMenu = ::binding.isInitialized && binding.customTabMenuOverlay.visibility == View.VISIBLE
        val hasFullscreen = customVideoView != null
        val canWebGoBack = ::webView.isInitialized && webView.canGoBack()
        customTabBackCallback.isEnabled = hasMenu || hasFullscreen || canWebGoBack
    }

    private fun updateToolbarText() {
        val hostDisplay = currentHost.ifBlank { currentUrl }
        binding.tvCustomTabTitle.text = currentTitle.ifBlank { hostDisplay }
        binding.tvCustomTabUrl.text = hostDisplay
        val isHttps = currentUrl.startsWith("https://", ignoreCase = true)
        binding.ivCustomTabSecurity.setImageResource(
            if (isHttps) R.drawable.ic_lock else R.drawable.ic_info
        )
    }

    private fun updateMenuStates() {
        val canBack = ::webView.isInitialized && webView.canGoBack()
        val canForward = ::webView.isInitialized && webView.canGoForward()
        binding.btnMenuBack.isEnabled = canBack
        binding.btnMenuBack.alpha = if (canBack) 1f else 0.35f
        binding.btnMenuForward.isEnabled = canForward
        binding.btnMenuForward.alpha = if (canForward) 1f else 0.35f

        binding.btnMenuReload.setImageResource(
            if (isLoadingPage) R.drawable.ic_close else R.drawable.ic_refresh
        )
        binding.ivMenuDesktopCheck.visibility = if (isDesktopMode) View.VISIBLE else View.GONE

        binding.tvMenuShieldsCount.text = if (shieldsEnabledForSession) {
            if (blockedCount > 0) "$blockedCount blocked" else "On"
        } else {
            "Off"
        }

        val nativeApp = resolveNativeAppForCurrentUrl()
        if (nativeApp != null) {
            val label = runCatching { nativeApp.loadLabel(packageManager).toString() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
            binding.tvMenuOpenExternalApp.text = if (label != null) {
                getString(R.string.custom_tab_open_in_named_app, label)
            } else {
                getString(R.string.custom_tab_open_in_app)
            }
            binding.rowMenuOpenExternalApp.visibility = View.VISIBLE
        } else {
            binding.rowMenuOpenExternalApp.visibility = View.GONE
        }
    }

    private fun openCurrentUrlInMainEvoBrowser() {
        val targetUrl = sanitizeExternalHttpUrl(currentUrl)
            ?: sanitizeExternalHttpUrl(runCatching { intent?.dataString }.getOrNull())
            ?: return
        val launch = Intent(this, BrowserActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(targetUrl)
            putExtra(CustomTabIntentHelper.EXTRA_FORCE_MAIN_BROWSER, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(launch)
            finish()
        } catch (_: Exception) {
            EvoToast.show(this,R.string.could_not_open_in_evo, Toast.LENGTH_SHORT)
        }
    }

    private fun resolveNativeAppForCurrentUrl(): ResolveInfo? {
        val targetUrl = sanitizeExternalHttpUrl(currentUrl) ?: return null
        val uri = Uri.parse(targetUrl)
        val probe = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val candidates = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    probe,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            }
        } catch (_: Exception) {
            emptyList()
        }
        val browserPkgs = getGenericBrowserPackages()
        val nonBrowsers = candidates.filter { info ->
            val pkg = info.activityInfo?.packageName ?: return@filter false
            pkg != packageName && pkg !in browserPkgs
        }
        return nonBrowsers.firstOrNull { it.isDefault } ?: nonBrowsers.firstOrNull()
    }

    private fun getGenericBrowserPackages(): Set<String> {
        cachedBrowserPackages?.let { return it }
        val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val pkgs = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    probeIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(probeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }.mapNotNull { it.activityInfo?.packageName }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
        cachedBrowserPackages = pkgs
        return pkgs
    }

    private fun openCurrentUrlInExternalNativeApp() {
        val targetUrl = sanitizeExternalHttpUrl(currentUrl) ?: return
        val match = resolveNativeAppForCurrentUrl()
        if (match == null) {
            EvoToast.show(this,R.string.no_app_installed_for_this_link, Toast.LENGTH_SHORT)
            return
        }
        val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            `package` = match.activityInfo?.packageName
        }
        try {
            startActivity(appIntent)
        } catch (_: Exception) {
            EvoToast.show(this,R.string.could_not_open_in_app, Toast.LENGTH_SHORT)
        }
    }

    private fun launchExternalUri(rawUrl: String, webViewFallback: WebView? = null): Boolean {
        val uri = try {
            Uri.parse(rawUrl)
        } catch (_: Exception) {
            return true
        }
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        var fallbackUrl: String? = null
        val intent = if (scheme == "intent") {
            try {
                Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } catch (_: Exception) {
                return true
            }
        } else {
            Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        if (scheme == "intent") {
            fallbackUrl = intent.getStringExtra("browser_fallback_url")
                ?.takeIf { sanitizeExternalHttpUrl(it) != null }
        }
        return try {
            startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            if (!fallbackUrl.isNullOrBlank() && webViewFallback != null) {
                webViewFallback.loadUrl(fallbackUrl)
            } else {
                EvoToast.show(this,R.string.no_app_installed_to_open_this_link, Toast.LENGTH_SHORT)
            }
            true
        } catch (_: SecurityException) {
            if (!fallbackUrl.isNullOrBlank() && webViewFallback != null) {
                webViewFallback.loadUrl(fallbackUrl)
            }
            true
        }
    }

    private fun shareCurrentUrl() {
        val target = currentUrl.ifBlank { return }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, target)
            if (currentTitle.isNotBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, currentTitle)
            }
        }
        runCatching { startActivity(Intent.createChooser(shareIntent, "Share link")) }
    }

    private fun copyCurrentUrl() {
        val target = currentUrl.ifBlank { return }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("URL", target))
        EvoToast.show(this,R.string.link_copied, Toast.LENGTH_SHORT)
    }

    private fun exitFullscreenVideo() {
        val view = customVideoView ?: return
        customVideoView = null
        (view.parent as? ViewGroup)?.removeView(view)
        binding.customTabFullscreenContainer.removeAllViews()
        binding.customTabFullscreenContainer.visibility = View.GONE
        runCatching { customVideoCallback?.onCustomViewHidden() }
        customVideoCallback = null
        WindowCompat.getInsetsController(window, window.decorView).apply {
            show(WindowInsetsCompat.Type.systemBars())
        }
        updateBackNavigationState()
    }

    private fun applyVisualTheme() {
        val dark = isDarkUi()
        val theme = SettingsDesign.resolveTheme(this, prefs)
        val headerBg = customToolbarColor ?: theme.surfaceColor
        val isHeaderLight = ColorUtils.calculateLuminance(headerBg) > 0.5
        val headerPrimary = if (isHeaderLight) Color.parseColor("#111216") else Color.parseColor("#F5F6FA")
        val headerSecondary = if (isHeaderLight) Color.parseColor("#545864") else Color.parseColor("#B6BCC8")

        binding.customTabRoot.setBackgroundColor(if (dark) Color.BLACK else Color.WHITE)
        binding.customTabHeaderCard.setBackgroundColor(headerBg)
        binding.tvCustomTabTitle.setTextColor(headerPrimary)
        binding.tvCustomTabUrl.setTextColor(headerSecondary)
        binding.ivCustomTabSecurity.imageTintList = ColorStateList.valueOf(headerSecondary)
        binding.btnCustomTabClose.imageTintList = ColorStateList.valueOf(headerPrimary)
        binding.btnCustomTabShare.imageTintList = ColorStateList.valueOf(headerPrimary)
        binding.btnCustomTabOpenInEvo.imageTintList = ColorStateList.valueOf(headerPrimary)
        binding.btnCustomTabMore.imageTintList = ColorStateList.valueOf(headerPrimary)
        binding.customTabProgress.setIndicatorColor(theme.accent)

        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = isHeaderLight
            isAppearanceLightNavigationBars = !dark
        }

        // Menu card styling using Evo theme tokens
        val density = resources.displayMetrics.density
        binding.customTabMenuCard.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18f * density
            setColor(theme.surfaceElevatedColor)
            setStroke((0.8f * density).toInt().coerceAtLeast(1), theme.strokeColor)
        }
        binding.customTabMenuDivider.setBackgroundColor(theme.dividerColor)
        listOf(
            binding.btnMenuBack,
            binding.btnMenuForward,
            binding.btnMenuReload,
            binding.btnMenuCopyLink,
            binding.ivMenuOpenExternalApp,
            binding.ivMenuShare,
            binding.ivMenuDesktopSite,
            binding.ivMenuShields
        ).forEach { it.imageTintList = ColorStateList.valueOf(theme.primaryText) }
        binding.ivMenuOpenInEvo.imageTintList = ColorStateList.valueOf(theme.accent)
        binding.ivMenuDesktopCheck.imageTintList = ColorStateList.valueOf(theme.accent)
        binding.tvMenuOpenInEvo.setTextColor(theme.accent)
        listOf(
            binding.tvMenuOpenExternalApp,
            binding.tvMenuShare,
            binding.tvMenuDesktopSite,
            binding.tvMenuShields
        ).forEach { it.setTextColor(theme.primaryText) }
        binding.tvMenuShieldsCount.setTextColor(theme.secondaryText)

        if (::webView.isInitialized) {
            applyWebViewColorScheme(dark)
        }
    }

    private fun isDarkUi(): Boolean {
        if (requestedColorScheme == CustomTabsIntent.COLOR_SCHEME_DARK) return true
        if (requestedColorScheme == CustomTabsIntent.COLOR_SCHEME_LIGHT) return false
        return when (prefs.themeMode) {
            PrefsManager.ThemeMode.LIGHT -> false
            PrefsManager.ThemeMode.DARK -> true
            PrefsManager.ThemeMode.SYSTEM -> {
                val nightMask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightMask == Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun applyWebViewColorScheme(dark: Boolean) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, dark)
        } else if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            WebSettingsCompat.setForceDark(
                webView.settings,
                if (dark) WebSettingsCompat.FORCE_DARK_ON else WebSettingsCompat.FORCE_DARK_OFF
            )
        }
    }

    /** See BrowserActivity.cleanWebViewUserAgent — strip WebView UA markers. */
    private fun cleanWebViewUserAgent(raw: String): String {
        if (raw.isEmpty()) return raw
        return raw
            .replace(Regex("""\s*;\s*wv\b"""), "")
            .replace(Regex("""\bVersion/[\d.]+\s*"""), "")
            .trim()
    }

    private fun applyDesktopModeSettings(settings: WebSettings, desktopEnabled: Boolean) {
        if (defaultSystemUa.isEmpty()) {
            defaultSystemUa = settings.userAgentString.orEmpty()
        }
        if (desktopUserAgentCache.isEmpty()) {
            val chromeVer = Regex("""Chrome/([\d.]+)""").find(defaultSystemUa)?.groupValues?.getOrNull(1)
                ?: "130.0.0.0"
            desktopUserAgentCache =
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVer Safari/537.36"
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            if (defaultSystemUserAgentMetadata == null) {
                defaultSystemUserAgentMetadata = runCatching {
                    WebSettingsCompat.getUserAgentMetadata(settings)
                }.getOrNull()
            }
            runCatching {
                val targetMeta = if (desktopEnabled) {
                    UserAgentMetadata.Builder()
                        .setMobile(false)
                        .setPlatform("Linux")
                        .setArchitecture("x86")
                        .setBitness(64)
                        .setModel("")
                        .build()
                } else {
                    defaultSystemUserAgentMetadata ?: UserAgentMetadata.Builder().build()
                }
                WebSettingsCompat.setUserAgentMetadata(settings, targetMeta)
            }
        }
        val targetUa = if (desktopEnabled) desktopUserAgentCache else cleanWebViewUserAgent(defaultSystemUa)
        if (targetUa.isNotBlank() && settings.userAgentString != targetUa) {
            settings.userAgentString = targetUa
        }
    }

    private fun sanitizeExternalHttpUrl(raw: String?): String? {
        val candidate = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            val uri = Uri.parse(candidate)
            val scheme = uri.scheme?.lowercase(Locale.US)
            if ((scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()) {
                candidate
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractHost(url: String): String {
        return try {
            Uri.parse(url).host.orEmpty().removePrefix("www.")
        } catch (_: Exception) {
            ""
        }
    }

    private object WebViewCompatAddScriptCompat {
        fun addDocumentStart(webView: WebView, script: String) {
            androidx.webkit.WebViewCompat.addDocumentStartJavaScript(
                webView,
                script,
                setOf("*")
            )
        }
    }

    companion object {
        private const val STATE_WEBVIEW_BUNDLE = "state_webview_bundle"
        private const val STATE_CURRENT_URL = "state_current_url"
        private const val STATE_CURRENT_TITLE = "state_current_title"
    }
}
