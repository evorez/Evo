package com.arenalauncher.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.PopupMenu
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.arenalauncher.app.databinding.ActivityWebviewBinding

class ArenaWebViewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWebviewBinding
    private lateinit var prefs: PrefsManager
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var popupDialog: Dialog? = null
    private var popupWebView: WebView? = null
    private var lastAppliedSignature: String? = null
    private var customVideoView: View? = null
    private var customVideoCallback: WebChromeClient.CustomViewCallback? = null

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
        binding = ActivityWebviewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        configureWindow()
        configureWebView()
        setupControls()
        setupBackNavigation()

        val initialUrl = intent.getStringExtra(EXTRA_URL) ?: prefs.resolveStartUrl()
        if (savedInstanceState != null) {
            binding.webView.restoreState(savedInstanceState)
        } else {
            binding.webView.loadUrl(initialUrl)
        }
    }

    override fun onResume() {
        super.onResume()
        applyStylingIfArena(binding.webView, binding.webView.url, force = false)
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        binding.webView.saveState(outState)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && prefs.immersiveMode) {
            hideSystemBars()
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

        if (prefs.immersiveMode) {
            hideSystemBars()
        } else {
            ViewCompat.setOnApplyWindowInsetsListener(binding.webRoot) { view, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                view.updatePadding(bottom = bars.bottom)
                insets
            }
        }

        val density = resources.displayMetrics.density
        val baseMargin = (8 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.btnQuickMenu) { view, insets ->
            val screenWidth = resources.displayMetrics.widthPixels
            val displayCutout = insets.displayCutout
            var cornerCutoutBottom = 0
            if (displayCutout != null) {
                for (rect in displayCutout.boundingRects) {
                    if (rect.right > screenWidth * 0.72f) {
                        cornerCutoutBottom = maxOf(cornerCutoutBottom, rect.bottom)
                    }
                }
            }
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val safeTop = if (prefs.immersiveMode) {
                maxOf(cornerCutoutBottom, baseMargin)
            } else {
                maxOf(cornerCutoutBottom, bars.top, baseMargin)
            }
            val cutoutInsets = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val lp = view.layoutParams as FrameLayout.LayoutParams
            lp.topMargin = safeTop + 5
            lp.marginEnd = maxOf(cutoutInsets.right, baseMargin) + 115
            view.layoutParams = lp
            insets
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

    private fun isArenaUrl(url: String?): Boolean {
        val lower = url?.lowercase().orEmpty()
        return lower.isEmpty() ||
            lower.contains("://arena.ai") ||
            lower.contains(".arena.ai") ||
            lower.contains("lmarena.ai")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun applyCommonWebSettings(webView: WebView) {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = false

            val chromeMatch = Regex("Chrome/([\\d.]+)").find(userAgentString)
            val chromeVer = chromeMatch?.groupValues?.getOrNull(1) ?: "130.0.0.0"
            userAgentString =
                "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVer Mobile Safari/537.36"
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(webView.settings, emptySet())
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(webView.settings, true)
        }

        val dark = isDarkUi()
        val bgColor = getColor(if (dark) R.color.surface_bg_dark else R.color.surface_bg_light)
        binding.webRoot.setBackgroundColor(bgColor)
        webView.setBackgroundColor(bgColor)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, dark)
        }
    }

    private fun applyStylingIfArena(view: WebView?, url: String?, force: Boolean) {
        val resolvedUrl = url ?: view?.url
        if (isArenaUrl(resolvedUrl)) {
            val dark = isDarkUi()
            val blur = prefs.glossyBlurEnabled
            val accent = prefs.accentTheme
            val sig = "$dark:$blur:${accent.name}:$resolvedUrl"
            if (force || sig != lastAppliedSignature) {
                lastAppliedSignature = sig
                AmoledGlassInjector.inject(view, dark, blur, accent)
            }
        } else {
            lastAppliedSignature = null
            AmoledGlassInjector.remove(view)
        }
    }

    private fun configureWebView() {
        applyCommonWebSettings(binding.webView)

        binding.webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                binding.progressBar.visibility = View.VISIBLE
                lastAppliedSignature = null
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                ensureViewportCoversCutout(view)
                applyStylingIfArena(view, url, force = true)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                binding.progressBar.visibility = View.GONE
                CookieManager.getInstance().flush()
                ensureViewportCoversCutout(view)
                applyStylingIfArena(view, url, force = true)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()

                if (scheme == "http" || scheme == "https") {
                    return false
                }

                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                } catch (_: Exception) {
                    true
                }
            }
        }

        binding.webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                binding.progressBar.progress = newProgress
                if (newProgress >= 100) {
                    binding.progressBar.visibility = View.GONE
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
                    val intent = fileChooserParams?.createIntent()
                    if (intent == null) {
                        fileUploadCallback = null
                        return false
                    }
                    fileChooserLauncher.launch(intent)
                    true
                } catch (_: ActivityNotFoundException) {
                    fileUploadCallback = null
                    false
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val childWebView = WebView(this@ArenaWebViewActivity)
                applyCommonWebSettings(childWebView)
                showInAppPopup(childWebView)
                transport.webView = childWebView
                resultMsg.sendToTarget()
                return true
            }

            override fun onCloseWindow(window: WebView?) {
                dismissInAppPopup()
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null || customVideoView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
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

            override fun onHideCustomView() {
                exitFullscreenVideo()
            }
        }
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

    private fun ensureViewportCoversCutout(view: WebView?) {
        view?.evaluateJavascript(
            """
            (function() {
                var meta = document.querySelector('meta[name="viewport"]');
                if (meta) {
                    var content = meta.getAttribute('content') || '';
                    if (content.indexOf('viewport-fit') === -1) {
                        meta.setAttribute('content', content + ', viewport-fit=cover');
                    }
                }
            })();
            """.trimIndent(),
            null
        )
    }

    private fun showInAppPopup(childWebView: WebView) {
        dismissInAppPopup()

        val container = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            addView(
                childWebView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }

        val dialog = Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar)
        dialog.setContentView(container)
        dialog.setOnDismissListener {
            popupWebView?.destroy()
            popupWebView = null
            popupDialog = null
            CookieManager.getInstance().flush()
        }

        childWebView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val scheme = request?.url?.scheme?.lowercase().orEmpty()
                return !(scheme == "http" || scheme == "https")
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                CookieManager.getInstance().flush()
            }
        }

        childWebView.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView?) {
                dismissInAppPopup()
            }
        }

        popupWebView = childWebView
        popupDialog = dialog
        dialog.show()
    }

    private fun dismissInAppPopup() {
        popupDialog?.dismiss()
        popupDialog = null
        popupWebView?.destroy()
        popupWebView = null
    }

    private fun setupControls() {
        binding.btnQuickMenu.setOnClickListener { anchor ->
            val popup = PopupMenu(this, anchor)
            popup.menu.add(0, MENU_BROWSER, 0, getString(R.string.menu_browser))
            popup.menu.add(0, MENU_THEMES, 1, getString(R.string.menu_themes))
            popup.menu.add(0, MENU_SETTINGS, 2, getString(R.string.menu_settings))
            popup.menu.add(
                0,
                MENU_TOGGLE_BLUR,
                3,
                getString(
                    if (prefs.glossyBlurEnabled) R.string.menu_toggle_blur_off
                    else R.string.menu_toggle_blur_on
                )
            )
            popup.menu.add(0, MENU_HOME, 4, getString(R.string.menu_home))
            popup.menu.add(0, MENU_REFRESH, 5, getString(R.string.menu_refresh))
            popup.menu.add(0, MENU_OPEN_CUSTOM_TAB, 6, getString(R.string.menu_open_custom_tab))

            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_BROWSER -> {
                        startActivity(Intent(this, BrowserActivity::class.java))
                        true
                    }
                    MENU_THEMES -> {
                        showThemePickerDialog()
                        true
                    }
                    MENU_SETTINGS -> {
                        startActivity(Intent(this, SetupActivity::class.java))
                        true
                    }
                    MENU_TOGGLE_BLUR -> {
                        prefs.glossyBlurEnabled = !prefs.glossyBlurEnabled
                        applyStylingIfArena(binding.webView, binding.webView.url, force = true)
                        true
                    }
                    MENU_HOME -> {
                        binding.webView.loadUrl(prefs.resolveStartUrl())
                        true
                    }
                    MENU_REFRESH -> {
                        binding.webView.reload()
                        true
                    }
                    MENU_OPEN_CUSTOM_TAB -> {
                        val currentUrl = binding.webView.url ?: prefs.resolveStartUrl()
                        ArenaLauncherHelper.openCustomTab(this, prefs, currentUrl)
                        true
                    }
                    else -> false
                }
            }
            popup.show()
        }
    }

    private fun showThemePickerDialog() {
        val entries = listOf(
            Triple("Black · Red", PrefsManager.ThemeMode.DARK, PrefsManager.AccentTheme.BLACK_RED),
            Triple("Black · Green", PrefsManager.ThemeMode.DARK, PrefsManager.AccentTheme.BLACK_GREEN),
            Triple("Black · Purple", PrefsManager.ThemeMode.DARK, PrefsManager.AccentTheme.BLACK_PURPLE),
            Triple("Black · Blue", PrefsManager.ThemeMode.DARK, PrefsManager.AccentTheme.BLACK_BLUE),
            Triple("Black · White", PrefsManager.ThemeMode.DARK, PrefsManager.AccentTheme.BLACK_WHITE),
            Triple("White · Red", PrefsManager.ThemeMode.LIGHT, PrefsManager.AccentTheme.BLACK_RED),
            Triple("White · Green", PrefsManager.ThemeMode.LIGHT, PrefsManager.AccentTheme.BLACK_GREEN),
            Triple("White · Purple", PrefsManager.ThemeMode.LIGHT, PrefsManager.AccentTheme.BLACK_PURPLE),
            Triple("White · Blue", PrefsManager.ThemeMode.LIGHT, PrefsManager.AccentTheme.BLACK_BLUE),
            Triple("White · Black", PrefsManager.ThemeMode.LIGHT, PrefsManager.AccentTheme.BLACK_WHITE)
        )
        val labels = entries.map { (name, mode, accent) ->
            val active = prefs.themeMode == mode && prefs.accentTheme == accent
            if (active) "● $name" else name
        }.toTypedArray()

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.menu_themes))
            .setItems(labels) { _, which ->
                val (_, mode, accent) = entries[which]
                prefs.themeMode = mode
                prefs.accentTheme = accent
                prefs.applyTheme()

                val dark = isDarkUi()
                val bgColor = getColor(if (dark) R.color.surface_bg_dark else R.color.surface_bg_light)
                binding.webRoot.setBackgroundColor(bgColor)
                binding.webView.setBackgroundColor(bgColor)
                if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                    WebSettingsCompat.setAlgorithmicDarkeningAllowed(binding.webView.settings, dark)
                }
                applyStylingIfArena(binding.webView, binding.webView.url, force = true)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (customVideoView != null) {
                        exitFullscreenVideo()
                    } else if (popupDialog?.isShowing == true) {
                        if (popupWebView?.canGoBack() == true) {
                            popupWebView?.goBack()
                        } else {
                            dismissInAppPopup()
                        }
                    } else if (binding.webView.canGoBack()) {
                        binding.webView.goBack()
                    } else {
                        finish()
                    }
                }
            }
        )
    }

    override fun onDestroy() {
        exitFullscreenVideo()
        dismissInAppPopup()
        fileUploadCallback?.onReceiveValue(null)
        fileUploadCallback = null
        binding.webView.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_url"
        private const val MENU_BROWSER = 0
        private const val MENU_THEMES = 1
        private const val MENU_SETTINGS = 2
        private const val MENU_TOGGLE_BLUR = 3
        private const val MENU_HOME = 4
        private const val MENU_REFRESH = 5
        private const val MENU_OPEN_CUSTOM_TAB = 6
    }
}
