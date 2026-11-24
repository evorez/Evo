package com.arenalauncher.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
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
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.DateUtils
import android.util.Patterns
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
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
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.arenalauncher.app.adblock.AdBlockUpdateWorker
import com.arenalauncher.app.browser.BrowserExtrasHelper
import com.arenalauncher.app.data.db.BookmarkEntity
import com.arenalauncher.app.data.db.HistoryEntity
import com.arenalauncher.app.databinding.ActivityBrowserBinding
import com.arenalauncher.app.downloads.DownloadNotificationHelper
import com.arenalauncher.app.viewmodel.BrowserViewModel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

class BrowserActivity : AppCompatActivity() {

    private data class BrowserTab(
        val webView: WebView,
        var isHome: Boolean = true,
        val isIncognito: Boolean = false,
        val parentTab: BrowserTab? = null,
        var thumbnail: Bitmap? = null,
        @Volatile var currentHost: String? = null,
        val blockedOnPage: AtomicInteger = AtomicInteger(0)
    )

    private data class HomeShortcut(
        val id: String,
        val title: String,
        val url: String,
        val isArenaApp: Boolean = false,
        val isCustom: Boolean = false,
        val isAddButton: Boolean = false
    )

    private enum class ManagerMode {
        NONE,
        BOOKMARKS,
        HISTORY,
        DOWNLOADS
    }

    private lateinit var binding: ActivityBrowserBinding
    private lateinit var prefs: PrefsManager
    private lateinit var viewModel: BrowserViewModel
    private val tabs = mutableListOf<BrowserTab>()
    private var activeTabIndex = 0
    private val totalBlockedCount = AtomicInteger(0)
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var defaultMobileUa: String = ""
    private var shieldsDirtyReload = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var customVideoView: View? = null
    private var customVideoCallback: WebChromeClient.CustomViewCallback? = null

    private var suggestionJob: Job? = null
    private var managerMode: ManagerMode = ManagerMode.NONE
    private var selectedBookmarkFolder: String = "All"
    private var selectedDownloadFilter: String = "ALL"
    private var sniffedMediaCache: List<BrowserExtrasHelper.SniffedMedia> = emptyList()
    private var latestBookmarks: List<BookmarkEntity> = emptyList()
    private var latestFolders: List<String> = emptyList()
    private var latestHistory: List<HistoryEntity> = emptyList()
    private var latestFrequent: List<HistoryEntity> = emptyList()

    private val downloadsListener: () -> Unit = {
        runOnUiThread {
            if (!isFinishing && !isDestroyed) {
                renderSidebarDownloads()
                if (managerMode == ManagerMode.DOWNLOADS && binding.managerOverlay.visibility == View.VISIBLE) {
                    renderManagerContent()
                }
            }
        }
    }

    private inner class AdBlockJsBridge(private val ownerTab: BrowserTab) {
        @JavascriptInterface
        fun shouldBlock(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val blocked = AdBlockEngine.shouldBlockRequest(
                requestUrl = url,
                isMainFrame = false,
                prefs = prefs,
                documentHost = ownerTab.currentHost
            )
            if (blocked) {
                recordBlockedRequest(ownerTab)
            }
            return blocked
        }

        @JavascriptInterface
        fun cosmeticEnabled(): Boolean {
            return prefs.adBlockEnabled &&
                prefs.adBlockCosmeticEnabled &&
                prefs.isSiteShieldsEnabled(ownerTab.currentHost)
        }
    }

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

    private val voiceSearchLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                loadInputOrUrl(spoken)
            }
        }
    }

    private val qrScanLauncher = registerForActivityResult(ScanContract()) { result ->
        val contents = result.contents?.trim().orEmpty()
        if (contents.isNotEmpty()) {
            loadInputOrUrl(contents)
        }
    }

    private val exportBookmarksLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val html = viewModel.exportBookmarksHtml()
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(html.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this@BrowserActivity, "Bookmarks exported", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(this@BrowserActivity, "Export failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val importBookmarksLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val html = contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
            viewModel.importBookmarksHtml(html) { count ->
                Toast.makeText(this, "Imported $count bookmarks", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Could not read HTML file", Toast.LENGTH_SHORT).show()
        }
    }

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBrowserBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        viewModel = ViewModelProvider(this)[BrowserViewModel::class.java]
        AdBlockEngine.init(this)
        AdBlockUpdateWorker.scheduleWeekly(this)
        DownloadNotificationHelper.ensureChannel(this)
        requestNotificationPermissionIfNeeded()
        configureServiceWorkerAdBlock()
        configureWindow()
        applyVisualTheme()
        observeViewModel()
        setupControls()
        setupSidebar()
        setupTabSwitcherOverlay()
        setupShieldsOverlay()
        setupManagerOverlay()
        setupPageSourceOverlay()
        setupFindInPage()
        setupBackNavigation()

        FastDownloadEngine.addListener(downloadsListener)

        val initialUrl = intent.getStringExtra(EXTRA_URL)
        openNewTab(initialUrl, switchTo = true)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            viewModel.bookmarks.collect { list ->
                latestBookmarks = list
                if (managerMode == ManagerMode.BOOKMARKS && binding.managerOverlay.visibility == View.VISIBLE) {
                    renderManagerContent()
                }
            }
        }
        lifecycleScope.launch {
            viewModel.bookmarkFolders.collect { folders ->
                latestFolders = folders
                if (managerMode == ManagerMode.BOOKMARKS && binding.managerOverlay.visibility == View.VISIBLE) {
                    renderManagerChips()
                }
            }
        }
        lifecycleScope.launch {
            viewModel.history.collect { list ->
                latestHistory = list
                if (managerMode == ManagerMode.HISTORY && binding.managerOverlay.visibility == View.VISIBLE) {
                    renderManagerContent()
                }
            }
        }
        lifecycleScope.launch {
            viewModel.frequentlyVisited.collect { list ->
                latestFrequent = list
                renderFrequentlyVisited()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyVisualTheme()
        applyBrowserPreferencesToTabs()
        renderHomeShortcuts()
        renderFrequentlyVisited()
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

    private fun recordBlockedRequest(tab: BrowserTab? = activeTab()) {
        val count = totalBlockedCount.incrementAndGet()
        tab?.blockedOnPage?.incrementAndGet()
        val isIncognito = tab?.isIncognito == true
        if (!isIncognito) {
            prefs.incrementTotalBlockedLifetime()
        }
        runOnUiThread {
            updateShieldUi(count)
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
                                recordBlockedRequest(null)
                                return AdBlockEngine.emptyBlockedResponse()
                            }
                            return null
                        }
                    }
                )
            }
        } catch (_: Exception) {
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
                if (dark) Color.argb(fillAlpha, 10, 11, 16)
                else Color.argb(244, 255, 255, 255)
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
        binding.tabSwitcherOverlay.setBackgroundColor(
            if (dark) Color.parseColor("#F2050508") else Color.parseColor("#F2F8FAFC")
        )

        val accentColor = activeAccentColor()
        val hairline = if (dark) Color.argb(30, 255, 255, 255) else Color.argb(24, 15, 23, 42)
        val pillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * resources.displayMetrics.density
            setColor(
                if (dark) Color.argb(235, 20, 21, 28)
                else Color.argb(235, 241, 245, 249)
            )
            setStroke((1f * resources.displayMetrics.density).toInt().coerceAtLeast(1), hairline)
        }
        binding.omniboxPill.background = pillBg
        binding.homeSearchPill.background = pillBg
        binding.browserBottomBar.setBackgroundColor(bg)
        binding.browserTopBar.setBackgroundColor(bg)
        binding.ivHomeLogo.imageTintList = ColorStateList.valueOf(accentColor)
        binding.tvHomeIncognitoNote.visibility = if (isIncognito) View.VISIBLE else View.GONE
        binding.tabSwipeHud.background = makeTechPanelDrawable(dark, accentColor, 16f, 165, 240)
        binding.tabSwipeHud.setTextColor(if (dark) Color.WHITE else Color.parseColor("#0F172A"))
        binding.urlSuggestionsCard.background = makeTechPanelDrawable(dark, accentColor, 16f, 90, 245)

        val quickPillBg = makeTechPanelDrawable(dark, accentColor, 14f, 45, 210)
        binding.btnQuickBookmarks.background = quickPillBg
        binding.btnQuickHistory.background = quickPillBg
        binding.btnQuickDownloads.background = quickPillBg

        binding.btnSidebarIncognito.background = makeTechPanelDrawable(
            dark,
            Color.parseColor("#C084FC"),
            16f,
            if (isIncognito) 160 else 72
        )
        binding.cardSidebarActions.background = makeTechPanelDrawable(dark, accentColor, 16f, 64)
        binding.sidebarDownloadsContainer.background = makeTechPanelDrawable(dark, accentColor, 16f, 64)

        binding.shieldsCard.background = makeTechPanelDrawable(dark, accentColor, 20f, 110, 248)
        binding.managerCard.background = makeTechPanelDrawable(dark, accentColor, 20f, 90, 250)
        binding.pageSourceCard.background = makeTechPanelDrawable(dark, accentColor, 20f, 90, 250)
        binding.btnShieldsCustomRules.background = makeTechPanelDrawable(dark, accentColor, 12f, 85)
        binding.btnShieldsUpdateLists.background = makeTechPanelDrawable(dark, Color.parseColor("#22C55E"), 12f, 95)
        binding.btnTabsDone.background = makeTechPanelDrawable(dark, accentColor, 12f, 90)
        binding.btnTabsClosePrivate.background = makeTechPanelDrawable(dark, Color.parseColor("#C084FC"), 12f, 100)
        binding.btnTabsAddNormal.background = makeTechPanelDrawable(dark, accentColor, 16f, 82)
        binding.btnTabsAddIncognito.background = makeTechPanelDrawable(dark, Color.parseColor("#C084FC"), 16f, 95)
        binding.btnCopyPageSource.background = makeTechPanelDrawable(dark, accentColor, 10f, 80)
        binding.btnManagerAction1.background = makeTechPanelDrawable(dark, accentColor, 10f, 80)
        binding.btnManagerAction2.background = makeTechPanelDrawable(dark, accentColor, 10f, 80)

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
            binding.swShieldsSite,
            binding.swShieldsMaster,
            binding.swShieldsCosmetic,
            binding.swShieldsPopups,
            binding.swShieldsTracking,
            binding.swShieldsCookies
        ).forEach { sw ->
            sw.thumbTintList = switchThumbTint
            sw.trackTintList = switchTrackTint
        }

        binding.browserProgress.setIndicatorColor(accentColor)
        binding.browserSwipeRefresh.setColorSchemeColors(accentColor)

        binding.tvHomeTechTitle.text = if (isIncognito) {
            getString(R.string.browser_incognito_title)
        } else {
            getString(R.string.app_name)
        }
        binding.tvHomeSearchHint.text = "Search ${prefs.searchEngine.label} or enter URL"
        binding.etBrowserUrl.hint = "Search ${prefs.searchEngine.label} or enter website"
        binding.tvSidebarModeBadge.text = if (isIncognito) "Incognito" else "Standard"
        binding.tvSidebarModeBadge.setTextColor(
            Color.parseColor(if (isIncognito) "#C084FC" else "#22C55E")
        )
        binding.btnSidebarDesktop.text = if (prefs.browserDesktopMode) {
            "${getString(R.string.browser_desktop_site)}: ON"
        } else {
            "${getString(R.string.browser_desktop_site)}: OFF"
        }
        binding.btnSidebarDataSaver.text = if (prefs.dataSaverEnabled) {
            "${getString(R.string.browser_data_saver)}: ON"
        } else {
            "${getString(R.string.browser_data_saver)}: OFF"
        }

        applyHomepageCustomization()

        tabs.forEach { tab ->
            tab.webView.setBackgroundColor(bg)
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(tab.webView.settings, dark)
            }
        }
        updateOmniboxSecurityIcon()
    }

    private fun applyHomepageCustomization() {
        val density = resources.displayMetrics.density
        val bgUri = prefs.homepageBgUri
        if (bgUri.isNotBlank() && activeTab()?.isIncognito != true) {
            try {
                binding.ivHomeCustomBg.setImageURI(Uri.parse(bgUri))
                binding.ivHomeCustomBg.visibility = View.VISIBLE
                binding.homeCustomBgScrim.visibility = View.VISIBLE
            } catch (_: Exception) {
                binding.ivHomeCustomBg.visibility = View.GONE
                binding.homeCustomBgScrim.visibility = View.GONE
            }
        } else {
            binding.ivHomeCustomBg.visibility = View.GONE
            binding.homeCustomBgScrim.visibility = View.GONE
        }

        when (prefs.homepageLayout) {
            PrefsManager.HomepageLayout.STANDARD -> {
                binding.ivHomeLogo.visibility = View.VISIBLE
                binding.tvHomeTechTitle.visibility = View.VISIBLE
                binding.homeQuickAccessRow.visibility = View.VISIBLE
                binding.homeContentColumn.updatePadding(top = (40 * density).toInt())
            }
            PrefsManager.HomepageLayout.COMPACT -> {
                binding.ivHomeLogo.visibility = View.GONE
                binding.tvHomeTechTitle.visibility = View.VISIBLE
                binding.homeQuickAccessRow.visibility = View.VISIBLE
                binding.homeContentColumn.updatePadding(top = (18 * density).toInt())
            }
            PrefsManager.HomepageLayout.MINIMAL -> {
                binding.ivHomeLogo.visibility = View.VISIBLE
                binding.tvHomeTechTitle.visibility = View.VISIBLE
                binding.homeQuickAccessRow.visibility = View.GONE
                binding.homeFrequentSection.visibility = View.GONE
                binding.homeContentColumn.updatePadding(top = (52 * density).toInt())
            }
        }
    }

    private fun applyBrowserPreferencesToTabs() {
        val nextUa = if (prefs.browserDesktopMode) DESKTOP_UA else defaultMobileUa
        val block3p = prefs.cookiePolicy == PrefsManager.CookiePolicy.BLOCK_THIRD_PARTY ||
            prefs.adBlockBlockThirdPartyCookies
        tabs.forEach { tab ->
            tab.webView.settings.apply {
                if (nextUa.isNotBlank()) userAgentString = nextUa
                textZoom = prefs.fontSizePercent
                blockNetworkImage = prefs.dataSaverEnabled
            }
            CookieManager.getInstance().setAcceptThirdPartyCookies(tab.webView, !block3p)
        }
    }

    private fun updateOmniboxSecurityIcon() {
        val tab = activeTab()
        val isPage = tab?.isHome == false
        binding.btnOmniboxShare.visibility = if (isPage) View.VISIBLE else View.GONE
        binding.btnVoiceSearch.visibility = if (isPage) View.GONE else View.VISIBLE

        if (tab?.isIncognito == true) {
            binding.ivOmniboxIcon.setImageResource(R.drawable.ic_incognito)
            binding.ivOmniboxIcon.setColorFilter(Color.parseColor("#C084FC"))
            return
        }
        val url = tab?.webView?.url.orEmpty()
        if (isPage && url.startsWith("https://", ignoreCase = true)) {
            binding.ivOmniboxIcon.setImageResource(R.drawable.ic_lock)
            binding.ivOmniboxIcon.setColorFilter(Color.parseColor("#22C55E"))
        } else if (isPage && url.startsWith("http://", ignoreCase = true)) {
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

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun createTabWebView(isIncognito: Boolean): WebView {
        val wv = WebView(this)
        wv.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        val tabRef = BrowserTab(
            webView = wv,
            isHome = true,
            isIncognito = isIncognito
        )

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        val block3p = prefs.cookiePolicy == PrefsManager.CookiePolicy.BLOCK_THIRD_PARTY ||
            prefs.adBlockBlockThirdPartyCookies
        cm.setAcceptThirdPartyCookies(wv, !block3p)

        wv.addJavascriptInterface(AdBlockJsBridge(tabRef), "__arenaAdBlock")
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
            textZoom = prefs.fontSizePercent
            blockNetworkImage = prefs.dataSaverEnabled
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

        // Edge-swipe left/right for Back/Forward navigation when enabled
        var edgeStartX = 0f
        var edgeStartY = 0f
        var trackingEdge = 0 // 1 = left, 2 = right
        wv.setOnTouchListener { _, event ->
            val edgePx = 26f * resources.displayMetrics.density
            val swipePx = 84f * resources.displayMetrics.density
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    edgeStartX = event.x
                    edgeStartY = event.y
                    trackingEdge = when {
                        !prefs.swipeNavigationEnabled -> 0
                        edgeStartX <= edgePx -> 1
                        edgeStartX >= wv.width - edgePx -> 2
                        else -> 0
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (trackingEdge != 0) {
                        val dx = event.x - edgeStartX
                        val dy = kotlin.math.abs(event.y - edgeStartY)
                        if (dy < 80f * resources.displayMetrics.density) {
                            if (trackingEdge == 1 && dx > swipePx && wv.canGoBack()) {
                                wv.goBack()
                            } else if (trackingEdge == 2 && dx < -swipePx && wv.canGoForward()) {
                                wv.goForward()
                            }
                        }
                        trackingEdge = 0
                    }
                }
                MotionEvent.ACTION_CANCEL -> trackingEdge = 0
            }
            false
        }

        // High-speed 1DM-style 4-8 thread parallel downloader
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
                tabRef.currentHost = url?.let {
                    try {
                        Uri.parse(it).host
                    } catch (_: Exception) {
                        null
                    }
                }
                tabRef.blockedOnPage.set(0)
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    view?.evaluateJavascript(documentStartScript, null)
                }
                if (prefs.isSiteShieldsEnabled(tabRef.currentHost)) {
                    AdBlockEngine.injectCosmeticRules(view, url, prefs)
                }
                if (view == activeWebView() && activeTab()?.isHome == false) {
                    binding.browserProgress.visibility = View.VISIBLE
                    if (!url.isNullOrBlank() && !binding.etBrowserUrl.hasFocus()) {
                        binding.etBrowserUrl.setText(url)
                    }
                    updateOmniboxSecurityIcon()
                    updateNavButtons()
                    updateShieldUi()
                }
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                if (prefs.isSiteShieldsEnabled(tabRef.currentHost)) {
                    AdBlockEngine.injectCosmeticRules(view, url, prefs)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                binding.browserSwipeRefresh.isRefreshing = false
                if (view == activeWebView() && activeTab()?.isHome == false) {
                    binding.browserProgress.visibility = View.GONE
                    if (!url.isNullOrBlank() && !binding.etBrowserUrl.hasFocus()) {
                        binding.etBrowserUrl.setText(url)
                    }
                    updateOmniboxSecurityIcon()
                    updateNavButtons()
                }
                if (prefs.isSiteShieldsEnabled(tabRef.currentHost)) {
                    AdBlockEngine.injectCosmeticRules(view, url, prefs)
                }
                if (!url.isNullOrBlank()) {
                    viewModel.recordVisit(view?.title.orEmpty(), url, tabRef.isIncognito)
                }
                captureTabThumbnail(tabRef)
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
                if (AdBlockEngine.shouldBlockRequest(reqUrl, isMain, prefs, tabRef.currentHost)) {
                    recordBlockedRequest(tabRef)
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

                if (scheme == "http" && prefs.httpsUpgradeEnabled && request?.isForMainFrame == true) {
                    val upgraded = rawUrl.replaceFirst("http://", "https://", ignoreCase = true)
                    view?.loadUrl(upgraded)
                    return true
                }

                if (scheme == "http" || scheme == "https") {
                    if (prefs.isSiteShieldsEnabled(tabRef.currentHost) &&
                        AdBlockEngine.isHostBlocked(uri.host, prefs.customAdBlockRules)
                    ) {
                        recordBlockedRequest(tabRef)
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
                    recordBlockedRequest(tabRef)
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
                    recordBlockedRequest(tabRef)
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

        tabs.add(tabRef)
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
        val tab = tabs.last()
        // Update fields that differ from default BrowserTab
        val fixedTab = tab.copy(isHome = !openAsWebPage, parentTab = parentTab)
        tabs[tabs.lastIndex] = fixedTab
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
            loadInputOrUrl(url, tabs.last())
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
            binding.browserSwipeRefresh.isEnabled = false
        } else {
            binding.browserHomeView.visibility = View.GONE
            binding.etBrowserUrl.setText(active.webView.url ?: "")
            binding.browserSwipeRefresh.isEnabled = true
        }

        applyVisualTheme()
        renderHomeShortcuts()
        renderFrequentlyVisited()
        updateTabCount()
        updateNavButtons()
        updateShieldUi()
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
        binding.browserSwipeRefresh.isEnabled = false
        binding.browserSwipeRefresh.isRefreshing = false
        binding.etBrowserUrl.setText("")
        hideKeyboard()
        updateOmniboxSecurityIcon()
        updateNavButtons()
        updateShieldUi()
        renderFrequentlyVisited()
    }

    private fun leaveHomeOnTab(tab: BrowserTab) {
        tab.isHome = false
        if (tab == activeTab()) {
            binding.browserHomeView.visibility = View.GONE
            tab.webView.visibility = View.VISIBLE
            tab.webView.isClickable = true
            tab.webView.isFocusable = true
            tab.webView.bringToFront()
            binding.browserSwipeRefresh.isEnabled = true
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
        val tab = activeTab()
        val siteEnabled = prefs.isSiteShieldsEnabled(tab?.currentHost)
        val pageCount = tab?.blockedOnPage?.get() ?: 0
        val displayCount = if (tab?.isHome == false) pageCount else count

        if (siteEnabled) {
            val green = Color.parseColor("#22C55E")
            binding.ivShield.setColorFilter(green)
            binding.ivShieldsPanelIcon.setColorFilter(green)
            if (displayCount > 0) {
                binding.tvBlockedBadge.visibility = View.VISIBLE
                binding.tvBlockedBadge.text = if (displayCount > 99) "99+" else displayCount.toString()
            } else {
                binding.tvBlockedBadge.visibility = View.GONE
            }
        } else {
            val muted = Color.parseColor("#94A3B8")
            binding.ivShield.setColorFilter(muted)
            binding.ivShieldsPanelIcon.setColorFilter(muted)
            binding.tvBlockedBadge.visibility = View.GONE
        }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "…"
        return when {
            bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024f * 1024f * 1024f))
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
            bytes >= 1024L -> "${bytes / 1024L} KB"
            else -> "$bytes B"
        }
    }

    private fun loadInputOrUrl(rawInput: String, targetTab: BrowserTab? = activeTab()) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || targetTab == null) return

        binding.urlSuggestionsCard.visibility = View.GONE
        val finalUrl = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> {
                if (prefs.httpsUpgradeEnabled && trimmed.startsWith("http://", ignoreCase = true)) {
                    trimmed.replaceFirst("http://", "https://", ignoreCase = true)
                } else {
                    trimmed
                }
            }
            !trimmed.contains(" ") && Patterns.WEB_URL.matcher(trimmed).matches() -> "https://$trimmed"
            else -> prefs.searchEngine.searchUrl + URLEncoder.encode(trimmed, "UTF-8")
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

    private fun renderFrequentlyVisited() {
        if (prefs.homepageLayout == PrefsManager.HomepageLayout.MINIMAL || latestFrequent.isEmpty()) {
            binding.homeFrequentSection.visibility = View.GONE
            return
        }
        binding.homeFrequentSection.visibility = View.VISIBLE
        val container = binding.homeFrequentContainer
        container.removeAllViews()

        val dark = isDarkUi() || activeTab()?.isIncognito == true
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density
        val primary = if (dark) Color.WHITE else Color.parseColor("#0F172A")
        val secondary = if (dark) Color.parseColor("#94A3B8") else Color.parseColor("#64748B")

        latestFrequent.take(4).forEach { entry ->
            val host = try {
                Uri.parse(entry.url).host ?: entry.url
            } catch (_: Exception) {
                entry.url
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeTechPanelDrawable(dark, accent, 14f, 40, 200)
                isClickable = true
                isFocusable = true
                setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (8 * density).toInt()
                }
                setOnClickListener { loadInputOrUrl(entry.url) }
            }

            val tvTitle = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = entry.title.ifBlank { host }
                textSize = 12.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(primary)
            }
            val tvHost = TextView(this).apply {
                text = host
                textSize = 11f
                maxLines = 1
                setTextColor(secondary)
                setPadding((10 * density).toInt(), 0, 0, 0)
            }
            row.addView(tvTitle)
            row.addView(tvHost)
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

        val iconBoxSize = (50 * density).toInt()
        val cornerRadius = 16 * density
        val r = Color.red(accentColor)
        val g = Color.green(accentColor)
        val b = Color.blue(accentColor)
        val tileBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            this.cornerRadius = cornerRadius
            if (item.isArenaApp && item.id == "arena") {
                setColor(
                    if (dark) Color.argb(38, r, g, b)
                    else Color.argb(24, r, g, b)
                )
                setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(120, r, g, b))
            } else if (item.isAddButton) {
                setColor(if (dark) Color.parseColor("#111115") else Color.parseColor("#F1F5F9"))
                setStroke((1f * density).toInt().coerceAtLeast(1), if (dark) Color.argb(26, 255, 255, 255) else Color.argb(22, 15, 23, 42))
            } else {
                setColor(if (dark) Color.parseColor("#141418") else Color.parseColor("#F4F5F7"))
                setStroke((1f * density).toInt().coerceAtLeast(1), if (dark) Color.argb(28, 255, 255, 255) else Color.argb(20, 15, 23, 42))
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
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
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
        binding.urlSuggestionsCard.visibility = View.GONE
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

        entries.take(10).forEachIndexed { idx, entry ->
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
                        FastDownloadEngine.Status.FAILED,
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
            }

            val tvAction = TextView(this).apply {
                textSize = 10f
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
                FastDownloadEngine.Status.PROBING -> entry.errorMessage.ifBlank { "Probing parallel streams…" }
                FastDownloadEngine.Status.DOWNLOADING -> {
                    val speedText = if (entry.speedBytesPerSec > 0) "${formatBytes(entry.speedBytesPerSec)}/s" else "…"
                    val sizeText = if (entry.totalBytes > 0) {
                        "${formatBytes(entry.downloadedBytes)} / ${formatBytes(entry.totalBytes)} ($pct%)"
                    } else {
                        formatBytes(entry.downloadedBytes)
                    }
                    "${entry.threadsUsed}x · ${entry.category.label} · $speedText · $sizeText"
                }
                FastDownloadEngine.Status.PAUSED -> "Paused · ${formatBytes(entry.downloadedBytes)} · Tap to resume"
                FastDownloadEngine.Status.COMPLETED -> "${formatBytes(entry.totalBytes)} · ${entry.category.label} · Tap to open"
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

            if (idx < entries.take(10).lastIndex) {
                val divider = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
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

        binding.btnSidebarBookmarkPage.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            val tab = activeTab()
            if (tab == null || tab.isHome || tab.webView.url.isNullOrBlank()) {
                Toast.makeText(this, "Open a webpage first to bookmark", Toast.LENGTH_SHORT).show()
            } else {
                showSaveBookmarkDialog(tab.webView.title.orEmpty(), tab.webView.url.orEmpty())
            }
        }

        binding.btnSidebarBookmarks.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            openManager(ManagerMode.BOOKMARKS)
        }

        binding.btnSidebarHistory.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            openManager(ManagerMode.HISTORY)
        }

        binding.btnSidebarDownloadsMgr.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            openManager(ManagerMode.DOWNLOADS)
        }

        binding.btnSidebarDesktop.setOnClickListener {
            prefs.browserDesktopMode = !prefs.browserDesktopMode
            applyBrowserPreferencesToTabs()
            applyVisualTheme()
            if (activeTab()?.isHome == false) activeWebView()?.reload()
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
        }

        binding.btnSidebarFind.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            if (activeTab()?.isHome == false) {
                binding.findInPageBar.visibility = View.VISIBLE
                binding.etFindInPage.requestFocus()
            } else {
                Toast.makeText(this, "Open a webpage first", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnSidebarReader.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            val wv = activeWebView()
            if (activeTab()?.isHome == true || wv == null) {
                Toast.makeText(this, "Open an article first", Toast.LENGTH_SHORT).show()
            } else {
                wv.evaluateJavascript("Boolean(window.__arenaReaderActive)") { res ->
                    if (res == "true") {
                        wv.reload()
                    } else {
                        BrowserExtrasHelper.enterReaderMode(wv, isDarkUi(), prefs.fontSizePercent)
                    }
                }
            }
        }

        binding.btnSidebarTranslate.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            val wv = activeWebView()
            if (activeTab()?.isHome == true || wv == null) {
                Toast.makeText(this, "Open a webpage first", Toast.LENGTH_SHORT).show()
            } else {
                showTranslateDialog(wv)
            }
        }

        binding.btnSidebarScreenshot.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            val wv = activeWebView()
            if (activeTab()?.isHome == true || wv == null) {
                Toast.makeText(this, "Open a webpage first", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Capturing full page…", Toast.LENGTH_SHORT).show()
                lifecycleScope.launch {
                    val saved = BrowserExtrasHelper.captureFullPageScreenshot(this@BrowserActivity, wv)
                    if (saved != null) {
                        Toast.makeText(this@BrowserActivity, "Saved to Pictures/ArenaBrowser", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(this@BrowserActivity, "Screenshot failed", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        binding.btnSidebarPageSource.setOnClickListener {
            binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            val wv = activeWebView()
            if (activeTab()?.isHome == true || wv == null) {
                Toast.makeText(this, "Open a webpage first", Toast.LENGTH_SHORT).show()
            } else {
                BrowserExtrasHelper.fetchPageSource(wv) { html ->
                    binding.tvPageSourceContent.text = html.take(120_000)
                    binding.pageSourceOverlay.visibility = View.VISIBLE
                    binding.pageSourceOverlay.bringToFront()
                }
            }
        }

        binding.btnSidebarDataSaver.setOnClickListener {
            prefs.dataSaverEnabled = !prefs.dataSaverEnabled
            applyBrowserPreferencesToTabs()
            applyVisualTheme()
            if (activeTab()?.isHome == false) activeWebView()?.reload()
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
            shareCurrentUrl()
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

    private fun shareCurrentUrl() {
        val url = activeWebView()?.url?.takeIf { activeTab()?.isHome == false } ?: "https://arena.ai"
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

    private fun showSaveBookmarkDialog(title: String, url: String) {
        val pad = (18 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        val etTitle = EditText(this).apply {
            hint = "Title"
            setText(title)
        }
        val etFolder = EditText(this).apply {
            hint = "Folder (e.g. General, AI, News)"
            setText("General")
        }
        container.addView(etTitle)
        container.addView(etFolder)

        AlertDialog.Builder(this)
            .setTitle(R.string.browser_bookmark_this)
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                viewModel.saveBookmark(
                    etTitle.text?.toString().orEmpty(),
                    url,
                    etFolder.text?.toString().orEmpty().ifBlank { "General" }
                )
                Toast.makeText(this, "Saved to bookmarks", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showTranslateDialog(wv: WebView) {
        val languages = arrayOf(
            "English" to "en",
            "Hindi" to "hi",
            "Urdu" to "ur",
            "Spanish" to "es",
            "French" to "fr",
            "German" to "de",
            "Arabic" to "ar",
            "Japanese" to "ja",
            "Chinese" to "zh-CN",
            "Korean" to "ko"
        )
        AlertDialog.Builder(this)
            .setTitle("Translate Page To")
            .setItems(languages.map { it.first }.toTypedArray()) { _, which ->
                val (label, code) = languages[which]
                Toast.makeText(this, "Translating to $label…", Toast.LENGTH_SHORT).show()
                lifecycleScope.launch {
                    val ok = BrowserExtrasHelper.translatePage(wv, code)
                    Toast.makeText(
                        this@BrowserActivity,
                        if (ok) "Translated to $label" else "Translation unavailable",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .show()
    }

    private fun setupFindInPage() {
        binding.btnFindClose.setOnClickListener {
            binding.findInPageBar.visibility = View.GONE
            activeWebView()?.clearMatches()
            binding.etFindInPage.setText("")
            hideKeyboard()
        }
        binding.btnFindNext.setOnClickListener {
            activeWebView()?.findNext(true)
        }
        binding.btnFindPrev.setOnClickListener {
            activeWebView()?.findNext(false)
        }
        binding.etFindInPage.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString().orEmpty()
                val wv = activeWebView() ?: return
                if (q.isEmpty()) {
                    wv.clearMatches()
                    binding.tvFindCount.text = "0/0"
                } else {
                    wv.setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
                        val shown = if (numberOfMatches > 0) activeMatchOrdinal + 1 else 0
                        binding.tvFindCount.text = "$shown/$numberOfMatches"
                    }
                    wv.findAllAsync(q)
                }
            }

            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun setupPageSourceOverlay() {
        binding.btnClosePageSource.setOnClickListener {
            binding.pageSourceOverlay.visibility = View.GONE
        }
        binding.btnCopyPageSource.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("HTML Source", binding.tvPageSourceContent.text))
            Toast.makeText(this, "Copied source", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupManagerOverlay() {
        binding.btnManagerClose.setOnClickListener {
            closeManagerOverlay()
        }
        binding.managerOverlay.setOnClickListener {
            closeManagerOverlay()
        }
        binding.managerCard.setOnClickListener { }

        binding.etManagerSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderManagerContent()
            }

            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun openManager(mode: ManagerMode) {
        managerMode = mode
        binding.etManagerSearch.setText("")
        applyVisualTheme()

        when (mode) {
            ManagerMode.BOOKMARKS -> {
                binding.tvManagerTitle.text = getString(R.string.browser_bookmarks)
                binding.etManagerSearch.visibility = View.VISIBLE
                binding.managerChipsScroll.visibility = View.VISIBLE
                binding.btnManagerAction1.visibility = View.VISIBLE
                binding.btnManagerAction2.visibility = View.VISIBLE
                binding.btnManagerAction1.text = "Import"
                binding.btnManagerAction2.text = "Export"
                binding.btnManagerAction1.setOnClickListener {
                    importBookmarksLauncher.launch(arrayOf("text/html", "*/*"))
                }
                binding.btnManagerAction2.setOnClickListener {
                    exportBookmarksLauncher.launch("arena_bookmarks.html")
                }
            }
            ManagerMode.HISTORY -> {
                binding.tvManagerTitle.text = getString(R.string.browser_history)
                binding.etManagerSearch.visibility = View.VISIBLE
                binding.managerChipsScroll.visibility = View.GONE
                binding.btnManagerAction1.visibility = View.VISIBLE
                binding.btnManagerAction2.visibility = View.GONE
                binding.btnManagerAction1.text = "Clear All"
                binding.btnManagerAction1.setOnClickListener {
                    viewModel.clearAllHistory()
                }
            }
            ManagerMode.DOWNLOADS -> {
                binding.tvManagerTitle.text = getString(R.string.browser_downloads_mgr)
                binding.etManagerSearch.visibility = View.GONE
                binding.managerChipsScroll.visibility = View.VISIBLE
                binding.btnManagerAction1.visibility = View.VISIBLE
                binding.btnManagerAction2.visibility = View.GONE
                binding.btnManagerAction1.text = "Clear Done"
                binding.btnManagerAction1.setOnClickListener {
                    FastDownloadEngine.clearHistory(this)
                    renderManagerContent()
                }
                if (activeTab()?.isHome == false) {
                    activeWebView()?.let { wv ->
                        BrowserExtrasHelper.scanPageMedia(wv) { found ->
                            sniffedMediaCache = found
                            if (selectedDownloadFilter == "SNIFFED") {
                                renderManagerContent()
                            }
                        }
                    }
                } else {
                    sniffedMediaCache = emptyList()
                }
            }
            ManagerMode.NONE -> return
        }

        renderManagerChips()
        renderManagerContent()
        binding.managerOverlay.visibility = View.VISIBLE
        binding.managerOverlay.bringToFront()
    }

    private fun closeManagerOverlay() {
        managerMode = ManagerMode.NONE
        binding.managerOverlay.visibility = View.GONE
        hideKeyboard()
    }

    private fun renderManagerChips() {
        val row = binding.managerChipsRow
        row.removeAllViews()
        val dark = isDarkUi() || activeTab()?.isIncognito == true
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density
        val primary = if (dark) Color.WHITE else Color.parseColor("#0F172A")

        val items: List<Pair<String, String>> = when (managerMode) {
            ManagerMode.BOOKMARKS -> {
                listOf("All" to "All") + latestFolders.map { it to it }
            }
            ManagerMode.DOWNLOADS -> listOf(
                "ALL" to "All",
                "VIDEO" to "Video",
                "AUDIO" to "Audio",
                "DOCUMENT" to "Docs",
                "IMAGE" to "Images",
                "APK" to "APK",
                "SNIFFED" to "Sniffed Media"
            )
            else -> emptyList()
        }

        val currentSel = if (managerMode == ManagerMode.BOOKMARKS) selectedBookmarkFolder else selectedDownloadFilter
        items.forEach { (key, label) ->
            val selected = key == currentSel
            val chip = TextView(this).apply {
                text = label
                textSize = 11.5f
                setTextColor(if (selected) accent else primary)
                background = makeTechPanelDrawable(dark, accent, 14f, if (selected) 160 else 45, 220)
                setPadding((12 * density).toInt(), (6 * density).toInt(), (12 * density).toInt(), (6 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = (6 * density).toInt()
                }
                setOnClickListener {
                    if (managerMode == ManagerMode.BOOKMARKS) {
                        selectedBookmarkFolder = key
                    } else {
                        selectedDownloadFilter = key
                    }
                    renderManagerChips()
                    renderManagerContent()
                }
            }
            row.addView(chip)
        }
    }

    private fun renderManagerContent() {
        val container = binding.managerListContainer
        container.removeAllViews()
        val dark = isDarkUi() || activeTab()?.isIncognito == true
        val accent = activeAccentColor()
        val primary = if (dark) Color.WHITE else Color.parseColor("#0F172A")
        val secondary = if (dark) Color.parseColor("#94A3B8") else Color.parseColor("#64748B")
        val density = resources.displayMetrics.density
        val query = binding.etManagerSearch.text?.toString()?.trim()?.lowercase(Locale.US).orEmpty()

        when (managerMode) {
            ManagerMode.BOOKMARKS -> {
                val filtered = latestBookmarks.filter { b ->
                    (selectedBookmarkFolder == "All" || b.folder == selectedBookmarkFolder) &&
                        (query.isEmpty() || b.title.lowercase(Locale.US).contains(query) ||
                            b.url.lowercase(Locale.US).contains(query))
                }
                if (filtered.isEmpty()) {
                    container.addView(makeEmptyStateText("No bookmarks found", secondary, density))
                    return
                }
                filtered.forEach { b ->
                    val card = makeManagerRowCard(
                        title = b.title,
                        subtitle = "${b.folder} · ${b.url}",
                        actionLabel = "Delete",
                        dark = dark,
                        accent = accent,
                        primary = primary,
                        secondary = secondary,
                        density = density,
                        onOpen = {
                            closeManagerOverlay()
                            loadInputOrUrl(b.url)
                        },
                        onAction = { viewModel.removeBookmark(b.id) }
                    )
                    container.addView(card)
                }
            }
            ManagerMode.HISTORY -> {
                val filtered = latestHistory.filter { h ->
                    query.isEmpty() || h.title.lowercase(Locale.US).contains(query) ||
                        h.url.lowercase(Locale.US).contains(query)
                }
                if (filtered.isEmpty()) {
                    container.addView(makeEmptyStateText("No browsing history", secondary, density))
                    return
                }
                filtered.forEach { h ->
                    val ago = DateUtils.getRelativeTimeSpanString(h.visitedAt)
                    val card = makeManagerRowCard(
                        title = h.title,
                        subtitle = "$ago · ${h.url}",
                        actionLabel = "Remove",
                        dark = dark,
                        accent = accent,
                        primary = primary,
                        secondary = secondary,
                        density = density,
                        onOpen = {
                            closeManagerOverlay()
                            loadInputOrUrl(h.url)
                        },
                        onAction = { viewModel.deleteHistoryItem(h.id) }
                    )
                    container.addView(card)
                }
            }
            ManagerMode.DOWNLOADS -> {
                if (selectedDownloadFilter == "SNIFFED") {
                    if (sniffedMediaCache.isEmpty()) {
                        container.addView(
                            makeEmptyStateText(
                                "No playable video/audio detected on current tab",
                                secondary,
                                density
                            )
                        )
                        return
                    }
                    sniffedMediaCache.forEach { media ->
                        val card = makeManagerRowCard(
                            title = media.fileName,
                            subtitle = "${media.mimeType} · ${media.url}",
                            actionLabel = "1DM Download",
                            dark = dark,
                            accent = accent,
                            primary = primary,
                            secondary = secondary,
                            density = density,
                            onOpen = {
                                FastDownloadEngine.enqueue(
                                    context = this,
                                    url = media.url,
                                    fileName = media.fileName,
                                    mimeType = media.mimeType,
                                    userAgent = defaultMobileUa
                                )
                                Toast.makeText(this, "Downloading ${media.fileName}", Toast.LENGTH_SHORT).show()
                            },
                            onAction = {
                                FastDownloadEngine.enqueue(
                                    context = this,
                                    url = media.url,
                                    fileName = media.fileName,
                                    mimeType = media.mimeType,
                                    userAgent = defaultMobileUa
                                )
                                Toast.makeText(this, "Downloading ${media.fileName}", Toast.LENGTH_SHORT).show()
                            }
                        )
                        container.addView(card)
                    }
                    return
                }

                val items = FastDownloadEngine.getItems(this).filter {
                    selectedDownloadFilter == "ALL" || it.category.name == selectedDownloadFilter
                }
                if (items.isEmpty()) {
                    container.addView(makeEmptyStateText("No downloads in this category", secondary, density))
                    return
                }
                items.forEach { item ->
                    val pct = if (item.totalBytes > 0L) {
                        ((item.downloadedBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
                    } else 0
                    val meta = when (item.status) {
                        FastDownloadEngine.Status.DOWNLOADING ->
                            "${item.threadsUsed}x · ${formatBytes(item.speedBytesPerSec)}/s · $pct%"
                        FastDownloadEngine.Status.COMPLETED ->
                            "${item.category.label} · ${formatBytes(item.totalBytes)} · Completed"
                        FastDownloadEngine.Status.PAUSED ->
                            "Paused · ${formatBytes(item.downloadedBytes)}"
                        FastDownloadEngine.Status.FAILED ->
                            "Failed: ${item.errorMessage}"
                        else -> item.status.name
                    }
                    val action = when (item.status) {
                        FastDownloadEngine.Status.DOWNLOADING, FastDownloadEngine.Status.PROBING -> "Pause"
                        FastDownloadEngine.Status.PAUSED, FastDownloadEngine.Status.FAILED -> "Resume"
                        FastDownloadEngine.Status.COMPLETED -> "Open"
                        FastDownloadEngine.Status.CANCELED -> "Retry"
                    }
                    val card = makeManagerRowCard(
                        title = item.fileName,
                        subtitle = meta,
                        actionLabel = action,
                        dark = dark,
                        accent = accent,
                        primary = primary,
                        secondary = secondary,
                        density = density,
                        onOpen = {
                            if (item.status == FastDownloadEngine.Status.COMPLETED) {
                                openDownloadedItem(item)
                            }
                        },
                        onAction = {
                            when (item.status) {
                                FastDownloadEngine.Status.COMPLETED -> openDownloadedItem(item)
                                FastDownloadEngine.Status.DOWNLOADING, FastDownloadEngine.Status.PROBING ->
                                    FastDownloadEngine.pause(this, item.id)
                                else -> FastDownloadEngine.resume(this, item.id)
                            }
                        }
                    )
                    container.addView(card)
                }
            }
            ManagerMode.NONE -> Unit
        }
    }

    private fun makeEmptyStateText(msg: String, color: Int, density: Float): TextView {
        return TextView(this).apply {
            text = msg
            textSize = 13f
            setTextColor(color)
            gravity = Gravity.CENTER
            setPadding(0, (36 * density).toInt(), 0, (36 * density).toInt())
        }
    }

    private fun makeManagerRowCard(
        title: String,
        subtitle: String,
        actionLabel: String,
        dark: Boolean,
        accent: Int,
        primary: Int,
        secondary: Int,
        density: Float,
        onOpen: () -> Unit,
        onAction: () -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeTechPanelDrawable(dark, accent, 14f, 45, 200)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (10 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (8 * density).toInt()
            }
            setOnClickListener { onOpen() }
        }

        val textCol = LinearLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            orientation = LinearLayout.VERTICAL
        }
        val tvTitle = TextView(this).apply {
            text = title
            textSize = 13f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(primary)
        }
        val tvSub = TextView(this).apply {
            text = subtitle
            textSize = 11f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
            setTextColor(secondary)
        }
        textCol.addView(tvTitle)
        textCol.addView(tvSub)

        val btn = TextView(this).apply {
            text = actionLabel
            textSize = 11f
            setTextColor(accent)
            setPadding((10 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
            setOnClickListener { onAction() }
        }

        row.addView(textCol)
        row.addView(btn)
        return row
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
        binding.tabSwitcherOverlay.apply {
            alpha = 0f
            scaleX = 0.96f
            scaleY = 0.96f
            visibility = View.VISIBLE
            bringToFront()
            animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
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
                text = if (tab.isIncognito) "PRIVATE" else if (tab.isHome) "HOME" else "LOADING"
                textSize = 9.5f
                setTextColor(cardColor)
            }
            badge.addView(icon)
            badge.addView(sub)
            previewBox.addView(badge)
        }

        card.addView(previewBox)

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
            setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (8 * density).toInt())
        }
        card.addView(tvDomain)

        return card
    }

    private fun setupShieldsOverlay() {
        binding.shieldsOverlay.setOnClickListener {
            closeShieldsPanel()
        }
        binding.shieldsCard.setOnClickListener { }
        binding.btnShieldsClose.setOnClickListener {
            closeShieldsPanel()
        }
        binding.btnShieldsCustomRules.setOnClickListener {
            showCustomRulesDialog()
        }
        binding.btnShieldsUpdateLists.setOnClickListener {
            AdBlockUpdateWorker.runNow(this)
            Toast.makeText(this, "Updating EasyList & EasyPrivacy…", Toast.LENGTH_SHORT).show()
            mainHandler.postDelayed({ updateShieldsTelemetryText() }, 2500L)
        }
    }

    private fun openShieldsPanel() {
        shieldsDirtyReload = false
        applyVisualTheme()
        updateShieldsTelemetryText()

        val host = activeTab()?.currentHost
        binding.rowSiteShields.visibility = if (host.isNullOrBlank()) View.GONE else View.VISIBLE
        if (!host.isNullOrBlank()) {
            binding.tvSiteShieldTitle.text = "Shields for $host"
        }

        binding.swShieldsSite.setOnCheckedChangeListener(null)
        binding.swShieldsMaster.setOnCheckedChangeListener(null)
        binding.swShieldsCosmetic.setOnCheckedChangeListener(null)
        binding.swShieldsPopups.setOnCheckedChangeListener(null)
        binding.swShieldsTracking.setOnCheckedChangeListener(null)
        binding.swShieldsCookies.setOnCheckedChangeListener(null)

        binding.swShieldsSite.isChecked = prefs.isSiteShieldsEnabled(host)
        binding.swShieldsMaster.isChecked = prefs.adBlockEnabled
        binding.swShieldsCosmetic.isChecked = prefs.adBlockCosmeticEnabled
        binding.swShieldsPopups.isChecked = prefs.adBlockPopupEnabled
        binding.swShieldsTracking.isChecked = prefs.adBlockTrackerStripEnabled
        binding.swShieldsCookies.isChecked = prefs.adBlockBlockThirdPartyCookies

        binding.swShieldsSite.setOnCheckedChangeListener { _, isChecked ->
            if (!host.isNullOrBlank()) {
                prefs.setSiteShieldsEnabled(host, isChecked)
                shieldsDirtyReload = true
                updateShieldUi()
                updateShieldsTelemetryText()
            }
        }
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
        val tab = activeTab()
        val pageBlocked = tab?.blockedOnPage?.get() ?: 0
        val siteEnabled = prefs.isSiteShieldsEnabled(tab?.currentHost)
        val stateLabel = if (siteEnabled) "ACTIVE" else "PAUSED"
        binding.tvShieldsTelemetry.text =
            "$pageBlocked page · ${totalBlockedCount.get()} session · ${prefs.totalBlockedLifetime} total · $stateLabel"
        binding.tvShieldsTelemetry.setTextColor(
            Color.parseColor(if (siteEnabled) "#22C55E" else "#94A3B8")
        )
        val ruleCount = AdBlockEngine.getTotalRuleCount()
        val lastUpdate = if (prefs.lastFilterUpdateAt > 0L) {
            DateUtils.getRelativeTimeSpanString(prefs.lastFilterUpdateAt)
        } else {
            "Built-in"
        }
        binding.tvShieldsFilterStatus.text =
            "$ruleCount rules (EasyList + EasyPrivacy + Via) · Updated: $lastUpdate"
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
                            val nextIdx = (activeTabIndex - 1 + tabs.size) % tabs.size
                            switchToTab(nextIdx)
                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            anchorX = event.rawX
                            val title = activeTab()?.let {
                                if (it.isHome) "Home" else (it.webView.title ?: "Tab ${nextIdx + 1}")
                            } ?: ""
                            binding.tabSwipeHud.text = "← [${nextIdx + 1}/${tabs.size}] ${title.take(18)}"
                        } else if (dx <= -swipeThresholdPx) {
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

    private fun startVoiceSearch() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search")
            }
            voiceSearchLauncher.launch(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Voice search unavailable on device", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startQrScan() {
        val options = ScanOptions().apply {
            setPrompt("Scan URL or QR Code")
            setBeepEnabled(false)
            setOrientationLocked(false)
        }
        qrScanLauncher.launch(options)
    }

    private fun setupControls() {
        updateShieldUi()
        renderHomeShortcuts()
        setupTabGestureOnFolderButton()

        binding.browserSwipeRefresh.isEnabled = false
        binding.browserSwipeRefresh.setOnRefreshListener {
            val tab = activeTab()
            if (tab != null && !tab.isHome) {
                tab.webView.reload()
                mainHandler.postDelayed({ binding.browserSwipeRefresh.isRefreshing = false }, 3500L)
            } else {
                binding.browserSwipeRefresh.isRefreshing = false
            }
        }

        binding.homeSearchPill.setOnClickListener {
            binding.etBrowserUrl.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.etBrowserUrl, InputMethodManager.SHOW_IMPLICIT)
        }

        binding.btnHomeVoice.setOnClickListener { startVoiceSearch() }
        binding.btnVoiceSearch.setOnClickListener { startVoiceSearch() }
        binding.btnHomeQr.setOnClickListener { startQrScan() }
        binding.btnOmniboxShare.setOnClickListener { shareCurrentUrl() }

        binding.btnQuickBookmarks.setOnClickListener { openManager(ManagerMode.BOOKMARKS) }
        binding.btnQuickHistory.setOnClickListener { openManager(ManagerMode.HISTORY) }
        binding.btnQuickDownloads.setOnClickListener { openManager(ManagerMode.DOWNLOADS) }

        binding.etBrowserUrl.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!binding.etBrowserUrl.hasFocus()) {
                    binding.urlSuggestionsCard.visibility = View.GONE
                    return
                }
                val q = s?.toString()?.trim().orEmpty()
                suggestionJob?.cancel()
                if (q.length < 2) {
                    binding.urlSuggestionsCard.visibility = View.GONE
                    return
                }
                suggestionJob = lifecycleScope.launch {
                    delay(180L)
                    val list = viewModel.getCombinedSuggestions(q)
                    renderUrlSuggestions(list)
                }
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        binding.etBrowserUrl.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                mainHandler.postDelayed({
                    if (!binding.etBrowserUrl.hasFocus()) {
                        binding.urlSuggestionsCard.visibility = View.GONE
                    }
                }, 150L)
            }
        }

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
            val tab = activeTab() ?: return@setOnClickListener
            if (tab.isHome) {
                renderHomeShortcuts()
                renderFrequentlyVisited()
            } else {
                tab.webView.reload()
            }
        }

        binding.btnBrowserBack.setOnClickListener { handleBackStep() }

        binding.btnBrowserForward.setOnClickListener {
            val tab = activeTab() ?: return@setOnClickListener
            if (!tab.isHome && tab.webView.canGoForward()) {
                tab.webView.goForward()
            }
        }

        binding.btnBrowserHome.setOnClickListener { showHomeOnActiveTab() }
        binding.btnShield.setOnClickListener { openShieldsPanel() }

        binding.btnBrowserMenu.setOnClickListener {
            if (binding.browserDrawerLayout.isDrawerOpen(GravityCompat.END)) {
                binding.browserDrawerLayout.closeDrawer(GravityCompat.END)
            } else {
                binding.browserDrawerLayout.openDrawer(GravityCompat.END)
            }
        }
    }

    private fun renderUrlSuggestions(items: List<BrowserViewModel.UrlSuggestion>) {
        val card = binding.urlSuggestionsCard
        card.removeAllViews()
        if (items.isEmpty() || !binding.etBrowserUrl.hasFocus()) {
            card.visibility = View.GONE
            return
        }
        val dark = isDarkUi() || activeTab()?.isIncognito == true
        val primary = if (dark) Color.WHITE else Color.parseColor("#0F172A")
        val secondary = if (dark) Color.parseColor("#94A3B8") else Color.parseColor("#64748B")
        val density = resources.displayMetrics.density

        items.forEach { sug ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                setPadding((12 * density).toInt(), (9 * density).toInt(), (12 * density).toInt(), (9 * density).toInt())
                setOnClickListener {
                    loadInputOrUrl(sug.url ?: sug.text)
                    hideKeyboard()
                }
            }
            val tvMain = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = sug.text
                textSize = 13f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(primary)
            }
            val tvTag = TextView(this).apply {
                text = sug.source
                textSize = 10.5f
                setTextColor(secondary)
                setPadding((8 * density).toInt(), 0, 0, 0)
            }
            row.addView(tvMain)
            row.addView(tvTag)
            card.addView(row)
        }
        card.visibility = View.VISIBLE
        card.bringToFront()
    }

    private fun handleBackStep(): Boolean {
        if (customVideoView != null) {
            exitFullscreenVideo()
            return true
        }
        if (binding.pageSourceOverlay.visibility == View.VISIBLE) {
            binding.pageSourceOverlay.visibility = View.GONE
            return true
        }
        if (binding.managerOverlay.visibility == View.VISIBLE) {
            closeManagerOverlay()
            return true
        }
        if (binding.findInPageBar.visibility == View.VISIBLE) {
            binding.findInPageBar.visibility = View.GONE
            activeWebView()?.clearMatches()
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
        if (prefs.cookiePolicy == PrefsManager.CookiePolicy.CLEAR_ON_EXIT) {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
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
