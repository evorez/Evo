package com.evo.evorez

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import com.evo.evorez.databinding.ItemFavoriteSquircleBinding
import android.media.AudioManager
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.DateUtils
import android.text.style.ForegroundColorSpan
import android.util.Patterns
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.RoundedCorner
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.textclassifier.TextClassifier
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import com.evo.evorez.media.MediaActionReceiver
import com.evo.evorez.media.MediaDebugLogger
import com.evo.evorez.media.MediaDiagnostics
import com.evo.evorez.media.MediaNotificationHelper
import com.evo.evorez.media.MediaPlaybackCoordinator
import com.evo.evorez.media.MediaSettingsRepository
import com.evo.evorez.net.SecureDnsEngine
import com.evo.evorez.profiles.ProfileManager
import com.evo.evorez.security.PasswordVault
import com.evo.evorez.ui.AddressBarMorphController
import com.evo.evorez.ui.DisplayRefreshHelper
import com.evo.evorez.ui.ExpandingTouchDelegate
import com.evo.evorez.ui.FontManager
import com.evo.evorez.ui.GroupTabChipView
import com.evo.evorez.ui.PillProgressBorderDrawable
import com.evo.evorez.ui.TabBarDockController
import com.evo.evorez.ui.ToolbarContrastController
import com.evo.evorez.ui.pressSpring
import com.evo.evorez.ui.util.AnimationConstants
import com.evo.evorez.video.VideoJsBridge
import kotlin.math.roundToInt
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.evo.evorez.adblock.AdBlockUpdateWorker
import com.evo.evorez.browser.BrowserExtrasHelper
import com.evo.evorez.browser.SiteShortcutHelper
import com.evo.evorez.browser.TabCloseHelper
import com.evo.evorez.data.db.BookmarkEntity
import com.evo.evorez.data.db.HistoryEntity
import com.evo.evorez.databinding.ActivityBrowserBinding
import com.evo.evorez.databinding.LayoutProfileSheetBinding
import com.evo.evorez.downloads.ApkInstallHelper
import com.evo.evorez.downloads.DownloadFilenameResolver
import com.evo.evorez.downloads.DownloadNotificationHelper
import com.evo.evorez.downloads.EvoDownloadHandler
import com.evo.evorez.ui.EvoGlassHelper
import com.evo.evorez.ui.EvoThemeTokens
import com.evo.evorez.ui.EvoToast
import com.evo.evorez.ui.EvoWebView
import com.evo.evorez.ui.FrostedBackdropView
import com.evo.evorez.ui.SheetTileDragController
import com.evo.evorez.ui.SheetTileGridAdapter
import com.evo.evorez.ui.SheetTileSpec
import com.evo.evorez.ui.WebSelectionBubbleController
import com.evo.evorez.viewmodel.BrowserViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class BrowserActivity : AppCompatActivity(), EvoToast.Host {

    override fun toastContainerView(): ViewGroup = binding.browserFrameWrapper

    override fun toastBackdropSource(): com.evo.evorez.ui.BackdropSourceLayout? = binding.browserBackdropSource

    override fun toastIsDark(): Boolean = isDarkUi()

    override fun toastIsIncognito(): Boolean = activeTab()?.isIncognito == true

    override fun toastCanLiveBlur(): Boolean = shouldAllowLiveBarBlur()

    override fun toastBottomMarginPx(): Int {
        val density = resources.displayMetrics.density
        val liftPx = (40 * density).toInt()
        if (binding.undoCloseTabBanner.visibility == View.VISIBLE) {
            val lp = binding.undoCloseTabBanner.layoutParams as? FrameLayout.LayoutParams
            val bannerBottom = lp?.bottomMargin ?: (lastSystemBottomPx + (76 * density).toInt())
            return bannerBottom + (54 * density).toInt() + liftPx
        }
        val layoutMode = effectiveToolbarLayoutMode()
        val isBottomBarVisible = binding.evoToolbarContainer.visibility == View.VISIBLE &&
            layoutMode != PrefsManager.BrowserBarLayout.TOP
        val groupStripExtra = if (binding.groupTabStripBar.visibility == View.VISIBLE &&
            prefs.tabBarPlacement == PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL &&
            layoutMode != PrefsManager.BrowserBarLayout.TOP &&
            !isHomepageTabBarInline(PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL)
        ) {
            (50 * density).toInt()
        } else {
            0
        }
        return if (isBottomBarVisible) {
            bottomToolbarGapPx() + visibleToolbarHeightPx(layoutMode) + groupStripExtra + (14 * density).toInt() + liftPx
        } else {
            lastSystemBottomPx + (24 * density).toInt() + liftPx
        }
    }

    private data class BrowserTab(
        val id: String = UUID.randomUUID().toString(),
        val profileId: String = ProfileManager.DEFAULT_PROFILE_ID,
        var webView: WebView? = null,
        var isHome: Boolean = true,
        val isIncognito: Boolean = false,
        var parentTab: BrowserTab? = null,
        var groupId: String? = null,
        var thumbnail: Bitmap? = null,
        var favicon: Bitmap? = null,
        var faviconVersion: Int = 0,
        @Volatile var currentHost: String? = null,
        @Volatile var savedUrl: String = "",
        @Volatile var savedTitle: String = "",
        @Volatile var pendingStateRestore: Boolean = false,
        @Volatile var hasVideoContent: Boolean = false,
        @Volatile var hasSecurityError: Boolean = false,
        @Volatile var isLoading: Boolean = false,
        @Volatile var loadProgress: Int = 0,
        @Volatile var hasInnerScrollContainer: Boolean = false,
        var lastAppModeRule: String? = null,
        val blockedOnPage: AtomicInteger = AtomicInteger(0)
    )

    private data class GroupTabStripItemSnapshot(
        val tabId: String,
        val isActive: Boolean,
        val isHome: Boolean,
        val isIncognito: Boolean,
        val isLoading: Boolean,
        val loadProgress: Int,
        val url: String,
        val faviconVersion: Int
    )

    private data class GroupTabStripSnapshot(
        val groupId: String?,
        val activeTabId: String?,
        val items: List<GroupTabStripItemSnapshot>,
        val pendingScrollToTabId: String? = null,
        val generation: Long = 0L
    )

    private data class TabGroup(
        val id: String = UUID.randomUUID().toString(),
        var name: String,
        var color: Int,
        val tabIds: MutableList<String> = mutableListOf(),
        var isCollapsed: Boolean = false
    )

    private data class HomeShortcut(
        val id: String,
        val title: String,
        val url: String,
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
    private var homeSearchProgressDrawable: PillProgressBorderDrawable? = null
    private val tabs = mutableListOf<BrowserTab>()
    private val closingTabIds = HashSet<String>()
    private val tabGroups = mutableListOf<TabGroup>()
    private var activeTabIndex = 0
    private var lastActiveNormalTabId: String? = null
    private var lastActiveIncognitoTabId: String? = null
    private var incognitoDownloadNoticeShownInSession = false

    private fun maybeShowIncognitoDownloadNotice(isIncognito: Boolean) {
        if (!isIncognito || incognitoDownloadNoticeShownInSession) return
        incognitoDownloadNoticeShownInSession = true
        EvoToast.show(this, R.string.incognito_download_saved_note, Toast.LENGTH_LONG)
    }

    private data class PendingClosedTab(
        val tab: BrowserTab,
        val originalIndex: Int,
        val wasActive: Boolean,
        val previousGroupId: String?,
        val previousGroupSnapshot: TabGroup?,
        val groupOrderIndex: Int,
        val createdReplacementHomeTabId: String?
    )
    private var pendingClosedTab: PendingClosedTab? = null
    private val undoCloseExpireRunnable = Runnable {
        if (!isFinishing && !isDestroyed) {
            finalizePendingClosedTab()
        }
    }
    private val totalBlockedCount = AtomicInteger(0)
    private val pendingLifetimeBlocked = AtomicInteger(0)
    private val blockedUiFlushScheduled = java.util.concurrent.atomic.AtomicBoolean(false)
    private val flushBlockedStatsRunnable = Runnable {
        blockedUiFlushScheduled.set(false)
        val delta = pendingLifetimeBlocked.getAndSet(0)
        if (delta > 0) {
            prefs.incrementTotalBlockedLifetimeBy(delta)
        }
        if (isFinishing || isDestroyed) return@Runnable
        val count = totalBlockedCount.get()
        updateShieldUi(count)
        updatePrivacyReportCard()
        if (binding.shieldsOverlay.visibility == View.VISIBLE) {
            updateShieldsTelemetryText()
        }
    }
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var pendingCameraCaptureUri: Uri? = null
    private var pendingCameraCaptureTempFile: File? = null
    private var activeFileUploadDialog: AlertDialog? = null
    private var defaultSystemUa: String = ""
    private var defaultSystemUserAgentMetadata: UserAgentMetadata? = null
    private var desktopUserAgentCache: String = ""
    private var shieldsDirtyReload = false
    private var isAppModeFullscreenActive = false
    private var isAppModeBarTemporarilyRevealed = false
    private var activePermissionPromptCount = 0
    private var isBarHiddenByScroll = false
    private var isSiteFullscreen = false
    private var isImmersiveFullscreenLocked = false
    private var isImmersiveBarExplicitlyExpanded = false
    private var siteFullscreenOutsideDownX = 0f
    private var siteFullscreenOutsideDownY = 0f
    private var siteFullscreenOutsideTouchCandidate = false
    private var barAnimGeneration = 0
    private var scrollAccumulatedDy = 0
    private var activeTouchGestureId = 0L
    private var lastNativeScrollEventMs = 0L
    private var lastBridgeScrollEventMs = 0L
    private var dragBlurFocusedView: View? = null
    private var dragBlurSavedElevation = 0f
    private var isAddressBarDragging = false
    private var addressBarDragAnchorRawY = 0f
    private var addressBarDragOverlay: FrameLayout? = null
    private var addressBarDragZoneTop: TextView? = null
    private var addressBarDragZoneBottom: TextView? = null
    private var hoveredAddressBarTop = false

    private data class PendingExternalRedirect(
        val tabId: String,
        val rawUrl: String,
        val intent: Intent,
        val fallbackUrl: String?,
        val appLabel: String,
        val appIcon: Drawable?,
        val hostHint: String
    )
    private var pendingExternalRedirect: PendingExternalRedirect? = null
    private val dismissedExternalRedirects = mutableMapOf<String, Long>()
    private var cachedBrowserPackages: Set<String>? = null
    private var lastStrokeGestureId = -1L
    private var lastScrollStrokeTimeMs = 0L
    private var consecutiveScrollDir = 0
    private var consecutiveScrollCount = 0
    private var lastTouchEventTimeMs = 0L
    private var suppressScrollEventsUntilMs = 0L
    private lateinit var addressBarMorphController: AddressBarMorphController
    private lateinit var toolbarContrastController: ToolbarContrastController
    private lateinit var webSelectionBubbleController: WebSelectionBubbleController
    private var isOmniboxPillHiddenForStartPage: Boolean? = null
    private var lastEffectiveToolbarLayoutMode: PrefsManager.BrowserBarLayout? = null
    private var isTabSessionReady = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isHomeFavoritesEditing: Boolean = false
    private val persistTabsRunnable = Runnable {
        persistTabsNow()
    }
    private val appModeHideRunnable = Runnable {
        if (!isFinishing && !isDestroyed && !isFullscreenVideoActive() &&
            isAppModeFullscreenActive && canAutoHideAppModeBar()
        ) {
            isAppModeBarTemporarilyRevealed = false
            updateBarVisibilityForActiveTab()
        }
    }
    private var customVideoView: View? = null
    private var customVideoCallback: WebChromeClient.CustomViewCallback? = null
    private var customVideoOwnerTab: BrowserTab? = null
    private lateinit var mediaSettings: MediaSettingsRepository

    private var displayRefreshListener: DisplayManager.DisplayListener? = null

    private fun syncWebViewRendererPriorities() {
        val activeWv = activeWebView()
        val customWv = customVideoOwnerTab?.webView
        val mediaWv = MediaPlaybackCoordinator.getActiveWebView()
        val inFullscreen = customVideoView != null
        val mediaSettingsInitialized = ::mediaSettings.isInitialized

        for (tab in tabs) {
            val wv = tab.webView ?: continue
            val tabHost = tab.currentHost
            val bgAllowedForTab = if (mediaSettingsInitialized) {
                mediaSettings.isBackgroundPlaybackAllowedForHost(tabHost)
            } else {
                prefs.backgroundAudioEnabled
            }
            val isImportant = wv === activeWv ||
                wv === customWv ||
                wv === mediaWv
            val keepVis = !isFinishing && (
                wv === customWv ||
                    ((wv === activeWv || wv === mediaWv) && (bgAllowedForTab || inFullscreen))
                )
            (wv as? EvoWebView)?.keepVisibleInBackground = keepVis
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) continue
            try {
                if (isImportant) {
                    val waiveWhenNotVisible = !inFullscreen &&
                        !bgAllowedForTab &&
                        wv !== activeWv
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, waiveWhenNotVisible)
                } else {
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
                }
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * M3 — renderer crash/OOM recovery.
     *
     * A WebView whose renderer has gone can never run again: it is detached
     * and destroyed, then the tab's WebView is rebuilt by [ensureTabWebView].
     * The active tab is rebuilt and reloaded immediately; background tabs stay
     * lazy and rebuild on switch. The tab, its URL, group and saved state are
     * preserved — no tab is silently dropped.
     *
     * Returns true so the system does not kill the process
     * (see WebViewClient.onRenderProcessGone).
     */
    private fun handleRendererGone(tab: BrowserTab, deadWebView: WebView?, didCrash: Boolean): Boolean {
        val dead = deadWebView
        // Callback from an already-replaced or already-closed WebView: cleanup only.
        if (dead != null && dead !== tab.webView) {
            destroyDeadWebView(dead)
            return true
        }
        if (tabs.none { it === tab }) {
            dead?.let { destroyDeadWebView(it) }
            return true
        }

        tab.webView = null
        if (dead != null) destroyDeadWebView(dead)

        if (tab === activeTab() && !isFinishing && !isDestroyed) {
            val fresh = ensureTabWebView(tab)
            // Mirror switchToTab: home tabs keep an invisible WebView (the
            // start page is a native overlay); web tabs come back visible.
            val showWeb = !tab.isHome
            fresh.visibility = if (showWeb) View.VISIBLE else View.INVISIBLE
            fresh.isClickable = showWeb
            fresh.isFocusable = showWeb
            fresh.isFocusableInTouchMode = showWeb
            if (showWeb) fresh.bringToFront()
            attachWebViewScrollAndTouchHandlers(fresh, tab)
            syncWebViewRendererPriorities()
            if (showWeb) {
                val reason = if (didCrash) "Page crashed — reloading" else "Page was unloaded — reloading"
                EvoToast.show(this, reason, Toast.LENGTH_SHORT)
            }
        }
        schedulePersistTabs()
        return true
    }

    private fun destroyDeadWebView(dead: WebView) {
        VideoJsBridge.detachFromWebView(dead)
        runCatching { dead.webChromeClient = null }
        runCatching { dead.webViewClient = WebViewClient() }
        runCatching { dead.stopLoading() }
        runCatching { binding.webContainer.removeView(dead) }
        mainHandler.post {
            runCatching { dead.removeAllViews() }
            runCatching { dead.destroy() }
        }
    }

    private var routedToCustomTabOnLaunch: Boolean = false
    private var isProfileSwitching: Boolean = false
    private var pendingPostVideoUiRefresh: Boolean = false
    private var pendingVideoExitRestore: Boolean = false
    private val finishVideoExitFallbackRunnable = Runnable {
        if (!isFinishing && !isDestroyed && pendingVideoExitRestore) {
            finishFullscreenExitUiRestore()
        }
    }
    private var currentVideoBrightness: Float = 0.5f
    private var currentVideoVolumeFloat: Float = 0f
    private val hideVideoGestureHudRunnable = Runnable {
        if (!isFinishing && !isDestroyed) {
            binding.videoGestureHud.animate().cancel()
            binding.videoGestureHud.animate()
                .alpha(0f)
                .setDuration(200L)
                .withEndAction {
                    binding.videoGestureHud.visibility = View.GONE
                }
                .start()
        }
    }
    private var lastInsetTopPx: Int = 0
    private var lastInsetBottomPx: Int = 0
    private var lastSystemBottomPx: Int = 0
    private var lastTappableBottomPx: Int = 0
    private var lastImeBottomPx: Int = 0
    private var lastInsetLeftPx: Int = 0
    private var lastInsetRightPx: Int = 0
    private var lastCornerTopLeftPx: Int = 0
    private var lastCornerTopRightPx: Int = 0
    private var lastCornerBottomLeftPx: Int = 0
    private var lastCornerBottomRightPx: Int = 0
    private var dedicatedPillBottomInsetPx: Int = 0
    private var dedicatedPillTopInsetPx: Int = 0
    private var sheetBottomInsetPx: Int = 0
    private var sheetColumnCount: Int = 5
    private var lastUnifiedDockSurfaceApplied: Boolean? = null
    private var lastBarStyleApplied: PrefsManager.BarStyle? = null
    private var isTabSelectionMode: Boolean = false
    private var tabSwitcherFilterIncognito: Boolean = false

    /** M16: live search query for the tab switcher grid ("" = show all). */
    private var tabSearchQuery: String = ""
    private val selectedTabIds = linkedSetOf<String>()
    private var isSheetEditMode: Boolean = false
    private var isToolsFolderOpen: Boolean = false
    private var lastBottomBarLayout: PrefsManager.BrowserBarLayout = PrefsManager.BrowserBarLayout.COMPACT
    private var isOmniboxEditing: Boolean = false
    private var isToolbarOrSheetTouchActive: Boolean = false
    private val idleAutoMinimizeRunnable = Runnable {
        if (isFinishing || isDestroyed || isFullscreenVideoActive()) return@Runnable
        if (isSiteFullscreen && isImmersiveBarExplicitlyExpanded && !isOmniboxEditing && !binding.etBrowserUrl.hasFocus()) {
            collapseSiteFullscreenBar(animated = true)
        } else if (!isBarHiddenByScroll && canAutoHideIdleToolbar()) {
            setBarHiddenByScroll(hidden = true, animate = true)
        }
    }
    private var addressBarPosPopup: android.widget.PopupWindow? = null
    private var menuQuickPopup: android.widget.PopupWindow? = null
    private var tabCardContextPopup: android.widget.PopupWindow? = null
    private var linkContextPopup: android.widget.PopupWindow? = null
    private var lastWebLongPressWindowX = 0
    private var lastWebLongPressWindowY = 0
    private var groupChipTrashPopup: android.widget.PopupWindow? = null
    private val dismissGroupChipTrashRunnable = Runnable {
        dismissGroupChipTrashPopup()
    }
    private var lastGroupStripActiveTabId: String? = null
    private var lastGroupStripTabIds: List<String> = emptyList()
    private var activeGroupChipView: GroupTabChipView? = null
    private val groupTabChipViewsById = HashMap<String, Pair<GroupTabChipView, ImageView>>()
    private val groupTabsStateFlow = MutableStateFlow(GroupTabStripSnapshot(null, null, emptyList()))
    private var groupTabsRenderGeneration: Long = 0L
    private var lastAppliedGroupStripGeneration: Long = -1L
    private var isTabBarDragging: Boolean = false
    private lateinit var tabBarDockController: TabBarDockController
    private var tabBarDragOverlay: FrameLayout? = null
    private var tabBarDragGhost: FrameLayout? = null
    private var tabBarDragZones: Map<PrefsManager.TabBarPlacement, View> = emptyMap()
    private var tabBarEdgeDockZones: Map<PrefsManager.TabBarPlacement, View> = emptyMap()
    private var hoveredTabBarPlacement: PrefsManager.TabBarPlacement? = null
    private var hoveredEdgeDockPlacement: PrefsManager.TabBarPlacement? = null
    private var tabBarDragAccentColor: Int = Color.parseColor("#0A84FF")
    private var tabBarLastTouchRawX: Float = 0f
    private var tabBarLastTouchRawY: Float = 0f
    private var isTabBarCollapsingToDock: Boolean = false
    private var isTabBarRestoringFromDock: Boolean = false
    private var isTabChipDragging: Boolean = false
    private var isTabChipDragSettling: Boolean = false
    private var pendingGroupStripGlobalLayoutListener: ViewTreeObserver.OnGlobalLayoutListener? = null
    private var tabChipDragTabId: String? = null
    private var tabChipDragGroupId: String? = null
    private var tabChipDragSourceView: GroupTabChipView? = null
    private var tabChipDragOverlay: FrameLayout? = null
    private var tabChipDragGhost: FrameLayout? = null
    private var tabChipDragTrashPill: FrameLayout? = null
    private var tabChipDragTrashIcon: ImageView? = null
    private var tabChipDragTrashLabel: TextView? = null
    private var tabChipDragTrashHovered: Boolean = false
    private var tabChipDragAccentColor: Int = Color.parseColor("#0A84FF")
    private var tabChipDragIsVertical: Boolean = false
    private var tabChipDragOriginalIndex: Int = 0
    private var tabChipDragCurrentIndex: Int = 0
    private var tabChipDragSlotStepPx: Float = 0f
    private var tabChipDragPointerOffsetX: Float = 0f
    private var tabChipDragPointerOffsetY: Float = 0f
    private var tabChipDownRawX: Float = 0f
    private var tabChipDownRawY: Float = 0f
    private val tabChipDragSlotViews = mutableListOf<GroupTabChipView>()
    private val tabChipDragOrderedTabIds = mutableListOf<String>()
    private val tabChipDragSlotCenters = mutableListOf<Float>()
    private var pendingSaveUrl: String = ""
    private var pendingSaveDomain: String = ""
    private var pendingSaveUsername: String = ""
    private var pendingSavePassword: String = ""
    private var isAutofillBarShownForTab: Boolean = false
    private val hideAutofillBarRunnable = Runnable {
        if (!isFinishing && !isDestroyed) {
            hideAutofillBar()
        }
    }
    private val sheetMainTiles = mutableListOf<PrefsManager.SheetTileId>()
    private val sheetToolsTiles = mutableListOf<PrefsManager.SheetTileId>()
    private var sheetMainAdapter: SheetTileGridAdapter? = null
    private var sheetToolsAdapter: SheetTileGridAdapter? = null
    private var sheetDragController: SheetTileDragController? = null
    private var activeProfileId: String = ProfileManager.DEFAULT_PROFILE_ID
    private var profileSheetBinding: LayoutProfileSheetBinding? = null
    private var profileSheetAdapter: ProfileSheetAdapter? = null
    private var tabSwitcherProfilePill: LinearLayout? = null
    private var tabSwitcherProfileAvatar: ImageView? = null
    private var tabSwitcherProfileLabel: TextView? = null
    private val surfacePrefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (isFinishing || isDestroyed) return@OnSharedPreferenceChangeListener
        when (key) {
            PrefsManager.KEY_IMMERSIVE_MODE -> {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed && isSiteFullscreen) {
                        setImmersiveSystemBars(prefs.immersiveMode)
                        updateWebContainerBounds()
                    }
                }
            }
            PrefsManager.KEY_AUTO_MINIMIZE_TOOLBAR_IDLE -> {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        if (prefs.autoMinimizeToolbarIdle) {
                            scheduleIdleAutoMinimize()
                        } else {
                            cancelIdleAutoMinimize()
                        }
                    }
                }
            }
            PrefsManager.KEY_TAB_BAR_PLACEMENT -> {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        if (prefs.isTabBarDocked && prefs.tabBarDockEdge != prefs.tabBarPlacement) {
                            prefs.tabBarDockEdge = prefs.tabBarPlacement
                        }
                        renderGroupTabStrip()
                    }
                }
            }
            PrefsManager.KEY_TAB_BAR_STYLE,
            PrefsManager.KEY_TAB_BAR_PROGRESS_STYLE,
            PrefsManager.KEY_TAB_BAR_DOCKED,
            PrefsManager.KEY_TAB_BAR_DOCK_EDGE -> {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        renderGroupTabStrip()
                    }
                }
            }
            PrefsManager.KEY_OPAQUE_RIM_GLOW_ENABLED,
            PrefsManager.KEY_EVO_BLUR_TRANSPARENCY -> {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        try {
                            applyVisualTheme()
                            renderGroupTabStrip()
                        } catch (_: Throwable) {
                            // M27: blur theme application must never crash the browser
                        }
                    }
                }
            }
            PrefsManager.KEY_SWAP_TABS_AND_MENU -> {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        applySwapTabsAndMenuOrder(prefs.swapTabsAndMenu)
                        addressBarMorphController.notifyWingOrderChanged()
                        applyToolbarLayout()
                        addressBarMorphController.refreshLayoutIfSettled()
                    }
                }
            }
            PrefsManager.KEY_SHOW_TOOLBAR_LABELS -> {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        applyToolbarLabels()
                        applyToolbarLayout()
                        applyGlassBarSurfaceForActiveTab()
                        addressBarMorphController.invalidateCache()
                        addressBarMorphController.refreshLayoutIfSettled()
                    }
                }
            }
            PrefsManager.KEY_SHOW_MENU_SHEET_LABELS -> {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        renderBottomSheetMenu()
                        updateBottomSheetMetrics()
                    }
                }
            }
            "menu_sheet_surface_style",
            "bottom_search_bar_surface_style",
            "bar_style",
            PrefsManager.KEY_ADDRESS_BAR_HEIGHT,
            PrefsManager.KEY_BROWSER_BAR_LAYOUT,
            "glass_bar_mode",
            "glass_tint_mode",
            "glass_mode",
            PrefsManager.KEY_TAB_SWITCHER_BG,
            PrefsManager.KEY_LITE_MODE,
            PrefsManager.KEY_SURFACE_LOOK,
            "accent_theme",
            "theme_mode" -> {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        try {
                            if (key == "theme_mode") {
                                prefs.applyTheme()
                            }
                            applyVisualTheme()
                            applyToolbarLayout()
                            applyGlassBarSurfaceForActiveTab()
                            applyHomepageCustomization()
                            if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
                                renderTabCards()
                            }
                            if (key == "theme_mode") {
                                applyBrowserPreferencesToTabs()
                            }
                            renderHomeShortcuts()
                            renderFrequentlyVisited()
                            renderGroupTabStrip()
                            updateWebContainerBounds()
                            if (binding.bottomSheetMenuOverlay.visibility == View.VISIBLE) {
                                configureBottomSheetGlassClipAndBase(
                                    isDark = isDarkUi(),
                                    isIncognito = activeTab()?.isIncognito == true,
                                    accentColor = activeAccentColor()
                                )
                                if (binding.toolsFolderOverlay.visibility == View.VISIBLE) {
                                    configureToolsFolderGlassSurface(
                                        isDark = isDarkUi(),
                                        isIncognito = activeTab()?.isIncognito == true,
                                        accentColor = activeAccentColor()
                                    )
                                }
                                renderBottomSheetMenu()
                            }
                        } catch (_: Throwable) {
                            // M27: blur/glass theme application must never crash the browser
                        }
                    }
                }
            }
            PrefsManager.KEY_SECURE_DNS_PROVIDER,
            PrefsManager.KEY_SECURE_DNS_CUSTOM_URL -> {
                runCatching { SecureDnsEngine.apply(this@BrowserActivity) }
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        runCatching {
                            updateStartPageDnsChipUi()
                            if (binding.dnsSheetOverlay.visibility == View.VISIBLE) {
                                renderDnsQuickSwitcherRows()
                            }
                        }
                    }
                }
            }
            PrefsManager.KEY_APP_FONT,
            PrefsManager.KEY_CUSTOM_FONT_PATH,
            PrefsManager.KEY_CUSTOM_FONT_NAME -> {
                FontManager.invalidateCache()
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        FontManager.applyToViewTree(window.decorView, this@BrowserActivity)
                    }
                }
            }
            PrefsManager.KEY_SHOW_START_PAGE_DNS_CHIP -> {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        applyHomepageCustomization()
                    }
                }
            }
            PrefsManager.KEY_HOME_BG_MODE,
            PrefsManager.KEY_HOMEPAGE_BG_URI,
            PrefsManager.KEY_HOMEPAGE_BG_VERSION,
            PrefsManager.KEY_WALLPAPER_DIM_PERCENT,
            PrefsManager.KEY_WALLPAPER_BLUR_RADIUS,
            PrefsManager.KEY_HOME_AMBIENT_PRESET -> {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        applyVisualTheme()
                        applyHomepageCustomization()
                        renderHomeShortcuts()
                        renderFrequentlyVisited()
                        updateStartPageDnsChipUi()
                    }
                }
            }
        }
    }

    private var suggestionJob: Job? = null
    private var managerMode: ManagerMode = ManagerMode.NONE
    private var selectedBookmarkFolder: String = "All"
    private var selectedDownloadFilter: String = "ALL"
    private var isDownloadSelectDeleteMode: Boolean = false
    private val selectedDownloadIds = linkedSetOf<String>()
    private var sniffedMediaCache: List<BrowserExtrasHelper.SniffedMedia> = emptyList()
    private var latestBookmarks: List<BookmarkEntity> = emptyList()
    private var latestFolders: List<String> = emptyList()
    private var latestHistory: List<HistoryEntity> = emptyList()
    private var latestFrequent: List<HistoryEntity> = emptyList()
    private val faviconInFlight = ConcurrentHashMap.newKeySet<String>()
    private val sessionAllowedHttpHosts = ConcurrentHashMap.newKeySet<String>()
    private val recentlyUpgradedHttpsHosts = ConcurrentHashMap.newKeySet<String>()

    private val downloadsListener: () -> Unit = {
        runOnUiThread {
            if (!isFinishing && !isDestroyed) {
                binding.punchHoleDownloadIndicator.syncFromEngine(FastDownloadEngine.getAllItems(this))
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
            val t0 = if (DebugPerfMonitor.isEnabled) System.nanoTime() else 0L
            val blocked = AdBlockEngine.shouldBlockRequest(
                requestUrl = url,
                isMainFrame = false,
                prefs = prefs,
                documentHost = ownerTab.currentHost
            )
            if (DebugPerfMonitor.isEnabled) {
                DebugPerfMonitor.recordJsBridgeBlock(System.nanoTime() - t0, blocked)
            }
            if (blocked) {
                recordBlockedRequest(ownerTab)
            }
            return blocked
        }

        @JavascriptInterface
        fun cosmeticEnabled(): Boolean {
            if (DebugPerfMonitor.isEnabled) {
                DebugPerfMonitor.recordJsBridgeCosmetic()
            }
            return prefs.adBlockEnabled &&
                prefs.adBlockCosmeticEnabled &&
                prefs.isSiteShieldsEnabled(ownerTab.currentHost)
        }
    }

    private var cachedWallpaperKey: String? = null
    private var cachedWallpaperBitmap: Bitmap? = null
    private var cachedWallpaperLuminanceKey: String? = null
    private var cachedWallpaperLuminance: Float? = null
    private var lastAppliedHomeIsDark: Boolean? = null
    private var cachedAvatarKey: String? = null
    private var cachedAvatarBitmap: Bitmap? = null
    private var lastFailedWallpaperPath: String? = null
    private var wallpaperLoadGeneration: Int = 0
    private var batterySaverLitePromptDialog: androidx.appcompat.app.AlertDialog? = null
    private var powerSaveReceiverRegistered: Boolean = false
    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                maybeCheckBatterySaverLiteModePrompt()
            }
        }
    }
    private var becomingNoisyReceiverRegistered: Boolean = false
    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                val shouldPause = if (::mediaSettings.isInitialized) {
                    mediaSettings.pauseOnHeadphonesDisconnect
                } else {
                    true
                }
                if (!shouldPause) return
                MediaPlaybackCoordinator.onHeadphonesDisconnected(applicationContext)
                val targetWv = customVideoOwnerTab?.webView
                    ?: MediaPlaybackCoordinator.getActiveWebView()
                    ?: activeWebView()
                if (targetWv != null) {
                    MediaDebugLogger.logPause(
                        applicationContext,
                        com.evo.evorez.media.MediaPauseReason.FOCUS_LOSS,
                        "becoming_noisy_activity"
                    )
                    VideoJsBridge.pauseAll(targetWv, caller = "BrowserActivity.becomingNoisy")
                }
            }
        }
    }

    private fun wallpaperCacheKey(): String {
        val bgPath = prefs.homepageBgUri
        val bgVersion = prefs.homepageBgVersion
        val softwareBlurKey = if (!prefs.liteModeEnabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            prefs.wallpaperBlurRadius
        } else {
            0
        }
        return "$bgPath|$bgVersion|$softwareBlurKey|${prefs.liteModeEnabled}"
    }

    private fun computeHomeIsDark(
        dark: Boolean = isDarkUi(),
        isIncognito: Boolean = activeTab()?.isIncognito == true,
        accentColor: Int = activeAccentColor()
    ): Boolean {
        val bgMode = if (isIncognito) PrefsManager.HomeBackgroundMode.SOLID else prefs.homeBackgroundMode
        val cacheKey = wallpaperCacheKey()
        val lum = if (bgMode == PrefsManager.HomeBackgroundMode.WALLPAPER &&
            cachedWallpaperLuminanceKey == cacheKey
        ) {
            cachedWallpaperLuminance
        } else {
            null
        }
        return com.evo.evorez.ui.StartPageContrastHelper.computeHomeIsDark(
            themeIsDark = dark,
            isIncognito = isIncognito,
            bgMode = bgMode,
            accentColor = accentColor,
            bgPath = prefs.homepageBgUri,
            dimPercent = prefs.wallpaperDimPercent,
            cachedLuminance = lum,
            previousResult = lastAppliedHomeIsDark,
            ambientPresetId = prefs.homeAmbientPreset
        ).also { result ->
            lastAppliedHomeIsDark = result
        }
    }

    private val documentStartScript by lazy { AdBlockEngine.buildDocumentStartScript() }
    private val blobFilenameCaptureScript = """
        (function() {
            if (window.__evoBlobHookInstalled) return;
            window.__evoBlobHookInstalled = true;
            document.addEventListener('click', function(e) {
                var a = e.target && e.target.closest ? e.target.closest('a[href^="blob:"]') : null;
                if (a && a.download && window.__evoBlobBridge) {
                    window.__evoBlobBridge.rememberBlobFilename(a.href, a.download);
                }
            }, true);
            var origClick = HTMLAnchorElement.prototype.click;
            HTMLAnchorElement.prototype.click = function() {
                try {
                    if (this.href && this.href.indexOf('blob:') === 0 && this.download && window.__evoBlobBridge) {
                        window.__evoBlobBridge.rememberBlobFilename(this.href, this.download);
                    }
                } catch (_) {}
                return origClick.apply(this, arguments);
            };
        })();
    """.trimIndent()

    private inner class EvoScrollJsBridge(private val ownerTab: BrowserTab) {
        @JavascriptInterface
        fun onInnerScroll(dyCssPx: Int, scrollTopCssPx: Int, isAtTop: Boolean) {
            if (dyCssPx == 0 && !isAtTop) return
            ownerTab.hasInnerScrollContainer = true
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                if (ownerTab != activeTab()) return@post
                if (kotlin.math.abs(dyCssPx) > 2 && ::webSelectionBubbleController.isInitialized) {
                    webSelectionBubbleController.onScrollStarted()
                }
                lastBridgeScrollEventMs = SystemClock.uptimeMillis()
                if ((addressBarMorphController.isAnimating || isAddressBarDragging) && kotlin.math.abs(dyCssPx) < 4) return@post
                val density = resources.displayMetrics.density
                val dyPx = (dyCssPx * density).toInt()
                handleScrollDirectionInput(
                    dyPx = dyPx,
                    isAtTop = isAtTop || scrollTopCssPx <= 0,
                    allowHide = !isAtTop && scrollTopCssPx > 0
                )
            }
        }
    }

    private val scrollCaptureScript: String = """
        (function() {
            if (window.__evoScrollCaptureInit) return;
            window.__evoScrollCaptureInit = true;
            var lastMap = (typeof WeakMap !== 'undefined') ? new WeakMap() : null;
            var lastSentMs = 0;
            document.addEventListener('scroll', function(e) {
                if (!window.__evoScrollBridge) return;
                var t = e && e.target;
                if (!t || t === document || t === document.documentElement || t === document.body) return;
                if (typeof t.scrollTop !== 'number') return;
                if ((t.scrollHeight || 0) <= (t.clientHeight || 0) + 48) return;
                var curTop = t.scrollTop;
                var prevTop = lastMap ? (lastMap.get(t) || 0) : 0;
                if (lastMap) lastMap.set(t, curTop);
                var dy = curTop - prevTop;
                var now = Date.now();
                if (curTop <= 8) {
                    lastSentMs = now;
                    window.__evoScrollBridge.onInnerScroll(Math.round(dy), Math.round(curTop), true);
                    return;
                }
                if (Math.abs(dy) < 6) return;
                if (now - lastSentMs < 80) return;
                lastSentMs = now;
                window.__evoScrollBridge.onInnerScroll(Math.round(dy), Math.round(curTop), false);
            }, { passive: true, capture: true });
        })();
    """.trimIndent()

    private inner class PasswordJsBridge(private val ownerTab: BrowserTab) {
        @JavascriptInterface
        fun onFormSubmitted(username: String?, password: String?) {
            if (ownerTab.isIncognito || !prefs.autofillPasswordsEnabled) return
            val pass = password ?: return
            if (pass.isEmpty()) return
            val user = username?.trim().orEmpty()
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                if (ownerTab != activeTab() || ownerTab.isIncognito || ownerTab.isHome) return@post
                val realUrl = ownerTab.webView?.url ?: ownerTab.savedUrl
                if (!PasswordVault.isWebHttpUrl(realUrl)) return@post
                val domain = PasswordVault.normalizeDomain(realUrl)
                val pid = ownerTab.profileId
                if (domain.isEmpty() || PasswordVault.isDomainNeverSaved(this@BrowserActivity, domain, pid)) return@post
                if (PasswordVault.hasExactCredential(this@BrowserActivity, domain, user, pass, pid)) return@post
                val alreadyHasAccount = PasswordVault.getCredentialsForHost(this@BrowserActivity, domain, pid)
                    .any { it.username.equals(user, ignoreCase = true) }
                showSavePasswordBanner(
                    pageUrl = realUrl,
                    domain = domain,
                    username = user,
                    password = pass,
                    isUpdate = alreadyHasAccount
                )
            }
        }

        @JavascriptInterface
        fun onLoginFieldFocused() {
            if (ownerTab.isIncognito || !prefs.autofillPasswordsEnabled) return
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                if (ownerTab != activeTab() || ownerTab.isIncognito || ownerTab.isHome) return@post
                mainHandler.removeCallbacks(hideAutofillBarRunnable)
                val realUrl = ownerTab.webView?.url ?: ownerTab.savedUrl
                if (!PasswordVault.isWebHttpUrl(realUrl)) return@post
                val matches = PasswordVault.getCredentialsForHost(this@BrowserActivity, realUrl, ownerTab.profileId)
                if (matches.isEmpty()) {
                    hideAutofillBar()
                } else {
                    showAutofillBar(matches)
                }
            }
        }

        @JavascriptInterface
        fun onLoginFieldBlurred() {
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                mainHandler.removeCallbacks(hideAutofillBarRunnable)
                mainHandler.postDelayed(hideAutofillBarRunnable, 180L)
            }
        }
    }

    private val passwordBridgeScript: String = """
        (function() {
            if (window.__evoPassMgrInit) return;
            window.__evoPassMgrInit = true;
            var lastSubmittedSig = '';
            var lastSubmittedAt = 0;

            function isVisible(el) {
                if (!el || el.disabled) return false;
                var type = (el.type || '').toLowerCase();
                if (type === 'hidden') return false;
                var rect = el.getBoundingClientRect();
                return rect.width > 0 && rect.height > 0;
            }

            function findUsernameForPassword(pwEl, scope) {
                var root = scope || pwEl.form || document;
                var inputs = Array.prototype.slice.call(root.querySelectorAll('input'));
                var pwIdx = inputs.indexOf(pwEl);
                var best = '';
                for (var i = 0; i < inputs.length; i++) {
                    var inp = inputs[i];
                    if (inp === pwEl || !isVisible(inp)) continue;
                    var t = (inp.type || 'text').toLowerCase();
                    if (t !== 'text' && t !== 'email' && t !== 'tel' && t !== 'search' && t !== 'url') continue;
                    if (pwIdx >= 0 && i > pwIdx) continue;
                    var ac = (inp.getAttribute('autocomplete') || '').toLowerCase();
                    var hint = ((inp.name || '') + ' ' + (inp.id || '') + ' ' + (inp.placeholder || '')).toLowerCase();
                    var val = (inp.value || '').trim();
                    if (!val) continue;
                    if (t === 'email' || ac.indexOf('username') >= 0 || ac.indexOf('email') >= 0 ||
                        /user|email|login|account|phone|id/.test(hint)) {
                        return val;
                    }
                    best = val;
                }
                return best;
            }

            function captureFromScope(scope) {
                if (!window.__evoPassMgr) return;
                var root = scope || document;
                var pwInputs = root.querySelectorAll('input[type="password"]');
                for (var i = 0; i < pwInputs.length; i++) {
                    var pwEl = pwInputs[i];
                    var pass = pwEl.value || '';
                    if (!pass) continue;
                    var user = findUsernameForPassword(pwEl, root);
                    var sig = user + '\u0000' + pass.length;
                    var now = Date.now();
                    if (sig === lastSubmittedSig && (now - lastSubmittedAt) < 1200) return;
                    lastSubmittedSig = sig;
                    lastSubmittedAt = now;
                    try {
                        window.__evoPassMgr.onFormSubmitted(user, pass);
                    } catch (e) {}
                    return;
                }
            }

            document.addEventListener('submit', function(e) {
                captureFromScope(e && e.target ? e.target : document);
            }, true);

            document.addEventListener('click', function(e) {
                var t = e && e.target;
                if (!t || !t.closest) return;
                var btn = t.closest('button, input[type="submit"], [role="button"]');
                if (!btn) return;
                var scope = btn.form || btn.closest('form') || document;
                if (scope.querySelector && scope.querySelector('input[type="password"]')) {
                    setTimeout(function() { captureFromScope(scope); }, 60);
                }
            }, true);

            document.addEventListener('keydown', function(e) {
                if (!e || e.key !== 'Enter') return;
                var t = e.target;
                if (t && t.tagName === 'INPUT' && (t.type || '').toLowerCase() === 'password') {
                    var scope = t.form || t.closest('form') || document;
                    setTimeout(function() { captureFromScope(scope); }, 60);
                }
            }, true);

            function isLoginField(el) {
                if (!el || el.tagName !== 'INPUT' || !isVisible(el)) return false;
                var t = (el.type || 'text').toLowerCase();
                if (t === 'password') return true;
                if (t !== 'text' && t !== 'email' && t !== 'tel') return false;
                var scope = el.form || el.closest('form') || document;
                if (scope.querySelector && scope.querySelector('input[type="password"]')) return true;
                var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                return ac.indexOf('username') >= 0 || ac.indexOf('email') >= 0;
            }

            var activeLoginInput = null;
            document.addEventListener('focusin', function(e) {
                if (!window.__evoPassMgr) return;
                var t = e && e.target;
                if (isLoginField(t)) {
                    activeLoginInput = t;
                    try { window.__evoPassMgr.onLoginFieldFocused(); } catch (err) {}
                }
            }, true);

            document.addEventListener('focusout', function(e) {
                if (!window.__evoPassMgr) return;
                var t = e && e.target;
                if (t === activeLoginInput) {
                    try { window.__evoPassMgr.onLoginFieldBlurred(); } catch (err) {}
                }
            }, true);

            function setNativeValue(el, val) {
                try {
                    var desc = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                    if (desc && desc.set) {
                        desc.set.call(el, val);
                    } else {
                        el.value = val;
                    }
                } catch (e) {
                    el.value = val;
                }
                el.dispatchEvent(new Event('input', { bubbles: true }));
                el.dispatchEvent(new Event('change', { bubbles: true }));
            }

            window.__evoFillLogin = function(username, password) {
                var scope = (activeLoginInput && (activeLoginInput.form || activeLoginInput.closest('form'))) || document;
                var pwEl = scope.querySelector('input[type="password"]') || document.querySelector('input[type="password"]');
                var userEl = null;
                if (pwEl) {
                    var formScope = pwEl.form || pwEl.closest('form') || scope;
                    var inputs = Array.prototype.slice.call(formScope.querySelectorAll('input'));
                    var pwIdx = inputs.indexOf(pwEl);
                    for (var i = 0; i < inputs.length; i++) {
                        var inp = inputs[i];
                        if (inp === pwEl || !isVisible(inp)) continue;
                        var t = (inp.type || 'text').toLowerCase();
                        if (t !== 'text' && t !== 'email' && t !== 'tel' && t !== 'search') continue;
                        if (pwIdx >= 0 && i > pwIdx) continue;
                        userEl = inp;
                        var ac = (inp.getAttribute('autocomplete') || '').toLowerCase();
                        if (t === 'email' || ac.indexOf('username') >= 0 || ac.indexOf('email') >= 0) break;
                    }
                } else if (activeLoginInput && (activeLoginInput.type || '').toLowerCase() !== 'password') {
                    userEl = activeLoginInput;
                }
                if (userEl && username) {
                    setNativeValue(userEl, username);
                }
                if (pwEl && password) {
                    setNativeValue(pwEl, password);
                }
                return Boolean(pwEl || userEl);
            };
        })();
    """.trimIndent()

    private fun deliverFileUploadResult(uris: Array<Uri>?) {
        val cb = fileUploadCallback
        fileUploadCallback = null
        val filtered = uris?.takeIf { it.isNotEmpty() }
        if (filtered == null) {
            pendingCameraCaptureTempFile?.let { tmp ->
                try {
                    if (tmp.exists()) tmp.delete()
                } catch (_: Exception) {
                }
            }
        }
        pendingCameraCaptureTempFile = null
        pendingCameraCaptureUri = null
        try {
            cb?.onReceiveValue(filtered)
        } catch (_: Exception) {
        }
    }

    private fun extractUrisFromIntent(resultCode: Int, data: Intent?): Array<Uri>? {
        if (resultCode != Activity.RESULT_OK || data == null) return null
        val collected = LinkedHashSet<Uri>()
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { collected.add(it) }
            }
        }
        data.data?.let { collected.add(it) }
        if (collected.isEmpty()) {
            WebChromeClient.FileChooserParams.parseResult(resultCode, data)?.forEach {
                collected.add(it)
            }
        }
        return if (collected.isNotEmpty()) collected.toTypedArray() else null
    }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        deliverFileUploadResult(extractUrisFromIntent(result.resultCode, result.data))
    }

    private val pickSingleVisualMediaLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        deliverFileUploadResult(uri?.let { arrayOf(it) })
    }

    private val pickMultipleVisualMediaLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        deliverFileUploadResult(if (uris.isNotEmpty()) uris.toTypedArray() else null)
    }

    private val openSingleDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        deliverFileUploadResult(uri?.let { arrayOf(it) })
    }

    private val openMultipleDocumentsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        deliverFileUploadResult(if (uris.isNotEmpty()) uris.toTypedArray() else null)
    }

    private val takePictureUploadLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraCaptureUri
        if (success && uri != null) {
            deliverFileUploadResult(arrayOf(uri))
        } else {
            deliverFileUploadResult(null)
        }
    }

    private val requestCameraForUploadLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCaptureForUpload()
        } else {
            EvoToast.show(this,R.string.camera_permission_is_required_to_take_a_photo, Toast.LENGTH_SHORT)
            deliverFileUploadResult(null)
        }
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

    private val unknownSourcesSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (::apkInstallHelper.isInitialized) {
            apkInstallHelper.onUnknownSourcesSettingsReturned()
        }
    }

    private val apkInstallerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (::apkInstallHelper.isInitialized) {
            apkInstallHelper.onInstallerResult(result.resultCode)
        }
    }

    private lateinit var apkInstallHelper: ApkInstallHelper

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
                EvoToast.show(this@BrowserActivity,R.string.bookmarks_exported, Toast.LENGTH_SHORT)
            } catch (_: Exception) {
                EvoToast.show(this@BrowserActivity,R.string.export_failed, Toast.LENGTH_SHORT)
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
                EvoToast.show(this,this.getString(R.string.imported_count_bookmarks, count), Toast.LENGTH_SHORT)
            }
        } catch (_: Exception) {
            EvoToast.show(this,R.string.could_not_read_html_file, Toast.LENGTH_SHORT)
        }
    }

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        FontManager.installFactory(this)
        DebugPerfMonitor.init(this)
        prefs = PrefsManager(this)
        val launchProfileExtra = intent?.getStringExtra(ProfileManager.EXTRA_PROFILE_ID)
        if (!launchProfileExtra.isNullOrBlank() &&
            (intent?.action == ProfileManager.ACTION_OPEN_PROFILE || intent?.action == ACTION_OPEN_SHORTCUT_SITE) &&
            ProfileManager.getProfileById(this, launchProfileExtra) != null
        ) {
            ProfileManager.setActiveProfileId(this, launchProfileExtra)
        }
        activeProfileId = ProfileManager.getActiveProfileId(this)
        tabBarDockController = TabBarDockController(initialDocked = prefs.isTabBarDocked)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        if (com.evo.evorez.customtabs.CustomTabIntentHelper.shouldOpenInCustomTab(intent, prefs)) {
            routedToCustomTabOnLaunch = true
            startActivity(com.evo.evorez.customtabs.CustomTabIntentHelper.buildCustomTabLaunchIntent(this, intent))
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
            finish()
            return
        }
        prefs.registerListener(surfacePrefListener)
        mediaSettings = MediaSettingsRepository.fromContext(this)
        MediaDiagnostics.enabled = mediaSettings.diagnosticsEnabled
        binding = ActivityBrowserBinding.inflate(layoutInflater)
        setContentView(binding.root)
        installAddressBarTouchTargets()
        setupTabBarDockControls()

        val evoBadgeText = getString(R.string.evo_shield_badge_text)
        val evoGlyphPaint = Paint().apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        binding.unifiedCapsuleContent.tvUnifiedEvoLabel.setTag(R.id.tag_keep_font, true)
        binding.unifiedCapsuleContent.tvUnifiedEvoLabel.text =
            if (hasAllUnicodeGlyphs(evoGlyphPaint, evoBadgeText)) evoBadgeText else "EVO"

        homeSearchProgressDrawable = PillProgressBorderDrawable(
            density = resources.displayMetrics.density,
            topCornerDp = 23f,
            bottomCornerDp = 23f
        ).also { drawable ->
            binding.homeSearchPill.foreground = drawable
        }

        addressBarMorphController = AddressBarMorphController(
            swipeBar = binding.evoToolbarInner,
            flushSurface = binding.blurFlushBarSurface,
            chromeRow = binding.evoBottomChrome,
            tabsPill = binding.blurTabsPill,
            menuPill = binding.blurMenuPill,
            omniboxSlot = binding.omniboxSlot,
            pillContainer = binding.blurOmniboxPill,
            innerClipContainer = binding.omniboxPill,
            leftIconsGroup = binding.omniboxLeftGroup,
            rightIconsGroup = binding.omniboxRightGroup,
            shareAction = binding.btnOmniboxShare,
            reloadAction = binding.btnBrowserReload,
            domainDisplay = binding.tvBrowserUrlDisplay,
            expandedNavRow = binding.blurExpandedNavRow,
            unifiedLeftCluster = binding.unifiedCapsuleContent.unifiedLeftCluster,
            unifiedDomainGroup = binding.unifiedCapsuleContent.unifiedDomainGroup,
            unifiedRightCluster = binding.unifiedCapsuleContent.unifiedRightCluster,
            unifiedDomainDisplay = binding.unifiedCapsuleContent.tvUnifiedDomainDisplay,
            unifiedShieldIcon = binding.unifiedCapsuleContent.btnUnifiedShield,
            unifiedLockIcon = binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon,
            unifiedTouchButtons = listOf(
                binding.unifiedCapsuleContent.btnCapsuleTabs,
                binding.unifiedCapsuleContent.btnCapsuleShare,
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon,
                binding.unifiedCapsuleContent.btnUnifiedShield,
                binding.unifiedCapsuleContent.btnCapsuleReload,
                binding.unifiedCapsuleContent.btnCapsuleMenu
            ),
            unifiedInteractiveViews = listOf(
                binding.unifiedCapsuleContent.btnCapsuleTabs,
                binding.unifiedCapsuleContent.btnCapsuleShare,
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon,
                binding.unifiedCapsuleContent.btnCapsuleReload,
                binding.unifiedCapsuleContent.btnCapsuleMenu,
                binding.unifiedCapsuleContent.btnUnifiedShield
            ),
            onPrepareExpandActions = {
                val tab = activeTab()
                val isPage = tab?.isHome == false
                val editing = isOmniboxEditing || binding.etBrowserUrl.hasFocus()
                if (!editing) {
                    if (AddressBarMorphController.UNIFIED_CAPSULE_BAR) {
                        binding.omniboxLeftGroup.visibility = View.GONE
                        binding.omniboxRightGroup.visibility = View.GONE
                        binding.tvBrowserUrlDisplay.visibility = View.GONE
                        binding.unifiedCapsuleContent.unifiedLeftCluster.visibility = View.VISIBLE
                        binding.unifiedCapsuleContent.unifiedDomainGroup.visibility = View.VISIBLE
                        binding.unifiedCapsuleContent.unifiedRightCluster.visibility = View.VISIBLE
                    } else {
                        binding.btnOmniboxShare.visibility = if (isPage) View.VISIBLE else View.GONE
                        binding.btnBrowserReload.visibility = if (isPage) View.VISIBLE else View.GONE
                        binding.omniboxRightGroup.visibility = if (isPage) View.VISIBLE else View.GONE
                    }
                }
            },
            onStateChanged = { isExpanded, isSettled ->
                applyOmniboxDockPillVisualState(isSettled)
                if (isSettled) {
                    updateBarProgressForMorphState()
                    if (isExpanded) {
                        renderGroupTabStrip()
                        scheduleIdleAutoMinimize()
                    } else {
                        cancelIdleAutoMinimize()
                    }
                }
            }
        )

        toolbarContrastController = ToolbarContrastController(
            primaryTextViews = listOf(
                binding.unifiedCapsuleContent.tvUnifiedDomainDisplay,
                binding.tvBrowserUrlDisplay,
                binding.etBrowserUrl,
                binding.unifiedCapsuleContent.tvCapsuleTabCount,
                binding.tvCompactTabCount,
                binding.tvNavBarTabCount,
                binding.tvCompactTabsLabel,
                binding.tvCompactMenuLabel,
                binding.tvNavBarTabsLabel,
                binding.tvNavBarForwardLabel,
                binding.tvNavBarHomeLabel,
                binding.tvNavBarMenuLabel,
                binding.unifiedCapsuleContent.tvCapsuleTabsLabel,
                binding.unifiedCapsuleContent.tvCapsuleShareLabel,
                binding.unifiedCapsuleContent.tvCapsuleReloadLabel,
                binding.unifiedCapsuleContent.tvCapsuleMenuLabel
            ),
            tintableIcons = listOf(
                binding.unifiedCapsuleContent.ivCapsuleTabsIcon,
                binding.unifiedCapsuleContent.ivCapsuleShareIcon,
                binding.unifiedCapsuleContent.ivCapsuleReloadIcon,
                binding.unifiedCapsuleContent.ivCapsuleMenuIcon,
                binding.ivCompactTabsIcon,
                binding.ivCompactMenuIcon,
                binding.btnOmniboxShare,
                binding.btnBrowserReload,
                binding.btnUrlClear,
                binding.btnOmniboxPaste,
                binding.btnVoiceSearch,
                binding.ivNavBarTabsIcon,
                binding.ivNavBarForwardIcon,
                binding.ivNavBarHomeIcon,
                binding.ivNavBarMenuIcon
            ),
            neutralSearchIcons = listOf(
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon,
                binding.ivOmniboxIcon
            ),
            domainShadowViews = listOf(
                binding.unifiedCapsuleContent.tvUnifiedDomainDisplay,
                binding.tvBrowserUrlDisplay,
                binding.etBrowserUrl
            ),
            isSearchGlyphActive = {
                val tab = activeTab()
                if (tab == null || tab.isHome) {
                    true
                } else if (tab.isIncognito) {
                    false
                } else {
                    val u = (tab.webView?.url ?: tab.savedUrl).orEmpty()
                    !u.startsWith("https://", ignoreCase = true) && !u.startsWith("http://", ignoreCase = true)
                }
            },
            accentDomainViews = setOf(
                binding.unifiedCapsuleContent.tvUnifiedDomainDisplay,
                binding.tvBrowserUrlDisplay
            ),
            useAccentForDomain = {
                EvoThemeTokens.isLiquidGlassSearchBar(prefs) && activeTab()?.isHome != true
            }
        )

        webSelectionBubbleController = WebSelectionBubbleController(
            context = this,
            hostContainer = binding.browserOuterRoot,
            backdropSource = binding.browserBackdropSource,
            prefs = prefs,
            isDarkProvider = { isDarkUi() },
            opaqueSurfaceColorProvider = {
                opaqueSurfaceColorForTheme(isDarkUi(), isIncognito = false, isSheetSurface = true)
            },
            safeVerticalBoundsProvider = {
                val density = resources.displayMetrics.density
                val marginPx = (8f * density).toInt()
                val layoutMode = effectiveToolbarLayoutMode()
                val barVisible = binding.evoToolbarContainer.visibility == View.VISIBLE
                val topPx = if (layoutMode == PrefsManager.BrowserBarLayout.TOP && barVisible) {
                    lastInsetTopPx + barVerticalGapPx(layoutMode) + measuredBarHeightPx(layoutMode) + marginPx
                } else {
                    lastInsetTopPx + marginPx
                }
                val hostH = binding.browserOuterRoot.height.takeIf { it > 0 }
                    ?: resources.displayMetrics.heightPixels
                val bottomPx = (hostH - lastInsetBottomPx - marginPx).coerceAtLeast(topPx + marginPx)
                topPx to bottomPx
            },
            lastTouchWindowPointProvider = { lastWebLongPressWindowX to lastWebLongPressWindowY },
            onSearchSelectedText = { _, selected ->
                val clean = selected.trim().take(1024)
                if (clean.isNotEmpty()) {
                    val searchUrl = prefs.searchEngine.searchUrl + URLEncoder.encode(clean, "UTF-8")
                    openNewTab(
                        searchUrl,
                        switchTo = true,
                        isIncognito = activeTab()?.isIncognito == true,
                        parentTab = activeTab(),
                        groupId = activeTab()?.groupId
                    )
                }
            },
            onTranslateSelectedText = { wv, selected ->
                if (selected.isNotBlank()) {
                    showSelectionTranslateDialog(selected)
                } else {
                    showTranslateDialog(wv)
                }
            },
            onShareSelectedText = { _, selected, shareItem ->
                if (selected.isNotBlank()) {
                    try {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, selected)
                        }
                        startActivity(Intent.createChooser(sendIntent, null))
                    } catch (_: Throwable) {
                        EvoToast.show(this,R.string.no_app_available_to_share_text, Toast.LENGTH_SHORT)
                    }
                } else if (shareItem != null) {
                    try {
                        val intent = shareItem.intent
                        if (intent != null) {
                            startActivity(intent)
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
        )

        applySwapTabsAndMenuOrder(prefs.swapTabsAndMenu)
        addressBarMorphController.notifyWingOrderChanged()

        viewModel = ViewModelProvider(this)[BrowserViewModel::class.java]
        viewModel.switchProfile(activeProfileId)
        SecureDnsEngine.applyToWebView(this)
        AdBlockEngine.init(this)
        AdBlockUpdateWorker.scheduleWeekly(this)
        DownloadNotificationHelper.ensureChannel(this)
        MediaNotificationHelper.ensureChannel(this)
        requestNotificationPermissionIfNeeded()
        configureServiceWorkerAdBlock()
        configureWindow()
        applyVisualTheme()
        observeViewModel()
        setupControls()
        setupBottomSheetMenu()
        setupTabSwitcherOverlay()
        setupShieldsOverlay()
        setupManagerOverlay()
        setupPageSourceOverlay()
        setupCustomModalOverlay()
        setupFindInPage()
        setupBackNavigation()

        FastDownloadEngine.addListener(downloadsListener)
        binding.punchHoleDownloadIndicator.onCapsuleClick = {
            openManager(ManagerMode.DOWNLOADS)
        }
        binding.punchHoleDownloadIndicator.onPauseResumeClick = { downloadId, currentlyPaused ->
            if (currentlyPaused) {
                FastDownloadEngine.resume(this, downloadId)
            } else {
                FastDownloadEngine.pause(this, downloadId)
            }
        }
        binding.punchHoleDownloadIndicator.onCancelClick = { downloadId ->
            if (!downloadId.isNullOrBlank()) {
                FastDownloadEngine.cancel(this, downloadId)
            }
        }
        apkInstallHelper = ApkInstallHelper(
            activity = this,
            prefs = prefs,
            unknownSourcesLauncher = unknownSourcesSettingsLauncher,
            installerLauncher = apkInstallerLauncher
        )

        val restored = restoreTabsFromDisk()
        isTabSessionReady = true
        ProfileManager.syncDynamicProfileShortcuts(this)
        val handled = if (savedInstanceState == null) handleIncomingIntent(intent) else false
        if (!handled) {
            val initialUrl = if (savedInstanceState == null) {
                sanitizeExternalHttpUrl(intent?.getStringExtra(EXTRA_URL))
            } else {
                null
            }
            if (initialUrl != null) {
                openNewTab(initialUrl, switchTo = true)
            } else if (!restored || tabs.isEmpty()) {
                openNewTab(null, switchTo = true)
            }
        } else if (tabs.isEmpty()) {
            openNewTab(null, switchTo = true)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (com.evo.evorez.customtabs.CustomTabIntentHelper.shouldOpenInCustomTab(intent, prefs)) {
            startActivity(com.evo.evorez.customtabs.CustomTabIntentHelper.buildCustomTabLaunchIntent(this, intent))
            return
        }
        if (!handleIncomingIntent(intent)) {
            reconcileFullscreenForActiveTab(animated = false)
        }
    }

    private fun isDisallowedSchemeText(raw: String): Boolean {
        return DISALLOWED_EXTERNAL_SCHEME_REGEX.containsMatchIn(raw.trim())
    }

    private fun sanitizeExternalHttpUrl(raw: String?): String? {
        val candidate = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            val uri = Uri.parse(candidate)
            val scheme = uri.scheme?.lowercase(Locale.US)
            val host = uri.host
            if ((scheme == "http" || scheme == "https") && !host.isNullOrBlank()) {
                candidate
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractFirstHttpUrl(text: String): String? {
        val match = EXTERNAL_HTTP_URL_REGEX.find(text) ?: return null
        val trimmed = match.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']')
        return sanitizeExternalHttpUrl(trimmed)
    }

    private fun handleIncomingIntent(incoming: Intent?): Boolean {
        if (incoming == null) return false
        val action = incoming.action

        fun openUrlInNewTabCleanly(url: String, targetGroupId: String? = null) {
            if (binding.bottomSheetMenuOverlay.visibility == View.VISIBLE) closeBottomSheetMenu(immediate = true)
            if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) closeTabSwitcherAnimated()
            if (binding.shieldsOverlay.visibility == View.VISIBLE) closeShieldsPanel()
            if (binding.managerOverlay.visibility == View.VISIBLE) binding.managerOverlay.visibility = View.GONE
            openNewTab(url, switchTo = true, isIncognito = false, groupId = targetGroupId)
        }

        if (action == null) {
            val rawUri = incoming.data?.toString() ?: return false
            val safeUrl = sanitizeExternalHttpUrl(rawUri) ?: return false
            val activeNormalGroupId = activeTab()?.takeIf { !it.isIncognito }?.groupId
            openUrlInNewTabCleanly(safeUrl, targetGroupId = activeNormalGroupId)
            return true
        }

        return when (action) {
            LauncherActivity.ACTION_TOGGLE_THEME -> {
                prefs.applyTheme()
                applyVisualTheme()
                applyHomepageCustomization()
                applyBrowserPreferencesToTabs()
                applyToolbarLayout()
                applyGlassBarSurfaceForActiveTab()
                renderGroupTabStrip()
                renderHomeShortcuts()
                renderFrequentlyVisited()
                if (tabs.isEmpty()) openNewTab(null, switchTo = true)
                true
            }
            ACTION_OPEN_SHORTCUT_SITE -> {
                val safeUrl = sanitizeExternalHttpUrl(incoming.getStringExtra(EXTRA_URL))
                if (safeUrl == null) {
                    EvoToast.show(this,R.string.unsupported_or_unsafe_link_scheme_blocked, Toast.LENGTH_SHORT)
                    if (tabs.isEmpty()) openNewTab(null, switchTo = true)
                    return true
                }
                val targetProfile = incoming.getStringExtra(ProfileManager.EXTRA_PROFILE_ID)
                if (!targetProfile.isNullOrBlank() &&
                    ProfileManager.sanitizeProfileId(targetProfile) != activeProfileId &&
                    ProfileManager.getProfileById(this, targetProfile) != null
                ) {
                    performProfileSwitch(targetProfile)
                }
                openUrlInNewTabCleanly(safeUrl)
                true
            }
            ProfileManager.ACTION_OPEN_PROFILE -> {
                val reqProfile = incoming.getStringExtra(ProfileManager.EXTRA_PROFILE_ID)
                if (!reqProfile.isNullOrBlank() && ProfileManager.getProfileById(this, reqProfile) != null) {
                    if (ProfileManager.sanitizeProfileId(reqProfile) != activeProfileId) {
                        requestSwitchProfile(reqProfile)
                    }
                }
                if (tabs.isEmpty()) openNewTab(null, switchTo = true)
                true
            }
            ACTION_SHORTCUT_PIN_RESULT -> {
                EvoToast.show(this,R.string.shortcut_added_to_home_screen, Toast.LENGTH_SHORT)
                true
            }
            ACTION_INSTALL_DOWNLOADED_APK -> {
                if (tabs.isEmpty()) openNewTab(null, switchTo = true)
                val downloadId = incoming.getStringExtra(EXTRA_DOWNLOAD_ID).orEmpty()
                if (downloadId.isNotBlank() && ::apkInstallHelper.isInitialized) {
                    apkInstallHelper.requestInstall(downloadId)
                }
                true
            }
            Intent.ACTION_VIEW -> {
                val dataUri = incoming.data ?: return false
                val safeUrl = sanitizeExternalHttpUrl(dataUri.toString())
                if (safeUrl == null) {
                    EvoToast.show(this,R.string.unsupported_or_unsafe_link_scheme_blocked, Toast.LENGTH_SHORT)
                    if (tabs.isEmpty()) openNewTab(null, switchTo = true)
                    return true
                }
                val activeNormalGroupId = activeTab()?.takeIf { !it.isIncognito }?.groupId
                openUrlInNewTabCleanly(safeUrl, targetGroupId = activeNormalGroupId)
                true
            }
            Intent.ACTION_SEND -> {
                val mime = incoming.type?.lowercase(Locale.US).orEmpty()
                if (mime.isNotEmpty() && mime != "text/plain" && !mime.startsWith("text/plain;")) {
                    return false
                }
                val sharedText = incoming.getStringExtra(Intent.EXTRA_TEXT)
                    ?.trim()
                    ?.take(4096)
                    ?.takeIf { it.isNotEmpty() }
                    ?: return false

                val extractedUrl = extractFirstHttpUrl(sharedText)
                if (extractedUrl != null) {
                    openUrlInNewTabCleanly(extractedUrl)
                    return true
                }
                if (isDisallowedSchemeText(sharedText)) {
                    EvoToast.show(this,R.string.unsupported_or_unsafe_link_scheme_blocked, Toast.LENGTH_SHORT)
                    if (tabs.isEmpty()) openNewTab(null, switchTo = true)
                    return true
                }
                val searchUrl = prefs.searchEngine.searchUrl + URLEncoder.encode(sharedText, "UTF-8")
                openUrlInNewTabCleanly(searchUrl)
                true
            }
            Intent.ACTION_PROCESS_TEXT -> {
                val selected = incoming.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
                    ?.toString()
                    ?.trim()
                    ?.take(1024)
                    ?.takeIf { it.isNotEmpty() }
                    ?: return false
                if (isDisallowedSchemeText(selected)) {
                    EvoToast.show(this,R.string.unsupported_or_unsafe_link_scheme_blocked, Toast.LENGTH_SHORT)
                    if (tabs.isEmpty()) openNewTab(null, switchTo = true)
                    return true
                }
                val searchUrl = prefs.searchEngine.searchUrl + URLEncoder.encode(selected, "UTF-8")
                openUrlInNewTabCleanly(searchUrl)
                true
            }
            else -> false
        }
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
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                groupTabsStateFlow.collect { snapshot ->
                    if (snapshot.generation > lastAppliedGroupStripGeneration) {
                        renderGroupTabStrip(scrollToTabId = snapshot.pendingScrollToTabId, fromStateCollector = true)
                    }
                }
            }
        }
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
        ScrollService.onScroll = { delta ->
            activeWebView()?.let { wv -> wv.scrollBy(0, delta * wv.height / 2) }
        }
        if (::mediaSettings.isInitialized) {
            MediaDiagnostics.enabled = mediaSettings.diagnosticsEnabled
        }
        MediaDiagnostics.record("lifecycle", "onResume inFs=${isFullscreenVideoActive()}")
        syncBackdropVideoPlaybackPulse()
        MediaPlaybackCoordinator.setAppForeground(this, true)
        DisplayRefreshHelper.enableMaxRefreshRate(this)
        syncWebViewRendererPriorities()
        if (isFullscreenVideoActive()) {
            pendingPostVideoUiRefresh = true
            return
        }
        applyVisualTheme()
        applyToolbarLayout()
        val resumeTab = activeTab()
        resumeTab?.let { tab ->
            evaluateAppModeForTab(tab, tab.webView?.url ?: tab.savedUrl, isFirstStartOfLoad = false)
        }
        isImmersiveBarExplicitlyExpanded = false
        val shouldFs = reconcileFullscreenForActiveTab(animated = false)
        updateBarVisibilityForActiveTab()
        applyBrowserPreferencesToTabs()
        applyHomepageCustomization()
        updateStartPageDnsChipUi()
        renderHomeShortcuts()
        renderFrequentlyVisited()
        updateHomePasteButtonVisibility()
        FontManager.applyToViewTree(window.decorView, this)
        if (binding.tvHomeProfileGreeting.visibility == View.VISIBLE) {
            binding.tvHomeProfileGreeting.text = resolveStartPageGreetingText(
                binding.tvHomeProfileGreeting,
                activeTab()?.isIncognito == true
            )
        }
        if (binding.homeEditorialHeader.root.visibility == View.VISIBLE) {
            binding.homeEditorialHeader.tvHomeEditorialGreeting.text = resolveStartPageGreetingText(
                binding.homeEditorialHeader.tvHomeEditorialGreeting,
                activeTab()?.isIncognito == true
            )
        }
        if (!shouldFs) {
            scheduleIdleAutoMinimize()
        }
        maybeCheckBatterySaverLiteModePrompt()
    }

    override fun onStart() {
        super.onStart()
        DisplayRefreshHelper.enableMaxRefreshRate(this)
        if (displayRefreshListener == null) {
            displayRefreshListener = DisplayRefreshHelper.registerDisplayListener(this) {
                if (!isFinishing && !isDestroyed) {
                    DisplayRefreshHelper.enableMaxRefreshRate(this)
                }
            }
        }
        if (!powerSaveReceiverRegistered) {
            try {
                ContextCompat.registerReceiver(
                    this,
                    powerSaveReceiver,
                    IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                powerSaveReceiverRegistered = true
            } catch (_: Exception) {
            }
        }
        if (!becomingNoisyReceiverRegistered) {
            try {
                ContextCompat.registerReceiver(
                    this,
                    becomingNoisyReceiver,
                    IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                becomingNoisyReceiverRegistered = true
            } catch (_: Exception) {
            }
        }
    }

    private fun maybeCheckBatterySaverLiteModePrompt() {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        val powerSaveOn = pm.isPowerSaveMode
        if (!powerSaveOn) {
            if (prefs.liteModeBatteryDismissed) {
                prefs.liteModeBatteryDismissed = false
            }
            return
        }
        if (prefs.liteModeEnabled || prefs.liteModeBatteryDismissed) return
        if (isFinishing || isDestroyed || batterySaverLitePromptDialog?.isShowing == true) return

        val dlg = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setMessage(getString(R.string.lite_mode_battery_prompt_message))
            .setPositiveButton(R.string.lite_mode_battery_yes) { _, _ ->
                prefs.liteModeEnabled = true
            }
            .setNegativeButton(R.string.lite_mode_battery_not_now) { _, _ ->
                prefs.liteModeBatteryDismissed = true
            }
            .setOnCancelListener {
                prefs.liteModeBatteryDismissed = true
            }
            .show()
        batterySaverLitePromptDialog = dlg
        FontManager.applyToDialog(dlg, this, "BrowserActivity.BatterySaverLiteDialog")
    }

    private fun clearWindowBrightnessOverride() {
        val lp = window.attributes
        if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = lp
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            DisplayRefreshHelper.enableMaxRefreshRate(this)
            updateHomePasteButtonVisibility()
            if ((isSiteFullscreen && prefs.immersiveMode) || isAppModeFullscreenActive) {
                hideSystemBars()
            } else if (!isFullscreenVideoActive()) {
                setImmersiveSystemBars(false)
            }
        } else {
            clearWindowBrightnessOverride()
        }
    }

    override fun onPause() {
        ScrollService.onScroll = null
        super.onPause()
        MediaDiagnostics.record("lifecycle", "onPause inFs=${isFullscreenVideoActive()}")
        binding.browserBackdropSource.setVideoPlaybackActive(false)
        dismissGroupChipTrashPopup()
        linkContextPopup?.dismiss()
        linkContextPopup = null
        isTabBarDragging = false
        cleanupTabBarDragOverlay()
        if (isTabChipDragging) {
            finishTabChipDrag(commit = false, rawX = 0f, rawY = 0f)
        }
        if (isAddressBarDragging) {
            finishAddressBarDragReposition(commit = false, rawY = 0f)
        }
        cancelIdleAutoMinimize()
        clearWindowBrightnessOverride()
        val profileToFlush = activeProfileId
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { ProfileManager.getCookieManager(profileToFlush).flush() }
        }
    }

    private fun isFullscreenVideoActive(): Boolean {
        return customVideoView != null
    }

    override fun onStop() {
        super.onStop()
        syncWebViewRendererPriorities()
        persistTabsNow()
        DisplayRefreshHelper.unregisterDisplayListener(this, displayRefreshListener)
        displayRefreshListener = null
        if (powerSaveReceiverRegistered) {
            try {
                unregisterReceiver(powerSaveReceiver)
            } catch (_: Exception) {
            }
            powerSaveReceiverRegistered = false
        }
        if (becomingNoisyReceiverRegistered) {
            try {
                unregisterReceiver(becomingNoisyReceiver)
            } catch (_: Exception) {
            }
            becomingNoisyReceiverRegistered = false
        }
        cancelIdleAutoMinimize()
        clearWindowBrightnessOverride()
        MediaDiagnostics.record("lifecycle", "onStop isFinishing=$isFinishing")
        MediaPlaybackCoordinator.setAppForeground(this, false)
        if (isFinishing) {
            activeFileUploadDialog?.dismiss()
            activeFileUploadDialog = null
            deliverFileUploadResult(null)
        }
        val activeTab = activeTab()
        val activeWv = activeTab?.webView
        val bgAllowed = if (::mediaSettings.isInitialized) {
            mediaSettings.isBackgroundPlaybackAllowedForHost(activeTab?.currentHost)
        } else {
            prefs.backgroundAudioEnabled
        }
        if (activeWv != null && !bgAllowed) {
            VideoJsBridge.pauseAll(activeWv, caller = "BrowserActivity.onStop")
        }
    }

    /**
     * M3 — memory pressure management.
     *
     * On pressure levels that may precede process death, the tab session is
     * flushed to disk immediately instead of waiting for the debounce, and
     * regenerable tab-switcher thumbnails for background tabs are dropped.
     * Cookies, history and page state are never touched; renderer memory is
     * reclaimed by the existing renderer-priority policy
     * (see syncWebViewRendererPriorities).
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                persistTabsNow()
                tabs.forEach { tab -> if (tab !== activeTab()) tab.thumbnail = null }
            }
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> persistTabsNow()
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                tabs.forEach { tab -> if (tab !== activeTab()) tab.thumbnail = null }
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        persistTabsNow()
        tabs.forEach { tab -> if (tab !== activeTab()) tab.thumbnail = null }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        DisplayRefreshHelper.enableMaxRefreshRate(this)
        if (pendingVideoExitRestore && newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) {
            finishFullscreenExitUiRestore()
            return
        }
        if (isFullscreenVideoActive()) {
            pendingPostVideoUiRefresh = true
            MediaDiagnostics.record("lifecycle", "onConfigurationChanged deferred_in_video")
            return
        }
        applyVisualTheme()
        applyHomepageCustomization()
        applyToolbarLayout()
        binding.browserFrameWrapper.post {
            updateBottomSheetMetrics()
            if (binding.tabBarDockHandle.visibility == View.VISIBLE) {
                updateTabBarDockHandlePosition(prefs.tabBarDockEdge)
            }
            if (binding.bottomSheetMenuOverlay.visibility == View.VISIBLE) {
                renderBottomSheetMenu()
            }
        }
    }

    private fun flushPendingPostVideoUiRefresh() {
        if (!pendingPostVideoUiRefresh || isFullscreenVideoActive()) return
        pendingPostVideoUiRefresh = false
        applyVisualTheme()
        applyToolbarLayout()
        updateBarVisibilityForActiveTab()
        applyGlassBarSurfaceForActiveTab()
        updateBottomSheetMetrics()
    }

    private fun recordBlockedRequest(tab: BrowserTab? = activeTab()) {
        totalBlockedCount.incrementAndGet()
        tab?.blockedOnPage?.incrementAndGet()
        val isIncognito = tab?.isIncognito == true
        if (!isIncognito) {
            pendingLifetimeBlocked.incrementAndGet()
        }
        if (blockedUiFlushScheduled.compareAndSet(false, true)) {
            mainHandler.postDelayed(flushBlockedStatsRunnable, 400L)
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
                            val t0 = if (DebugPerfMonitor.isEnabled) System.nanoTime() else 0L
                            val reqUrl = request.url?.toString()
                            val isMain = request.isForMainFrame
                            val blocked = AdBlockEngine.shouldBlockRequest(reqUrl, isMain, prefs)
                            if (DebugPerfMonitor.isEnabled) {
                                DebugPerfMonitor.recordSwIntercept(System.nanoTime() - t0, blocked)
                            }
                            if (blocked) {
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
        setImmersiveSystemBars(false)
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

        ViewCompat.setOnApplyWindowInsetsListener(binding.browserFrameWrapper) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val tappable = insets.getInsets(WindowInsetsCompat.Type.tappableElement())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            // Use tappableElement().bottom to distinguish 3-button nav (>0) from gesture/hidden nav (0)
            // so gesture navigationbars() inset never adds a 24-48dp dead gap beneath the dock.
            val systemBottomPad = bars.bottom
            val bottomPad = maxOf(systemBottomPad, ime.bottom)
            val density = resources.displayMetrics.density
            lastInsetTopPx = bars.top
            lastSystemBottomPx = systemBottomPad
            lastTappableBottomPx = tappable.bottom
            sheetBottomInsetPx = if (tappable.bottom > 0) tappable.bottom else (8 * density).toInt()
            lastImeBottomPx = ime.bottom
            if (ime.bottom > 0) {
                cancelIdleAutoMinimize()
            } else if (!isBarHiddenByScroll) {
                scheduleIdleAutoMinimize()
            }
            lastInsetBottomPx = bottomPad
            lastInsetLeftPx = bars.left
            lastInsetRightPx = bars.right
            binding.punchHoleDownloadIndicator.updateCutoutInsets(bars.top, insets.displayCutout)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val rawInsets = insets.toWindowInsets()
                lastCornerTopLeftPx = rawInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
                lastCornerTopRightPx = rawInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0
                lastCornerBottomLeftPx = rawInsets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0
                lastCornerBottomRightPx = rawInsets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0
            } else {
                lastCornerTopLeftPx = 0
                lastCornerTopRightPx = 0
                lastCornerBottomLeftPx = 0
                lastCornerBottomRightPx = 0
            }

            if (isFullscreenVideoActive()) {
                pendingPostVideoUiRefresh = true
                return@setOnApplyWindowInsetsListener insets
            }

            applyToolbarLayout()
            updateBarVisibilityForActiveTab()

            (binding.tabSwipeHud.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                lp.bottomMargin = bottomPad + (72 * density).toInt()
                binding.tabSwipeHud.layoutParams = lp
            }
            binding.tabSwitcherContent.updatePadding(
                left = bars.left + (14 * density).toInt(),
                top = bars.top + (10 * density).toInt(),
                right = bars.right + (14 * density).toInt(),
                bottom = bottomPad + (10 * density).toInt()
            )
            val pad12 = (12 * density).toInt()
            val pad16 = (16 * density).toInt()
            val pad20 = (20 * density).toInt()
            binding.managerOverlay.updatePadding(
                left = bars.left + pad12,
                top = bars.top + pad12,
                right = bars.right + pad12,
                bottom = bottomPad + pad12
            )
            binding.pageSourceOverlay.updatePadding(
                left = bars.left + pad12,
                top = bars.top + pad12,
                right = bars.right + pad12,
                bottom = bottomPad + pad12
            )
            binding.shieldsOverlay.updatePadding(
                left = bars.left + pad16,
                top = bars.top + pad16,
                right = bars.right + pad16,
                bottom = bottomPad + pad16
            )
            binding.customModalOverlay.updatePadding(
                left = bars.left + pad20,
                top = bars.top + pad20,
                right = bars.right + pad20,
                bottom = bottomPad + pad20
            )
            binding.bottomSheetContent.updatePadding(
                left = bars.left + (14 * density).toInt(),
                top = (10 * density).toInt(),
                right = bars.right + (14 * density).toInt(),
                bottom = sheetBottomInsetPx + (12 * density).toInt()
            )
            binding.dnsSheetContent.updatePadding(
                left = bars.left + (18 * density).toInt(),
                top = (14 * density).toInt(),
                right = bars.right + (18 * density).toInt(),
                bottom = maxOf(sheetBottomInsetPx, ime.bottom) + (16 * density).toInt()
            )
            binding.externalRedirectSheetOverlay.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right,
                bottom = maxOf(sheetBottomInsetPx, ime.bottom)
            )
            updateBottomSheetMetrics()
            updatePasswordOverlayPositions()
            insets
        }

        binding.evoToolbarContainer.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (!isFullscreenVideoActive() && (bottom - top) != (oldBottom - oldTop)) {
                updateWebContainerBounds()
                if (binding.groupTabStripBar.visibility == View.VISIBLE) {
                    updateGroupTabStripPosition()
                }
                if (binding.tabBarDockHandle.visibility == View.VISIBLE) {
                    updateTabBarDockHandlePosition(prefs.tabBarDockEdge)
                }
            }
            if ((right - left) != (oldRight - oldLeft) || top != oldTop || bottom != oldBottom) {
                addressBarMorphController.invalidateCache()
                addressBarMorphController.refreshLayoutIfSettled()
            }
        }

        if (isSiteFullscreen && prefs.immersiveMode) {
            hideSystemBars()
        }
    }

    private fun maximizedBarEnvelopeHeightPx(layoutMode: PrefsManager.BrowserBarLayout): Int {
        val density = resources.displayMetrics.density
        // M38: bottom-position bar honors its own size slider; top/compact follow the address bar.
        val maxPillH = if (layoutMode == PrefsManager.BrowserBarLayout.BOTTOM) {
            (prefs.bottomBarHeightDp * density).roundToInt()
        } else {
            AddressBarMorphController.maximizedHeightPx(density)
        }
        val isDock = prefs.barStyle == PrefsManager.BarStyle.DOCK
        val dockPad = if (isDock) (3f * density).roundToInt() else 0
        val navGap = if (isDock) (6f * density).roundToInt() else (8f * density).roundToInt()
        val dockInset = if (!isDock) {
            0
        } else if (layoutMode == PrefsManager.BrowserBarLayout.TOP) {
            lastInsetTopPx
        } else if (lastImeBottomPx > 0) {
            0
        } else {
            lastInsetBottomPx
        }
        return when (layoutMode) {
            PrefsManager.BrowserBarLayout.TOP -> maxPillH + dockPad * 2 + dockInset
            PrefsManager.BrowserBarLayout.COMPACT -> maxPillH + dockPad * 2 + dockInset
            PrefsManager.BrowserBarLayout.BOTTOM -> (maxPillH * 2) + navGap + dockPad * 2 + dockInset
        }
    }

    private fun topMaximizedBarHeightPx(): Int =
        maximizedBarEnvelopeHeightPx(PrefsManager.BrowserBarLayout.TOP)

    private fun measuredBarHeightPx(layoutMode: PrefsManager.BrowserBarLayout): Int =
        maximizedBarEnvelopeHeightPx(layoutMode)

    private fun visibleToolbarHeightPx(layoutMode: PrefsManager.BrowserBarLayout): Int {
        return if (layoutMode == PrefsManager.BrowserBarLayout.BOTTOM && shouldHideOmniboxPillOnStartPage()) {
            measuredBarHeightPx(PrefsManager.BrowserBarLayout.COMPACT)
        } else {
            measuredBarHeightPx(layoutMode)
        }
    }

    private fun effectiveToolbarLayoutMode(): PrefsManager.BrowserBarLayout {
        val pref = prefs.browserBarLayout
        return if (pref == PrefsManager.BrowserBarLayout.TOP && shouldHideOmniboxPillOnStartPage()) {
            PrefsManager.BrowserBarLayout.COMPACT
        } else {
            pref
        }
    }

    private fun isHomepageTabBarInline(
        @Suppress("UNUSED_PARAMETER") placement: PrefsManager.TabBarPlacement = prefs.tabBarPlacement
    ): Boolean = false

    private fun canAutoHideActiveTab(): Boolean {
        if (!prefs.scrollMinimizeToolbar) return false
        val tab = activeTab() ?: return false
        if (tab.isHome || isAppModeFullscreenActive || isFullscreenVideoActive()) return false
        if (activePermissionPromptCount > 0) return false
        if (lastImeBottomPx > 0) return false
        if (binding.etBrowserUrl.hasFocus()) return false
        if (binding.bottomSheetMenuOverlay.visibility == View.VISIBLE) return false
        if (binding.toolsFolderOverlay.visibility == View.VISIBLE) return false
        if (binding.dnsSheetOverlay.visibility == View.VISIBLE) return false
        if (profileSheetBinding?.root?.visibility == View.VISIBLE) return false
        if (binding.blurFindInPageBar.visibility == View.VISIBLE) return false
        if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) return false
        if (binding.customModalOverlay.visibility == View.VISIBLE) return false
        if (binding.shieldsOverlay.visibility == View.VISIBLE) return false
        if (binding.managerOverlay.visibility == View.VISIBLE) return false
        if (binding.pageSourceOverlay.visibility == View.VISIBLE) return false
        if (binding.externalRedirectSheetOverlay.visibility == View.VISIBLE) return false
        if (isAddressBarDragging || isTabBarDragging || isTabChipDragging) return false
        return true
    }

    private fun canAutoHideIdleToolbar(): Boolean {
        if (isFullscreenVideoActive()) return false
        if (isOmniboxEditing || isToolbarOrSheetTouchActive) return false
        if (binding.toolsFolderOverlay.visibility == View.VISIBLE) return false
        if (binding.dnsSheetOverlay.visibility == View.VISIBLE) return false
        if (profileSheetBinding?.root?.visibility == View.VISIBLE) return false
        if (binding.externalRedirectSheetOverlay.visibility == View.VISIBLE) return false
        if (binding.blurSuggestionsCard.visibility == View.VISIBLE) return false
        if (isSiteFullscreen && isImmersiveBarExplicitlyExpanded) {
            val tab = activeTab() ?: return false
            return !tab.isHome && !isFullscreenVideoActive() && lastImeBottomPx == 0 && !binding.etBrowserUrl.hasFocus()
        }
        if (!prefs.autoMinimizeToolbarIdle) return false
        return canAutoHideActiveTab()
    }

    private fun cancelIdleAutoMinimize() {
        mainHandler.removeCallbacks(idleAutoMinimizeRunnable)
    }

    private fun scheduleIdleAutoMinimize() {
        cancelIdleAutoMinimize()
        if (isFinishing || isDestroyed || isFullscreenVideoActive()) return
        val shouldScheduleForFullscreen = isSiteFullscreen && isImmersiveBarExplicitlyExpanded
        if ((!shouldScheduleForFullscreen && isBarHiddenByScroll) || !canAutoHideIdleToolbar()) return
        mainHandler.postDelayed(idleAutoMinimizeRunnable, 4000L)
    }

    private fun isTouchInsideView(view: View?, rawX: Float, rawY: Float): Boolean {
        if (view == null || view.visibility != View.VISIBLE || view.width <= 0 || view.height <= 0) {
            return false
        }
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val x = loc[0].toFloat()
        val y = loc[1].toFloat()
        return rawX >= x && rawX <= x + view.width && rawY >= y && rawY <= y + view.height
    }

    private fun isTouchOnToolbarOrSheet(rawX: Float, rawY: Float): Boolean {
        return isTouchInsideView(binding.blurFlushBarSurface, rawX, rawY) ||
            isTouchInsideView(binding.groupTabStripBar, rawX, rawY) ||
            isTouchInsideView(binding.bottomSheetMenuOverlay, rawX, rawY) ||
            isTouchInsideView(binding.toolsFolderOverlay, rawX, rawY) ||
            isTouchInsideView(binding.dnsSheetOverlay, rawX, rawY) ||
            (profileSheetBinding?.root?.let { isTouchInsideView(it, rawX, rawY) } == true) ||
            isTouchInsideView(binding.externalRedirectSheetOverlay, rawX, rawY) ||
            isTouchInsideView(binding.shieldsOverlay, rawX, rawY) ||
            isTouchInsideView(binding.managerOverlay, rawX, rawY) ||
            isTouchInsideView(binding.customModalOverlay, rawX, rawY) ||
            isTouchInsideView(binding.tabSwitcherOverlay, rawX, rawY) ||
            isTouchInsideView(binding.undoCloseTabBanner, rawX, rawY) ||
            isTouchInsideView(binding.blurFindInPageBar, rawX, rawY) ||
            isTouchInsideView(binding.blurSuggestionsCard, rawX, rawY)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::webSelectionBubbleController.isInitialized) {
            webSelectionBubbleController.onHostTouchEvent(ev)
        }
        if (isTabChipDragging) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    updateTabChipDragPosition(ev.rawX, ev.rawY)
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    finishTabChipDrag(commit = true, rawX = ev.rawX, rawY = ev.rawY)
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    finishTabChipDrag(commit = false, rawX = ev.rawX, rawY = ev.rawY)
                    return true
                }
            }
        }
        if (isTabBarDragging) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    updateTabBarDragPosition(ev.rawX, ev.rawY)
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    finishTabBarDragReposition(binding.groupTabStripBar, commit = true, rawX = ev.rawX, rawY = ev.rawY)
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    finishTabBarDragReposition(binding.groupTabStripBar, commit = false, rawX = ev.rawX, rawY = ev.rawY)
                    return true
                }
            }
        }
        if (isAddressBarDragging) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    updateAddressBarDragPosition(ev.rawY)
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    finishAddressBarDragReposition(commit = true, rawY = ev.rawY)
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    finishAddressBarDragReposition(commit = false, rawY = ev.rawY)
                    return true
                }
            }
        }
        val rawX = ev.rawX
        val rawY = ev.rawY
        if (isTouchOnToolbarOrSheet(rawX, rawY)) {
            siteFullscreenOutsideTouchCandidate = false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    isToolbarOrSheetTouchActive = true
                    cancelIdleAutoMinimize()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isToolbarOrSheetTouchActive = false
                    scheduleIdleAutoMinimize()
                }
            }
        } else {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isToolbarOrSheetTouchActive = false
                    siteFullscreenOutsideDownX = rawX
                    siteFullscreenOutsideDownY = rawY
                    siteFullscreenOutsideTouchCandidate = isSiteFullscreen &&
                        isImmersiveBarExplicitlyExpanded &&
                        !isOmniboxEditing &&
                        !binding.etBrowserUrl.hasFocus()
                    if (!isBarHiddenByScroll) {
                        scheduleIdleAutoMinimize()
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (siteFullscreenOutsideTouchCandidate) {
                        val touchSlop = android.view.ViewConfiguration.get(this).scaledTouchSlop.toFloat()
                        if (kotlin.math.hypot(
                                (rawX - siteFullscreenOutsideDownX).toDouble(),
                                (rawY - siteFullscreenOutsideDownY).toDouble()
                            ) > touchSlop
                        ) {
                            siteFullscreenOutsideTouchCandidate = false
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    isToolbarOrSheetTouchActive = false
                    val wasTapOutsideInFullscreen = siteFullscreenOutsideTouchCandidate
                    siteFullscreenOutsideTouchCandidate = false
                    if (wasTapOutsideInFullscreen &&
                        isSiteFullscreen &&
                        isImmersiveBarExplicitlyExpanded &&
                        !isOmniboxEditing &&
                        !binding.etBrowserUrl.hasFocus()
                    ) {
                        collapseSiteFullscreenBar(animated = true)
                    } else if (!isBarHiddenByScroll) {
                        scheduleIdleAutoMinimize()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    isToolbarOrSheetTouchActive = false
                    siteFullscreenOutsideTouchCandidate = false
                    if (!isBarHiddenByScroll) {
                        scheduleIdleAutoMinimize()
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun canAutoHideAppModeBar(): Boolean {
        if (prefs.scrollToolbarMode == PrefsManager.ScrollToolbarMode.OFF) return false
        val tab = activeTab() ?: return false
        if (tab.isHome || tab.hasSecurityError || isFullscreenVideoActive()) return false
        if (activePermissionPromptCount > 0) return false
        if (lastImeBottomPx > 0 || binding.etBrowserUrl.hasFocus()) return false
        if (binding.customModalOverlay.visibility == View.VISIBLE) return false
        if (binding.shieldsOverlay.visibility == View.VISIBLE) return false
        if (binding.managerOverlay.visibility == View.VISIBLE) return false
        if (binding.pageSourceOverlay.visibility == View.VISIBLE) return false
        if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) return false
        if (binding.bottomSheetMenuOverlay.visibility == View.VISIBLE) return false
        if (binding.blurFindInPageBar.visibility == View.VISIBLE) return false
        return prefs.isAutoFullscreenAllowedUrl(tab.webView?.url ?: tab.savedUrl)
    }

    private fun evaluateAppModeForTab(
        tab: BrowserTab,
        url: String?,
        isFirstStartOfLoad: Boolean
    ) {
        tab.lastAppModeRule = null
        if (tab == activeTab()) {
            val wasActive = isAppModeFullscreenActive
            mainHandler.removeCallbacks(appModeHideRunnable)
            isAppModeFullscreenActive = false
            isAppModeBarTemporarilyRevealed = false
            if (wasActive && !(isSiteFullscreen && prefs.immersiveMode) && customVideoView == null) {
                setImmersiveSystemBars(false)
            }
            updateBarVisibilityForActiveTab()
        }
    }

    private fun revealAppModeBarTemporarily(durationMs: Long = 3500L) {
        mainHandler.removeCallbacks(appModeHideRunnable)
        isAppModeBarTemporarilyRevealed = true
        isBarHiddenByScroll = false
        updateBarVisibilityForActiveTab()
        mainHandler.postDelayed(appModeHideRunnable, durationMs)
    }

    private fun updateMiniPillContent() {
        val tab = activeTab()
        val url = tab?.webView?.url
        val hostLabel = tab?.currentHost?.removePrefix("www.")?.takeIf { it.isNotBlank() }
            ?: formatAddressDisplay(url, false).ifBlank { "evo" }
        binding.tvMiniDomain.text = hostLabel
        val dark = isDarkUi()
        val miniDomainColor = if (EvoThemeTokens.isLiquidGlassSearchBar(prefs)) {
            activeAccentColor()
        } else {
            if (dark) Color.WHITE else Color.parseColor("#111114")
        }
        binding.tvMiniDomain.setTextColor(miniDomainColor)
        val stateColor = shieldStateColor(currentShieldState(tab?.currentHost))
        binding.ivMiniShield.setColorFilter(stateColor)
    }

    private fun updateEdgeHandleVisibility() {
        if (isFullscreenVideoActive()) {
            binding.btnMiniToolbarPill.animate().cancel()
            binding.btnMiniToolbarPill.visibility = View.GONE
            binding.btnBarEdgeHandle.visibility = View.GONE
            return
        }
        val tab = activeTab()
        val scrollMode = prefs.scrollToolbarMode
        val immersiveLockedMini = (isImmersiveFullscreenLocked || isSiteFullscreen) &&
            !isImmersiveBarExplicitlyExpanded &&
            tab != null &&
            !tab.isHome &&
            customVideoView == null &&
            lastImeBottomPx == 0
        val canShowMiniOrHandle = tab != null &&
            !tab.isHome &&
            customVideoView == null &&
            lastImeBottomPx == 0 &&
            scrollMode != PrefsManager.ScrollToolbarMode.OFF

        val showAppModeCollapsed = canShowMiniOrHandle &&
            isAppModeFullscreenActive &&
            !isAppModeBarTemporarilyRevealed &&
            canAutoHideAppModeBar()

        val showScrollHidden = canShowMiniOrHandle &&
            !isAppModeFullscreenActive &&
            isBarHiddenByScroll

        val isCollapsed = immersiveLockedMini || showAppModeCollapsed || showScrollHidden
        val showMiniPill = immersiveLockedMini || (isCollapsed && scrollMode == PrefsManager.ScrollToolbarMode.MINIMIZE)
        val showHandle = !immersiveLockedMini && isCollapsed && scrollMode == PrefsManager.ScrollToolbarMode.HIDE

        binding.btnMiniToolbarPill.animate().cancel()
        binding.btnMiniToolbarPill.visibility = View.GONE

        if (showMiniPill) {
            if (binding.evoToolbarContainer.visibility != View.VISIBLE &&
                binding.bottomSheetMenuOverlay.visibility != View.VISIBLE
            ) {
                binding.evoToolbarContainer.visibility = View.VISIBLE
            }
            binding.evoToolbarContainer.translationY = 0f
            binding.evoToolbarContainer.alpha = 1f
            addressBarMorphController.setExpanded(false, animated = true)
        } else if (!showHandle) {
            addressBarMorphController.setExpanded(true, animated = false)
        }

        binding.btnBarEdgeHandle.visibility = if (showHandle) View.VISIBLE else View.GONE
        if (showHandle) {
            binding.btnBarEdgeHandle.bringToFront()
        }
    }

    private fun restoreToolbar(animated: Boolean = true) {
        if (isFullscreenVideoActive()) return
        if (isImmersiveFullscreenLocked || isSiteFullscreen) {
            isImmersiveBarExplicitlyExpanded = true
            isBarHiddenByScroll = false
            addressBarMorphController.setExpanded(expanded = true, animated = animated)
            updateWebContainerBounds()
            scheduleIdleAutoMinimize()
            return
        }
        if (isAppModeFullscreenActive) {
            revealAppModeBarTemporarily(3500L)
        } else {
            setBarHiddenByScroll(hidden = false, animate = animated)
        }
        exitOmniboxEditState(clearFocus = true)
        binding.etBrowserUrl.clearFocus()
        hideKeyboard()
        scheduleIdleAutoMinimize()
    }

    private fun collapseSiteFullscreenBar(animated: Boolean = true) {
        if (!isSiteFullscreen || isFullscreenVideoActive()) return
        cancelIdleAutoMinimize()
        isImmersiveBarExplicitlyExpanded = false
        val tab = activeTab()
        if (tab != null && !tab.isHome && !isOmniboxEditing && !binding.etBrowserUrl.hasFocus()) {
            isBarHiddenByScroll = true
            addressBarMorphController.setExpanded(expanded = false, animated = animated)
        }
        updateBarVisibilityForActiveTab()
    }

    private fun syncImmersiveScrollLockState(enabled: Boolean, animated: Boolean = true) {
        isSiteFullscreen = enabled
        isImmersiveFullscreenLocked = enabled
        addressBarMorphController.setFullscreenMode(enabled, animated = animated)
        resetScrollMorphSequence()
        if (enabled) {
            isImmersiveBarExplicitlyExpanded = false
            val tab = activeTab()
            if (tab != null && !tab.isHome && !isOmniboxEditing && !binding.etBrowserUrl.hasFocus()) {
                isBarHiddenByScroll = true
                cancelIdleAutoMinimize()
                addressBarMorphController.setExpanded(expanded = false, animated = animated)
            }
        } else {
            isImmersiveBarExplicitlyExpanded = false
            isBarHiddenByScroll = false
            addressBarMorphController.setExpanded(expanded = true, animated = animated)
            scheduleIdleAutoMinimize()
        }
        updateBarVisibilityForActiveTab()
    }

    private fun resetScrollMorphSequence() {
        scrollAccumulatedDy = 0
        consecutiveScrollDir = 0
        consecutiveScrollCount = 0
        lastScrollStrokeTimeMs = 0L
    }

    private fun isGroupTabStripAttachedToToolbarEdge(
        placement: PrefsManager.TabBarPlacement = prefs.tabBarPlacement
    ): Boolean {
        val layoutMode = effectiveToolbarLayoutMode()
        return (placement == PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL &&
            layoutMode != PrefsManager.BrowserBarLayout.TOP) ||
            (placement == PrefsManager.TabBarPlacement.TOP_HORIZONTAL &&
                layoutMode == PrefsManager.BrowserBarLayout.TOP)
    }

    private fun handleScrollDirectionInput(dyPx: Int, isAtTop: Boolean, allowHide: Boolean) {
        // Strict scroll freeze while Tools Menu Fullscreen is active: scrolling must NEVER expand or animate the bar.
        if (isImmersiveFullscreenLocked || isSiteFullscreen || isFullscreenVideoActive()) {
            resetScrollMorphSequence()
            return
        }
        if (!canAutoHideActiveTab()) return
        if (!isBarHiddenByScroll) {
            scheduleIdleAutoMinimize()
        }
        val isMorphing = addressBarMorphController.isAnimating || isAddressBarDragging
        if (isMorphing) {
            // Ignore WebView scroll noise during active morphing while still permitting a clean
            // opposite-direction reversal to retarget the persistent morph animator.
            val collapsing = !addressBarMorphController.isTargetExpanded
            if ((collapsing && dyPx >= 0) || (!collapsing && dyPx <= 0)) {
                return
            }
        }
        val now = SystemClock.uptimeMillis()
        if (now < suppressScrollEventsUntilMs) return

        if (isAtTop && isBarHiddenByScroll && dyPx <= 0) {
            resetScrollMorphSequence()
            setBarHiddenByScroll(hidden = false, animate = true)
            return
        }
        if (dyPx == 0) return

        val density = resources.displayMetrics.density
        val collapseTriggerPx = (30 * density).toInt()
        val expandTriggerPx = (20 * density).toInt()

        if ((dyPx > 0 && scrollAccumulatedDy < 0) || (dyPx < 0 && scrollAccumulatedDy > 0)) {
            scrollAccumulatedDy = 0
        }
        scrollAccumulatedDy += dyPx

        val dir = when {
            scrollAccumulatedDy >= collapseTriggerPx -> 1
            scrollAccumulatedDy <= -expandTriggerPx -> -1
            else -> return
        }
        scrollAccumulatedDy = 0

        if (dir > 0) {
            if (isAtTop || !allowHide || isBarHiddenByScroll) {
                if (isAtTop) resetScrollMorphSequence()
                return
            }
            setBarHiddenByScroll(hidden = true, animate = true)
        } else {
            if (!isBarHiddenByScroll) {
                resetScrollMorphSequence()
                return
            }
            setBarHiddenByScroll(hidden = false, animate = true)
        }
    }

    private fun setBarHiddenByScroll(hidden: Boolean, animate: Boolean = true) {
        if (isFullscreenVideoActive()) return
        if ((isImmersiveFullscreenLocked || isSiteFullscreen) &&
            !hidden &&
            !isImmersiveBarExplicitlyExpanded &&
            activeTab()?.isHome == false &&
            !isOmniboxEditing &&
            !binding.etBrowserUrl.hasFocus()
        ) {
            return
        }
        if (hidden && !(isImmersiveFullscreenLocked || isSiteFullscreen) && !canAutoHideActiveTab()) return
        val scrollMode = prefs.scrollToolbarMode
        if (scrollMode == PrefsManager.ScrollToolbarMode.MINIMIZE) {
            if (isBarHiddenByScroll == hidden &&
                binding.evoToolbarContainer.visibility == View.VISIBLE &&
                addressBarMorphController.isTargetExpanded == !hidden &&
                ((hidden && (addressBarMorphController.isMinimized || addressBarMorphController.isAnimating)) ||
                    (!hidden && (addressBarMorphController.isExpanded || addressBarMorphController.isAnimating)))
            ) {
                return
            }
            isBarHiddenByScroll = hidden
            if (DebugPerfMonitor.isEnabled) {
                DebugPerfMonitor.barHiddenHint = hidden ||
                    (isAppModeFullscreenActive && canAutoHideAppModeBar() && !isAppModeBarTemporarilyRevealed)
            }
            resetScrollMorphSequence()
            binding.evoToolbarContainer.animate().cancel()
            binding.btnBarEdgeHandle.visibility = View.GONE
            binding.btnMiniToolbarPill.animate().cancel()
            binding.btnMiniToolbarPill.visibility = View.GONE
            if (binding.bottomSheetMenuOverlay.visibility != View.VISIBLE) {
                binding.evoToolbarContainer.visibility = View.VISIBLE
            }
            binding.evoToolbarContainer.translationY = 0f
            binding.evoToolbarContainer.scaleX = 1f
            binding.evoToolbarContainer.scaleY = 1f
            binding.evoToolbarContainer.alpha = 1f
            suppressScrollEventsUntilMs = 0L
            if (!animate) {
                addressBarMorphController.setExpanded(expanded = !hidden, animated = false)
                renderGroupTabStrip()
                updateGroupTabStripPosition()
            } else {
                addressBarMorphController.setExpanded(expanded = !hidden, animated = true)
                renderGroupTabStrip()
                updateGroupTabStripPosition()
            }
            if (hidden) {
                cancelIdleAutoMinimize()
            } else {
                scheduleIdleAutoMinimize()
            }
            return
        }

        if (isBarHiddenByScroll == hidden &&
            ((hidden && binding.evoToolbarContainer.visibility != View.VISIBLE) ||
                (!hidden && binding.evoToolbarContainer.visibility == View.VISIBLE &&
                    binding.evoToolbarContainer.translationY == 0f &&
                    binding.evoToolbarContainer.alpha >= 0.99f))
        ) {
            updateEdgeHandleVisibility()
            return
        }
        isBarHiddenByScroll = hidden
        if (DebugPerfMonitor.isEnabled) {
            DebugPerfMonitor.barHiddenHint = hidden || (isAppModeFullscreenActive && canAutoHideAppModeBar() && !isAppModeBarTemporarilyRevealed)
        }
        resetScrollMorphSequence()
        val gen = ++barAnimGeneration
        val density = resources.displayMetrics.density
        val layoutMode = effectiveToolbarLayoutMode()
        val offscreenY = if (layoutMode == PrefsManager.BrowserBarLayout.TOP) {
            -(measuredBarHeightPx(layoutMode) + lastInsetTopPx + (24 * density))
        } else {
            measuredBarHeightPx(layoutMode) + lastSystemBottomPx + (24 * density)
        }

        binding.evoToolbarContainer.animate().cancel()
        addressBarMorphController.setExpanded(expanded = true, animated = false)

        if (hidden) {
            cancelIdleAutoMinimize()
            if (!animate) {
                binding.evoToolbarContainer.translationY = offscreenY
                binding.evoToolbarContainer.alpha = 0f
                binding.evoToolbarContainer.visibility = View.GONE
                suppressScrollEventsUntilMs = SystemClock.uptimeMillis() + 260L
                updateWebContainerBounds()
                updateGroupTabStripPosition()
                updateEdgeHandleVisibility()
            } else {
                updateGroupTabStripPosition()
                binding.evoToolbarContainer.visibility = View.VISIBLE
                binding.evoToolbarContainer.animate()
                    .translationY(offscreenY)
                    .alpha(0f)
                    .setDuration(200L)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction {
                        if (gen != barAnimGeneration) return@withEndAction
                        binding.evoToolbarContainer.visibility = View.GONE
                        suppressScrollEventsUntilMs = SystemClock.uptimeMillis() + 260L
                        updateWebContainerBounds()
                        updateGroupTabStripPosition()
                        updateEdgeHandleVisibility()
                    }
                    .start()
            }
        } else {
            binding.btnBarEdgeHandle.visibility = View.GONE
            binding.btnMiniToolbarPill.animate().cancel()
            binding.btnMiniToolbarPill.visibility = View.GONE
            binding.evoToolbarContainer.visibility = View.VISIBLE
            if (!animate) {
                binding.evoToolbarContainer.translationY = 0f
                binding.evoToolbarContainer.scaleX = 1f
                binding.evoToolbarContainer.scaleY = 1f
                binding.evoToolbarContainer.alpha = 1f
                suppressScrollEventsUntilMs = SystemClock.uptimeMillis() + 260L
                updateWebContainerBounds()
                updateGroupTabStripPosition()
            } else {
                updateGroupTabStripPosition()
                if (binding.evoToolbarContainer.translationY == 0f) {
                    binding.evoToolbarContainer.translationY = offscreenY
                }
                if (binding.evoToolbarContainer.alpha >= 0.99f) {
                    binding.evoToolbarContainer.alpha = 0f
                }
                binding.evoToolbarContainer.scaleX = 0.94f
                binding.evoToolbarContainer.scaleY = 0.96f
                binding.evoToolbarContainer.animate()
                    .translationY(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(220L)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction {
                        if (gen != barAnimGeneration) return@withEndAction
                        suppressScrollEventsUntilMs = SystemClock.uptimeMillis() + 260L
                        updateWebContainerBounds()
                        updateGroupTabStripPosition()
                    }
                    .start()
            }
        }
    }

    private fun shouldHideBarForIme(): Boolean {
        if (lastImeBottomPx <= 0) return false
        if (binding.etBrowserUrl.hasFocus()) return false
        return effectiveToolbarLayoutMode() != PrefsManager.BrowserBarLayout.TOP || binding.etHomeUrl.hasFocus()
    }

    private fun horizontalCornerInsetPx(radiusPx: Int, verticalOffsetPx: Int): Int {
        if (radiusPx <= 0 || verticalOffsetPx >= radiusPx) return 0
        val dy = (radiusPx - verticalOffsetPx).toDouble()
        val r = radiusPx.toDouble()
        val dx = kotlin.math.ceil(r - kotlin.math.sqrt((r * r - dy * dy).coerceAtLeast(0.0))).toInt()
        val maxSafe = (36 * resources.displayMetrics.density).toInt()
        return dx.coerceIn(0, maxSafe)
    }

    private fun shouldUseUnifiedDockBarSurface(): Boolean {
        return prefs.barStyle == PrefsManager.BarStyle.DOCK
    }

    private fun barVerticalGapPx(layoutMode: PrefsManager.BrowserBarLayout): Int {
        val density = resources.displayMetrics.density
        return when (prefs.barStyle) {
            PrefsManager.BarStyle.DOCK -> 0
            PrefsManager.BarStyle.FLOATING -> if (layoutMode == PrefsManager.BrowserBarLayout.TOP) {
                (8f * density).roundToInt()
            } else {
                (12f * density).roundToInt()
            }
        }
    }

    private fun bottomToolbarGapPx(): Int {
        val density = resources.displayMetrics.density
        val floatingBottomGapPx = (12f * density).roundToInt()
        return when (prefs.barStyle) {
            // In DOCK mode: attach flush to bottom screen edge (0dp margin; system nav inset is padded inside).
            PrefsManager.BarStyle.DOCK -> if (lastImeBottomPx > 0) lastImeBottomPx else 0
            // In FLOATING mode: elevated 12dp baseline above system navigation bar / IME insets.
            PrefsManager.BarStyle.FLOATING -> when {
                lastImeBottomPx > 0 -> lastImeBottomPx + floatingBottomGapPx
                lastTappableBottomPx > 0 -> lastTappableBottomPx + floatingBottomGapPx
                lastSystemBottomPx > 0 -> lastSystemBottomPx + floatingBottomGapPx
                else -> floatingBottomGapPx
            }
        }
    }

    private fun updateWebContainerBounds() {
        val topInset = lastInsetTopPx
        val imeBottom = lastImeBottomPx
        val layoutMode = effectiveToolbarLayoutMode()
        val barVisible = binding.evoToolbarContainer.visibility != View.GONE
        val edgeMargin = barVerticalGapPx(layoutMode)
        val isHome = activeTab()?.isHome == true

        val topPad = when {
            isHome -> 0
            isSiteFullscreen -> if (prefs.immersiveMode) 0 else topInset
            layoutMode == PrefsManager.BrowserBarLayout.TOP && barVisible -> {
                val barHeight = measuredBarHeightPx(layoutMode)
                if (prefs.barStyle == PrefsManager.BarStyle.DOCK) {
                    barHeight
                } else {
                    topInset + barHeight + edgeMargin
                }
            }
            else -> topInset
        }

        // Extend WebView edge-to-edge to the bottom of the display in both DOCK and FLOATING modes
        // (only reserving IME height when the keyboard is open) so no dead black void leaks beneath the bar.
        binding.browserRoot.updatePadding(top = topPad, bottom = imeBottom)
    }

    private fun applySwapTabsAndMenuOrder(swapped: Boolean) {
        val density = resources.displayMetrics.density
        val outerMarginPx = (4f * density).roundToInt()

        // 1. Unified capsule clusters
        val leftCluster = binding.unifiedCapsuleContent.unifiedLeftCluster
        val rightCluster = binding.unifiedCapsuleContent.unifiedRightCluster
        val tabsBtn = binding.unifiedCapsuleContent.btnCapsuleTabs
        val menuBtn = binding.unifiedCapsuleContent.btnCapsuleMenu
        val tabsCircle = binding.unifiedCapsuleContent.capsuleTabsCircleBg
        val menuCircle = binding.unifiedCapsuleContent.capsuleMenuCircleBg

        val desiredLeftOuter = if (swapped) menuBtn else tabsBtn
        val desiredRightOuter = if (swapped) tabsBtn else menuBtn
        if (leftCluster.getChildAt(0) !== desiredLeftOuter ||
            rightCluster.getChildAt(rightCluster.childCount - 1) !== desiredRightOuter
        ) {
            (tabsBtn.parent as? ViewGroup)?.removeView(tabsBtn)
            (menuBtn.parent as? ViewGroup)?.removeView(menuBtn)
            leftCluster.addView(desiredLeftOuter, 0)
            rightCluster.addView(desiredRightOuter)
        }

        val leftCircle = if (swapped) menuCircle else tabsCircle
        val rightCircle = if (swapped) tabsCircle else menuCircle
        (leftCircle.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            lp.marginStart = outerMarginPx
            lp.marginEnd = 0
            leftCircle.layoutParams = lp
        }
        (rightCircle.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.gravity = Gravity.END or Gravity.CENTER_VERTICAL
            lp.marginStart = 0
            lp.marginEnd = outerMarginPx
            rightCircle.layoutParams = lp
        }

        // 2. Separate side pills (Start Page / fallback)
        val chrome = binding.evoBottomChrome
        val desiredChromeStart = if (swapped) binding.blurMenuPill else binding.blurTabsPill
        val desiredChromeEnd = if (swapped) binding.blurTabsPill else binding.blurMenuPill
        if (chrome.getChildAt(0) !== desiredChromeStart) {
            chrome.removeView(binding.blurTabsPill)
            chrome.removeView(binding.blurMenuPill)
            chrome.addView(desiredChromeStart, 0)
            chrome.addView(desiredChromeEnd)
        }

        // 3. Expanded bottom nav row
        val navRow = binding.expandedNavRowContent
        val desiredNavStart: View = if (swapped) binding.btnNavBarMenu else binding.btnNavBarTabs
        val desiredNavEnd: View = if (swapped) binding.btnNavBarTabs else binding.btnNavBarMenu
        if (navRow.getChildAt(0) !== desiredNavStart) {
            navRow.removeView(binding.btnNavBarTabs)
            navRow.removeView(binding.btnNavBarMenu)
            navRow.addView(desiredNavStart, 0)
            navRow.addView(desiredNavEnd)
        }
    }

    private fun applyToolbarLabels() {
        val show = false
        val vis = if (show) View.VISIBLE else View.GONE
        val density = resources.displayMetrics.density

        binding.tvCompactTabsLabel.visibility = vis
        binding.tvCompactMenuLabel.visibility = vis
        binding.tvNavBarTabsLabel.visibility = vis
        binding.tvNavBarForwardLabel.visibility = vis
        binding.tvNavBarHomeLabel.visibility = vis
        binding.tvNavBarMenuLabel.visibility = vis

        val sidePadH = if (show) (12f * density).roundToInt() else 0
        binding.btnCompactTabs.setPadding(sidePadH, 0, sidePadH, 0)
        binding.btnBrowserMenu.setPadding(sidePadH, 0, sidePadH, 0)

        val uc = binding.unifiedCapsuleContent
        uc.tvCapsuleTabsLabel.visibility = vis
        uc.tvCapsuleShareLabel.visibility = vis
        uc.tvCapsuleReloadLabel.visibility = vis
        uc.tvCapsuleMenuLabel.visibility = vis

        val tbScale = prefs.toolbarButtonDp / 33.6f
        val circleSize = (33.6f * density * tbScale).roundToInt().coerceAtLeast(1)
        val circleCompactH = if (show) (27.3f * density * tbScale).roundToInt().coerceAtLeast(1) else circleSize
        listOf(
            uc.capsuleTabsCircleBg,
            uc.capsuleShareCircleBg,
            uc.capsuleReloadCircleBg,
            uc.capsuleMenuCircleBg
        ).forEach { circleBg ->
            circleBg.layoutParams?.let { lp ->
                if (lp.width != circleSize || lp.height != circleCompactH) {
                    lp.width = circleSize
                    lp.height = circleCompactH
                    circleBg.layoutParams = lp
                }
            }
        }

        val minTapW = if (show) (44f * density).roundToInt() else 0
        val edgePad = if (show) (4f * density).roundToInt() else 0
        val btnTargets = listOf(
            uc.btnCapsuleTabs to (37.8f * density * tbScale).roundToInt().coerceAtLeast(1),
            uc.btnCapsuleShare to (35.7f * density * tbScale).roundToInt().coerceAtLeast(1),
            uc.btnCapsuleReload to (35.7f * density * tbScale).roundToInt().coerceAtLeast(1),
            uc.btnCapsuleMenu to (37.8f * density * tbScale).roundToInt().coerceAtLeast(1)
        )
        btnTargets.forEach { (btn, defaultW) ->
            btn.minimumWidth = minTapW
            btn.setPadding(edgePad, 0, edgePad, 0)
            btn.layoutParams?.let { lp ->
                val targetW = if (show) ViewGroup.LayoutParams.WRAP_CONTENT else defaultW
                if (lp.width != targetW) {
                    lp.width = targetW
                    btn.layoutParams = lp
                }
            }
        }
    }

    /** M25: scale the bar's inner elements with the configured bar height (edge-aware pivots). */
    private fun applyAddressBarContentScale(scale: Float) {
        fun fit(v: View, edge: Char) {
            v.scaleX = scale
            v.scaleY = scale
            v.post {
                v.pivotX = when (edge) {
                    'L' -> 0f
                    'R' -> v.width.toFloat()
                    else -> v.width * 0.5f
                }
                v.pivotY = v.height * 0.5f
            }
        }
        fit(binding.unifiedCapsuleContent.unifiedLeftCluster, 'L')
        fit(binding.unifiedCapsuleContent.unifiedDomainGroup, 'C')
        fit(binding.unifiedCapsuleContent.unifiedRightCluster, 'R')
        fit(binding.omniboxLeftGroup, 'L')
        fit(binding.omniboxRightGroup, 'R')
        fit(binding.tvBrowserUrlDisplay, 'C')
        fit(binding.etBrowserUrl, 'C')
        fit(binding.btnCompactTabs, 'C')
        fit(binding.btnBrowserMenu, 'C')
    }

    private fun applyToolbarLayout() {
        applyToolbarLabels()
        val density = resources.displayMetrics.density
        val topInset = lastInsetTopPx
        val bottomPad = lastInsetBottomPx
        val layoutMode = effectiveToolbarLayoutMode()
        lastEffectiveToolbarLayoutMode = layoutMode
        val barStyle = prefs.barStyle
        lastBarStyleApplied = barStyle
        val isDockStyle = barStyle == PrefsManager.BarStyle.DOCK
        val useUnifiedSurface = shouldUseUnifiedDockBarSurface()
        lastUnifiedDockSurfaceApplied = useUnifiedSurface
        val edgeMargin = barVerticalGapPx(layoutMode)
        val bottomToolbarMargin = bottomToolbarGapPx()
        val isEditingNow = isOmniboxEditing || binding.etBrowserUrl.hasFocus()
        // M25: sync runtime bar height from the settings slider, scale content to match.
        AddressBarMorphController.runtimeMaximizedHeightDp = prefs.addressBarHeightDp
        applyAddressBarContentScale(AddressBarMorphController.contentScaleFactor())
        // M25: floating keeps elements separate — tabs & menu live in the outer pills.
        val internalClusterVis = if (!isDockStyle && !isEditingNow) View.GONE else View.VISIBLE
        if (binding.unifiedCapsuleContent.btnCapsuleTabs.visibility != internalClusterVis) {
            binding.unifiedCapsuleContent.btnCapsuleTabs.visibility = internalClusterVis
        }
        if (binding.unifiedCapsuleContent.btnCapsuleMenu.visibility != internalClusterVis) {
            binding.unifiedCapsuleContent.btnCapsuleMenu.visibility = internalClusterVis
        }
        val screenWidthPx = binding.browserFrameWrapper.width.takeIf { it > 0 }
            ?: resources.displayMetrics.widthPixels
        val floatingHorizontalMarginPx = (14f * density).roundToInt()
        val safeHorizontalReserve = maxOf(lastInsetLeftPx, lastInsetRightPx) * 2 + floatingHorizontalMarginPx * 2
        val maxSafeToolbarWidth = (screenWidthPx - safeHorizontalReserve)
            .coerceAtLeast((220f * density).roundToInt())
        val compactToolbarWidthPx = when {
            isDockStyle || isEditingNow -> ViewGroup.LayoutParams.MATCH_PARENT
            else -> maxSafeToolbarWidth
        }
        val sideChromePad = (8f * density).roundToInt()
        val dockSideChromePad = (8f * density).roundToInt()
        val basePillHeightPx = AddressBarMorphController.maximizedHeightPx(density)

        dedicatedPillBottomInsetPx = 0
        dedicatedPillTopInsetPx = 0

        val dockInnerVerticalPad = if (isDockStyle) (3f * density).roundToInt() else 0
        val dockBottomInsetPx = if (isDockStyle && layoutMode != PrefsManager.BrowserBarLayout.TOP && lastImeBottomPx == 0) {
            lastInsetBottomPx
        } else {
            0
        }
        val dockTopInsetPx = if (isDockStyle && layoutMode == PrefsManager.BrowserBarLayout.TOP) {
            topInset
        } else {
            0
        }

        val cornerLeft = if (layoutMode == PrefsManager.BrowserBarLayout.TOP) {
            horizontalCornerInsetPx(lastCornerTopLeftPx, if (isDockStyle) 0 else topInset + edgeMargin)
        } else {
            horizontalCornerInsetPx(lastCornerBottomLeftPx, bottomToolbarMargin)
        }
        val cornerRight = if (layoutMode == PrefsManager.BrowserBarLayout.TOP) {
            horizontalCornerInsetPx(lastCornerTopRightPx, if (isDockStyle) 0 else topInset + edgeMargin)
        } else {
            horizontalCornerInsetPx(lastCornerBottomRightPx, bottomToolbarMargin)
        }

        val innerLeftPad = maxOf(lastInsetLeftPx, cornerLeft)
        val innerRightPad = maxOf(lastInsetRightPx, cornerRight)
        binding.evoToolbarContainer.updatePadding(
            left = if (!isDockStyle && isEditingNow) innerLeftPad + (8f * density).roundToInt() else 0,
            top = 0,
            right = if (!isDockStyle && isEditingNow) innerRightPad + (8f * density).roundToInt() else 0,
            bottom = 0
        )

        val toolbarLp = binding.evoToolbarContainer.layoutParams as? FrameLayout.LayoutParams
        val flushBarLp = binding.blurFlushBarSurface.layoutParams as? FrameLayout.LayoutParams
        val tabsPillLp = binding.blurTabsPill.layoutParams as? LinearLayout.LayoutParams
        val omniboxSlotLp = binding.omniboxSlot.layoutParams as? LinearLayout.LayoutParams
        val menuPillLp = binding.blurMenuPill.layoutParams as? LinearLayout.LayoutParams
        val expandedNavLp = binding.blurExpandedNavRow.layoutParams as? LinearLayout.LayoutParams
        val suggestionsLp = binding.blurSuggestionsCard.layoutParams as? FrameLayout.LayoutParams
        val findLp = binding.blurFindInPageBar.layoutParams as? FrameLayout.LayoutParams
        val edgeHandleLp = binding.btnBarEdgeHandle.layoutParams as? FrameLayout.LayoutParams
        val pillLp = binding.edgeHandlePill.layoutParams as? FrameLayout.LayoutParams

        edgeHandleLp?.let { lp ->
            if (layoutMode == PrefsManager.BrowserBarLayout.TOP) {
                lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                lp.topMargin = topInset
                lp.bottomMargin = 0
                pillLp?.let { p ->
                    p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    p.topMargin = (6 * density).toInt()
                    p.bottomMargin = 0
                    binding.edgeHandlePill.layoutParams = p
                }
            } else {
                val safeEdgeBottom = if (lastTappableBottomPx > 0) lastTappableBottomPx else 0
                lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                lp.topMargin = 0
                lp.bottomMargin = safeEdgeBottom
                pillLp?.let { p ->
                    p.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    p.topMargin = 0
                    p.bottomMargin = (6 * density).toInt()
                    binding.edgeHandlePill.layoutParams = p
                }
            }
            binding.btnBarEdgeHandle.layoutParams = lp
        }
        (binding.btnMiniToolbarPill.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            if (layoutMode == PrefsManager.BrowserBarLayout.TOP) {
                lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                lp.topMargin = topInset + (4 * density).toInt()
                lp.bottomMargin = 0
            } else {
                val safeEdgeBottom = if (lastTappableBottomPx > 0) lastTappableBottomPx else (4 * density).toInt()
                lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                lp.topMargin = 0
                lp.bottomMargin = safeEdgeBottom + (4 * density).toInt()
            }
            binding.btnMiniToolbarPill.layoutParams = lp
        }

        val isMorphMinimized = !addressBarMorphController.isTargetExpanded && !addressBarMorphController.isAnimating
        val hideOmniboxForHome = shouldHideOmniboxPillOnStartPage()
        addressBarMorphController.preserveSidePillsForHiddenOmnibox = hideOmniboxForHome
        val omniboxPillLp = binding.blurOmniboxPill.layoutParams as? FrameLayout.LayoutParams
        val omniboxFloatingMarginPx = if (AddressBarMorphController.UNIFIED_CAPSULE_BAR) 0 else (6f * density).roundToInt()

        when (layoutMode) {
            PrefsManager.BrowserBarLayout.COMPACT -> {
                val editing = isEditingNow
                val pillHeight = basePillHeightPx
                val pillBottomPad = 0
                val hideSidePills = (AddressBarMorphController.UNIFIED_CAPSULE_BAR && isDockStyle && !hideOmniboxForHome) || editing
                toolbarLp?.let {
                    it.width = compactToolbarWidthPx
                    it.height = maximizedBarEnvelopeHeightPx(layoutMode)
                    it.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    it.topMargin = 0
                    it.bottomMargin = bottomToolbarMargin
                    binding.evoToolbarContainer.layoutParams = it
                }
                flushBarLp?.let {
                    it.width = ViewGroup.LayoutParams.MATCH_PARENT
                    it.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    binding.blurFlushBarSurface.layoutParams = it
                }
                binding.evoBottomChrome.gravity = Gravity.CENTER_VERTICAL
                binding.evoToolbarInner.updatePadding(
                    left = if (isDockStyle || editing) innerLeftPad else 0,
                    top = dockInnerVerticalPad,
                    right = if (isDockStyle || editing) innerRightPad else 0,
                    bottom = dockBottomInsetPx + dockInnerVerticalPad
                )
                binding.blurTabsPill.visibility = if (hideSidePills) View.GONE else View.VISIBLE
                binding.blurMenuPill.visibility = if (hideSidePills) View.GONE else View.VISIBLE
                binding.blurExpandedNavRow.visibility = View.GONE
                val chromePad = when {
                    isDockStyle -> dockSideChromePad
                    AddressBarMorphController.UNIFIED_CAPSULE_BAR && !editing && !hideOmniboxForHome -> 0
                    else -> sideChromePad
                }
                binding.evoBottomChrome.setPadding(chromePad, 0, chromePad, 0)
                tabsPillLp?.let {
                    it.width = pillHeight
                    it.height = pillHeight
                    binding.blurTabsPill.minimumWidth = pillHeight
                    binding.blurTabsPill.layoutParams = it
                }
                binding.blurTabsPill.updatePadding(top = 0, bottom = pillBottomPad)
                omniboxSlotLp?.let {
                    it.height = pillHeight
                    val gapPx = if (AddressBarMorphController.UNIFIED_CAPSULE_BAR || editing || !isDockStyle) 0 else (6 * density).toInt()
                    it.marginStart = gapPx
                    it.marginEnd = gapPx
                    binding.omniboxSlot.layoutParams = it
                }
                omniboxPillLp?.let {
                    val m = if (isDockStyle || editing) 0 else omniboxFloatingMarginPx
                    if (it.width != ViewGroup.LayoutParams.MATCH_PARENT ||
                        it.height != pillHeight ||
                        it.marginStart != m ||
                        it.marginEnd != m
                    ) {
                        it.width = ViewGroup.LayoutParams.MATCH_PARENT
                        it.height = pillHeight
                        it.marginStart = m
                        it.marginEnd = m
                        binding.blurOmniboxPill.layoutParams = it
                    }
                }
                binding.blurOmniboxPill.updatePadding(top = 0, bottom = pillBottomPad)
                menuPillLp?.let {
                    it.width = pillHeight
                    it.height = pillHeight
                    binding.blurMenuPill.minimumWidth = pillHeight
                    binding.blurMenuPill.layoutParams = it
                }
                binding.blurMenuPill.updatePadding(top = 0, bottom = pillBottomPad)
                binding.blurExpandedNavRow.updatePadding(top = 0, bottom = 0)
                binding.expandedNavRowContent.updatePadding(left = 0, top = 0, right = 0, bottom = 0)
                suggestionsLp?.let {
                    it.gravity = Gravity.BOTTOM
                    it.topMargin = 0
                    it.bottomMargin = if (shouldHideBarForIme()) {
                        bottomPad + (10 * density).toInt()
                    } else {
                        bottomToolbarMargin + measuredBarHeightPx(layoutMode) + (6 * density).toInt()
                    }
                    binding.blurSuggestionsCard.layoutParams = it
                }
                findLp?.let {
                    it.gravity = Gravity.TOP
                    it.topMargin = topInset + (10 * density).toInt()
                    binding.blurFindInPageBar.layoutParams = it
                }
            }
            PrefsManager.BrowserBarLayout.BOTTOM -> {
                val editing = isEditingNow
                toolbarLp?.let {
                    it.width = compactToolbarWidthPx
                    it.height = if (editing) {
                        maximizedBarEnvelopeHeightPx(PrefsManager.BrowserBarLayout.COMPACT)
                    } else {
                        maximizedBarEnvelopeHeightPx(layoutMode)
                    }
                    it.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    it.topMargin = 0
                    it.bottomMargin = bottomToolbarMargin
                    binding.evoToolbarContainer.layoutParams = it
                }
                flushBarLp?.let {
                    it.width = ViewGroup.LayoutParams.MATCH_PARENT
                    it.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    binding.blurFlushBarSurface.layoutParams = it
                }
                binding.evoBottomChrome.gravity = Gravity.CENTER_VERTICAL
                binding.evoToolbarInner.updatePadding(
                    left = if (isDockStyle || editing) innerLeftPad else 0,
                    top = dockInnerVerticalPad,
                    right = if (isDockStyle || editing) innerRightPad else 0,
                    bottom = dockBottomInsetPx + dockInnerVerticalPad
                )
                binding.blurTabsPill.visibility = View.GONE
                binding.blurMenuPill.visibility = View.GONE
                binding.blurExpandedNavRow.visibility = when {
                    editing -> View.GONE
                    isMorphMinimized -> View.INVISIBLE
                    else -> View.VISIBLE
                }
                tabsPillLp?.let {
                    it.width = basePillHeightPx
                    it.height = basePillHeightPx
                    binding.blurTabsPill.layoutParams = it
                }
                binding.blurTabsPill.updatePadding(top = 0, bottom = 0)
                menuPillLp?.let {
                    it.width = basePillHeightPx
                    it.height = basePillHeightPx
                    binding.blurMenuPill.layoutParams = it
                }
                binding.blurMenuPill.updatePadding(top = 0, bottom = 0)
                expandedNavLp?.let {
                    it.height = basePillHeightPx
                    val navMargin = when {
                        isDockStyle -> dockSideChromePad
                        AddressBarMorphController.UNIFIED_CAPSULE_BAR -> 0
                        else -> sideChromePad
                    }
                    it.marginStart = navMargin
                    it.marginEnd = navMargin
                    it.bottomMargin = if (isDockStyle) (6 * density).toInt() else (8 * density).toInt()
                    binding.blurExpandedNavRow.layoutParams = it
                }
                binding.blurExpandedNavRow.updatePadding(top = 0, bottom = 0)
                binding.expandedNavRowContent.updatePadding(left = 0, top = 0, right = 0, bottom = 0)
                val chromePad = when {
                    isDockStyle -> dockSideChromePad
                    AddressBarMorphController.UNIFIED_CAPSULE_BAR && !editing -> 0
                    else -> sideChromePad
                }
                binding.evoBottomChrome.setPadding(chromePad, 0, chromePad, 0)
                omniboxSlotLp?.let {
                    it.height = basePillHeightPx
                    it.marginStart = 0
                    it.marginEnd = 0
                    binding.omniboxSlot.layoutParams = it
                }
                omniboxPillLp?.let {
                    val m = if (isDockStyle || editing) 0 else omniboxFloatingMarginPx
                    if (it.width != ViewGroup.LayoutParams.MATCH_PARENT ||
                        it.height != basePillHeightPx ||
                        it.marginStart != m ||
                        it.marginEnd != m
                    ) {
                        it.width = ViewGroup.LayoutParams.MATCH_PARENT
                        it.height = basePillHeightPx
                        it.marginStart = m
                        it.marginEnd = m
                        binding.blurOmniboxPill.layoutParams = it
                    }
                }
                binding.blurOmniboxPill.updatePadding(top = 0, bottom = 0)
                suggestionsLp?.let {
                    it.gravity = Gravity.BOTTOM
                    it.topMargin = 0
                    it.bottomMargin = if (shouldHideBarForIme()) {
                        bottomPad + (10 * density).toInt()
                    } else {
                        bottomToolbarMargin + measuredBarHeightPx(layoutMode) + (6 * density).toInt()
                    }
                    binding.blurSuggestionsCard.layoutParams = it
                }
                findLp?.let {
                    it.gravity = Gravity.TOP
                    it.topMargin = topInset + (10 * density).toInt()
                    binding.blurFindInPageBar.layoutParams = it
                }
            }
            PrefsManager.BrowserBarLayout.TOP -> {
                val editing = isEditingNow
                val pillHeight = basePillHeightPx
                val pillTopPad = 0
                val hideSidePills = (AddressBarMorphController.UNIFIED_CAPSULE_BAR && isDockStyle && !hideOmniboxForHome) || editing
                val maxTopBarH = topMaximizedBarHeightPx()
                // Lock the top bar container height to the maximized envelope and bottom-anchor
                // blurFlushBarSurface + evoBottomChrome inside it so minimal/morphing/maximized
                // states share an identical stationary bottom baseline (expanding strictly upward).
                toolbarLp?.let {
                    it.width = compactToolbarWidthPx
                    it.height = maxTopBarH
                    it.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    it.topMargin = if (isDockStyle) 0 else topInset + edgeMargin
                    it.bottomMargin = 0
                    binding.evoToolbarContainer.layoutParams = it
                }
                flushBarLp?.let {
                    it.width = ViewGroup.LayoutParams.MATCH_PARENT
                    it.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    binding.blurFlushBarSurface.layoutParams = it
                }
                binding.evoBottomChrome.gravity = Gravity.BOTTOM
                binding.evoToolbarInner.updatePadding(
                    left = if (isDockStyle || editing) innerLeftPad else 0,
                    top = dockTopInsetPx + dockInnerVerticalPad,
                    right = if (isDockStyle || editing) innerRightPad else 0,
                    bottom = dockInnerVerticalPad
                )
                binding.blurTabsPill.visibility = if (hideSidePills) View.GONE else View.VISIBLE
                binding.blurMenuPill.visibility = if (hideSidePills) View.GONE else View.VISIBLE
                binding.blurExpandedNavRow.visibility = View.GONE
                val chromePad = when {
                    isDockStyle -> dockSideChromePad
                    AddressBarMorphController.UNIFIED_CAPSULE_BAR && !editing && !hideOmniboxForHome -> 0
                    else -> sideChromePad
                }
                binding.evoBottomChrome.setPadding(chromePad, 0, chromePad, 0)
                tabsPillLp?.let {
                    it.width = pillHeight
                    it.height = pillHeight
                    binding.blurTabsPill.minimumWidth = pillHeight
                    binding.blurTabsPill.layoutParams = it
                }
                binding.blurTabsPill.updatePadding(top = pillTopPad, bottom = 0)
                omniboxSlotLp?.let {
                    it.height = pillHeight
                    val gapPx = if (AddressBarMorphController.UNIFIED_CAPSULE_BAR || editing || !isDockStyle) 0 else (6 * density).toInt()
                    it.marginStart = gapPx
                    it.marginEnd = gapPx
                    binding.omniboxSlot.layoutParams = it
                }
                omniboxPillLp?.let {
                    val m = if (isDockStyle || editing) 0 else omniboxFloatingMarginPx
                    if (it.width != ViewGroup.LayoutParams.MATCH_PARENT ||
                        it.height != pillHeight ||
                        it.marginStart != m ||
                        it.marginEnd != m
                    ) {
                        it.width = ViewGroup.LayoutParams.MATCH_PARENT
                        it.height = pillHeight
                        it.marginStart = m
                        it.marginEnd = m
                        binding.blurOmniboxPill.layoutParams = it
                    }
                }
                binding.blurOmniboxPill.updatePadding(top = pillTopPad, bottom = 0)
                menuPillLp?.let {
                    it.width = pillHeight
                    it.height = pillHeight
                    binding.blurMenuPill.minimumWidth = pillHeight
                    binding.blurMenuPill.layoutParams = it
                }
                binding.blurMenuPill.updatePadding(top = pillTopPad, bottom = 0)
                binding.blurExpandedNavRow.updatePadding(top = 0, bottom = 0)
                binding.expandedNavRowContent.updatePadding(left = 0, top = 0, right = 0, bottom = 0)
                val topAnchorOffset = if (isDockStyle) {
                    measuredBarHeightPx(layoutMode) + (6 * density).toInt()
                } else {
                    topInset + edgeMargin + measuredBarHeightPx(layoutMode) + (6 * density).toInt()
                }
                suggestionsLp?.let {
                    it.gravity = Gravity.TOP
                    it.topMargin = topAnchorOffset
                    it.bottomMargin = 0
                    binding.blurSuggestionsCard.layoutParams = it
                }
                findLp?.let {
                    it.gravity = Gravity.TOP
                    it.topMargin = topAnchorOffset
                    binding.blurFindInPageBar.layoutParams = it
                }
            }
        }
        val navGapPx = if (isDockStyle) (6f * density).roundToInt() else (8f * density).roundToInt()
        addressBarMorphController.configurePlacement(
            dockStyle = isDockStyle,
            topPlacement = layoutMode == PrefsManager.BrowserBarLayout.TOP,
            twoRowBottom = layoutMode == PrefsManager.BrowserBarLayout.BOTTOM,
            editing = isEditingNow,
            navRowGapPx = navGapPx,
            chromeSidePadPx = if (isDockStyle) dockSideChromePad else sideChromePad,
            dockInnerVerticalPadPx = dockInnerVerticalPad,
            dockBottomInsetPx = dockBottomInsetPx,
            dockTopInsetPx = dockTopInsetPx
        )
        applyHomeContentPadding()
        updateWebContainerBounds()
    }

    private fun applyHomeContentPadding() {
        val density = resources.displayMetrics.density
        val sidePad = (20 * density).toInt()
        val bottomPad = lastInsetBottomPx
        val layoutMode = effectiveToolbarLayoutMode()
        val barVisible = binding.evoToolbarContainer.visibility != View.GONE

        val baseTopDp = when {
            binding.ivHomeProfileAvatar.visibility == View.VISIBLE -> 12
            prefs.homepageLayout == PrefsManager.HomepageLayout.COMPACT -> 16
            prefs.homepageLayout == PrefsManager.HomepageLayout.MINIMAL -> 44
            else -> 24
        }
        val safeTopPx = if (layoutMode == PrefsManager.BrowserBarLayout.TOP && barVisible) {
            lastInsetTopPx + barVerticalGapPx(layoutMode) + measuredBarHeightPx(layoutMode)
        } else {
            lastInsetTopPx
        }
        val bottomChromePadDp = when (layoutMode) {
            PrefsManager.BrowserBarLayout.COMPACT -> 84
            PrefsManager.BrowserBarLayout.BOTTOM -> 130
            PrefsManager.BrowserBarLayout.TOP -> 32
        }
        binding.homeContentColumn.updatePadding(
            left = lastInsetLeftPx + sidePad,
            top = safeTopPx + (baseTopDp * density).toInt(),
            right = lastInsetRightPx + sidePad,
            bottom = bottomPad + (bottomChromePadDp * density).toInt()
        )
    }

    private fun setImmersiveSystemBars(enabled: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (enabled) {
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    private fun hideSystemBars() {
        setImmersiveSystemBars(true)
    }

    private fun activeTabFullscreenUrl(tab: BrowserTab? = activeTab()): String? {
        if (tab == null || tab.isHome) return null
        val liveUrl = tab.webView?.url?.takeIf { it.isNotBlank() }
        if (liveUrl != null) return liveUrl
        return tab.savedUrl.takeIf { it.isNotBlank() }
    }

    private fun shouldPersistentlyFullscreenTab(
        tab: BrowserTab? = activeTab(),
        urlOverride: String? = null
    ): Boolean {
        if (tab == null || tab.isHome) return false
        val url = urlOverride?.takeIf { it.isNotBlank() } ?: activeTabFullscreenUrl(tab)
        if (url != null) {
            if (!prefs.isFullscreenEligibleUrl(url)) return false
            return prefs.isDomainFullscreen(url)
        }
        val host = tab.currentHost?.takeIf { it.isNotBlank() } ?: return false
        return prefs.isDomainFullscreen(host)
    }

    private fun hasAllUnicodeGlyphs(paint: Paint, text: String): Boolean {
        if (text.isEmpty()) return false
        var idx = 0
        while (idx < text.length) {
            val cp = text.codePointAt(idx)
            val charCount = Character.charCount(cp)
            if (cp != ' '.code && !paint.hasGlyph(text.substring(idx, idx + charCount))) {
                return false
            }
            idx += charCount
        }
        return true
    }

    private fun reconcileFullscreenForActiveTab(
        urlOverride: String? = null,
        animated: Boolean = false
    ): Boolean {
        if (isFullscreenVideoActive()) return isSiteFullscreen
        val shouldFs = shouldPersistentlyFullscreenTab(activeTab(), urlOverride = urlOverride)
        applyFullscreenState(shouldFs, animated = animated)
        return shouldFs
    }

    private fun applyFullscreenState(enabled: Boolean, animated: Boolean = false) {
        if (enabled) {
            cancelIdleAutoMinimize()
            val alreadyLocked = isSiteFullscreen && isImmersiveFullscreenLocked
            isSiteFullscreen = true
            setImmersiveSystemBars(prefs.immersiveMode)
            if (!alreadyLocked) {
                syncImmersiveScrollLockState(true, animated = animated)
            } else {
                addressBarMorphController.setFullscreenMode(true, animated = animated)
                if (!isImmersiveBarExplicitlyExpanded) {
                    val tab = activeTab()
                    if (tab != null && !tab.isHome && !isOmniboxEditing && !binding.etBrowserUrl.hasFocus()) {
                        isBarHiddenByScroll = true
                        addressBarMorphController.setExpanded(expanded = false, animated = animated)
                    }
                }
                updateBarVisibilityForActiveTab()
            }
            if (!prefs.immersiveMode) {
                val dark = isDarkUi()
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            updateWebContainerBounds()
        } else {
            clearSiteFullscreenMode(animated = animated)
        }
    }

    private fun clearSiteFullscreenMode(animated: Boolean = false) {
        if (!isSiteFullscreen && !isImmersiveFullscreenLocked) return
        isSiteFullscreen = false
        isImmersiveFullscreenLocked = false
        isImmersiveBarExplicitlyExpanded = false
        setImmersiveSystemBars(false)
        syncImmersiveScrollLockState(false, animated = animated)
        val dark = isDarkUi()
        val homeDark = computeHomeIsDark(dark = dark)
        val activeIsHome = activeTab()?.isHome == true
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = if (activeIsHome) !homeDark else !dark
            isAppearanceLightNavigationBars = !dark
        }
        updateWebContainerBounds()
    }

    private fun toggleImmersiveFullscreenMode() {
        val tab = activeTab()
        val url = activeTabFullscreenUrl(tab)
        val candidateHostOrUrl = url?.takeIf { prefs.isFullscreenEligibleUrl(it) }
            ?: tab?.currentHost?.takeIf { it.isNotBlank() && (url == null || prefs.isFullscreenEligibleUrl(url)) }
        if (tab == null || tab.isHome || candidateHostOrUrl == null || PrefsManager.normalizeFullscreenDomain(candidateHostOrUrl) == null) {
            EvoToast.show(this,R.string.open_a_webpage_first_to_use_fullscreen, Toast.LENGTH_SHORT)
            applyFullscreenState(false, animated = true)
            renderBottomSheetMenu()
            closeBottomSheetMenu()
            return
        }
        val enable = !prefs.isDomainFullscreen(candidateHostOrUrl)
        if (enable) {
            prefs.addFullscreenDomain(candidateHostOrUrl)
        } else {
            prefs.removeFullscreenDomain(candidateHostOrUrl)
        }
        applyFullscreenState(enable, animated = true)
        renderBottomSheetMenu()
        closeBottomSheetMenu()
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

    private fun privateAccentColor(dark: Boolean = isDarkUi()): Int {
        return EvoThemeTokens.privateAccentColor(dark)
    }

    private fun activeAccentColor(): Int {
        val dark = isDarkUi()
        if (activeTab()?.isIncognito == true) {
            return privateAccentColor(dark)
        }
        return EvoThemeTokens.accentColor(prefs.accentTheme, dark)
    }

    private fun makeGlassCardDrawable(
        dark: Boolean,
        accentColor: Int,
        cornerDp: Float = 22f,
        borderAlpha: Int = -1,
        fillColor: Int? = null
    ): Drawable {
        return EvoGlassHelper.makeGlassSurface(
            context = this,
            isDark = dark,
            cornerDp = cornerDp,
            accentColor = accentColor,
            borderAlpha = borderAlpha,
            isIncognito = activeTab()?.isIncognito == true,
            fillOverride = fillColor
        )
    }

    private fun makeStartPageGlassDrawable(
        dark: Boolean,
        cornerDp: Float = 18f,
        accentColor: Int? = null,
        fillColor: Int? = null
    ): Drawable {
        if (fillColor == null && EvoThemeTokens.isLiquidGlass(prefs)) {
            return makeLiquidGlassCardDrawable(
                dark = dark,
                isIncognito = activeTab()?.isIncognito == true,
                cornerDp = cornerDp
            )
        }
        return EvoGlassHelper.makeStartPageGlassSurface(
            context = this,
            isDark = dark,
            cornerDp = cornerDp,
            accentColor = accentColor,
            isIncognito = activeTab()?.isIncognito == true,
            fillOverride = fillColor
        )
    }

    private fun liquidGlassPalette(
        dark: Boolean = isDarkUi(),
        isIncognito: Boolean = activeTab()?.isIncognito == true
    ): EvoThemeTokens.GlassSurfacePalette =
        EvoThemeTokens.glassSurface(this, prefs, dark, isIncognito)

    private fun makeLiquidGlassCardDrawable(
        dark: Boolean,
        isIncognito: Boolean,
        cornerDp: Float
    ): Drawable = EvoThemeTokens.makeGlassDrawable(
        palette = liquidGlassPalette(dark, isIncognito),
        density = resources.displayMetrics.density,
        cornerRadiusDp = cornerDp
    )

    private fun applyLiquidGlassBlurViewSurface(
        blurView: eightbitlab.com.blurview.BlurView,
        target: eightbitlab.com.blurview.BlurTarget,
        windowBackground: Drawable?,
        isDark: Boolean,
        cornerDp: Float,
        blurEnabled: Boolean,
        isIncognito: Boolean,
        shadowDp: Float,
        isSearchSurface: Boolean = false
    ) {
        val useLiquid = if (isSearchSurface) {
            EvoThemeTokens.isLiquidGlassSearchBar(prefs)
        } else {
            EvoThemeTokens.isLiquidGlass(prefs)
        }
        if (isSearchSurface && !useLiquid) {
            if (blurView.getTag(R.id.tag_blur_initialized) == true) {
                blurView.setBlurAutoUpdate(false)
            }
            blurView.setBlurEnabled(false)
            blurView.setOverlayColor(Color.TRANSPARENT)
            val density = resources.displayMetrics.density
            blurView.background = EvoGlassHelper.makeOpaqueInnerGlowDrawable(
                density = density,
                fillColor = opaqueSurfaceColorForTheme(isDark, isIncognito),
                isDark = isDark,
                isIncognito = isIncognito,
                topCornerDp = cornerDp,
                bottomCornerDp = cornerDp,
                innerGlowEnabled = prefs.opaqueRimGlowEnabled
            )
            blurView.outlineProvider = ViewOutlineProvider.BACKGROUND
            blurView.clipToOutline = true
            EvoGlassHelper.applySoftShadow(blurView, if (isDark) 0f else shadowDp, isDark = isDark)
            return
        }
        try {
            EvoGlassHelper.applyBlurSurface(
                blurView = blurView,
                target = target,
                windowBackground = windowBackground,
                isDark = isDark,
                cornerDp = cornerDp,
                blurEnabled = useLiquid && blurEnabled,
                isIncognito = isIncognito,
                shadowDp = shadowDp,
                blurRadiusDp = if (useLiquid) 25f else 22f
            )
            if (!useLiquid) return
            val palette = liquidGlassPalette(isDark, isIncognito)
            val density = resources.displayMetrics.density
            if (blurEnabled && palette.blurAllowed) {
                blurView.setOverlayColor(palette.liveTintColor)
                blurView.background = EvoThemeTokens.makeOpticalRimOverlayDrawable(palette, density, cornerDp)
            } else {
                blurView.setOverlayColor(Color.TRANSPARENT)
                blurView.background = EvoThemeTokens.makeGlassDrawable(palette, density, cornerDp)
            }
            EvoGlassHelper.applySoftShadow(blurView, if (isDark) shadowDp else 0f, isDark = isDark)
        } catch (_: Throwable) {
            // M27: blur surface application must never crash the browser
        }
    }

    private fun applyLiquidGlassFrostedSurface(
        view: FrostedBackdropView,
        backdropSource: com.evo.evorez.ui.BackdropSourceLayout?,
        style: PrefsManager.SurfaceStyle,
        isDark: Boolean,
        isIncognito: Boolean,
        opaqueSurfaceColor: Int,
        blurRadiusDp: Float = 28f,
        topCornerRadiusDp: Float = 24f,
        bottomCornerRadiusDp: Float = 24f,
        borderMode: FrostedBackdropView.BorderMode = FrostedBackdropView.BorderMode.ALL,
        accentTintColor: Int? = null,
        forceLiquidGlass: Boolean? = null,
        isSheetSurface: Boolean = false
    ) {
        val allowLiquid = !prefs.liteModeEnabled && style != PrefsManager.SurfaceStyle.OPAQUE
        val useLiquidGlass = allowLiquid && (
            forceLiquidGlass ?: (
                style == PrefsManager.SurfaceStyle.LIQUID_GLASS || EvoThemeTokens.isLiquidGlass(prefs)
                )
            )
        val effectiveFrostedStyle = if (useLiquidGlass) style else PrefsManager.SurfaceStyle.OPAQUE
        if (!useLiquidGlass) {
            EvoGlassHelper.applyFrostedBackdropSurface(
                view = view,
                backdropSource = backdropSource,
                style = effectiveFrostedStyle,
                isDark = isDark,
                isIncognito = isIncognito,
                opaqueSurfaceColor = opaqueSurfaceColor,
                blurRadiusDp = blurRadiusDp,
                topCornerRadiusDp = topCornerRadiusDp,
                bottomCornerRadiusDp = bottomCornerRadiusDp,
                borderMode = borderMode,
                accentTintColor = accentTintColor
            )
            return
        }
        val palette = liquidGlassPalette(isDark, isIncognito)
        val isBlurRequested = style.isBlurLike()
        val canHardwareBlur = isBlurRequested && palette.blurAllowed
        val tintedOpaque = if (accentTintColor != null && !isIncognito) {
            EvoThemeTokens.tintedOpaqueFill(opaqueSurfaceColor, accentTintColor, isDark)
        } else {
            opaqueSurfaceColor
        }
        val solidOpaque = Color.argb(
            255,
            Color.red(tintedOpaque),
            Color.green(tintedOpaque),
            Color.blue(tintedOpaque)
        )
        val fallbackFill = if (style == PrefsManager.SurfaceStyle.OPAQUE) {
            solidOpaque
        } else {
            val baseScrim = if (accentTintColor != null && !isIncognito) {
                EvoThemeTokens.tintedOpaqueFill(palette.scrimColor, accentTintColor, isDark)
            } else {
                palette.scrimColor
            }
            Color.argb(
                EvoThemeTokens.FALLBACK_SCRIM_ALPHA,
                Color.red(baseScrim),
                Color.green(baseScrim),
                Color.blue(baseScrim)
            )
        }
        val useOpaqueFallback = style == PrefsManager.SurfaceStyle.OPAQUE || !palette.blurAllowed
        val windowClear = when {
            style == PrefsManager.SurfaceStyle.OPAQUE -> solidOpaque
            isIncognito && !isDark -> Color.parseColor("#E8E8EE")
            isIncognito -> Color.parseColor("#121118")
            isDark -> Color.BLACK
            else -> Color.WHITE
        }
        val baseLiveTint = if (isSheetSurface) palette.sheetLiveTintColor else palette.liveTintColor
        val liveTint = if (accentTintColor != null && !isIncognito) {
            val r = (Color.red(baseLiveTint) * 0.78f + Color.red(accentTintColor) * 0.22f).toInt().coerceIn(0, 255)
            val g = (Color.green(baseLiveTint) * 0.78f + Color.green(accentTintColor) * 0.22f).toInt().coerceIn(0, 255)
            val b = (Color.blue(baseLiveTint) * 0.78f + Color.blue(accentTintColor) * 0.22f).toInt().coerceIn(0, 255)
            Color.argb(Color.alpha(baseLiveTint), r, g, b)
        } else {
            baseLiveTint
        }
        val effectiveBlurDp = when {
            !canHardwareBlur -> blurRadiusDp
            isSheetSurface -> maxOf(blurRadiusDp, 22f)
            else -> 9.5f
        }
        val isOpaqueMode = style == PrefsManager.SurfaceStyle.OPAQUE || useOpaqueFallback
        val useOpaqueInnerGlow = isOpaqueMode && prefs.opaqueRimGlowEnabled
        val opaqueSpec = if (useOpaqueInnerGlow) {
            EvoGlassHelper.opaqueInnerGlowSpec(isDark, isIncognito)
        } else {
            null
        }
        val effectiveBorderColor = when {
            opaqueSpec != null -> opaqueSpec.rimMidColor
            isOpaqueMode -> if (isDark) Color.argb(44, 255, 255, 255) else Color.argb(180, 255, 255, 255)
            else -> palette.rimColor
        }
        view.configureSurface(
            source = if (canHardwareBlur) backdropSource else null,
            blurMode = canHardwareBlur,
            blurRadiusDp = effectiveBlurDp,
            saturationBoost = if (isSheetSurface) 1.68f else 1.62f,
            tintOverlayColor = if (useOpaqueFallback) Color.TRANSPARENT else liveTint,
            fallbackFillColor = fallbackFill,
            windowClearColor = windowClear,
            borderColor = effectiveBorderColor,
            borderWidthDp = if (useOpaqueInnerGlow) 0.9f else if (isOpaqueMode) 0.75f else 0.85f,
            borderMode = borderMode,
            topCornerDp = topCornerRadiusDp,
            bottomCornerDp = bottomCornerRadiusDp,
            liquidGlassEnabled = canHardwareBlur,
            refractionBezelDp = if (isSheetSurface) 20f else 12f,
            refractionStrengthDp = if (isSheetSurface) 14f else 11.5f,
            dispersionDp = if (isSheetSurface) 1.6f else 1.65f,
            isDarkTheme = isDark,
            isSheetGlass = isSheetSurface,
            specularTopColor = opaqueSpec?.rimTopColor ?: if (isOpaqueMode) Color.TRANSPARENT else palette.specularTopColor,
            specularBottomColor = opaqueSpec?.rimBotColor ?: if (isOpaqueMode) Color.TRANSPARENT else palette.specularBottomColor,
            innerDepthRimColor = if (isOpaqueMode) Color.TRANSPARENT else palette.innerDepthRimColor,
            opaqueInnerGlowEnabled = useOpaqueInnerGlow,
            opaqueInnerGlowRingColor = opaqueSpec?.ringColor ?: Color.TRANSPARENT,
            opaqueInnerGlowTopColor = opaqueSpec?.topGlowColor ?: Color.TRANSPARENT,
            opaqueInnerGlowBottomColor = opaqueSpec?.bottomGlowColor ?: Color.TRANSPARENT
        )
    }

    /** M19: ColorOS-style frosted icon chips behind toolbar icon buttons. */
    private fun applyColorOsIconChips(dark: Boolean, blurEnabled: Boolean) {
        val density = resources.displayMetrics.density
        val strokePx = (0.8f * density).roundToInt().coerceAtLeast(1)
        listOf(
            binding.btnBrowserMenu, binding.btnCompactTabs,
            binding.btnNavBarTabs, binding.btnNavBarForward,
            binding.btnNavBarHome, binding.btnNavBarMenu
        ).forEach { btn ->
            btn.background = if (blurEnabled) {
                makeStartPageGlassDrawable(dark, 13f)
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 13f * density
                    setColor(if (dark) Color.parseColor("#33FFFFFF") else Color.parseColor("#14000000"))
                    setStroke(
                        strokePx,
                        if (dark) Color.parseColor("#2EFFFFFF") else Color.parseColor("#1F000000")
                    )
                }
            }
        }
        // M28: capsule circle buttons get the same glass chip when blur is active.
        if (blurEnabled) {
            listOf(
                binding.unifiedCapsuleContent.capsuleTabsCircleBg,
                binding.unifiedCapsuleContent.capsuleShareCircleBg,
                binding.unifiedCapsuleContent.capsuleReloadCircleBg,
                binding.unifiedCapsuleContent.capsuleMenuCircleBg
            ).forEach { circle -> circle.background = makeStartPageGlassDrawable(dark, 999f) }
        }
    }

    private fun applyVisualTheme() {
        val isIncognito = activeTab()?.isIncognito == true
        val dark = isDarkUi()
        // M28: match the bar's own blur gating — glassMode is never written by any UI, so
        // canUseRealBlur was permanently false and the icon chips never got their glass effect.
        val blurEnabled = EvoThemeTokens.isLiquidGlass(prefs) && EvoGlassHelper.isBlurAllowed(this, prefs)
        val winBg = window.decorView.background

        val bg = when {
            isIncognito && !dark -> Color.parseColor("#E8E8EE")
            isIncognito -> Color.parseColor("#121118")
            dark -> Color.parseColor("#000000")
            else -> Color.WHITE
        }

        binding.browserOuterRoot.setBackgroundColor(bg)
        binding.browserRoot.setBackgroundColor(bg)
        binding.browserHomeView.setBackgroundColor(bg)

        val homeDark = computeHomeIsDark(dark = dark, isIncognito = isIncognito)
        val activeIsHome = activeTab()?.isHome == true

        if (!(isSiteFullscreen && prefs.immersiveMode) && !isAppModeFullscreenActive) {
            WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = if (activeIsHome) !homeDark else !dark
                isAppearanceLightNavigationBars = !dark
            }
        }

        val isLiquidGlass = EvoThemeTokens.isLiquidGlass(prefs)
        val glassPalette = if (isLiquidGlass) liquidGlassPalette(dark, isIncognito) else null
        val accentColor = activeAccentColor()
        val primaryText = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.BLACK
        val secondaryText = glassPalette?.secondaryTextColor ?: if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#55555E")
        val dividerColor = if (dark) Color.argb(46, 255, 255, 255) else Color.argb(26, 0, 0, 0)
        val toolbarTint = ColorStateList.valueOf(primaryText)
        val accentTint = ColorStateList.valueOf(accentColor)

        // Stage 2 floating bar: Liquid Glass (API 31+ RenderEffect, kept live during inline video playback)
        applyToolbarLayout()
        applyGlassBarSurfaceForActiveTab()
        syncBackdropVideoPlaybackPulse()
        applyLiquidGlassBlurViewSurface(
            blurView = binding.blurFindInPageBar,
            target = binding.browserBlurTarget,
            windowBackground = winBg,
            isDark = dark,
            cornerDp = 23f,
            blurEnabled = blurEnabled,
            isIncognito = isIncognito,
            shadowDp = 3f,
            isSearchSurface = true
        )
        applyLiquidGlassBlurViewSurface(
            blurView = binding.blurSuggestionsCard,
            target = binding.browserBlurTarget,
            windowBackground = winBg,
            isDark = dark,
            cornerDp = 22f,
            blurEnabled = blurEnabled,
            isIncognito = isIncognito,
            shadowDp = 4f,
            isSearchSurface = true
        )
        applyTabSwitcherBackdropStyle(
            winBg = winBg,
            isDark = dark,
            isIncognito = isIncognito || tabSwitcherFilterIncognito,
            accentColor = accentColor
        )
        if (::webSelectionBubbleController.isInitialized) {
            webSelectionBubbleController.refreshTheme()
        }
        configureBottomSheetGlassClipAndBase(
            isDark = dark,
            isIncognito = isIncognito,
            accentColor = accentColor
        )

        binding.omniboxPill.setBackgroundColor(Color.TRANSPARENT)
        binding.expandedNavRowContent.setBackgroundColor(Color.TRANSPARENT)
        binding.findInPageBar.setBackgroundColor(Color.TRANSPARENT)
        binding.urlSuggestionsCard.setBackgroundColor(Color.TRANSPARENT)

        val homeGlassPalette = if (isLiquidGlass) liquidGlassPalette(homeDark, isIncognito) else null
        val homePrimaryText = homeGlassPalette?.primaryTextColor ?: if (homeDark) Color.WHITE else Color.BLACK
        val homeSecondaryText = homeGlassPalette?.secondaryTextColor ?: if (homeDark) Color.parseColor("#E5E5EA") else Color.parseColor("#1C1C1E")
        val homeDividerColor = if (homeDark) Color.argb(56, 255, 255, 255) else dividerColor
        val homeSectionHeaderColor = if (homeDark) Color.WHITE else Color.BLACK

        binding.homeSearchPill.background = makeStartPageGlassDrawable(homeDark, 24f)
        EvoGlassHelper.applySoftShadow(binding.homeSearchPill, 0f)

        val skipDynamicTrees = setOf(
            R.id.homeShortcutsContainer,
            R.id.homeFrequentContainer,
            R.id.tabCardsContainer,
            R.id.managerChipsRow,
            R.id.managerListContainer,
            R.id.customModalBody,
            R.id.customModalFooter,
            R.id.sheetMenuRecycler,
            R.id.toolsFolderRecycler,
            R.id.sheetDragHandle,
            R.id.passwordAutofillChipsRow,
            R.id.dnsSheetProvidersContainer
        )
        EvoGlassHelper.applyTextAndIconTheme(
            root = binding.browserHomeView,
            primaryText = homePrimaryText,
            secondaryText = homeSecondaryText,
            dividerColor = homeDividerColor,
            skipIds = skipDynamicTrees
        )
        listOf(
            binding.evoToolbarContainer,
            binding.blurFindInPageBar,
            binding.blurPasswordSaveBanner,
            binding.blurPasswordAutofillBar,
            binding.tabSwitcherOverlay,
            binding.shieldsOverlay,
            binding.managerOverlay,
            binding.pageSourceOverlay,
            binding.customModalOverlay,
            binding.bottomSheetContent,
            binding.toolsFolderCard,
            binding.dnsSheetContent,
            binding.externalRedirectSheetContent
        ).forEach { rootView ->
            EvoGlassHelper.applyTextAndIconTheme(
                root = rootView,
                primaryText = primaryText,
                secondaryText = secondaryText,
                dividerColor = dividerColor,
                skipIds = skipDynamicTrees
            )
        }

        binding.ivHomeCustomBg.imageTintList = null
        binding.ivHomeProfileAvatar.imageTintList = null
        EvoGlassHelper.applyBrandLogoSurface(binding.ivHomeLogo, isDark = homeDark)
        binding.tvHomeIncognitoNote.visibility = if (isIncognito) View.VISIBLE else View.GONE
        binding.homeQuickAccessDock.ivQuickBookmarks.imageTintList = accentTint
        binding.homeQuickAccessDock.ivQuickHistory.imageTintList = accentTint
        binding.homeQuickAccessDock.ivQuickDownloads.imageTintList = accentTint

        val glassBarSecondary = glassPalette?.secondaryTextColor ?: EvoGlassHelper.liquidGlassSecondaryColor(dark)
        val glassBarSecondaryTint = ColorStateList.valueOf(glassBarSecondary)

        binding.ivCompactTabsIcon.imageTintList = toolbarTint
        binding.tvCompactTabCount.setTextColor(primaryText)
        binding.tvCompactTabsLabel.setTextColor(primaryText)
        binding.btnBrowserForward.imageTintList = toolbarTint
        binding.btnBrowserHome.imageTintList = toolbarTint
        binding.ivTabsIcon.imageTintList = toolbarTint
        binding.tvTabCount.setTextColor(primaryText)
        binding.ivCompactMenuIcon.imageTintList = toolbarTint
        binding.tvCompactMenuLabel.setTextColor(primaryText)
        binding.unifiedCapsuleContent.ivCapsuleTabsIcon.imageTintList = toolbarTint
        binding.unifiedCapsuleContent.tvCapsuleTabCount.setTextColor(primaryText)
        binding.unifiedCapsuleContent.tvCapsuleTabsLabel.setTextColor(primaryText)
        binding.unifiedCapsuleContent.ivCapsuleShareIcon.imageTintList = toolbarTint
        binding.unifiedCapsuleContent.tvCapsuleShareLabel.setTextColor(primaryText)
        binding.unifiedCapsuleContent.ivCapsuleReloadIcon.imageTintList = toolbarTint
        binding.unifiedCapsuleContent.tvCapsuleReloadLabel.setTextColor(primaryText)
        binding.unifiedCapsuleContent.ivCapsuleMenuIcon.imageTintList = toolbarTint
        binding.unifiedCapsuleContent.tvCapsuleMenuLabel.setTextColor(primaryText)
        val circleFillColor = if (dark) Color.argb(26, 255, 255, 255) else Color.argb(16, 0, 0, 0)
        val circleStrokeColor = if (dark) Color.argb(36, 255, 255, 255) else Color.argb(22, 0, 0, 0)
        val circleStrokeW = (0.75f * resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
        listOf(
            binding.unifiedCapsuleContent.capsuleTabsCircleBg,
            binding.unifiedCapsuleContent.capsuleShareCircleBg,
            binding.unifiedCapsuleContent.capsuleReloadCircleBg,
            binding.unifiedCapsuleContent.capsuleMenuCircleBg
        ).forEach { circleBg ->
            circleBg.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(circleFillColor)
                setStroke(circleStrokeW, circleStrokeColor)
            }
        }
        val omniboxTextColor = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.parseColor("#111114")
        val useEvoBlurDomainAccent = EvoThemeTokens.isLiquidGlassSearchBar(prefs)
        val domainTextColor = if (useEvoBlurDomainAccent) accentColor else omniboxTextColor
        binding.etBrowserUrl.setTextColor(omniboxTextColor)
        binding.etBrowserUrl.setHintTextColor(glassBarSecondary)
        binding.tvBrowserUrlDisplay.setTextColor(domainTextColor)
        binding.unifiedCapsuleContent.tvUnifiedDomainDisplay.setTextColor(
            if (activeTab()?.isHome != false) glassBarSecondary else domainTextColor
        )
        binding.tvMiniDomain.setTextColor(domainTextColor)
        val density = resources.displayMetrics.density
        if (dark && EvoThemeTokens.isLiquidGlassSearchBar(prefs)) {
            binding.etBrowserUrl.setShadowLayer(2.5f * density, 0f, 0.8f * density, Color.argb(145, 0, 0, 0))
            binding.tvBrowserUrlDisplay.setShadowLayer(2.5f * density, 0f, 0.8f * density, Color.argb(145, 0, 0, 0))
            binding.unifiedCapsuleContent.tvUnifiedDomainDisplay.setShadowLayer(2.5f * density, 0f, 0.8f * density, Color.argb(145, 0, 0, 0))
        } else {
            binding.etBrowserUrl.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            binding.tvBrowserUrlDisplay.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            binding.unifiedCapsuleContent.tvUnifiedDomainDisplay.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }
        binding.btnUrlClear.imageTintList = glassBarSecondaryTint
        binding.btnOmniboxPaste.imageTintList = glassBarSecondaryTint
        binding.btnVoiceSearch.imageTintList = glassBarSecondaryTint
        binding.btnOmniboxShare.imageTintList = glassBarSecondaryTint
        binding.btnBrowserReload.imageTintList = glassBarSecondaryTint
        binding.ivNavBarTabsIcon.imageTintList = toolbarTint
        binding.tvNavBarTabCount.setTextColor(primaryText)
        binding.tvNavBarTabsLabel.setTextColor(primaryText)
        binding.ivNavBarForwardIcon.imageTintList = toolbarTint
        binding.tvNavBarForwardLabel.setTextColor(primaryText)
        binding.ivNavBarHomeIcon.imageTintList = toolbarTint
        binding.tvNavBarHomeLabel.setTextColor(primaryText)
        binding.ivNavBarMenuIcon.imageTintList = toolbarTint
        binding.tvNavBarMenuLabel.setTextColor(primaryText)
        applyColorOsIconChips(dark, blurEnabled)
        applyToolbarLayout()
        val activeThemeTab = activeTab()
        val isGlassToolbar = EvoThemeTokens.isLiquidGlassSearchBar(prefs) &&
            activeThemeTab?.isIncognito != true
        toolbarContrastController.onTabSwitched(
            tabId = activeThemeTab?.id,
            webView = activeThemeTab?.webView,
            isHome = activeThemeTab?.isHome != false,
            isLightMode = !dark,
            isGlassSurface = isGlassToolbar
        )
        binding.btnTabsDone.setTextColor(accentColor)
        configureUndoCloseBannerSurface(dark)
        renderGroupTabStrip()
        binding.tvUndoCloseTabLabel.setTextColor(primaryText)
        binding.btnUndoCloseTab.setTextColor(accentColor)
        binding.btnManagerAction1.setTextColor(accentColor)
        binding.btnManagerAction2.setTextColor(accentColor)
        binding.btnCopyPageSource.setTextColor(accentColor)
        val reportColor = shieldStateColor(currentShieldState(null))
        binding.btnShieldsUpdateLists.setTextColor(EvoGlassHelper.EMERALD_SECURITY)
        binding.ivShieldsPanelIcon.imageTintList = ColorStateList.valueOf(shieldStateColor())

        binding.privacyDashboardCard.privacyAnalogArc.setStyle(isDark = homeDark)
        binding.privacyDashboardCard.ivPrivacyChevron.imageTintList = ColorStateList.valueOf(homePrimaryText)
        binding.privacyDashboardCard.tvPrivacyReportSummary.setTextColor(homePrimaryText)
        binding.privacyDashboardCard.tvPrivacyReportDetail.setTextColor(homeSecondaryText)
        binding.privacyDashboardCard.homePrivacyReportCard.background = makeStartPageGlassDrawable(homeDark, 22f)
        binding.privacyDashboardCard.homePrivacyReportCard.clipToOutline = true
        binding.privacyDashboardCard.homePrivacyReportCard.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (view.width > 0 && view.height > 0) {
                    val r = minOf(22f * density, minOf(view.width, view.height) * 0.5f)
                    outline.setRoundRect(0, 0, view.width, view.height, r)
                }
            }
        }

        val greetingColor = if (homeDark) Color.WHITE else Color.BLACK
        binding.tvHomeTechTitle.setTextColor(homePrimaryText)
        binding.tvHomeProfileGreeting.setTextColor(homePrimaryText)
        binding.tvHomeProfileTagline.setTextColor(homeSecondaryText)
        binding.homeEditorialHeader.tvHomeEditorialGreeting.setTextColor(greetingColor)
        binding.homeEditorialHeader.tvHomeDateLabel.setTextColor(homeSecondaryText)
        FontManager.applyTextStyle(binding.homeEditorialHeader.tvHomeDateLabel, this, weight = 700)
        updateFavoritesEditButtonStyle(homeDark, homeSectionHeaderColor)
        binding.etHomeUrl.setTextColor(homePrimaryText)
        binding.etHomeUrl.setHintTextColor(homeSecondaryText)
        listOf(
            binding.tvFavoritesHeading,
            binding.tvPrivacyHeading,
            binding.homeQuickAccessDock.tvQuickAccessHeading,
            binding.tvFrequentHeading
        ).forEach { heading ->
            heading.setTextColor(homeSectionHeaderColor)
            FontManager.applyTextStyle(heading, this, weight = 700)
        }

        binding.tabSwipeHud.background = if (isLiquidGlass) {
            makeLiquidGlassCardDrawable(dark, isIncognito, 22f)
        } else {
            makeGlassCardDrawable(dark, accentColor, 22f, 120)
        }
        binding.tabSwipeHud.setTextColor(primaryText)
        EvoGlassHelper.applySoftShadow(binding.tabSwipeHud, 3f)

        binding.homeQuickAccessDock.homeQuickAccessCard.background = makeStartPageGlassDrawable(homeDark, 21f)
        binding.homeQuickAccessDock.homeQuickAccessCard.clipToOutline = true
        binding.homeQuickAccessDock.homeQuickAccessCard.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (view.width > 0 && view.height > 0) {
                    val r = minOf(21f * density, minOf(view.width, view.height) * 0.5f)
                    outline.setRoundRect(0, 0, view.width, view.height, r)
                }
            }
        }
        val quickDividerColor = if (homeDark) Color.parseColor("#30FFFFFF") else Color.parseColor("#15000000")
        binding.homeQuickAccessDock.quickAccessDiv1.setBackgroundColor(quickDividerColor)
        binding.homeQuickAccessDock.quickAccessDiv2.setBackgroundColor(quickDividerColor)
        binding.homeQuickAccessDock.btnQuickBookmarks.background = null
        binding.homeQuickAccessDock.btnQuickHistory.background = null
        binding.homeQuickAccessDock.btnQuickDownloads.background = null
        binding.homeQuickAccessDock.tvQuickBookmarksLabel.setTextColor(homePrimaryText)
        binding.homeQuickAccessDock.tvQuickHistoryLabel.setTextColor(homePrimaryText)
        binding.homeQuickAccessDock.tvQuickDownloadsLabel.setTextColor(homePrimaryText)

        binding.sheetDragHandle.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 99f * resources.displayMetrics.density
            setColor(if (dark) Color.argb(95, 255, 255, 255) else Color.argb(65, 0, 0, 0))
        }
        binding.edgeHandlePill.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 99f * resources.displayMetrics.density
            setColor(if (dark) Color.argb(145, 255, 255, 255) else Color.argb(115, 20, 20, 24))
        }
        binding.cardSheetQuickNav.background = if (EvoThemeTokens.isLiquidGlassMenuSheets(prefs)) {
            makeLiquidGlassCardDrawable(dark, isIncognito, 22f)
        } else {
            EvoGlassHelper.makeMenuGroupCard(
                context = this, isDark = dark, cornerDp = 22f, isIncognito = isIncognito
            )
        }
        binding.cardSheetQuickNav.clipToOutline = true
        binding.cardSheetQuickNav.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        binding.toolsFolderCard.background = null
        configureToolsFolderGlassSurface(dark, isIncognito, accentColor)
        binding.btnSheetEditToggle.setTextColor(accentColor)
        binding.btnSheetResetDefault.setTextColor(Color.parseColor("#FF453A"))
        binding.btnToolsFolderEdit.setTextColor(accentColor)
        if (binding.bottomSheetMenuOverlay.visibility == View.VISIBLE) {
            renderBottomSheetMenu()
        }

        if (isLiquidGlass) {
            binding.shieldsCard.background = makeLiquidGlassCardDrawable(dark, isIncognito, 24f)
            binding.managerCard.background = makeLiquidGlassCardDrawable(dark, isIncognito, 24f)
            binding.pageSourceCard.background = makeLiquidGlassCardDrawable(dark, isIncognito, 24f)
            binding.customModalCard.background = makeLiquidGlassCardDrawable(dark, isIncognito, 24f)
            binding.tabSortPopupCard.background = makeLiquidGlassCardDrawable(dark, isIncognito, 22f)
            EvoGlassHelper.applySoftShadow(binding.shieldsCard, if (dark) 8f else 0f, isDark = dark)
            EvoGlassHelper.applySoftShadow(binding.managerCard, if (dark) 8f else 0f, isDark = dark)
            EvoGlassHelper.applySoftShadow(binding.pageSourceCard, if (dark) 8f else 0f, isDark = dark)
            EvoGlassHelper.applySoftShadow(binding.customModalCard, if (dark) 8f else 0f, isDark = dark)
        } else {
            binding.shieldsCard.background = makeGlassCardDrawable(dark, shieldStateColor(), 24f)
            binding.managerCard.background = makeGlassCardDrawable(dark, accentColor, 24f)
            binding.pageSourceCard.background = makeGlassCardDrawable(dark, accentColor, 24f)
            binding.customModalCard.background = makeGlassCardDrawable(dark, accentColor, 24f)
            binding.tabSortPopupCard.background = makeGlassCardDrawable(dark, accentColor, 22f)
        }
        EvoGlassHelper.applySoftShadow(binding.tabSortPopupCard, if (dark) 4f else 0f, isDark = dark)

        binding.btnShieldsCustomRules.background = if (isLiquidGlass) makeLiquidGlassCardDrawable(dark, isIncognito, 20f) else makeGlassCardDrawable(dark, accentColor, 20f)
        binding.btnShieldsAddToHome.background = if (isLiquidGlass) makeLiquidGlassCardDrawable(dark, isIncognito, 20f) else makeGlassCardDrawable(dark, accentColor, 20f)
        binding.btnShieldsClearSiteData.background = makeGlassCardDrawable(dark, Color.parseColor("#FF3B30"), 20f, 110)
        binding.btnShieldsUpdateLists.background = makeGlassCardDrawable(dark, EvoGlassHelper.EMERALD_SECURITY, 20f, 110)
        binding.btnTabsAddNormal.background = if (isLiquidGlass) makeLiquidGlassCardDrawable(dark, isIncognito, 20f) else makeGlassCardDrawable(dark, accentColor, 20f)
        binding.btnTabsAddIncognito.background = if (isLiquidGlass) makeLiquidGlassCardDrawable(dark, true, 20f) else makeGlassCardDrawable(dark, privateAccentColor(dark), 20f, 110)
        binding.btnTabsCountPill.background = if (isLiquidGlass) makeLiquidGlassCardDrawable(dark, isIncognito, 20f) else makeGlassCardDrawable(dark, accentColor, 20f)
        binding.btnTabsDone.background = if (isLiquidGlass) makeLiquidGlassCardDrawable(dark, isIncognito, 20f) else makeGlassCardDrawable(dark, accentColor, 20f)
        binding.btnTabsSelect.background = if (isLiquidGlass) makeLiquidGlassCardDrawable(dark, isIncognito, 16f) else makeGlassCardDrawable(dark, accentColor, 16f)
        binding.btnTabsSelectAll.background = if (isLiquidGlass) makeLiquidGlassCardDrawable(dark, isIncognito, 20f) else makeGlassCardDrawable(dark, accentColor, 20f)
        binding.btnTabsGroupSelected.background = if (isLiquidGlass) makeLiquidGlassCardDrawable(dark, isIncognito, 20f) else makeGlassCardDrawable(dark, accentColor, 20f)
        binding.btnTabsCloseSelected.background = makeGlassCardDrawable(dark, Color.parseColor("#FF3B30"), 20f, 120)
        binding.btnCopyPageSource.background = if (isLiquidGlass) makeLiquidGlassCardDrawable(dark, isIncognito, 20f) else makeGlassCardDrawable(dark, accentColor, 20f)
        binding.btnManagerAction1.background = if (isLiquidGlass) makeLiquidGlassCardDrawable(dark, isIncognito, 20f) else makeGlassCardDrawable(dark, accentColor, 20f)
        binding.btnManagerAction2.background = if (isLiquidGlass) makeLiquidGlassCardDrawable(dark, isIncognito, 20f) else makeGlassCardDrawable(dark, accentColor, 20f)

        val switchThumbTint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Color.WHITE, Color.parseColor("#E5E5EA"))
        )
        val switchTrackTint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(accentColor, Color.argb(90, 142, 142, 147))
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
        binding.punchHoleDownloadIndicator.setAccentColor(accentColor)

        binding.tvHomeTechTitle.text = if (isIncognito) {
            getString(R.string.browser_incognito_title)
        } else {
            getString(R.string.browser_home_title)
        }
        binding.etBrowserUrl.hint = getString(R.string.browser_search_hint)

        updateAddressBarTextForCurrentFocus()
        updatePrivacyReportCard()
        updateYoutubeToggleUi()
        applyHomepageCustomization()

        tabs.forEach { tab ->
            val wv = tab.webView ?: return@forEach
            val tabBg = when {
                tab.isIncognito && !dark -> Color.parseColor("#E8E8EE")
                tab.isIncognito -> Color.parseColor("#121118")
                dark -> Color.BLACK
                else -> Color.WHITE
            }
            wv.setBackgroundColor(tabBg)
            applyWebViewColorScheme(wv, dark)
        }
        updateOmniboxSecurityIcon()
        updateBarVisibilityForActiveTab()
        updateNavButtons()
    }

    private fun isLikelyVideoPage(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return try {
            val uri = Uri.parse(url)
            val host = uri.host?.lowercase(Locale.US)
                ?.removePrefix("www.")
                ?.removePrefix("m.")
                .orEmpty()
            val path = uri.path?.lowercase(Locale.US).orEmpty()
            host == "youtube.com" ||
                host == "youtu.be" ||
                host == "youtube-nocookie.com" ||
                host == "instagram.com" ||
                host == "vimeo.com" ||
                host == "twitch.tv" ||
                host == "tiktok.com" ||
                host == "dailymotion.com" ||
                host == "rumble.com" ||
                host == "kick.com" ||
                host == "bilibili.com" ||
                host == "netflix.com" ||
                path.contains("/shorts") ||
                path.contains("/reels") ||
                path.contains("/reel/") ||
                path.endsWith(".mp4") ||
                path.endsWith(".webm") ||
                path.endsWith(".m3u8") ||
                path.endsWith(".mpd")
        } catch (_: Exception) {
            false
        }
    }

    private fun shouldAllowLiveBarBlur(): Boolean {
        if (!EvoGlassHelper.isBlurAllowed(this, prefs)) return false
        if (isFullscreenVideoActive()) return false
        return true
    }

    private fun syncBackdropVideoPlaybackPulse() {
        val active = activeTab()
        val playingInlineVideo = !isFinishing &&
            !isDestroyed &&
            !isFullscreenVideoActive() &&
            active != null &&
            !active.isHome &&
            VideoJsBridge.getCachedPlaybackState(active.webView).let { it.hasVideo && it.isPlaying }
        binding.browserBackdropSource.setVideoPlaybackActive(playingInlineVideo)
    }

    private fun opaqueSurfaceColorForTheme(
        isDark: Boolean,
        isIncognito: Boolean,
        isSheetSurface: Boolean = false
    ): Int {
        return when {
            isIncognito && !isDark -> Color.parseColor("#ECEAF4")
            isIncognito -> Color.parseColor("#1C1928")
            isDark && isSheetSurface -> Color.parseColor("#0B0B0E")
            isDark -> Color.BLACK
            else -> Color.WHITE
        }
    }

    private fun clearFrostedBackdropToDrawable(
        view: FrostedBackdropView,
        drawable: Drawable?,
        elevationDp: Float = 0f
    ) {
        view.configureSurface(
            source = null,
            blurMode = false,
            tintOverlayColor = Color.TRANSPARENT,
            fallbackFillColor = Color.TRANSPARENT,
            windowClearColor = Color.TRANSPARENT,
            borderColor = Color.TRANSPARENT,
            borderMode = FrostedBackdropView.BorderMode.NONE,
            topCornerDp = 0f,
            bottomCornerDp = 0f
        )
        view.background = drawable
        EvoGlassHelper.applySoftShadow(view, elevationDp)
    }

    private fun updateBarProgressForMorphState() {
        val tab = activeTab()
        val useDock = shouldUseUnifiedDockBarSurface() && addressBarMorphController.isExpanded
        if (tab != null && !tab.isHome && tab.isLoading && tab.loadProgress in 1..99) {
            if (useDock) {
                binding.blurOmniboxPill.clearLoadingProgress()
                binding.blurFlushBarSurface.setLoadingProgress(tab.loadProgress)
            } else {
                binding.blurFlushBarSurface.clearLoadingProgress()
                binding.blurOmniboxPill.setLoadingProgress(tab.loadProgress)
            }
        } else {
            binding.blurOmniboxPill.clearLoadingProgress()
            binding.blurFlushBarSurface.clearLoadingProgress()
        }
    }

    private fun applyOmniboxDockPillVisualState(@Suppress("UNUSED_PARAMETER") isSettled: Boolean) {
        if (!shouldUseUnifiedDockBarSurface()) return
        // In DOCK mode, blurFlushBarSurface is the single unified bar surface; keep inner pills
        // strictly transparent at all times to prevent overlapping double-bars or 2nd-line artifacts.
        listOf(
            binding.blurTabsPill,
            binding.blurOmniboxPill,
            binding.blurMenuPill,
            binding.blurExpandedNavRow
        ).forEach { pill ->
            if (pill.background != null) {
                clearFrostedBackdropToDrawable(pill, null, 0f)
            }
        }
    }

    private fun updatePillLoadingProgress(progressPercent: Int) {
        val clamped = progressPercent.coerceIn(0, 100)
        val useDock = shouldUseUnifiedDockBarSurface() && addressBarMorphController.isExpanded
        if (useDock) {
            binding.blurOmniboxPill.clearLoadingProgress()
            binding.blurFlushBarSurface.setLoadingProgress(clamped)
        } else {
            binding.blurFlushBarSurface.clearLoadingProgress()
            binding.blurOmniboxPill.setLoadingProgress(clamped)
        }
        if (binding.browserHomeView.visibility == View.VISIBLE && binding.homeSearchPill.visibility == View.VISIBLE) {
            homeSearchProgressDrawable?.setProgress(clamped)
        } else {
            homeSearchProgressDrawable?.clearImmediately()
        }
    }

    private fun clearPillLoadingProgressImmediate() {
        binding.blurMiniToolbarPill.clearLoadingProgress()
        binding.blurOmniboxPill.clearLoadingProgress()
        binding.blurFlushBarSurface.clearLoadingProgress()
        homeSearchProgressDrawable?.clearImmediately()
    }

    private fun applyGlassBarSurfaceForActiveTab() {
        val isIncognito = activeTab()?.isIncognito == true
        val dark = isDarkUi()
        val accentColor = activeAccentColor()
        binding.blurMiniToolbarPill.setProgressAccentColor(accentColor)
        binding.blurOmniboxPill.setProgressAccentColor(accentColor)
        binding.blurFlushBarSurface.setProgressAccentColor(accentColor)
        homeSearchProgressDrawable?.setAccentColor(accentColor)
        val searchStyle = prefs.bottomSearchBarStyle
        val useLiquidSearchBar = EvoThemeTokens.isLiquidGlassSearchBar(prefs)
        val allowLiveBlur = shouldAllowLiveBarBlur() && useLiquidSearchBar && searchStyle.isBlurLike()
        val effectiveStyle = if (allowLiveBlur) {
            PrefsManager.SurfaceStyle.LIQUID_GLASS
        } else {
            PrefsManager.SurfaceStyle.OPAQUE
        }
        val opaqueColor = opaqueSurfaceColorForTheme(dark, isIncognito)
        val accentTint = if (prefs.glassTintMode == PrefsManager.GlassTintMode.ACCENT) accentColor else null

        if (!allowLiveBlur) {
            listOf(
                binding.blurFindInPageBar,
                binding.blurSuggestionsCard,
                binding.tabSwitcherOverlay
            ).forEach { overlayBlur ->
                if (overlayBlur.visibility != View.VISIBLE) {
                    overlayBlur.setBlurAutoUpdate(false)
                    overlayBlur.setBlurEnabled(false)
                }
            }
        }
        if (DebugPerfMonitor.isEnabled) {
            DebugPerfMonitor.activeHostHint = DebugPerfMonitor.hashHost(activeTab()?.currentHost)
            DebugPerfMonitor.blurActiveHint = allowLiveBlur
            DebugPerfMonitor.barHiddenHint = isBarHiddenByScroll || (isAppModeFullscreenActive && canAutoHideAppModeBar() && !isAppModeBarTemporarilyRevealed)
        }
        val barStyle = prefs.barStyle
        val useUnifiedSurface = shouldUseUnifiedDockBarSurface()
        if (lastUnifiedDockSurfaceApplied != useUnifiedSurface || lastBarStyleApplied != barStyle) {
            applyToolbarLayout()
        }
        val layoutMode = effectiveToolbarLayoutMode()
        val backdropSource = binding.browserBackdropSource

        applyLiquidGlassFrostedSurface(
            view = binding.blurMiniToolbarPill,
            backdropSource = backdropSource,
            style = effectiveStyle,
            isDark = dark,
            isIncognito = isIncognito,
            opaqueSurfaceColor = opaqueColor,
            blurRadiusDp = 28f,
            topCornerRadiusDp = 17f,
            bottomCornerRadiusDp = 17f,
            borderMode = FrostedBackdropView.BorderMode.ALL,
            accentTintColor = accentTint,
            forceLiquidGlass = useLiquidSearchBar
        )
        val lightBarOuterGlow = !dark && prefs.opaqueRimGlowEnabled
        EvoGlassHelper.applySoftShadow(binding.blurMiniToolbarPill, 0f, isDark = dark)
        EvoGlassHelper.applySoftShadow(binding.btnMiniToolbarPill, if (dark) 13f else 0f, isDark = dark)
        binding.browserFrameWrapper.setLightOuterGlowEnabled(lightBarOuterGlow)

        configurePasswordOverlaysGlass(
            style = effectiveStyle,
            isDark = dark,
            isIncognito = isIncognito,
            opaqueColor = opaqueColor,
            accentColor = accentColor,
            accentTint = accentTint
        )

        val isTopDock = layoutMode == PrefsManager.BrowserBarLayout.TOP
        val dockTopCornerDp = if (isTopDock) 0f else 18f
        val dockBottomCornerDp = if (isTopDock) 18f else 0f
        val dockBorderMode = if (isTopDock) {
            FrostedBackdropView.BorderMode.BOTTOM_AND_SIDES
        } else {
            FrostedBackdropView.BorderMode.TOP_AND_SIDES
        }
        binding.evoToolbarContainer.background = null
        binding.evoBottomChrome.background = null
        EvoGlassHelper.applySoftShadow(binding.evoToolbarContainer, 0f)

        if (useUnifiedSurface) {
            binding.blurFlushBarSurface.background = null
            applyLiquidGlassFrostedSurface(
                view = binding.blurFlushBarSurface,
                backdropSource = backdropSource,
                style = effectiveStyle,
                isDark = dark,
                isIncognito = isIncognito,
                opaqueSurfaceColor = opaqueColor,
                blurRadiusDp = 28f,
                topCornerRadiusDp = dockTopCornerDp,
                bottomCornerRadiusDp = dockBottomCornerDp,
                borderMode = dockBorderMode,
                accentTintColor = accentTint,
                forceLiquidGlass = useLiquidSearchBar
            )
            EvoGlassHelper.applySoftShadow(binding.blurFlushBarSurface, 0f, isDark = dark)
            binding.evoToolbarContainer.configureLightOuterGlow(
                enabled = lightBarOuterGlow,
                unifiedDock = true,
                topLayout = isTopDock,
                dockTopCornerDp = dockTopCornerDp,
                dockBottomCornerDp = dockBottomCornerDp
            )

            // Strictly ONE seamless dock surface: strip all backgrounds/strokes from inner wrappers & pills.
            binding.evoToolbarInner.background = null
            binding.omniboxPill.background = null
            binding.expandedNavRowContent.background = null
            listOf(
                binding.blurTabsPill,
                binding.blurOmniboxPill,
                binding.blurMenuPill,
                binding.blurExpandedNavRow
            ).forEach { pill ->
                clearFrostedBackdropToDrawable(
                    view = pill,
                    drawable = null,
                    elevationDp = 0f
                )
            }
            updateBarProgressForMorphState()
            return
        }

        clearFrostedBackdropToDrawable(binding.blurFlushBarSurface, null, 0f)
        binding.blurFlushBarSurface.clearLoadingProgress()
        updateBarProgressForMorphState()

        listOf(
            binding.blurTabsPill,
            binding.blurOmniboxPill,
            binding.blurMenuPill,
            binding.blurExpandedNavRow
        ).forEach { pill ->
            pill.background = null
            applyLiquidGlassFrostedSurface(
                view = pill,
                backdropSource = backdropSource,
                style = effectiveStyle,
                isDark = dark,
                isIncognito = isIncognito,
                opaqueSurfaceColor = opaqueColor,
                blurRadiusDp = 28f,
                topCornerRadiusDp = 999f,
                bottomCornerRadiusDp = 999f,
                borderMode = FrostedBackdropView.BorderMode.ALL,
                accentTintColor = accentTint,
                forceLiquidGlass = useLiquidSearchBar
            )
            EvoGlassHelper.applySoftShadow(pill, if (dark && useLiquidSearchBar) 4f else 0f, isDark = dark)
        }
        binding.evoToolbarContainer.configureLightOuterGlow(
            enabled = lightBarOuterGlow,
            unifiedDock = false,
            topLayout = isTopDock,
            dockTopCornerDp = 999f,
            dockBottomCornerDp = 999f
        )
    }

    private fun updatePrivacyReportCard() {
        val count = prefs.totalBlockedLifetime + totalBlockedCount.get()
        val savedBytes = count * 4300L
        val savedLabel = when {
            savedBytes >= 1024L * 1024L -> {
                String.format(Locale.US, "%.1f MB", savedBytes / (1024.0 * 1024.0))
            }
            savedBytes > 0L -> {
                "${(savedBytes / 1024L).coerceAtLeast(1L)} KB"
            }
            else -> "0 KB"
        }
        val formattedCount = java.text.NumberFormat.getIntegerInstance(Locale.US).format(count)
        val shieldStatus = if (prefs.adBlockEnabled) "Shields Active" else "Shields Paused"
        binding.privacyDashboardCard.tvPrivacyReportSummary.text = "$formattedCount Trackers Blocked"
        binding.privacyDashboardCard.tvPrivacyReportDetail.text = "$savedLabel Saved  •  $shieldStatus"
        binding.privacyDashboardCard.privacyAnalogArc.setTelemetry(
            blockedCount = count,
            shieldsActive = prefs.adBlockEnabled
        )
    }

    private fun styleFrostedStatusChip(
        chip: View,
        icon: ImageView,
        label: TextView,
        active: Boolean,
        dark: Boolean,
        accent: Int
    ) {
        val density = resources.displayMetrics.density
        val fill = if (dark) Color.parseColor("#25FFFFFF") else Color.parseColor("#1F000000")
        val border = if (active) {
            ColorUtils.setAlphaComponent(accent, if (dark) 96 else 84)
        } else {
            if (dark) Color.parseColor("#28FFFFFF") else Color.parseColor("#1A000000")
        }
        chip.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 15f * density
            setColor(fill)
            setStroke((1f * density).roundToInt().coerceAtLeast(1), border)
        }
        val activeText = if (dark) Color.parseColor("#F2F2F7") else Color.parseColor("#1C1C1E")
        val inactiveText = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val mutedAccent = ColorUtils.setAlphaComponent(accent, 210)
        icon.imageTintList = ColorStateList.valueOf(if (active) mutedAccent else inactiveText)
        label.setTextColor(if (active) activeText else inactiveText)
    }

    private fun updateYoutubeToggleUi() {
        val showYt = prefs.showYoutubeSearchChip &&
            prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.YOUTUBE_CHIP)
        if (!showYt) {
            if (!prefs.showYoutubeSearchChip && prefs.youtubeSearchMode) prefs.youtubeSearchMode = false
            binding.btnYoutubeToggle.visibility = View.GONE
            binding.etHomeUrl.hint = getString(R.string.browser_search_hint)
            updateSearchChipsRowVisibility()
            return
        }
        binding.btnYoutubeToggle.visibility = View.VISIBLE
        val active = prefs.youtubeSearchMode
        val dark = isDarkUi()
        val accent = activeAccentColor()
        styleFrostedStatusChip(
            chip = binding.btnYoutubeToggle,
            icon = binding.ivYoutubeToggleIcon,
            label = binding.tvYoutubeToggleLabel,
            active = active,
            dark = dark,
            accent = accent
        )
        if (active) {
            binding.tvYoutubeToggleLabel.text = getString(R.string.browser_youtube_mode_on)
            binding.etHomeUrl.hint = getString(R.string.browser_youtube_search_hint)
        } else {
            binding.tvYoutubeToggleLabel.text = "YouTube"
            binding.etHomeUrl.hint = getString(R.string.browser_search_hint)
        }
        updateSearchChipsRowVisibility()
    }

    private fun updateStartPageDnsChipUi() {
        try {
        if (!prefs.showStartPageDnsChip) {
            binding.btnStartPageDnsChip.visibility = View.GONE
            updateSearchChipsRowVisibility()
            return
        }
        binding.btnStartPageDnsChip.visibility = View.VISIBLE
        val isActiveDoh = prefs.activeSecureDnsEndpoint() != null
        val shortName = prefs.activeSecureDnsShortName()
        binding.tvStartPageDnsLabel.text = "DNS: $shortName"

        val dark = isDarkUi()
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density
        (binding.btnStartPageDnsChip.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            val needStartMargin = binding.btnYoutubeToggle.visibility == View.VISIBLE
            val desired = if (needStartMargin) (8 * density).toInt() else 0
            if (lp.marginStart != desired) {
                lp.marginStart = desired
                binding.btnStartPageDnsChip.layoutParams = lp
            }
        }
        styleFrostedStatusChip(
            chip = binding.btnStartPageDnsChip,
            icon = binding.ivStartPageDnsIcon,
            label = binding.tvStartPageDnsLabel,
            active = isActiveDoh,
            dark = dark,
            accent = accent
        )
        updateSearchChipsRowVisibility()
    
        } catch (_: Throwable) {
            // UI refresh must never take the app down.
        }
    }

    private fun updateSearchChipsRowVisibility() {
        val anyVisible = binding.btnYoutubeToggle.visibility == View.VISIBLE ||
            binding.btnStartPageDnsChip.visibility == View.VISIBLE
        binding.homeSearchChipsRow.visibility = if (anyVisible) View.VISIBLE else View.GONE
    }

    private fun shouldHideOmniboxPillOnStartPage(): Boolean {
        val isHome = activeTab()?.isHome != false
        val isEditingOmnibox = isOmniboxEditing || binding.etBrowserUrl.hasFocus()
        return isHome && !isEditingOmnibox
    }

    private fun syncOmniboxPillStartPageVisibility(animated: Boolean) {
        val hideOmnibox = shouldHideOmniboxPillOnStartPage()
        val prevHidden = isOmniboxPillHiddenForStartPage
        isOmniboxPillHiddenForStartPage = hideOmnibox
        addressBarMorphController.preserveSidePillsForHiddenOmnibox = hideOmnibox

        val layoutMode = effectiveToolbarLayoutMode()
        val isTwoRowBottom = layoutMode == PrefsManager.BrowserBarLayout.BOTTOM
        val isEditingNow = isOmniboxEditing || binding.etBrowserUrl.hasFocus()
        val isDockStyle = prefs.barStyle == PrefsManager.BarStyle.DOCK
        val density = resources.displayMetrics.density
        val sideChromePad = (8f * density).roundToInt()

        if (!isTwoRowBottom) {
            val hideSidePills = (AddressBarMorphController.UNIFIED_CAPSULE_BAR && isDockStyle && !hideOmnibox) || isEditingNow
            val desiredSideVis = if (hideSidePills) View.GONE else View.VISIBLE
            if (binding.blurTabsPill.visibility != desiredSideVis) {
                binding.blurTabsPill.visibility = desiredSideVis
            }
            if (binding.blurMenuPill.visibility != desiredSideVis) {
                binding.blurMenuPill.visibility = desiredSideVis
            }
            val desiredChromePad = when {
                isDockStyle -> sideChromePad
                AddressBarMorphController.UNIFIED_CAPSULE_BAR && !isEditingNow && !hideOmnibox -> 0
                else -> sideChromePad
            }
            if (binding.evoBottomChrome.paddingLeft != desiredChromePad ||
                binding.evoBottomChrome.paddingRight != desiredChromePad
            ) {
                binding.evoBottomChrome.setPadding(desiredChromePad, 0, desiredChromePad, 0)
            }
        }

        val slot = binding.omniboxSlot
        val translatePx = AnimationConstants.OMNIBOX_PILL_TRANSLATE_DP * density *
            if (layoutMode == PrefsManager.BrowserBarLayout.TOP) -1f else 1f
        val hiddenVis = if (isTwoRowBottom) View.GONE else View.INVISIBLE

        if (hideOmnibox) {
            if (animated && prevHidden == false && slot.visibility == View.VISIBLE) {
                slot.animate().cancel()
                slot.animate()
                    .alpha(0f)
                    .translationY(translatePx)
                    .setDuration(AnimationConstants.OMNIBOX_PILL_HIDE_MS)
                    .setInterpolator(DecelerateInterpolator())
                    .setUpdateListener { binding.evoToolbarContainer.invalidate() }
                    .withEndAction {
                        if (shouldHideOmniboxPillOnStartPage()) {
                            slot.visibility = if (effectiveToolbarLayoutMode() == PrefsManager.BrowserBarLayout.BOTTOM) {
                                View.GONE
                            } else {
                                View.INVISIBLE
                            }
                            slot.alpha = 0f
                            slot.translationY = translatePx
                            binding.evoToolbarContainer.invalidate()
                        }
                    }
                    .start()
            } else if (!animated || prevHidden != true || slot.visibility == View.VISIBLE || (slot.visibility != hiddenVis && slot.alpha <= 0.01f)) {
                slot.animate().cancel()
                slot.alpha = 0f
                slot.translationY = translatePx
                if (slot.visibility != hiddenVis) {
                    slot.visibility = hiddenVis
                }
                binding.evoToolbarContainer.invalidate()
            }
        } else {
            if (animated && prevHidden == true && slot.visibility != View.VISIBLE) {
                slot.animate().cancel()
                slot.alpha = 0f
                slot.translationY = translatePx
                slot.visibility = View.VISIBLE
                binding.evoToolbarContainer.invalidate()
                slot.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(AnimationConstants.OMNIBOX_PILL_SHOW_MS)
                    .setInterpolator(DecelerateInterpolator())
                    .setUpdateListener { binding.evoToolbarContainer.invalidate() }
                    .withEndAction { binding.evoToolbarContainer.invalidate() }
                    .start()
            } else if (!animated || prevHidden != false || slot.visibility != View.VISIBLE) {
                slot.animate().cancel()
                slot.alpha = 1f
                slot.translationY = 0f
                if (slot.visibility != View.VISIBLE) {
                    slot.visibility = View.VISIBLE
                }
                binding.evoToolbarContainer.invalidate()
            }
        }
    }

    private fun updateBarVisibilityForActiveTab() {
        val isHome = activeTab()?.isHome != false
        val isSheetShowing = binding.bottomSheetMenuOverlay.visibility == View.VISIBLE
        val scrollMode = prefs.scrollToolbarMode
        val desiredLayoutMode = effectiveToolbarLayoutMode()
        if (lastEffectiveToolbarLayoutMode != desiredLayoutMode) {
            applyToolbarLayout()
            updateGroupTabStripPosition()
        }
        syncOmniboxPillStartPageVisibility(
            animated = !isSheetShowing &&
                !isFullscreenVideoActive() &&
                !shouldHideBarForIme()
        )
        if (isFullscreenVideoActive()) {
            binding.evoToolbarContainer.animate().cancel()
            addressBarMorphController.setExpanded(true, animated = false)
            binding.evoToolbarContainer.translationY = 0f
            binding.evoToolbarContainer.alpha = 1f
            binding.evoToolbarContainer.visibility = View.GONE
            binding.btnBarEdgeHandle.visibility = View.GONE
            binding.btnMiniToolbarPill.visibility = View.GONE
        } else if (shouldHideBarForIme()) {
            binding.evoToolbarContainer.animate().cancel()
            addressBarMorphController.setExpanded(true, animated = false)
            binding.evoToolbarContainer.translationY = 0f
            binding.evoToolbarContainer.alpha = 1f
            binding.evoToolbarContainer.visibility = View.GONE
            binding.btnBarEdgeHandle.visibility = View.GONE
            binding.btnMiniToolbarPill.visibility = View.GONE
        } else if ((isImmersiveFullscreenLocked || isSiteFullscreen) &&
            !isHome &&
            !isImmersiveBarExplicitlyExpanded &&
            !isOmniboxEditing &&
            !binding.etBrowserUrl.hasFocus()
        ) {
            isBarHiddenByScroll = true
            binding.evoToolbarContainer.animate().cancel()
            binding.evoToolbarContainer.translationY = 0f
            binding.evoToolbarContainer.alpha = 1f
            binding.evoToolbarContainer.visibility = if (isSheetShowing) View.INVISIBLE else View.VISIBLE
            binding.btnBarEdgeHandle.visibility = View.GONE
            binding.btnMiniToolbarPill.visibility = View.GONE
            addressBarMorphController.setExpanded(false, animated = false)
        } else if (isAppModeFullscreenActive && !isHome && !isAppModeBarTemporarilyRevealed && canAutoHideAppModeBar()) {
            binding.evoToolbarContainer.animate().cancel()
            binding.evoToolbarContainer.translationY = 0f
            binding.evoToolbarContainer.alpha = 1f
            if (scrollMode == PrefsManager.ScrollToolbarMode.MINIMIZE) {
                binding.evoToolbarContainer.visibility = if (isSheetShowing) View.INVISIBLE else View.VISIBLE
                addressBarMorphController.setExpanded(false, animated = true)
            } else {
                binding.evoToolbarContainer.visibility = View.GONE
            }
            updateEdgeHandleVisibility()
        } else {
            if (isHome || !canAutoHideActiveTab()) {
                isBarHiddenByScroll = false
                if (isHome) {
                    isAppModeFullscreenActive = false
                    isAppModeBarTemporarilyRevealed = false
                    mainHandler.removeCallbacks(appModeHideRunnable)
                }
                binding.evoToolbarContainer.animate().cancel()
                binding.evoToolbarContainer.translationY = 0f
                binding.evoToolbarContainer.alpha = 1f
                addressBarMorphController.setExpanded(true, animated = false)
            }
            if (!isBarHiddenByScroll || (isAppModeFullscreenActive && (!canAutoHideAppModeBar() || isAppModeBarTemporarilyRevealed))) {
                binding.evoToolbarContainer.visibility = if (isSheetShowing) View.INVISIBLE else View.VISIBLE
                binding.evoToolbarContainer.translationY = 0f
                binding.evoToolbarContainer.alpha = 1f
                binding.btnBarEdgeHandle.visibility = View.GONE
                binding.btnMiniToolbarPill.visibility = View.GONE
                addressBarMorphController.setExpanded(true, animated = true)
            } else {
                if (scrollMode == PrefsManager.ScrollToolbarMode.MINIMIZE) {
                    binding.evoToolbarContainer.visibility = if (isSheetShowing) View.INVISIBLE else View.VISIBLE
                    binding.evoToolbarContainer.translationY = 0f
                    binding.evoToolbarContainer.alpha = 1f
                    addressBarMorphController.setExpanded(false, animated = false)
                }
                updateEdgeHandleVisibility()
            }
        }
        if (isSheetShowing) {
            if (binding.evoToolbarContainer.visibility == View.VISIBLE) {
                binding.evoToolbarContainer.visibility = View.INVISIBLE
            }
            binding.btnBarEdgeHandle.visibility = View.GONE
            binding.btnMiniToolbarPill.visibility = View.GONE
        }
        updateWebContainerBounds()
        updatePasswordOverlayPositions()
        renderGroupTabStrip()
    }

    private fun configurePasswordOverlaysGlass(
        style: PrefsManager.SurfaceStyle,
        isDark: Boolean,
        isIncognito: Boolean,
        opaqueColor: Int,
        accentColor: Int,
        accentTint: Int?
    ) {
        val backdropSource = binding.browserBackdropSource
        val useLiquidSearch = EvoThemeTokens.isLiquidGlassSearchBar(prefs)
        applyLiquidGlassFrostedSurface(
            view = binding.blurPasswordSaveBanner,
            backdropSource = backdropSource,
            style = style,
            isDark = isDark,
            isIncognito = isIncognito,
            opaqueSurfaceColor = opaqueColor,
            blurRadiusDp = 28f,
            topCornerRadiusDp = 20f,
            bottomCornerRadiusDp = 20f,
            borderMode = FrostedBackdropView.BorderMode.ALL,
            accentTintColor = accentTint,
            forceLiquidGlass = useLiquidSearch
        )
        EvoGlassHelper.applySoftShadow(binding.blurPasswordSaveBanner, if (isDark) 6f else 0f, isDark = isDark)

        applyLiquidGlassFrostedSurface(
            view = binding.blurPasswordAutofillBar,
            backdropSource = backdropSource,
            style = style,
            isDark = isDark,
            isIncognito = isIncognito,
            opaqueSurfaceColor = opaqueColor,
            blurRadiusDp = 26f,
            topCornerRadiusDp = 999f,
            bottomCornerRadiusDp = 999f,
            borderMode = FrostedBackdropView.BorderMode.ALL,
            accentTintColor = accentTint,
            forceLiquidGlass = useLiquidSearch
        )
        EvoGlassHelper.applySoftShadow(binding.blurPasswordAutofillBar, if (isDark) 5f else 0f, isDark = isDark)

        binding.ivPasswordBannerIcon.imageTintList = ColorStateList.valueOf(accentColor)
        binding.ivAutofillKeyIcon.imageTintList = ColorStateList.valueOf(accentColor)
        val density = resources.displayMetrics.density
        val btnFg = if (accentColor == Color.WHITE && isDark) Color.BLACK else Color.WHITE
        binding.btnPasswordSaveConfirm.setTextColor(btnFg)
        binding.btnPasswordSaveConfirm.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 17f * density
            setColor(accentColor)
        }
    }

    private fun updatePasswordOverlayPositions() {
        val density = resources.displayMetrics.density
        val layoutMode = effectiveToolbarLayoutMode()
        (binding.blurPasswordSaveBanner.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            val topExtra = if (layoutMode == PrefsManager.BrowserBarLayout.TOP &&
                binding.evoToolbarContainer.visibility == View.VISIBLE
            ) {
                measuredBarHeightPx(PrefsManager.BrowserBarLayout.TOP) + (8 * density).toInt()
            } else {
                (10 * density).toInt()
            }
            val desiredTop = lastInsetTopPx + topExtra
            val desiredLeft = lastInsetLeftPx + (14 * density).toInt()
            val desiredRight = lastInsetRightPx + (14 * density).toInt()
            if (lp.topMargin != desiredTop || lp.leftMargin != desiredLeft || lp.rightMargin != desiredRight) {
                lp.topMargin = desiredTop
                lp.leftMargin = desiredLeft
                lp.rightMargin = desiredRight
                binding.blurPasswordSaveBanner.layoutParams = lp
            }
        }
        (binding.blurPasswordAutofillBar.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            val desiredBottom = if (lastImeBottomPx > 0) {
                lastImeBottomPx + (8 * density).toInt()
            } else if (layoutMode != PrefsManager.BrowserBarLayout.TOP &&
                binding.evoToolbarContainer.visibility == View.VISIBLE
            ) {
                bottomToolbarGapPx() + measuredBarHeightPx(layoutMode) + (8 * density).toInt()
            } else {
                lastSystemBottomPx + (12 * density).toInt()
            }
            if (lp.bottomMargin != desiredBottom) {
                lp.bottomMargin = desiredBottom
                binding.blurPasswordAutofillBar.layoutParams = lp
            }
        }
    }

    private fun showSavePasswordBanner(
        pageUrl: String,
        domain: String,
        username: String,
        password: String,
        isUpdate: Boolean
    ) {
        pendingSaveUrl = pageUrl
        pendingSaveDomain = domain
        pendingSaveUsername = username
        pendingSavePassword = password
        binding.tvPasswordSaveTitle.text = getString(
            if (isUpdate) R.string.password_update_prompt_title else R.string.password_save_prompt_title,
            domain
        )
        binding.tvPasswordSaveSubtitle.text = if (username.isNotBlank()) {
            "$username · ${"•".repeat(password.length.coerceIn(6, 12))}"
        } else {
            "•".repeat(password.length.coerceIn(6, 12))
        }
        binding.btnPasswordSaveConfirm.text = if (isUpdate) "Update" else getString(R.string.password_save_btn)
        updatePasswordOverlayPositions()
        if (binding.blurPasswordSaveBanner.visibility != View.VISIBLE) {
            binding.blurPasswordSaveBanner.alpha = 0f
            binding.blurPasswordSaveBanner.translationY = -18f * resources.displayMetrics.density
            binding.blurPasswordSaveBanner.visibility = View.VISIBLE
            binding.blurPasswordSaveBanner.bringToFront()
            binding.blurPasswordSaveBanner.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(200L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        } else {
            binding.blurPasswordSaveBanner.bringToFront()
        }
    }

    private fun hideSavePasswordBanner() {
        pendingSaveUrl = ""
        pendingSaveDomain = ""
        pendingSaveUsername = ""
        pendingSavePassword = ""
        if (binding.blurPasswordSaveBanner.visibility == View.VISIBLE) {
            binding.blurPasswordSaveBanner.animate().cancel()
            binding.blurPasswordSaveBanner.visibility = View.GONE
            binding.blurPasswordSaveBanner.alpha = 1f
            binding.blurPasswordSaveBanner.translationY = 0f
        }
    }

    private fun showAutofillBar(credentials: List<PasswordVault.SavedCredential>) {
        if (credentials.isEmpty()) {
            hideAutofillBar()
            return
        }
        val density = resources.displayMetrics.density
        val dark = isDarkUi()
        val accent = activeAccentColor()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val chipBg = if (dark) Color.argb(38, 255, 255, 255) else Color.argb(20, 0, 0, 0)
        val chipStroke = Color.argb(64, Color.red(accent), Color.green(accent), Color.blue(accent))

        binding.passwordAutofillChipsRow.removeAllViews()
        credentials.take(4).forEachIndexed { idx, cred ->
            val label = if (cred.username.isNotBlank()) "Autofill · ${cred.username}" else "Autofill · ${cred.domain}"
            val chip = TextView(this).apply {
                text = label
                textSize = 12.5f
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
                setTextColor(primary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                maxWidth = (210 * density).toInt()
                setPadding((11 * density).toInt(), (5 * density).toInt(), (11 * density).toInt(), (5 * density).toInt())
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 15f * density
                    setColor(chipBg)
                    setStroke((0.8f * density).toInt().coerceAtLeast(1), chipStroke)
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) marginStart = (6 * density).toInt()
                }
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    val u = org.json.JSONObject.quote(cred.username)
                    val p = org.json.JSONObject.quote(cred.password)
                    activeWebView()?.evaluateJavascript("window.__evoFillLogin && window.__evoFillLogin($u, $p);", null)
                    hideAutofillBar()
                }
            }
            binding.passwordAutofillChipsRow.addView(chip)
        }
        isAutofillBarShownForTab = true
        updatePasswordOverlayPositions()
        if (binding.blurPasswordAutofillBar.visibility != View.VISIBLE) {
            binding.blurPasswordAutofillBar.alpha = 0f
            binding.blurPasswordAutofillBar.visibility = View.VISIBLE
            binding.blurPasswordAutofillBar.bringToFront()
            binding.blurPasswordAutofillBar.animate().alpha(1f).setDuration(150L).start()
        } else {
            binding.blurPasswordAutofillBar.bringToFront()
        }
    }

    private fun hideAutofillBar() {
        isAutofillBarShownForTab = false
        mainHandler.removeCallbacks(hideAutofillBarRunnable)
        binding.passwordAutofillChipsRow.removeAllViews()
        if (binding.blurPasswordAutofillBar.visibility == View.VISIBLE) {
            binding.blurPasswordAutofillBar.animate().cancel()
            binding.blurPasswordAutofillBar.visibility = View.GONE
            binding.blurPasswordAutofillBar.alpha = 1f
        }
    }

    private fun applyHomepageCustomization() {
        val density = resources.displayMetrics.density
        val isIncognito = activeTab()?.isIncognito == true
        val dark = isDarkUi()
        val accent = activeAccentColor()

        // 1. Background: Solid / Ambient / Wallpaper
        val bgMode = if (isIncognito) PrefsManager.HomeBackgroundMode.SOLID else prefs.homeBackgroundMode
        if (bgMode == PrefsManager.HomeBackgroundMode.AMBIENT) {
            binding.homeAmbientBgView.setAmbientStyle(
                presetId = prefs.homeAmbientPreset,
                isDark = dark,
                accentColor = accent
            )
            binding.homeAmbientBgView.visibility = View.VISIBLE
        } else {
            binding.homeAmbientBgView.visibility = View.GONE
        }

        val bgPath = prefs.homepageBgUri
        if (bgMode == PrefsManager.HomeBackgroundMode.WALLPAPER && bgPath.isNotBlank() && !isIncognito) {
            val dimPercent = prefs.wallpaperDimPercent
            val blurRadiusDp = if (prefs.liteModeEnabled) 0 else prefs.wallpaperBlurRadius
            val softwareBlurKey = if (!prefs.liteModeEnabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) blurRadiusDp else 0
            val cacheKey = wallpaperCacheKey()
            val dm = resources.displayMetrics
            val maxEdge = maxOf(dm.widthPixels, dm.heightPixels)

            val applyWallpaperUi: (Bitmap?) -> Unit = { bmp ->
                if (bmp != null) {
                    binding.ivHomeCustomBg.imageTintList = null
                    binding.ivHomeCustomBg.setImageBitmap(bmp)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        if (!prefs.liteModeEnabled && blurRadiusDp > 0) {
                            val px = (blurRadiusDp * density).coerceAtLeast(1f)
                            binding.ivHomeCustomBg.setRenderEffect(
                                RenderEffect.createBlurEffect(px, px, Shader.TileMode.CLAMP)
                            )
                        } else {
                            binding.ivHomeCustomBg.setRenderEffect(null)
                        }
                    }
                    binding.ivHomeCustomBg.visibility = View.VISIBLE
                    if (dimPercent > 0) {
                        binding.homeCustomBgScrim.setBackgroundColor(
                            Color.argb((dimPercent * 255 / 100).coerceIn(0, 225), 0, 0, 0)
                        )
                        binding.homeCustomBgScrim.visibility = View.VISIBLE
                    } else {
                        binding.homeCustomBgScrim.visibility = View.GONE
                    }
                    lastFailedWallpaperPath = null
                } else {
                    binding.ivHomeCustomBg.setImageDrawable(null)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        binding.ivHomeCustomBg.setRenderEffect(null)
                    }
                    binding.ivHomeCustomBg.visibility = View.GONE
                    binding.homeCustomBgScrim.visibility = View.GONE
                    if (lastFailedWallpaperPath != bgPath) {
                        lastFailedWallpaperPath = bgPath
                        EvoToast.show(
                            this,R.string.couldn_t_load_start_page_wallpaper,
                            Toast.LENGTH_SHORT
                        )
                    }
                }
            }

            val cached = cachedWallpaperBitmap
            if (cachedWallpaperKey == cacheKey && cached != null && !cached.isRecycled) {
                applyWallpaperUi(cached)
            } else {
                val gen = ++wallpaperLoadGeneration
                val priorHomeDark = lastAppliedHomeIsDark
                lifecycleScope.launch(Dispatchers.IO) {
                    var loaded = prefs.loadWallpaperBitmap(this@BrowserActivity, maxEdge)
                    val sampledLum = loaded?.let {
                        com.evo.evorez.ui.StartPageContrastHelper.sampleBitmapLuminance(it)
                    }
                    if (loaded != null && softwareBlurKey > 0) {
                        val blurred = fastSoftwareBlur(loaded, softwareBlurKey)
                        if (blurred !== loaded) {
                            loaded.recycle()
                            loaded = blurred
                        }
                    }
                    withContext(Dispatchers.Main) {
                        if (gen != wallpaperLoadGeneration || isDestroyed) return@withContext
                        if (loaded != null) {
                            cachedWallpaperKey = cacheKey
                            cachedWallpaperBitmap = loaded
                            cachedWallpaperLuminanceKey = cacheKey
                            cachedWallpaperLuminance = sampledLum
                        } else {
                            cachedWallpaperKey = null
                            cachedWallpaperBitmap = null
                            cachedWallpaperLuminanceKey = null
                            cachedWallpaperLuminance = null
                        }
                        if (prefs.homeBackgroundMode == PrefsManager.HomeBackgroundMode.WALLPAPER &&
                            prefs.homepageBgUri == bgPath &&
                            activeTab()?.isIncognito != true
                        ) {
                            applyWallpaperUi(loaded)
                            val updatedHomeDark = computeHomeIsDark()
                            if (priorHomeDark != null && updatedHomeDark != priorHomeDark) {
                                applyVisualTheme()
                                renderHomeShortcuts()
                                renderFrequentlyVisited()
                            }
                        }
                    }
                }
            }
        } else {
            wallpaperLoadGeneration++
            binding.ivHomeCustomBg.setImageDrawable(null)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                binding.ivHomeCustomBg.setRenderEffect(null)
            }
            binding.ivHomeCustomBg.visibility = View.GONE
            binding.homeCustomBgScrim.visibility = View.GONE
            cachedWallpaperKey = null
            cachedWallpaperBitmap?.let { if (!it.isRecycled) it.recycle() }
            cachedWallpaperBitmap = null
            cachedWallpaperLuminanceKey = null
            cachedWallpaperLuminance = null
        }

        // 2. Header: Evo Logo / Profile / None + Title + Greeting + Tagline (no leftover left padding)
        val headerMode = prefs.homeHeaderMode
        val isCenteredProfile = headerMode == PrefsManager.HomeHeaderMode.PROFILE &&
            prefs.homeProfilePosition == PrefsManager.ProfilePosition.CENTER

        binding.ivHomeLogo.visibility = if (headerMode == PrefsManager.HomeHeaderMode.LOGO) View.VISIBLE else View.GONE

        var hasAvatar = false
        if (headerMode == PrefsManager.HomeHeaderMode.PROFILE) {
            val currentProfile = ProfileManager.getProfileById(this, activeProfileId)
            if (currentProfile != null && !currentProfile.isDefault) {
                val pBmp = ProfileManager.createAvatarBitmap(this, currentProfile, (88 * density).toInt())
                binding.ivHomeProfileAvatar.imageTintList = null
                binding.ivHomeProfileAvatar.setImageBitmap(pBmp)
                binding.ivHomeProfileAvatar.visibility = View.VISIBLE
                hasAvatar = true
            } else {
                val avatarPath = prefs.homeProfileAvatarPath
                val avatarKey = "$avatarPath|${prefs.homeProfileAvatarVersion}"
                val avatarBmp = if (avatarPath.isNotBlank() && avatarPath.startsWith("/") && File(avatarPath).exists()) {
                    val existing = cachedAvatarBitmap
                    if (cachedAvatarKey == avatarKey && existing != null && !existing.isRecycled) {
                        existing
                    } else {
                        try {
                            BitmapFactory.decodeFile(avatarPath)?.also {
                                cachedAvatarKey = avatarKey
                                cachedAvatarBitmap = it
                            }
                        } catch (oom: OutOfMemoryError) {
                            
                            null
                        } catch (e: Exception) {
                            
                            null
                        }
                    }
                } else {
                    cachedAvatarKey = null
                    cachedAvatarBitmap = null
                    null
                }
                if (avatarBmp != null) {
                    binding.ivHomeProfileAvatar.imageTintList = null
                    binding.ivHomeProfileAvatar.setImageBitmap(avatarBmp)
                    binding.ivHomeProfileAvatar.visibility = View.VISIBLE
                    hasAvatar = true
                } else if (prefs.hasProfileConfigured()) {
                    val initialsBmp = makeProfileInitialsBitmap(
                        prefs.homeProfileName.ifBlank { "E" },
                        accent,
                        (88 * density).toInt()
                    )
                    binding.ivHomeProfileAvatar.imageTintList = null
                    binding.ivHomeProfileAvatar.setImageBitmap(initialsBmp)
                    binding.ivHomeProfileAvatar.visibility = View.VISIBLE
                    hasAvatar = true
                } else {
                    binding.ivHomeProfileAvatar.visibility = View.GONE
                }
            }
        } else {
            binding.ivHomeProfileAvatar.visibility = View.GONE
        }

        if (hasAvatar) {
            val avatarDim = (88 * density).toInt()
            (binding.ivHomeProfileAvatar.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                val topGap = (12 * density).toInt()
                val bottomGap = (6 * density).toInt()
                if (lp.width != avatarDim || lp.height != avatarDim || lp.topMargin != topGap || lp.bottomMargin != bottomGap) {
                    lp.width = avatarDim
                    lp.height = avatarDim
                    lp.topMargin = topGap
                    lp.bottomMargin = bottomGap
                    binding.ivHomeProfileAvatar.layoutParams = lp
                }
            }
            binding.ivHomeProfileAvatar.clipToOutline = true
            binding.ivHomeProfileAvatar.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
            }
            binding.ivHomeProfileAvatar.foreground = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke((0.5f * density).toInt().coerceAtLeast(1), Color.parseColor("#25FFFFFF"))
            }
        } else {
            binding.ivHomeProfileAvatar.foreground = null
        }

        val showTitle = prefs.homeTitleVisible && (
            prefs.homeCustomTitle.isNotBlank() ||
                headerMode == PrefsManager.HomeHeaderMode.LOGO ||
                headerMode == PrefsManager.HomeHeaderMode.PROFILE
            )
        binding.tvHomeTechTitle.visibility = if (showTitle) View.VISIBLE else View.GONE
        binding.tvHomeTechTitle.text = prefs.homeCustomTitle.ifBlank { getString(R.string.browser_home_title) }

        val showProfileMeta = headerMode == PrefsManager.HomeHeaderMode.PROFILE
        val activeProfileObj = ProfileManager.getProfileById(this, activeProfileId)
        val profileName = if (activeProfileObj != null && !activeProfileObj.isDefault) {
            activeProfileObj.name
        } else {
            prefs.homeProfileName
        }
        if (showProfileMeta && prefs.homeProfileGreetingEnabled && (profileName.isNotBlank() || !showTitle)) {
            binding.tvHomeProfileGreeting.text = resolveStartPageGreetingText(
                binding.tvHomeProfileGreeting,
                isIncognito
            )
            binding.tvHomeProfileGreeting.visibility = View.VISIBLE
        } else {
            binding.tvHomeProfileGreeting.visibility = View.GONE
        }
        val tagline = prefs.homeProfileTagline
        if (showProfileMeta && tagline.isNotBlank()) {
            binding.tvHomeProfileTagline.text = tagline
            binding.tvHomeProfileTagline.visibility = View.VISIBLE
        } else {
            binding.tvHomeProfileTagline.visibility = View.GONE
        }

        val stackVertically = isCenteredProfile || hasAvatar
        val hasLeadingVisual = !stackVertically && binding.ivHomeLogo.visibility == View.VISIBLE
        binding.homeHeaderRow.orientation = if (stackVertically) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        binding.homeHeaderRow.gravity = when {
            isCenteredProfile -> Gravity.CENTER_HORIZONTAL
            hasAvatar -> Gravity.START
            else -> Gravity.CENTER_VERTICAL
        }
        binding.homeHeaderTextCol.gravity = if (isCenteredProfile) Gravity.CENTER_HORIZONTAL else Gravity.START
        (binding.homeHeaderTextCol.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.width = if (stackVertically) ViewGroup.LayoutParams.WRAP_CONTENT else 0
            lp.weight = if (stackVertically) 0f else 1f
            lp.topMargin = if (hasAvatar) (8 * density).toInt() else 0
            binding.homeHeaderTextCol.layoutParams = lp
        }
        (binding.tvHomeTechTitle.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.marginStart = if (hasLeadingVisual) (10 * density).toInt() else 0
            binding.tvHomeTechTitle.layoutParams = lp
        }
        binding.tvHomeProfileGreeting.gravity = if (isCenteredProfile) Gravity.CENTER_HORIZONTAL else Gravity.START
        binding.tvHomeProfileTagline.gravity = if (isCenteredProfile) Gravity.CENTER_HORIZONTAL else Gravity.START
        (binding.tvHomeProfileGreeting.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.marginStart = if (hasLeadingVisual && !showTitle) (10 * density).toInt() else 0
            binding.tvHomeProfileGreeting.layoutParams = lp
        }
        (binding.tvHomeProfileTagline.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.marginStart = if (hasLeadingVisual && !showTitle) (10 * density).toInt() else 0
            binding.tvHomeProfileTagline.layoutParams = lp
        }
        val headerVisible = binding.ivHomeLogo.visibility == View.VISIBLE ||
            binding.ivHomeProfileAvatar.visibility == View.VISIBLE ||
            binding.tvHomeTechTitle.visibility == View.VISIBLE ||
            binding.tvHomeProfileGreeting.visibility == View.VISIBLE ||
            binding.tvHomeProfileTagline.visibility == View.VISIBLE
        binding.homeHeaderRow.visibility = if (headerVisible) View.VISIBLE else View.GONE

        // Editorial Date & Time Greeting (hidden if Profile Greeting is already displayed)
        val showEditorialGreeting = binding.tvHomeProfileGreeting.visibility != View.VISIBLE &&
            prefs.homepageLayout != PrefsManager.HomepageLayout.MINIMAL
        binding.homeEditorialHeader.root.visibility = if (showEditorialGreeting) View.VISIBLE else View.GONE
        if (showEditorialGreeting) {
            binding.homeEditorialHeader.tvHomeEditorialGreeting.text = resolveStartPageGreetingText(
                binding.homeEditorialHeader.tvHomeEditorialGreeting,
                isIncognito
            )
            binding.homeEditorialHeader.tvHomeDateLabel.text = java.text.SimpleDateFormat("EEEE, MMM d", Locale.getDefault())
                .format(java.util.Date())
        }

        // 3. Top padding by preset (includes status bar / top bar inset so background stays edge-to-edge)
        applyHomeContentPadding()

        // 4. Section visibility & ordering + Search Bar Position (TOP / CENTER / BOTTOM)
        val searchEnabled = prefs.showStartPageSearchBar &&
            prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.SEARCH)
        val ytEnabled = prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.YOUTUBE_CHIP) &&
            prefs.showYoutubeSearchChip
        val dnsChipEnabled = prefs.showStartPageDnsChip
        val favEnabled = prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.FAVORITES)
        val privacyEnabled = prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.PRIVACY_REPORT)
        val quickEnabled = prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.QUICK_BUTTONS)

        binding.homeSearchPill.visibility = if (searchEnabled) View.VISIBLE else View.GONE
        binding.btnYoutubeToggle.visibility = if (ytEnabled) View.VISIBLE else View.GONE
        binding.btnStartPageDnsChip.visibility = if (dnsChipEnabled) View.VISIBLE else View.GONE
        updateSearchChipsRowVisibility()
        binding.homeFavoritesSection.visibility = if (favEnabled) View.VISIBLE else View.GONE
        binding.homePrivacySection.visibility = if (privacyEnabled) View.VISIBLE else View.GONE
        binding.homeQuickAccessDock.root.visibility = if (quickEnabled) View.VISIBLE else View.GONE

        val sectionMap = mapOf(
            PrefsManager.HomeSectionId.SEARCH to binding.homeSearchPill,
            PrefsManager.HomeSectionId.YOUTUBE_CHIP to binding.homeSearchChipsRow,
            PrefsManager.HomeSectionId.FAVORITES to binding.homeFavoritesSection,
            PrefsManager.HomeSectionId.PRIVACY_REPORT to binding.homePrivacySection,
            PrefsManager.HomeSectionId.QUICK_BUTTONS to binding.homeQuickAccessDock.root,
            PrefsManager.HomeSectionId.FREQUENTLY_VISITED to binding.homeFrequentSection
        )

        val order = prefs.homeSectionOrder
        val searchPos = prefs.homeSearchPosition
        val nonSearchViews = order
            .filter { it != PrefsManager.HomeSectionId.SEARCH && it != PrefsManager.HomeSectionId.YOUTUBE_CHIP }
            .mapNotNull { sectionMap[it] }

        val desiredChildren = mutableListOf<View>(
            binding.homeHeaderRow,
            binding.tvHomeIncognitoNote,
            binding.homeEditorialHeader.root
        )
        if (!searchEnabled) {
            binding.homeTopSpacer.visibility = View.GONE
            binding.homeBottomSpacer.visibility = View.GONE
            var addedChipsRow = false
            order.forEach { id ->
                if (id == PrefsManager.HomeSectionId.SEARCH) return@forEach
                sectionMap[id]?.let { v ->
                    desiredChildren.add(v)
                    if (v === binding.homeSearchChipsRow) addedChipsRow = true
                }
            }
            if (!addedChipsRow) {
                desiredChildren.add(2, binding.homeSearchChipsRow)
            }
        } else {
            when (searchPos) {
                PrefsManager.HomeSearchPosition.TOP -> {
                    binding.homeTopSpacer.visibility = View.GONE
                    binding.homeBottomSpacer.visibility = View.GONE
                    var addedChipsRow = false
                    order.forEach { id ->
                        sectionMap[id]?.let { v ->
                            desiredChildren.add(v)
                            if (v === binding.homeSearchChipsRow) addedChipsRow = true
                        }
                    }
                    if (!addedChipsRow) {
                        val searchIdx = desiredChildren.indexOf(binding.homeSearchPill)
                        if (searchIdx >= 0) {
                            desiredChildren.add(searchIdx + 1, binding.homeSearchChipsRow)
                        } else {
                            desiredChildren.add(binding.homeSearchChipsRow)
                        }
                    }
                }
                PrefsManager.HomeSearchPosition.CENTER -> {
                    binding.homeTopSpacer.visibility = View.VISIBLE
                    binding.homeBottomSpacer.visibility = View.VISIBLE
                    desiredChildren.add(binding.homeTopSpacer)
                    desiredChildren.add(binding.homeSearchPill)
                    desiredChildren.add(binding.homeSearchChipsRow)
                    desiredChildren.add(binding.homeBottomSpacer)
                    desiredChildren.addAll(nonSearchViews)
                }
                PrefsManager.HomeSearchPosition.BOTTOM -> {
                    binding.homeTopSpacer.visibility = View.VISIBLE
                    binding.homeBottomSpacer.visibility = View.GONE
                    desiredChildren.addAll(nonSearchViews)
                    desiredChildren.add(binding.homeTopSpacer)
                    desiredChildren.add(binding.homeSearchPill)
                    desiredChildren.add(binding.homeSearchChipsRow)
                }
            }
            desiredChildren.add(binding.homeBottomSpacer)
        }
        val uniqueDesired = desiredChildren.distinct()
        val currentChildren = (0 until binding.homeContentColumn.childCount).map {
            binding.homeContentColumn.getChildAt(it)
        }
        if (currentChildren != uniqueDesired) {
            binding.homeContentColumn.removeAllViews()
            uniqueDesired.forEach { binding.homeContentColumn.addView(it) }
        }
        updateYoutubeToggleUi()
        updateStartPageDnsChipUi()
        renderFrequentlyVisited()
    }

    private fun resolveStartPageGreetingText(tv: TextView, isIncognito: Boolean): String {
        if (isIncognito) return buildTimeGreeting("")
        val activeProfileObj = ProfileManager.getProfileById(this, activeProfileId)
        val name = if (activeProfileObj != null && !activeProfileObj.isDefault) {
            activeProfileObj.name.trim()
        } else {
            prefs.homeProfileName.trim()
        }
        return if (name.isNotBlank()) {
            buildTimeGreeting(name)
        } else {
            com.evo.evorez.ui.ProjectEvoGreeting.resolveWelcomeTitle(tv.paint)
        }
    }

    private fun buildTimeGreeting(name: String): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val base = when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Good night"
        }
        return if (name.isNotBlank()) "$base, $name" else base
    }

    private fun makeProfileInitialsBitmap(name: String, accent: Int, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
        }
        val r = sizePx / 2f
        canvas.drawCircle(r, r, r, bgPaint)
        val letter = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "E"
        val txtPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = if (ColorUtils.calculateLuminance(accent) > 0.6) Color.BLACK else Color.WHITE
            textSize = sizePx * 0.44f
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        val yPos = r - (txtPaint.descent() + txtPaint.ascent()) / 2f
        canvas.drawText(letter, r, yPos, txtPaint)
        return bmp
    }

    private fun fastSoftwareBlur(source: Bitmap, radius: Int): Bitmap {
        val r = radius.coerceIn(1, 24)
        val scale = (320f / maxOf(source.width, source.height)).coerceAtMost(1f)
        val w = (source.width * scale).toInt().coerceAtLeast(16)
        val h = (source.height * scale).toInt().coerceAtLeast(16)
        val small = Bitmap.createScaledBitmap(source, w, h, true)
        val pix = IntArray(w * h)
        small.getPixels(pix, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        val box = (r / 2).coerceIn(1, 12)
        val div = box * 2 + 1

        repeat(2) {
            for (y in 0 until h) {
                val rowOff = y * w
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -box..box) {
                    val c = pix[rowOff + i.coerceIn(0, w - 1)]
                    rSum += (c ushr 16) and 0xFF
                    gSum += (c ushr 8) and 0xFF
                    bSum += c and 0xFF
                }
                for (x in 0 until w) {
                    tmp[rowOff + x] = (0xFF shl 24) or
                        ((rSum / div) shl 16) or
                        ((gSum / div) shl 8) or
                        (bSum / div)
                    val outIdx = (x - box).coerceIn(0, w - 1)
                    val inIdx = (x + box + 1).coerceIn(0, w - 1)
                    val cOut = pix[rowOff + outIdx]
                    val cIn = pix[rowOff + inIdx]
                    rSum += ((cIn ushr 16) and 0xFF) - ((cOut ushr 16) and 0xFF)
                    gSum += ((cIn ushr 8) and 0xFF) - ((cOut ushr 8) and 0xFF)
                    bSum += (cIn and 0xFF) - (cOut and 0xFF)
                }
            }
            for (x in 0 until w) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -box..box) {
                    val c = tmp[i.coerceIn(0, h - 1) * w + x]
                    rSum += (c ushr 16) and 0xFF
                    gSum += (c ushr 8) and 0xFF
                    bSum += c and 0xFF
                }
                for (y in 0 until h) {
                    pix[y * w + x] = (0xFF shl 24) or
                        ((rSum / div) shl 16) or
                        ((gSum / div) shl 8) or
                        (bSum / div)
                    val outIdx = (y - box).coerceIn(0, h - 1)
                    val inIdx = (y + box + 1).coerceIn(0, h - 1)
                    val cOut = tmp[outIdx * w + x]
                    val cIn = tmp[inIdx * w + x]
                    rSum += ((cIn ushr 16) and 0xFF) - ((cOut ushr 16) and 0xFF)
                    gSum += ((cIn ushr 8) and 0xFF) - ((cOut ushr 8) and 0xFF)
                    bSum += (cIn and 0xFF) - (cOut and 0xFF)
                }
            }
        }
        small.setPixels(pix, 0, w, 0, 0, w, h)
        return small
    }

    /**
     * Android WebView's default UA carries WebView markers ("; wv", "Version/4.0")
     * that sites sniff to detect embedded browsers. GitHub's login page withholds
     * its modern sign-in enhancements ("Continue with Google/Apple", passkey UI)
     * from detected WebViews, and Google's OAuth endpoint answers a WebView UA
     * with 403 disallowed_useragent. Evo is a full browser: present a clean
     * Chrome-style UA on the mobile default.
     */
    private fun cleanWebViewUserAgent(raw: String): String {
        if (raw.isEmpty()) return raw
        return raw
            .replace(Regex("""\s*;\s*wv\b"""), "")
            .replace(Regex("""\bVersion/[\d.]+\s*"""), "")
            .trim()
    }

    private fun buildDesktopChromeUa(systemUa: String): String {
        if (desktopUserAgentCache.isNotEmpty()) return desktopUserAgentCache
        val chromeVer = Regex("""Chrome/([\d.]+)""").find(systemUa)?.groupValues?.getOrNull(1)
            ?: "130.0.0.0"
        desktopUserAgentCache =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVer Safari/537.36"
        return desktopUserAgentCache
    }

    private fun applyDesktopModeSettings(settings: WebSettings, desktopEnabled: Boolean) {
        if (defaultSystemUa.isEmpty()) {
            defaultSystemUa = settings.userAgentString.orEmpty()
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            if (defaultSystemUserAgentMetadata == null) {
                defaultSystemUserAgentMetadata = try {
                    WebSettingsCompat.getUserAgentMetadata(settings)
                } catch (_: Throwable) {
                    null
                }
            }
            try {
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
            } catch (_: Throwable) {
            }
        }
        val targetUa = if (desktopEnabled) {
            buildDesktopChromeUa(defaultSystemUa)
        } else {
            cleanWebViewUserAgent(defaultSystemUa)
        }
        if (targetUa.isNotBlank() && settings.userAgentString != targetUa) {
            settings.userAgentString = targetUa
        }
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
    }

    private fun applyDesktopViewportJs(webView: WebView?, desktopEnabled: Boolean) {
        if (webView == null) return
        val js = if (desktopEnabled) {
            """
            (function(){
                var meta = document.querySelector('meta[name="viewport"]');
                if (!meta) {
                    meta = document.createElement('meta');
                    meta.name = 'viewport';
                    meta.dataset.evoInjected = '1';
                    (document.head || document.documentElement).appendChild(meta);
                } else if (meta.dataset.evoOrigViewport === undefined) {
                    meta.dataset.evoOrigViewport = meta.getAttribute('content') || '';
                }
                meta.setAttribute('content', 'width=1280, user-scalable=yes');
            })();
            """.trimIndent()
        } else {
            """
            (function(){
                var meta = document.querySelector('meta[name="viewport"]');
                if (!meta) return;
                if (meta.dataset.evoInjected === '1') {
                    meta.remove();
                } else if (meta.dataset.evoOrigViewport !== undefined) {
                    meta.setAttribute('content', meta.dataset.evoOrigViewport);
                    delete meta.dataset.evoOrigViewport;
                }
            })();
            """.trimIndent()
        }
        webView.evaluateJavascript(js, null)
    }

    private fun rewriteMobileHostForDesktop(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(rawUrl)
            val host = uri.host?.lowercase(Locale.US)?.trimEnd('.') ?: return null
            val newHost = when {
                host == "m.youtube.com" -> "www.youtube.com"
                host == "m.wikipedia.org" -> "www.wikipedia.org"
                host.endsWith(".m.wikipedia.org") -> host.replace(".m.wikipedia.org", ".wikipedia.org")
                host == "mobile.twitter.com" || host == "mobile.x.com" -> "x.com"
                host == "m.facebook.com" -> "www.facebook.com"
                host == "m.reddit.com" -> "www.reddit.com"
                else -> return null
            }
            uri.buildUpon().authority(
                if (uri.port != -1) "$newHost:${uri.port}" else newHost
            ).build().toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun applyWebViewColorScheme(webView: WebView, dark: Boolean) {
        val settings = webView.settings
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, dark)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            @Suppress("DEPRECATION")
            WebSettingsCompat.setForceDark(
                settings,
                if (dark) WebSettingsCompat.FORCE_DARK_ON else WebSettingsCompat.FORCE_DARK_OFF
            )
        }
        if (dark && WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK_STRATEGY)) {
            @Suppress("DEPRECATION")
            WebSettingsCompat.setForceDarkStrategy(
                settings,
                WebSettingsCompat.DARK_STRATEGY_PREFER_WEB_THEME_OVER_USER_AGENT_DARKENING
            )
        }
    }

    private fun applyBrowserPreferencesToTabs() {
        val block3p = prefs.cookiePolicy == PrefsManager.CookiePolicy.BLOCK_THIRD_PARTY ||
            prefs.adBlockBlockThirdPartyCookies
        val desktopEnabled = prefs.browserDesktopMode
        tabs.forEach { tab ->
            val wv = tab.webView ?: return@forEach
            wv.settings.apply {
                applyDesktopModeSettings(this, desktopEnabled)
                textZoom = prefs.fontSizePercent
                blockNetworkImage = prefs.dataSaverEnabled
            }
            ProfileManager.getCookieManager(tab.profileId).setAcceptThirdPartyCookies(wv, !block3p)
        }
    }

    private fun formatAddressDisplay(url: String?, focused: Boolean): String {
        val raw = url.orEmpty()
        if (raw.isBlank()) return ""
        if (focused) return raw
        return try {
            val host = Uri.parse(raw).host?.removePrefix("www.")
            host?.takeIf { it.isNotBlank() } ?: raw
        } catch (_: Exception) {
            raw
        }
    }

    private fun syncOmniboxDisplay(shown: String, focused: Boolean, isPage: Boolean) {
        val editing = focused || isOmniboxEditing
        if (AddressBarMorphController.UNIFIED_CAPSULE_BAR) {
            if (editing) {
                binding.unifiedCapsuleContent.unifiedLeftCluster.visibility = View.GONE
                binding.unifiedCapsuleContent.unifiedDomainGroup.visibility = View.GONE
                binding.unifiedCapsuleContent.unifiedRightCluster.visibility = View.GONE
                binding.omniboxLeftGroup.visibility = View.VISIBLE
                binding.tvBrowserUrlDisplay.visibility = View.GONE
                binding.etBrowserUrl.visibility = View.VISIBLE
                binding.etBrowserUrl.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                if (binding.etBrowserUrl.text?.toString() != shown) {
                    binding.etBrowserUrl.setText(if (isPage) shown else "")
                }
                binding.etBrowserUrl.selectAll()
            } else {
                binding.etBrowserUrl.gravity = Gravity.CENTER
                binding.etBrowserUrl.setText(if (isPage) shown else "")
                binding.etBrowserUrl.visibility = View.GONE
                binding.tvBrowserUrlDisplay.visibility = View.GONE
                binding.omniboxLeftGroup.visibility = View.GONE
                binding.omniboxRightGroup.visibility = View.GONE
                binding.unifiedCapsuleContent.unifiedLeftCluster.visibility = View.VISIBLE
                binding.unifiedCapsuleContent.unifiedDomainGroup.visibility = View.VISIBLE
                binding.unifiedCapsuleContent.unifiedRightCluster.visibility = View.VISIBLE
                val dark = isDarkUi()
                val primaryColor = if (dark) Color.WHITE else Color.parseColor("#111114")
                val domainColor = if (EvoThemeTokens.isLiquidGlassSearchBar(prefs)) {
                    activeAccentColor()
                } else {
                    primaryColor
                }
                val hintColor = EvoGlassHelper.liquidGlassSecondaryColor(dark)
                if (isPage && shown.isNotBlank()) {
                    binding.unifiedCapsuleContent.tvUnifiedDomainDisplay.text = shown
                    binding.unifiedCapsuleContent.tvUnifiedDomainDisplay.setTextColor(domainColor)
                } else {
                    binding.unifiedCapsuleContent.tvUnifiedDomainDisplay.text = getString(R.string.browser_search_hint)
                    binding.unifiedCapsuleContent.tvUnifiedDomainDisplay.setTextColor(hintColor)
                }
            }
            addressBarMorphController.invalidateCache()
            addressBarMorphController.refreshLayoutIfSettled()
            return
        }
        if (editing || !isPage || shown.isBlank()) {
            binding.tvBrowserUrlDisplay.visibility = View.GONE
            binding.etBrowserUrl.visibility = View.VISIBLE
            binding.etBrowserUrl.gravity = if (editing) {
                Gravity.START or Gravity.CENTER_VERTICAL
            } else {
                Gravity.CENTER
            }
            if (!editing || binding.etBrowserUrl.text?.toString() != shown) {
                binding.etBrowserUrl.setText(if (isPage) shown else "")
            }
            if (editing) {
                binding.etBrowserUrl.selectAll()
            }
        } else {
            binding.etBrowserUrl.gravity = Gravity.CENTER
            binding.etBrowserUrl.setText(shown)
            binding.etBrowserUrl.visibility = View.GONE
            binding.tvBrowserUrlDisplay.text = shown
            binding.tvBrowserUrlDisplay.visibility = View.VISIBLE
        }
        addressBarMorphController.invalidateCache()
        addressBarMorphController.refreshLayoutIfSettled()
    }

    private fun updateAddressBarTextForCurrentFocus() {
        val tab = activeTab() ?: return
        val focused = isOmniboxEditing || binding.etBrowserUrl.hasFocus()
        if (tab.isHome) {
            syncOmniboxDisplay("", focused = focused, isPage = false)
            return
        }
        val shown = formatAddressDisplay(tab.webView?.url ?: tab.savedUrl, focused)
        syncOmniboxDisplay(shown, focused = focused, isPage = true)
    }

    private fun updateOmniboxEditActions() {
        val editing = isOmniboxEditing || binding.etBrowserUrl.hasFocus()
        val density = resources.displayMetrics.density
        if (!editing) {
            binding.btnUrlClear.visibility = View.GONE
            binding.btnOmniboxPaste.visibility = View.GONE
            binding.etBrowserUrl.setPadding(
                (14 * density).toInt(), 0, (14 * density).toInt(), 0
            )
            return
        }
        val showClear = !binding.etBrowserUrl.text.isNullOrEmpty()
        binding.btnUrlClear.visibility = if (showClear) View.VISIBLE else View.GONE
        binding.btnOmniboxPaste.visibility = View.VISIBLE
        val leftPad = (30 * density).toInt()
        val rightPad = if (showClear) (74 * density).toInt() else (42 * density).toInt()
        binding.etBrowserUrl.setPadding(leftPad, 0, rightPad, 0)
    }

    private fun enterOmniboxEditState() {
        if (isFinishing || isDestroyed) return
        val tab = activeTab() ?: return
        isOmniboxEditing = true
        mainHandler.removeCallbacks(appModeHideRunnable)
        setBarHiddenByScroll(hidden = false, animate = false)

        val fullUrl = if (tab.isHome) "" else (tab.webView?.url ?: tab.savedUrl)
        if (AddressBarMorphController.UNIFIED_CAPSULE_BAR) {
            binding.unifiedCapsuleContent.unifiedLeftCluster.visibility = View.GONE
            binding.unifiedCapsuleContent.unifiedDomainGroup.visibility = View.GONE
            binding.unifiedCapsuleContent.unifiedRightCluster.visibility = View.GONE
            binding.omniboxLeftGroup.visibility = View.VISIBLE
        }
        binding.tvBrowserUrlDisplay.visibility = View.GONE
        binding.etBrowserUrl.visibility = View.VISIBLE
        binding.etBrowserUrl.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        if (binding.etBrowserUrl.text?.toString() != fullUrl) {
            binding.etBrowserUrl.setText(fullUrl)
        }

        applyToolbarLayout()
        updateOmniboxSecurityIcon()
        updateBarVisibilityForActiveTab()

        binding.etBrowserUrl.post {
            if (isFinishing || isDestroyed || !isOmniboxEditing) return@post
            binding.etBrowserUrl.requestFocus()
            if (!binding.etBrowserUrl.text.isNullOrEmpty()) {
                binding.etBrowserUrl.selectAll()
            }
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.etBrowserUrl, InputMethodManager.SHOW_IMPLICIT)
            WindowInsetsControllerCompat(window, binding.etBrowserUrl).show(WindowInsetsCompat.Type.ime())
            renderUrlSuggestions(emptyList(), binding.etBrowserUrl)
        }
    }

    private fun exitOmniboxEditState(clearFocus: Boolean = true) {
        if (!isOmniboxEditing && !binding.etBrowserUrl.hasFocus()) return
        isOmniboxEditing = false
        if (clearFocus && binding.etBrowserUrl.hasFocus()) {
            binding.etBrowserUrl.clearFocus()
        }
        if ((isImmersiveFullscreenLocked || isSiteFullscreen) && activeTab()?.isHome == false) {
            isImmersiveBarExplicitlyExpanded = false
            isBarHiddenByScroll = true
        }
        binding.blurSuggestionsCard.visibility = View.GONE
        updateAddressBarTextForCurrentFocus()
        applyToolbarLayout()
        updateOmniboxSecurityIcon()
        updateBarVisibilityForActiveTab()
    }

    private fun updateOmniboxSecurityIcon() {
        val tab = activeTab()
        val isPage = tab?.isHome == false
        val editing = isOmniboxEditing || binding.etBrowserUrl.hasFocus()
        if (editing) {
            binding.omniboxRightGroup.visibility = View.VISIBLE
            binding.btnOmniboxShare.visibility = View.GONE
            binding.btnBrowserReload.visibility = View.GONE
            binding.btnVoiceSearch.visibility = View.GONE
            binding.btnShield.visibility = View.GONE
            binding.ivOmniboxIcon.visibility = View.VISIBLE
            binding.ivOmniboxIcon.setImageResource(R.drawable.ic_search)
            binding.ivOmniboxIcon.setColorFilter(activeAccentColor())
            updateOmniboxEditActions()
            return
        }

        updateOmniboxEditActions()
        if (AddressBarMorphController.UNIFIED_CAPSULE_BAR) {
            binding.omniboxLeftGroup.visibility = View.GONE
            binding.omniboxRightGroup.visibility = View.GONE
            addressBarMorphController.setSecurityIconTargets(shieldVisible = isPage, lockVisible = true)
            if (!isPage) {
                val dark = isDarkUi()
                val sec = if (EvoThemeTokens.isLiquidGlass(prefs)) {
                    liquidGlassPalette(dark, tab?.isIncognito == true).secondaryTextColor
                } else {
                    EvoGlassHelper.liquidGlassSecondaryColor(dark)
                }
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon.setImageResource(R.drawable.ic_search)
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon.setColorFilter(sec)
                toolbarContrastController.reapplyNeutralIconTintIfNeeded()
                updateShieldUi()
                return
            }
            if (tab?.isIncognito == true) {
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon.setImageResource(R.drawable.ic_incognito)
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon.setColorFilter(privateAccentColor())
                updateShieldUi()
                return
            }
            val url = tab?.webView?.url ?: tab?.savedUrl.orEmpty()
            if (url.startsWith("https://", ignoreCase = true) && tab?.hasSecurityError != true) {
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon.setImageResource(R.drawable.ic_lock)
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon.setColorFilter(Color.parseColor("#34C759"))
            } else if (url.startsWith("http://", ignoreCase = true) || tab?.hasSecurityError == true) {
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon.setImageResource(R.drawable.ic_lock)
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon.setColorFilter(Color.parseColor("#FF9500"))
            } else {
                val dark = isDarkUi()
                val sec = if (EvoThemeTokens.isLiquidGlass(prefs)) {
                    liquidGlassPalette(dark, tab?.isIncognito == true).secondaryTextColor
                } else {
                    EvoGlassHelper.liquidGlassSecondaryColor(dark)
                }
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon.setImageResource(R.drawable.ic_search)
                binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon.setColorFilter(sec)
                toolbarContrastController.reapplyNeutralIconTintIfNeeded()
            }
            updateShieldUi()
            return
        }
        addressBarMorphController.setSecurityIconTargets(shieldVisible = isPage, lockVisible = isPage)
        val isMorphMinimized = !addressBarMorphController.isTargetExpanded && !addressBarMorphController.isAnimating
        val showPageActions = isPage && !isMorphMinimized
        binding.omniboxRightGroup.visibility = if (showPageActions) View.VISIBLE else View.GONE
        binding.btnOmniboxShare.visibility = if (showPageActions) View.VISIBLE else View.GONE
        binding.btnBrowserReload.visibility = if (showPageActions) View.VISIBLE else View.GONE
        binding.btnVoiceSearch.visibility = View.GONE

        if (!isPage) {
            return
        }

        if (tab?.isIncognito == true) {
            binding.ivOmniboxIcon.setImageResource(R.drawable.ic_incognito)
            binding.ivOmniboxIcon.setColorFilter(privateAccentColor())
            return
        }
        val url = tab?.webView?.url ?: tab?.savedUrl.orEmpty()
        if (url.startsWith("https://", ignoreCase = true)) {
            binding.ivOmniboxIcon.setImageResource(R.drawable.ic_lock)
            binding.ivOmniboxIcon.setColorFilter(EvoGlassHelper.EMERALD_SECURITY)
        } else if (url.startsWith("http://", ignoreCase = true)) {
            binding.ivOmniboxIcon.setImageResource(R.drawable.ic_lock)
            binding.ivOmniboxIcon.setColorFilter(Color.parseColor("#FF9500"))
        } else {
            val dark = isDarkUi()
            binding.ivOmniboxIcon.setImageResource(R.drawable.ic_search)
            binding.ivOmniboxIcon.setColorFilter(EvoGlassHelper.liquidGlassSecondaryColor(dark))
        }
    }

    private fun activeTab(): BrowserTab? = tabs.getOrNull(activeTabIndex)

    private fun activeWebView(): WebView? = activeTab()?.webView

    private fun schedulePersistTabs(delayMs: Long = 600L) {
        if (!isTabSessionReady || isFinishing || isDestroyed) return
        mainHandler.removeCallbacks(persistTabsRunnable)
        mainHandler.postDelayed(persistTabsRunnable, delayMs)
    }

    private fun buildCurrentTabSaveSnapshot(): TabSessionStore.TabSaveSnapshot? {
        val nonIncognito = tabs.filter { !it.isIncognito }
        if (nonIncognito.isEmpty()) return null
        val nonIncognitoIds = nonIncognito.map { it.id }.toHashSet()
        val currentActive = activeTab()
        val savedActiveIdx = if (currentActive != null && !currentActive.isIncognito) {
            nonIncognito.indexOf(currentActive).coerceAtLeast(0)
        } else {
            nonIncognito.lastIndex.coerceAtLeast(0)
        }
        val entries = nonIncognito.map { tab ->
            val wv = tab.webView
            val safeUrl = if (tab.isHome) {
                ""
            } else {
                TabSessionStore.sanitizeRestorableUrl(wv?.url ?: tab.savedUrl)
            }
            val effectiveIsHome = tab.isHome || safeUrl.isEmpty()
            val title = if (effectiveIsHome) {
                ""
            } else {
                wv?.title?.takeIf { it.isNotBlank() } ?: tab.savedTitle
            }
            val stateBytes = if (!effectiveIsHome && wv != null) {
                TabSessionStore.captureWebViewStateBytes(wv)
            } else {
                null
            }
            val keepExisting = !effectiveIsHome && wv == null && tab.pendingStateRestore
            val parentId = tab.parentTab?.id?.takeIf { it in nonIncognitoIds }
            TabSessionStore.TabSaveEntry(
                id = tab.id,
                isHome = effectiveIsHome,
                url = safeUrl,
                title = title,
                parentTabId = parentId,
                marshalledState = stateBytes,
                keepExistingStateFile = keepExisting,
                groupId = tab.groupId?.takeIf { gId -> tabGroups.any { it.id == gId } }
            )
        }
        val persistedGroups = tabGroups.mapNotNull { g ->
            val normalIds = g.tabIds.filter { it in nonIncognitoIds }
            if (normalIds.isEmpty()) {
                null
            } else {
                TabSessionStore.SavedGroupRecord(
                    id = g.id,
                    name = g.name,
                    color = g.color,
                    isCollapsed = g.isCollapsed,
                    tabIds = normalIds
                )
            }
        }
        return TabSessionStore.TabSaveSnapshot(
            activeIndex = savedActiveIdx,
            entries = entries,
            groups = persistedGroups
        )
    }

    private fun persistTabsNow() {
        mainHandler.removeCallbacks(persistTabsRunnable)
        if (!isTabSessionReady) return
        val snapshot = buildCurrentTabSaveSnapshot()
        if (snapshot == null) {
            TabSessionStore.clearSessionAsync(this, activeProfileId)
            return
        }
        TabSessionStore.saveSnapshotAsync(this, snapshot, activeProfileId)
    }

    private fun restoreTabsFromDisk(): Boolean {
        val saved = TabSessionStore.loadSession(this, activeProfileId)
        return applySavedTabSession(saved)
    }

    private fun applySavedTabSession(saved: TabSessionStore.SavedTabSession?): Boolean {
        if (saved == null || saved.tabs.isEmpty()) return false

        val createdById = LinkedHashMap<String, BrowserTab>(saved.tabs.size)
        val restored = mutableListOf<BrowserTab>()
        for (rec in saved.tabs) {
            val host = if (!rec.isHome && rec.url.isNotBlank()) {
                try { Uri.parse(rec.url).host } catch (_: Exception) { null }
            } else {
                null
            }
            val tab = BrowserTab(
                id = rec.id,
                profileId = activeProfileId,
                webView = null,
                isHome = rec.isHome,
                isIncognito = false,
                parentTab = null,
                groupId = rec.groupId,
                currentHost = host,
                savedUrl = rec.url,
                savedTitle = rec.title,
                pendingStateRestore = rec.hasState
            )
            createdById[rec.id] = tab
            restored.add(tab)
        }
        for (i in saved.tabs.indices) {
            val pId = saved.tabs[i].parentTabId ?: continue
            val parent = createdById[pId]
            if (parent != null && parent != restored[i]) {
                restored[i].parentTab = parent
            }
        }
        tabGroups.clear()
        for (g in saved.groups) {
            val validIds = g.tabIds.filter { it in createdById }.toMutableList()
            if (validIds.isNotEmpty()) {
                tabGroups.add(
                    TabGroup(
                        id = g.id,
                        name = g.name,
                        color = g.color,
                        tabIds = validIds,
                        isCollapsed = g.isCollapsed
                    )
                )
                for (tId in validIds) {
                    createdById[tId]?.groupId = g.id
                }
            }
        }
        tabs.clear()
        tabs.addAll(restored)
        activeTabIndex = saved.activeIndex.coerceIn(0, tabs.lastIndex)
        switchToTab(activeTabIndex)
        return true
    }

    private fun ensureTabWebView(tab: BrowserTab): WebView {
        tab.webView?.let { return it }
        val wv = attachWebViewToTab(tab)
        binding.webContainer.addView(wv, 0)
        wv.visibility = View.INVISIBLE
        wv.isClickable = false
        wv.isFocusable = false

        if (!tab.isHome) {
            val shouldRestoreState = tab.pendingStateRestore
            tab.pendingStateRestore = false
            val restored = if (shouldRestoreState) {
                val bundle = TabSessionStore.readTabStateBundle(this, tab.id, tab.profileId)
                if (bundle != null) {
                    val list = try { wv.restoreState(bundle) } catch (_: Throwable) { null }
                    list != null && list.size > 0
                } else {
                    false
                }
            } else {
                false
            }
            if (!restored) {
                val fallbackUrl = TabSessionStore.sanitizeRestorableUrl(tab.savedUrl)
                if (fallbackUrl.isNotBlank()) {
                    loadInputOrUrl(fallbackUrl, tab)
                } else {
                    tab.isHome = true
                    tab.savedUrl = ""
                    tab.savedTitle = ""
                }
            }
        }
        return wv
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachWebViewScrollAndTouchHandlers(wv: WebView, tabRef: BrowserTab) {
        var edgeStartX = 0f
        var edgeStartY = 0f
        var trackingEdge = 0
        var touchStartRawX = 0f
        var touchStartRawY = 0f
        var touchLastRawY = 0f
        var touchVelocityTracker: VelocityTracker? = null
        // M16 pull-to-refresh: captured by the touch listener below (persists across events).
        var pullStartY = -1f
        var pullArmed = false

        wv.setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
            if (wv != activeWebView()) return@setOnScrollChangeListener
            lastNativeScrollEventMs = SystemClock.uptimeMillis()
            val dy = scrollY - oldScrollY
            if (kotlin.math.abs(dy) > 2 && ::webSelectionBubbleController.isInitialized) {
                webSelectionBubbleController.onScrollStarted()
            }
            if ((addressBarMorphController.isAnimating || isAddressBarDragging) && kotlin.math.abs(dy) < 4) return@setOnScrollChangeListener
            handleScrollDirectionInput(
                dyPx = dy,
                isAtTop = scrollY <= 0,
                allowHide = scrollY > 0
            )
        }

        wv.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                val loc = IntArray(2)
                wv.getLocationInWindow(loc)
                lastWebLongPressWindowX = loc[0] + event.x.toInt()
                lastWebLongPressWindowY = loc[1] + event.y.toInt()
                if (binding.etBrowserUrl.hasFocus()) binding.etBrowserUrl.clearFocus()
                if (binding.etHomeUrl.hasFocus()) binding.etHomeUrl.clearFocus()
                binding.blurSuggestionsCard.visibility = View.GONE
                if (!wv.hasFocus()) {
                    wv.requestFocus()
                }
            }
            val density = resources.displayMetrics.density
            val edgePx = 26f * density
            val swipePx = 84f * density
            val appModeEdgeRevealPx = 28f * density
            val appModeSwipeThresholdPx = 32f * density
            val touchSlop = android.view.ViewConfiguration.get(this).scaledTouchSlop.toFloat()

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activeTouchGestureId++
                    lastTouchEventTimeMs = SystemClock.uptimeMillis()
                    scrollAccumulatedDy = 0
                    edgeStartX = event.x
                    edgeStartY = event.y
                    touchStartRawX = event.rawX
                    touchStartRawY = event.rawY
                    touchLastRawY = event.rawY
                    touchVelocityTracker?.recycle()
                    touchVelocityTracker = VelocityTracker.obtain()?.apply { addMovement(event) }
                    pullStartY = event.y
                    pullArmed = false
                    trackingEdge = when {
                        isAppModeFullscreenActive && !isAppModeBarTemporarilyRevealed &&
                            prefs.browserBarLayout == PrefsManager.BrowserBarLayout.TOP &&
                            edgeStartY <= appModeEdgeRevealPx -> 3
                        isAppModeFullscreenActive && !isAppModeBarTemporarilyRevealed &&
                            prefs.browserBarLayout != PrefsManager.BrowserBarLayout.TOP &&
                            edgeStartY >= wv.height - appModeEdgeRevealPx -> 4
                        !prefs.swipeNavigationEnabled -> 0
                        edgeStartX <= edgePx -> 1
                        edgeStartX >= wv.width - edgePx -> 2
                        else -> 0
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val now = SystemClock.uptimeMillis()
                    lastTouchEventTimeMs = now
                    touchVelocityTracker?.addMovement(event)
                    // M16 pull-to-refresh: rubber-band while dragging down at page top.
                    if (pullStartY > 0f && trackingEdge == 0) {
                        val pullDy = event.y - pullStartY
                        val pullAtTop = wv.scrollY <= 0 && !wv.canScrollVertically(-1) && !tabRef.hasInnerScrollContainer
                        if (pullAtTop && pullDy > 8f * density && kotlin.math.abs(event.x - edgeStartX) <= pullDy) {
                            wv.translationY = kotlin.math.min(pullDy, 240f * density) / 2.4f
                            pullArmed = pullDy > 104f * density
                        }
                    }
                    if (trackingEdge == 3 && (event.y - edgeStartY) >= appModeSwipeThresholdPx) {
                        trackingEdge = 0
                        revealAppModeBarTemporarily(3500L)
                    } else if (trackingEdge == 4 && (edgeStartY - event.y) >= appModeSwipeThresholdPx) {
                        trackingEdge = 0
                        revealAppModeBarTemporarily(3500L)
                    } else if (trackingEdge == 0 && event.pointerCount == 1 && wv == activeWebView()) {
                        val totalDx = kotlin.math.abs(event.rawX - touchStartRawX)
                        val totalDy = touchStartRawY - event.rawY
                        val stepDy = (touchLastRawY - event.rawY).toInt()
                        val nativeOrBridgeActive = (now - lastNativeScrollEventMs) <= 80L ||
                            (now - lastBridgeScrollEventMs) <= 80L
                        if (!nativeOrBridgeActive &&
                            stepDy != 0 &&
                            kotlin.math.abs(totalDy) > touchSlop &&
                            kotlin.math.abs(totalDy) > totalDx * 1.2f
                        ) {
                            val webAtTop = wv.scrollY <= 0 && !wv.canScrollVertically(-1) && !tabRef.hasInnerScrollContainer
                            val isExpandPull = stepDy < 0 && isBarHiddenByScroll
                            val canCollapseOnTouch = !webAtTop
                            if (isExpandPull || canCollapseOnTouch) {
                                handleScrollDirectionInput(
                                    dyPx = stepDy,
                                    isAtTop = if (isExpandPull) false else webAtTop,
                                    allowHide = canCollapseOnTouch
                                )
                            }
                        }
                    }
                    touchLastRawY = event.rawY
                }
                MotionEvent.ACTION_UP -> {
                    val now = SystemClock.uptimeMillis()
                    lastTouchEventTimeMs = now
                    // M16 pull-to-refresh: release → reload (or snap back).
                    if (wv.translationY != 0f) {
                        if (pullArmed) wv.reload()
                        wv.animate().translationY(0f).setDuration(220L).start()
                    }
                    pullStartY = -1f
                    pullArmed = false
                    if (trackingEdge == 1 || trackingEdge == 2) {
                        val dx = event.x - edgeStartX
                        val dy = kotlin.math.abs(event.y - edgeStartY)
                        if (dy < 80f * density) {
                            if (trackingEdge == 1 && dx > swipePx) {
                                if (wv.canGoBack()) wv.goBack() else onBackPressedDispatcher.onBackPressed()
                            } else if (trackingEdge == 2 && dx < -swipePx && wv.canGoForward()) {
                                wv.goForward()
                            }
                        }
                    } else if (trackingEdge == 0 && wv == activeWebView()) {
                        val nativeOrBridgeActive = (now - lastNativeScrollEventMs) <= 80L ||
                            (now - lastBridgeScrollEventMs) <= 80L
                        val webAtTop = wv.scrollY <= 0 && !wv.canScrollVertically(-1) && !tabRef.hasInnerScrollContainer
                        if (!nativeOrBridgeActive && (!webAtTop || isBarHiddenByScroll)) {
                            touchVelocityTracker?.let { vt ->
                                vt.addMovement(event)
                                vt.computeCurrentVelocity(1000)
                                val vy = -vt.yVelocity
                                val minFlingPxPerSec = 260f * density
                                if (kotlin.math.abs(vy) >= minFlingPxPerSec) {
                                    val flingDy = if (vy > 0) (32 * density).toInt() else -(24 * density).toInt()
                                    handleScrollDirectionInput(
                                        dyPx = flingDy,
                                        isAtTop = if (vy < 0) false else webAtTop,
                                        allowHide = !webAtTop
                                    )
                                }
                            }
                        }
                    }
                    touchVelocityTracker?.recycle()
                    touchVelocityTracker = null
                    trackingEdge = 0
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (wv.translationY != 0f) wv.animate().translationY(0f).setDuration(220L).start()
                    pullStartY = -1f
                    pullArmed = false
                    touchVelocityTracker?.recycle()
                    touchVelocityTracker = null
                    trackingEdge = 0
                }
            }
            false
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTabWebView(
        isIncognito: Boolean,
        isHome: Boolean = true,
        parentTab: BrowserTab? = null,
        groupId: String? = null,
        inheritParentGroup: Boolean = true
    ): WebView {
        val resolvedGroupId = groupId
            ?: if (inheritParentGroup) {
                parentTab?.takeIf { it.isIncognito == isIncognito }?.groupId
            } else {
                null
            }
        val validGroup = resolvedGroupId?.let { id -> tabGroups.firstOrNull { it.id == id } }
        val tabRef = BrowserTab(
            profileId = activeProfileId,
            webView = null,
            isHome = isHome,
            isIncognito = isIncognito,
            parentTab = parentTab,
            groupId = validGroup?.id
        )
        validGroup?.let { group ->
            if (tabRef.id !in group.tabIds) {
                group.tabIds.add(tabRef.id)
            }
        }
        val wv = attachWebViewToTab(tabRef)
        tabs.add(tabRef)
        return wv
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun attachWebViewToTab(tabRef: BrowserTab): WebView {
        val isIncognito = tabRef.isIncognito
        val wv = EvoWebView(this)
        if (::webSelectionBubbleController.isInitialized) {
            wv.selectionActionModeHost = webSelectionBubbleController
        }
        ProfileManager.bindWebViewToProfile(wv, tabRef.profileId)
        wv.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        wv.isFocusable = true
        wv.isFocusableInTouchMode = true
        tabRef.webView = wv

        val cm = ProfileManager.getCookieManager(tabRef.profileId)
        cm.setAcceptCookie(true)
        val block3p = prefs.cookiePolicy == PrefsManager.CookiePolicy.BLOCK_THIRD_PARTY ||
            prefs.adBlockBlockThirdPartyCookies
        cm.setAcceptThirdPartyCookies(wv, !block3p)

        wv.addJavascriptInterface(AdBlockJsBridge(tabRef), "__evoAdBlock")
        wv.addJavascriptInterface(EvoScrollJsBridge(tabRef), "__evoScrollBridge")
        if (!isIncognito) {
            wv.addJavascriptInterface(PasswordJsBridge(tabRef), "__evoPassMgr")
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv, documentStartScript, setOf("*"))
            WebViewCompat.addDocumentStartJavaScript(wv, scrollCaptureScript, setOf("*"))
            WebViewCompat.addDocumentStartJavaScript(wv, blobFilenameCaptureScript, setOf("*"))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        }
        VideoJsBridge.attachToWebView(wv) { state ->
            handleTabMediaStateChanged(tabRef, wv, state)
        }

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = !isIncognito
            @Suppress("DEPRECATION")
            saveFormData = prefs.autofillPasswordsEnabled && !isIncognito
            allowContentAccess = true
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
            textZoom = prefs.fontSizePercent
            blockNetworkImage = prefs.dataSaverEnabled
            if (isIncognito) {
                cacheMode = WebSettings.LOAD_NO_CACHE
            }

            applyDesktopModeSettings(this, prefs.browserDesktopMode)
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(wv.settings, emptySet())
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(wv.settings, true)
        }
        // Expose WebAuthn (PublicKeyCredential) so passkey UI and sites'
        // capability-gated sign-in enhancements (e.g. GitHub's Google/Apple
        // block) render; Evo is a browser, so use the browser support mode.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
            WebSettingsCompat.setWebAuthenticationSupport(
                wv.settings,
                WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_BROWSER
            )
        }

        val dark = isDarkUi()
        val tabBg = when {
            isIncognito && !dark -> Color.parseColor("#E8E8EE")
            isIncognito -> Color.parseColor("#121118")
            dark -> Color.BLACK
            else -> Color.WHITE
        }
        wv.setBackgroundColor(tabBg)
        applyWebViewColorScheme(wv, dark)

        // Preserve WebView IME / contenteditable touch focus + hybrid scroll detection (a) WebView, (b) touch delta, (c) JS bridge
        attachWebViewScrollAndTouchHandlers(wv, tabRef)
        attachWebViewLinkLongPressHandler(wv, tabRef)

        EvoDownloadHandler.attachBlobBridge(
            context = this,
            webView = wv,
            isIncognitoProvider = { tabRef.isIncognito },
            profileIdProvider = { tabRef.profileId }
        ) { dlId, fileName ->
            maybeShowIncognitoDownloadNotice(tabRef.isIncognito)
            binding.punchHoleDownloadIndicator.onDownloadStarted(dlId, fileName)
        }

        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            if (tabRef == activeTab() && isAppModeFullscreenActive) {
                revealAppModeBarTemporarily(3500L)
            }
            EvoDownloadHandler.handleDownload(
                context = this,
                webView = wv,
                url = url,
                userAgent = userAgent,
                contentDisposition = contentDisposition,
                mimeType = mimeType,
                isIncognito = tabRef.isIncognito,
                profileId = tabRef.profileId,
                onExternalScheme = { raw ->
                    val parsed = try { Uri.parse(raw) } catch (_: Exception) { null }
                    val scheme = parsed?.scheme?.lowercase(Locale.US).orEmpty()
                    if (parsed != null && scheme.isNotEmpty()) {
                        handleNonWebExternalRedirect(
                            view = wv,
                            tab = tabRef,
                            uri = parsed,
                            rawUrl = raw,
                            scheme = scheme,
                            hasGesture = true
                        )
                    } else {
                        false
                    }
                },
                onDuplicatePrompt = { match, req ->
                    showDuplicateDownloadModal(match, req)
                },
                onDownloadStarted = { dlId, fileName ->
                    maybeShowIncognitoDownloadNotice(tabRef.isIncognito)
                    binding.punchHoleDownloadIndicator.onDownloadStarted(dlId, fileName)
                }
            )
        }

        wv.webViewClient = object : WebViewClient() {
            // M3 — renderer crash recovery: the dead WebView is destroyed and
            // the tab is kept (URL, group, saved state). Returning true stops
            // the system from killing the process for this crash.
            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean = handleRendererGone(tabRef, view, detail?.didCrash() == true)

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (tabRef.webView !== view) return
                val previousHost = tabRef.currentHost
                tabRef.hasSecurityError = false
                if (!url.isNullOrBlank()) {
                    val sanitized = TabSessionStore.sanitizeRestorableUrl(url)
                    if (sanitized.isNotEmpty()) tabRef.savedUrl = sanitized
                }
                val newHost = url?.let {
                    try {
                        Uri.parse(it).host
                    } catch (_: Exception) {
                        null
                    }
                }
                if (DebugPerfMonitor.isEnabled && tabRef == activeTab()) {
                    val modeName = when (view?.settings?.cacheMode) {
                        WebSettings.LOAD_NO_CACHE -> "LOAD_NO_CACHE"
                        WebSettings.LOAD_CACHE_ELSE_NETWORK -> "LOAD_CACHE_ELSE_NETWORK"
                        WebSettings.LOAD_CACHE_ONLY -> "LOAD_CACHE_ONLY"
                        else -> "LOAD_DEFAULT"
                    }
                    DebugPerfMonitor.onPageLoadStarted(
                        host = newHost,
                        httpsOnly = prefs.httpsOnlyMode,
                        dnsMode = prefs.secureDnsProvider.name,
                        cacheMode = modeName,
                        dohStats = SecureDnsEngine.getDebugDohStats()
                    )
                }
                tabRef.currentHost = newHost
                if (favicon != null && !favicon.isRecycled) {
                    tabRef.favicon = favicon
                    tabRef.faviconVersion++
                } else if (!newHost.equals(previousHost, ignoreCase = true)) {
                    tabRef.favicon = null
                    tabRef.faviconVersion++
                }
                view?.settings?.let { applyDesktopModeSettings(it, prefs.browserDesktopMode) }
                tabRef.isLoading = true
                tabRef.loadProgress = 10
                tabRef.hasInnerScrollContainer = false
                tabRef.blockedOnPage.set(0)
                tabRef.hasVideoContent = isLikelyVideoPage(url)
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    view?.evaluateJavascript(documentStartScript, null)
                    view?.evaluateJavascript(scrollCaptureScript, null)
                }
                if (tabRef.groupId != null && tabRef.groupId == activeTab()?.groupId) {
                    updateGroupTabChipState(tabRef)
                }
                if (view == activeWebView() && activeTab()?.isHome == false) {
                    if (isAutofillBarShownForTab) hideAutofillBar()
                    isImmersiveBarExplicitlyExpanded = false
                    val shouldFs = reconcileFullscreenForActiveTab(urlOverride = url, animated = false)
                    if (!shouldFs) {
                        setBarHiddenByScroll(hidden = false, animate = false)
                    }
                    binding.browserProgress.visibility = View.GONE
                    updatePillLoadingProgress(10)
                    updateMiniPillContent()
                    if (!url.isNullOrBlank() && !binding.etBrowserUrl.hasFocus()) {
                        syncOmniboxDisplay(formatAddressDisplay(url, false), focused = false, isPage = true)
                    }
                    updateOmniboxSecurityIcon()
                    updateNavButtons()
                    updateShieldUi()
                    applyGlassBarSurfaceForActiveTab()
                    evaluateAppModeForTab(tabRef, url, isFirstStartOfLoad = true)
                    updateWebContainerBounds()
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (tabRef.webView !== view) return
                if (!url.isNullOrBlank()) {
                    val sanitized = TabSessionStore.sanitizeRestorableUrl(url)
                    if (sanitized.isNotEmpty()) tabRef.savedUrl = sanitized
                }
                tabRef.currentHost = url?.let {
                    try {
                        Uri.parse(it).host
                    } catch (_: Exception) {
                        null
                    }
                }
                val videoByUrl = isLikelyVideoPage(url)
                if (tabRef.hasVideoContent != videoByUrl) {
                    tabRef.hasVideoContent = videoByUrl
                    if (view == activeWebView()) {
                        applyGlassBarSurfaceForActiveTab()
                        updateBarVisibilityForActiveTab()
                    }
                }
                if (view == activeWebView() && !tabRef.isHome) {
                    reconcileFullscreenForActiveTab(urlOverride = url, animated = false)
                    if (!url.isNullOrBlank() && !binding.etBrowserUrl.hasFocus()) {
                        syncOmniboxDisplay(formatAddressDisplay(url, false), focused = false, isPage = true)
                    }
                    updateOmniboxSecurityIcon()
                    evaluateAppModeForTab(tabRef, url, isFirstStartOfLoad = false)
                }
                schedulePersistTabs()
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                if (tabRef.webView !== view) return
                if (DebugPerfMonitor.isEnabled && tabRef == activeTab()) {
                    DebugPerfMonitor.onPageCommitVisible()
                }
                if (view == activeWebView() && !tabRef.isHome) {
                    reconcileFullscreenForActiveTab(urlOverride = url, animated = false)
                }
                if (prefs.browserDesktopMode) {
                    applyDesktopViewportJs(view, desktopEnabled = true)
                }
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
                    prefs.isSiteShieldsEnabled(tabRef.currentHost)
                ) {
                    AdBlockEngine.injectCosmeticRules(view, url, prefs)
                }
                toolbarContrastController.evaluateForWebView(
                    tabId = tabRef.id,
                    webView = view,
                    isActiveTab = (tabRef == activeTab()),
                    isHome = tabRef.isHome,
                    isLightMode = !isDarkUi(),
                    isGlassSurface = EvoThemeTokens.isLiquidGlassSearchBar(prefs) &&
                        !tabRef.isIncognito
                )
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (tabRef.webView !== view) return
                tabRef.isLoading = false
                tabRef.loadProgress = 100
                if (DebugPerfMonitor.isEnabled && tabRef == activeTab()) {
                    DebugPerfMonitor.onPageLoadFinished(SecureDnsEngine.getDebugDohStats())
                }
                view?.let { attachWebViewScrollAndTouchHandlers(it, tabRef) }
                if (prefs.browserDesktopMode) {
                    applyDesktopViewportJs(view, desktopEnabled = true)
                }
                val viewFav = view?.favicon?.takeIf { !it.isRecycled }
                if (viewFav != null && tabRef.favicon == null) {
                    tabRef.favicon = viewFav
                    tabRef.faviconVersion++
                    persistTabFaviconAsync(tabRef, url ?: tabRef.savedUrl, viewFav)
                }
                if (view == activeWebView() && activeTab()?.isHome == false) {
                    val shouldFs = reconcileFullscreenForActiveTab(urlOverride = url, animated = false)
                    binding.browserProgress.visibility = View.GONE
                    updatePillLoadingProgress(100)
                    updateMiniPillContent()
                    if (!url.isNullOrBlank() && !binding.etBrowserUrl.hasFocus()) {
                        syncOmniboxDisplay(formatAddressDisplay(url, false), focused = false, isPage = true)
                    }
                    updateOmniboxSecurityIcon()
                    updateNavButtons()
                    if (!shouldFs) {
                        scheduleIdleAutoMinimize()
                    }
                }
                if (tabRef.groupId != null && tabRef.groupId == activeTab()?.groupId) {
                    updateGroupTabChipState(tabRef)
                }
                toolbarContrastController.evaluateForWebView(
                    tabId = tabRef.id,
                    webView = view,
                    isActiveTab = (tabRef == activeTab()),
                    isHome = tabRef.isHome,
                    isLightMode = !isDarkUi(),
                    isGlassSurface = EvoThemeTokens.isLiquidGlassSearchBar(prefs) &&
                        !tabRef.isIncognito
                )
                if (prefs.isSiteShieldsEnabled(tabRef.currentHost)) {
                    AdBlockEngine.injectCosmeticRules(view, url, prefs)
                }
                if (!tabRef.isIncognito &&
                    prefs.autofillPasswordsEnabled &&
                    PasswordVault.isWebHttpUrl(url)
                ) {
                    view?.evaluateJavascript(passwordBridgeScript, null)
                }
                if (!url.isNullOrBlank()) {
                    val sanitized = TabSessionStore.sanitizeRestorableUrl(url)
                    if (sanitized.isNotEmpty()) tabRef.savedUrl = sanitized
                    view?.title?.takeIf { it.isNotBlank() }?.let { tabRef.savedTitle = it }
                    if (url.startsWith("https://", ignoreCase = true)) {
                        try {
                            Uri.parse(url).host?.lowercase(Locale.US)?.let {
                                recentlyUpgradedHttpsHosts.remove(it)
                            }
                        } catch (_: Exception) {
                        }
                    }
                    viewModel.recordVisit(view?.title.orEmpty(), url, tabRef.isIncognito)
                }
        if (!tabRef.hasVideoContent && !tabRef.isHome) {
            view?.evaluateJavascript("(function(){return Boolean(document.querySelector('video'));})()") { res ->
                val hasVideo = res == "true"
                if (tabRef.hasVideoContent != hasVideo) {
                    tabRef.hasVideoContent = hasVideo
                    if (view == activeWebView()) {
                        updateBarVisibilityForActiveTab()
                    }
                }
            }
        }
                captureTabThumbnail(tabRef)
                val profileIdToFlush = tabRef.profileId
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching { ProfileManager.getCookieManager(profileIdToFlush).flush() }
                }
                schedulePersistTabs()
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                handler?.cancel()
                tabRef.isLoading = false
                tabRef.loadProgress = 0
                tabRef.hasSecurityError = true
                if (view == activeWebView()) {
                    binding.browserProgress.visibility = View.GONE
                    clearPillLoadingProgressImmediate()
                    setBarHiddenByScroll(hidden = false, animate = false)
                }
                evaluateAppModeForTab(tabRef, error?.url ?: view?.url, isFirstStartOfLoad = false)
                val host = error?.url?.let { Uri.parse(it).host } ?: "this site"
                EvoToast.show(
                    this@BrowserActivity,(this@BrowserActivity).getString(R.string.blocked_unsafe_ssl_certificate_on_host, host),
                    Toast.LENGTH_LONG
                )
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    tabRef.isLoading = false
                    tabRef.loadProgress = 0
                    tabRef.hasSecurityError = true
                    if (view == activeWebView()) {
                        binding.browserProgress.visibility = View.GONE
                        clearPillLoadingProgressImmediate()
                        setBarHiddenByScroll(hidden = false, animate = false)
                    }
                    evaluateAppModeForTab(tabRef, request.url?.toString(), isFirstStartOfLoad = false)
                }
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val isMain = request?.isForMainFrame == true
                if (DebugPerfMonitor.isEnabled && !isMain && tabRef == activeTab()) {
                    DebugPerfMonitor.onFirstSubresource()
                }
                val t0 = if (DebugPerfMonitor.isEnabled) System.nanoTime() else 0L
                val reqUrl = request?.url?.toString()
                if (prefs.httpsOnlyMode && !isMain && reqUrl?.startsWith("http://", ignoreCase = true) == true) {
                    val reqHost = request.url?.host?.lowercase(Locale.US).orEmpty()
                    val docHost = tabRef.currentHost?.lowercase(Locale.US).orEmpty()
                    if (reqHost !in sessionAllowedHttpHosts && docHost !in sessionAllowedHttpHosts) {
                        if (DebugPerfMonitor.isEnabled) {
                            DebugPerfMonitor.recordWebViewIntercept(System.nanoTime() - t0, true)
                        }
                        return AdBlockEngine.emptyBlockedResponse()
                    }
                }
                val blocked = AdBlockEngine.shouldBlockRequest(reqUrl, isMain, prefs, tabRef.currentHost)
                if (DebugPerfMonitor.isEnabled) {
                    DebugPerfMonitor.recordWebViewIntercept(System.nanoTime() - t0, blocked)
                }
                if (blocked) {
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

                if (scheme == "http" && request?.isForMainFrame == true) {
                    val host = uri.host?.lowercase(Locale.US).orEmpty()
                    if (prefs.httpsOnlyMode) {
                        if (host !in sessionAllowedHttpHosts) {
                            if (host.isNotBlank() && !recentlyUpgradedHttpsHosts.add(host)) {
                                promptAllowInsecureHttpOnce(view, host, rawUrl)
                                return true
                            }
                            val upgraded = rawUrl.replaceFirst("http://", "https://", ignoreCase = true)
                            view?.loadUrl(upgraded)
                            return true
                        }
                    } else if (prefs.httpsUpgradeEnabled) {
                        val upgraded = rawUrl.replaceFirst("http://", "https://", ignoreCase = true)
                        view?.loadUrl(upgraded)
                        return true
                    }
                }

                if (scheme == "http" || scheme == "https") {
                    if (prefs.isSiteShieldsEnabled(tabRef.currentHost) &&
                        AdBlockEngine.isHostBlocked(uri.host, prefs.customAdBlockRules)
                    ) {
                        recordBlockedRequest(tabRef)
                        return true
                    }
                    if (request?.isForMainFrame == true) {
                        view?.settings?.let { applyDesktopModeSettings(it, prefs.browserDesktopMode) }
                    }
                    val cleaned = AdBlockEngine.stripTrackingParams(rawUrl, prefs)
                    if (cleaned != rawUrl) {
                        view?.loadUrl(cleaned)
                        return true
                    }
                    if (request?.isForMainFrame == true && request.hasGesture()) {
                        if (handleWebUrlExternalAppRedirect(view, tabRef, uri, rawUrl, hasGesture = true)) {
                            return true
                        }
                    }
                    return false
                }

                if (scheme == "blob" || (scheme == "data" && !rawUrl.startsWith("data:text/html", ignoreCase = true) && request?.hasGesture() == true)) {
                    EvoDownloadHandler.handleDownload(
                        context = this@BrowserActivity,
                        webView = view,
                        url = rawUrl,
                        userAgent = view?.settings?.userAgentString,
                        contentDisposition = null,
                        mimeType = null,
                        isIncognito = tabRef.isIncognito,
                        onDownloadStarted = { dlId, fileName ->
                            binding.punchHoleDownloadIndicator.onDownloadStarted(dlId, fileName)
                        }
                    )
                    return true
                }

                if (scheme == "about" || scheme == "javascript" || scheme == "data" || scheme == "blob") {
                    return scheme != "about"
                }

                if (prefs.adBlockEnabled && prefs.adBlockPopupEnabled && request?.hasGesture() == false) {
                    recordBlockedRequest(tabRef)
                    return true
                }

                return handleNonWebExternalRedirect(
                    view = view,
                    tab = tabRef,
                    uri = uri,
                    rawUrl = rawUrl,
                    scheme = scheme,
                    hasGesture = request?.hasGesture() == true
                )
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onReceivedTitle(view: WebView?, title: String?) {
                super.onReceivedTitle(view, title)
                if (tabRef.webView !== view) return
                if (!title.isNullOrBlank()) {
                    tabRef.savedTitle = title
                    schedulePersistTabs()
                }
            }

            override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                super.onReceivedIcon(view, icon)
                if (tabRef.webView !== view) return
                if (icon != null && !icon.isRecycled) {
                    val stored = try {
                        val cfg = icon.config
                        if (cfg != null && cfg != Bitmap.Config.HARDWARE) {
                            icon.copy(cfg, false)
                        } else {
                            icon
                        }
                    } catch (_: Throwable) {
                        icon
                    }
                    tabRef.favicon = stored
                    tabRef.faviconVersion++
                    persistTabFaviconAsync(tabRef, view?.url ?: tabRef.savedUrl, stored)
                }
                if (tabRef.groupId != null && tabRef.groupId == activeTab()?.groupId) {
                    updateGroupTabChipFavicon(tabRef)
                }
            }

            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (tabRef.webView !== view) return
                tabRef.loadProgress = newProgress.coerceIn(0, 100)
                tabRef.isLoading = newProgress < 100
                if (DebugPerfMonitor.isEnabled && tabRef == activeTab()) {
                    DebugPerfMonitor.onProgressReached(tabRef.loadProgress)
                }
                if (view == activeWebView()) {
                    binding.browserProgress.visibility = View.GONE
                    updatePillLoadingProgress(newProgress)
                    if (tabRef.groupId != null) {
                        activeGroupChipView?.setLoadProgress(tabRef.loadProgress)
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
                val canInheritGroup = prefs.linkOpenInSourceGroup && sourceTab?.isIncognito != true
                val newTab = openNewTab(
                    url = null,
                    switchTo = true,
                    openAsWebPage = true,
                    isIncognito = sourceTab?.isIncognito == true,
                    parentTab = sourceTab,
                    groupId = if (canInheritGroup) sourceTab?.groupId else null,
                    inheritParentGroup = canInheritGroup
                )
                transport.webView = newTab
                resultMsg.sendToTarget()
                return true
            }

            override fun onCloseWindow(window: WebView?) {
                val targetTab = tabs.firstOrNull { it.webView === window } ?: return
                closeTabById(targetTab.id)
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                // Always release any stale upload callback before starting a new request
                deliverFileUploadResult(null)
                if (filePathCallback == null) return false
                fileUploadCallback = filePathCallback
                return launchWebFileChooser(fileChooserParams)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                val host = try {
                    request.origin?.host?.takeIf { it.isNotBlank() }
                } catch (_: Exception) {
                    null
                } ?: activeTab()?.currentHost ?: "This site"
                val resourcesList = request.resources.mapNotNull { res ->
                    when (res) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> "Camera"
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> "Microphone"
                        PermissionRequest.RESOURCE_MIDI_SYSEX -> "MIDI"
                        PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID -> "Protected Media"
                        else -> null
                    }
                }.distinct().ifEmpty { listOf("Device permissions") }.joinToString(", ")

                activePermissionPromptCount++
                updateBarVisibilityForActiveTab()
                val dark = isDarkUi()
                val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
                val accent = activeAccentColor()
                var handled = false
                showStyledModal(
                    title = "Site Permission Request",
                    buildBody = { body ->
                        body.addView(TextView(this@BrowserActivity).apply {
                            text = "$host wants access to: $resourcesList"
                            textSize = 13.5f
                            setTextColor(if (dark) Color.WHITE else Color.BLACK)
                        })
                    },
                    buildFooter = { footer ->
                        footer.addView(makeModalButton("Deny", secondary, secondary) {
                            handled = true
                            activePermissionPromptCount = (activePermissionPromptCount - 1).coerceAtLeast(0)
                            try { request.deny() } catch (_: Exception) {}
                            closeCustomModal()
                        })
                        footer.addView(makeModalButton("Allow", accent, accent) {
                            handled = true
                            activePermissionPromptCount = (activePermissionPromptCount - 1).coerceAtLeast(0)
                            try { request.grant(request.resources) } catch (_: Exception) {}
                            closeCustomModal()
                        })
                    }
                )
                binding.btnCustomModalClose.setOnClickListener {
                    if (!handled) {
                        handled = true
                        activePermissionPromptCount = (activePermissionPromptCount - 1).coerceAtLeast(0)
                        try { request.deny() } catch (_: Exception) {}
                    }
                    closeCustomModal()
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                if (callback == null) return
                val host = try {
                    origin?.let { Uri.parse(it).host }?.takeIf { it.isNotBlank() }
                } catch (_: Exception) {
                    null
                } ?: origin ?: "This site"
                activePermissionPromptCount++
                updateBarVisibilityForActiveTab()
                val dark = isDarkUi()
                val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
                val accent = activeAccentColor()
                var handled = false
                showStyledModal(
                    title = "Location Request",
                    buildBody = { body ->
                        body.addView(TextView(this@BrowserActivity).apply {
                            text = "$host wants to know your location."
                            textSize = 13.5f
                            setTextColor(if (dark) Color.WHITE else Color.BLACK)
                        })
                    },
                    buildFooter = { footer ->
                        footer.addView(makeModalButton("Deny", secondary, secondary) {
                            handled = true
                            activePermissionPromptCount = (activePermissionPromptCount - 1).coerceAtLeast(0)
                            callback.invoke(origin, false, false)
                            closeCustomModal()
                        })
                        footer.addView(makeModalButton("Allow", accent, accent) {
                            handled = true
                            activePermissionPromptCount = (activePermissionPromptCount - 1).coerceAtLeast(0)
                            callback.invoke(origin, true, false)
                            closeCustomModal()
                        })
                    }
                )
                binding.btnCustomModalClose.setOnClickListener {
                    if (!handled) {
                        handled = true
                        activePermissionPromptCount = (activePermissionPromptCount - 1).coerceAtLeast(0)
                        callback.invoke(origin, false, false)
                    }
                    closeCustomModal()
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

    private fun showVideoGestureHud(iconRes: Int, label: String) {
        mainHandler.removeCallbacks(hideVideoGestureHudRunnable)
        binding.ivVideoGestureIcon.setImageResource(iconRes)
        binding.tvVideoGestureText.text = label
        if (binding.videoGestureHud.background == null) {
            val density = resources.displayMetrics.density
            binding.videoGestureHud.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 24f * density
                setColor(Color.argb(190, 20, 20, 24))
                setStroke((0.75f * density).toInt().coerceAtLeast(1), Color.argb(60, 255, 255, 255))
            }
        }
        binding.videoGestureHud.animate().cancel()
        binding.videoGestureHud.visibility = View.VISIBLE
        binding.videoGestureHud.alpha = 1f
        binding.videoGestureHud.bringToFront()
        mainHandler.postDelayed(hideVideoGestureHudRunnable, 1200L)
    }

    private fun setupFullscreenVideoGestures() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        binding.fullscreenVideoContainer.gesturesEnabled = {
            isFullscreenVideoActive()
        }
        binding.fullscreenVideoContainer.onGestureBegin = { isLeftSide ->
            if (isLeftSide) {
                val winBright = window.attributes.screenBrightness
                currentVideoBrightness = if (winBright >= 0f) {
                    winBright.coerceIn(0.01f, 1.0f)
                } else {
                    val sys = try {
                        Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
                    } catch (_: Exception) {
                        128
                    }
                    (sys / 255f).coerceIn(0.01f, 1.0f)
                }
            } else if (audioManager != null) {
                currentVideoVolumeFloat = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
            }
        }
        binding.fullscreenVideoContainer.onVerticalDragDelta = { isLeftSide, deltaFraction ->
            if (isLeftSide) {
                if (hasWindowFocus()) {
                    currentVideoBrightness = (currentVideoBrightness + deltaFraction).coerceIn(0.01f, 1.0f)
                    val lp = window.attributes
                    lp.screenBrightness = currentVideoBrightness
                    window.attributes = lp
                    val pct = (currentVideoBrightness * 100f).toInt().coerceIn(1, 100)
                    showVideoGestureHud(R.drawable.ic_brightness, "Brightness $pct%")
                }
            } else if (audioManager != null) {
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                currentVideoVolumeFloat = (currentVideoVolumeFloat + deltaFraction * maxVol)
                    .coerceIn(0f, maxVol.toFloat())
                val targetVol = kotlin.math.round(currentVideoVolumeFloat).toInt().coerceIn(0, maxVol)
                val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (targetVol != curVol) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                }
                val pct = ((targetVol.toFloat() / maxVol.toFloat()) * 100f).toInt().coerceIn(0, 100)
                showVideoGestureHud(R.drawable.ic_volume, "Volume $pct%")
            }
        }
        binding.fullscreenVideoContainer.onGestureEnd = {
            mainHandler.removeCallbacks(hideVideoGestureHudRunnable)
            mainHandler.postDelayed(hideVideoGestureHudRunnable, 1200L)
        }
    }

    private fun parseNormalizedAcceptMimeTypes(acceptTypes: Array<String>?): Pair<List<String>, Boolean> {
        if (acceptTypes.isNullOrEmpty()) return emptyList<String>() to true
        val mimes = LinkedHashSet<String>()
        var hasWildcard = false
        val mimeMap = MimeTypeMap.getSingleton()
        for (rawEntry in acceptTypes) {
            for (rawToken in rawEntry.split(',')) {
                val token = rawToken.trim().lowercase(Locale.US)
                if (token.isEmpty()) continue
                if (token == "*/*" || token == "*") {
                    hasWildcard = true
                    continue
                }
                if (token.startsWith(".")) {
                    val ext = token.removePrefix(".").trim()
                    val resolved = mimeMap.getMimeTypeFromExtension(ext) ?: when (ext) {
                        "webp" -> "image/webp"
                        "avif" -> "image/avif"
                        "heic" -> "image/heic"
                        "heif" -> "image/heif"
                        "pdf" -> "application/pdf"
                        "json" -> "application/json"
                        "csv" -> "text/csv"
                        "md", "markdown" -> "text/markdown"
                        "txt", "log", "kt", "java", "ts", "tsx", "js", "py" -> "text/plain"
                        else -> null
                    }
                    if (resolved != null) {
                        mimes.add(resolved)
                    } else {
                        hasWildcard = true
                    }
                } else if (token.contains("/")) {
                    mimes.add(token)
                } else {
                    hasWildcard = true
                }
            }
        }
        if (mimes.isEmpty()) hasWildcard = true
        return mimes.toList() to hasWildcard
    }

    private fun launchWebFileChooser(fileChooserParams: WebChromeClient.FileChooserParams?): Boolean {
        val allowMultiple =
            fileChooserParams?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val isCaptureEnabled = fileChooserParams?.isCaptureEnabled == true
        val (mimes, isWildcard) = parseNormalizedAcceptMimeTypes(fileChooserParams?.acceptTypes)

        val hasImage = isWildcard || mimes.any { it.startsWith("image/") }
        val hasVideo = isWildcard || mimes.any { it.startsWith("video/") }
        val isPureVisual = !isWildcard && mimes.isNotEmpty() &&
            mimes.all { it.startsWith("image/") || it.startsWith("video/") }
        val isPureImages = isPureVisual && mimes.all { it.startsWith("image/") }
        val isPureVideos = isPureVisual && mimes.all { it.startsWith("video/") }

        if (isCaptureEnabled && hasImage) {
            return startCameraCaptureForUpload()
        }

        if (isPureVisual) {
            val mediaType = when {
                isPureImages -> ActivityResultContracts.PickVisualMedia.ImageOnly
                isPureVideos -> ActivityResultContracts.PickVisualMedia.VideoOnly
                else -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
            }
            return launchPhotoPickerForUpload(
                mediaType = mediaType,
                allowMultiple = allowMultiple,
                fallbackMimes = mimes.toTypedArray()
            )
        }

        if (!hasImage && !hasVideo) {
            val docMimes = if (isWildcard || mimes.isEmpty()) arrayOf("*/*") else mimes.toTypedArray()
            return launchDocumentOrGetContentPicker(docMimes, allowMultiple)
        }

        val docMimes = if (isWildcard || mimes.isEmpty()) arrayOf("*/*") else mimes.toTypedArray()
        val options = arrayOf(
            "Photo & Video Library",
            "Browse Files & Documents",
            "Take Photo"
        )
        var actionChosen = false
        activeFileUploadDialog?.dismiss()
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(fileChooserParams?.title?.takeIf { it.isNotBlank() } ?: "Choose file to upload")
            .setItems(options) { d, which ->
                actionChosen = true
                activeFileUploadDialog = null
                d.dismiss()
                when (which) {
                    0 -> {
                        val visualType = if (hasImage && hasVideo) {
                            ActivityResultContracts.PickVisualMedia.ImageAndVideo
                        } else if (hasVideo) {
                            ActivityResultContracts.PickVisualMedia.VideoOnly
                        } else {
                            ActivityResultContracts.PickVisualMedia.ImageOnly
                        }
                        launchPhotoPickerForUpload(
                            mediaType = visualType,
                            allowMultiple = allowMultiple,
                            fallbackMimes = arrayOf("image/*", "video/*")
                        )
                    }
                    1 -> launchDocumentOrGetContentPicker(docMimes, allowMultiple)
                    else -> startCameraCaptureForUpload()
                }
            }
            .setNegativeButton(android.R.string.cancel) { d, _ ->
                d.cancel()
            }
            .setOnCancelListener {
                activeFileUploadDialog = null
                if (!actionChosen) {
                    deliverFileUploadResult(null)
                }
            }
            .setOnDismissListener {
                activeFileUploadDialog = null
                if (!actionChosen) {
                    deliverFileUploadResult(null)
                }
            }
            .create()
        activeFileUploadDialog = dialog
        FontManager.showStyled(dialog, this, "BrowserActivity.FileUpload")
        return true
    }

    private fun launchPhotoPickerForUpload(
        mediaType: ActivityResultContracts.PickVisualMedia.VisualMediaType,
        allowMultiple: Boolean,
        fallbackMimes: Array<String>
    ): Boolean {
        return try {
            val request = PickVisualMediaRequest(mediaType)
            if (allowMultiple) {
                pickMultipleVisualMediaLauncher.launch(request)
            } else {
                pickSingleVisualMediaLauncher.launch(request)
            }
            true
        } catch (_: Exception) {
            launchDocumentOrGetContentPicker(
                mimeTypes = if (fallbackMimes.isNotEmpty()) fallbackMimes else arrayOf("image/*", "video/*"),
                allowMultiple = allowMultiple
            )
        }
    }

    private fun launchDocumentOrGetContentPicker(
        mimeTypes: Array<String>,
        allowMultiple: Boolean
    ): Boolean {
        val safeMimes = if (mimeTypes.isNotEmpty()) mimeTypes else arrayOf("*/*")
        try {
            if (allowMultiple) {
                openMultipleDocumentsLauncher.launch(safeMimes)
            } else {
                openSingleDocumentLauncher.launch(safeMimes)
            }
            return true
        } catch (_: Exception) {
        }

        return try {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = if (safeMimes.size == 1) safeMimes[0] else "*/*"
                if (safeMimes.size > 1) {
                    putExtra(Intent.EXTRA_MIME_TYPES, safeMimes)
                }
                if (allowMultiple) {
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
            }
            fileChooserLauncher.launch(Intent.createChooser(intent, "Select file"))
            true
        } catch (_: Exception) {
            EvoToast.show(this,R.string.no_file_picker_found_on_this_device, Toast.LENGTH_SHORT)
            deliverFileUploadResult(null)
            true
        }
    }

    private fun startCameraCaptureForUpload(): Boolean {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            return launchCameraCaptureForUpload()
        }
        return try {
            requestCameraForUploadLauncher.launch(Manifest.permission.CAMERA)
            true
        } catch (_: Exception) {
            deliverFileUploadResult(null)
            true
        }
    }

    private fun launchCameraCaptureForUpload(): Boolean {
        return try {
            val photoFile = File.createTempFile("evo_upload_", ".jpg", cacheDir)
            val photoUri = FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                photoFile
            )
            pendingCameraCaptureTempFile = photoFile
            pendingCameraCaptureUri = photoUri
            takePictureUploadLauncher.launch(photoUri)
            true
        } catch (_: Exception) {
            EvoToast.show(this,R.string.could_not_open_camera, Toast.LENGTH_SHORT)
            deliverFileUploadResult(null)
            true
        }
    }

    private fun handleTabMediaStateChanged(
        tab: BrowserTab,
        wv: WebView,
        state: VideoJsBridge.PlaybackState
    ) {
        if (isFinishing || isDestroyed) return
        val host = tab.currentHost.orEmpty().ifBlank {
            try {
                Uri.parse(wv.url ?: tab.savedUrl).host.orEmpty()
            } catch (_: Exception) {
                ""
            }
        }
        val title = tab.savedTitle.ifBlank { wv.title.orEmpty() }
        MediaPlaybackCoordinator.onTabMediaStateChanged(
            context = applicationContext,
            tabId = tab.id,
            webView = wv,
            pageTitle = title,
            pageHost = host,
            isIncognito = tab.isIncognito,
            state = state,
            faviconBitmap = if (tab.isIncognito) null else tab.favicon
        )
        if (state.isPlaying) {
            for (other in tabs) {
                if (other === tab) continue
                val otherWv = other.webView ?: continue
                if (VideoJsBridge.getCachedPlaybackState(otherWv).isPlaying) {
                    VideoJsBridge.pauseAll(otherWv, caller = "BrowserActivity.singleActiveMediaTab")
                }
            }
        }
        if (tab == activeTab()) {
            syncBackdropVideoPlaybackPulse()
        }
    }

    private fun enterFullscreenVideo(view: View, callback: WebChromeClient.CustomViewCallback?) {
        pendingVideoExitRestore = false
        mainHandler.removeCallbacks(finishVideoExitFallbackRunnable)
        customVideoView?.let { prev ->
            prev.setLayerType(View.LAYER_TYPE_NONE, null)
            (prev.parent as? ViewGroup)?.removeView(prev)
        }
        customVideoView = view
        customVideoCallback = callback
        val ownerTab = activeTab()
        customVideoOwnerTab = ownerTab
        syncWebViewRendererPriorities()

        // Keep LAYER_TYPE_NONE so Chromium's SurfaceView/TextureView composites directly via HWC without FBO copy
        binding.fullscreenVideoContainer.setLayerType(View.LAYER_TYPE_NONE, null)
        view.setLayerType(View.LAYER_TYPE_NONE, null)
        binding.videoGestureHud.visibility = View.GONE
        binding.videoGestureHud.alpha = 0f

        binding.fullscreenVideoContainer.addView(
            view,
            0,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        binding.fullscreenVideoContainer.visibility = View.VISIBLE
        binding.fullscreenVideoContainer.bringToFront()
        setupFullscreenVideoGestures()

        // Keep webContainer VISIBLE behind the opaque elevated fullscreenVideoContainer so Chromium
        // never triggers document.hidden / WasHidden (which pauses sites like YouTube on fullscreen).
        binding.webContainer.visibility = View.VISIBLE
        syncBackdropVideoPlaybackPulse()
        updateBarVisibilityForActiveTab()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        // 3. Trigger orientation switch immediately after video surface & hidden chrome are locked in
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    private fun finishFullscreenExitUiRestore() {
        pendingVideoExitRestore = false
        mainHandler.removeCallbacks(finishVideoExitFallbackRunnable)
        binding.fullscreenVideoContainer.visibility = View.GONE
        binding.fullscreenVideoContainer.setLayerType(View.LAYER_TYPE_NONE, null)
        binding.browserFrameWrapper.visibility = View.VISIBLE
        binding.webContainer.visibility = View.VISIBLE
        updateBarVisibilityForActiveTab()
        applyVisualTheme()
        applyHomepageCustomization()
        applyToolbarLayout()
        applyGlassBarSurfaceForActiveTab()
        updateBottomSheetMetrics()
        pendingPostVideoUiRefresh = false
        reconcileFullscreenForActiveTab(animated = false)
    }

    private fun exitFullscreenVideo() {
        val view = customVideoView ?: return
        customVideoOwnerTab = null
        mainHandler.removeCallbacks(hideVideoGestureHudRunnable)
        binding.videoGestureHud.animate().cancel()
        binding.videoGestureHud.visibility = View.GONE
        binding.videoGestureHud.alpha = 0f

        // 1. Detach video view cleanly while keeping webContainer hidden during rotation back to portrait
        (view.parent as? ViewGroup)?.removeView(view)
        view.setLayerType(View.LAYER_TYPE_NONE, null)
        customVideoView = null
        syncWebViewRendererPriorities()

        // 2. Clear brightness override, restore keep-screen-on, and system bars directly
        clearWindowBrightnessOverride()
        if (!prefs.keepScreenOn) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        if (!(isSiteFullscreen && prefs.immersiveMode) && !isAppModeFullscreenActive) {
            WindowCompat.getInsetsController(window, window.decorView)
                .show(WindowInsetsCompat.Type.statusBars())
        }

        // 3. Notify WebView callback & restore orientation
        val cb = customVideoCallback
        customVideoCallback = null
        try {
            cb?.onCustomViewHidden()
        } catch (_: Exception) {
        }

        if (resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            finishFullscreenExitUiRestore()
        } else {
            // Wait for portrait configuration change (with 250ms safety fallback) before revealing webView
            pendingVideoExitRestore = true
            binding.fullscreenVideoContainer.visibility = View.VISIBLE
            binding.fullscreenVideoContainer.bringToFront()
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            mainHandler.postDelayed(finishVideoExitFallbackRunnable, 250L)
        }
    }

    private fun captureTabThumbnail(tab: BrowserTab) {
        val wv = tab.webView ?: return
        if (tab.isHome || wv.width <= 0 || wv.height <= 0) return
        try {
            val targetW = 300
            val targetH = ((targetW.toFloat() / wv.width) * wv.height)
                .toInt()
                .coerceIn(180, 420)
            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.RGB_565)
            val canvas = Canvas(bmp)
            val scale = targetW.toFloat() / wv.width.toFloat()
            canvas.scale(scale, scale)
            canvas.translate(-wv.scrollX.toFloat(), -wv.scrollY.toFloat())
            wv.draw(canvas)
            tab.thumbnail = bmp
        } catch (_: Exception) {
        }
    }

    private fun openNewTab(
        url: String?,
        switchTo: Boolean,
        openAsWebPage: Boolean = !url.isNullOrBlank(),
        isIncognito: Boolean = activeTab()?.isIncognito == true && url == null && !openAsWebPage,
        parentTab: BrowserTab? = null,
        groupId: String? = null,
        inheritParentGroup: Boolean = true
    ): WebView {
        val wv = createTabWebView(
            isIncognito = isIncognito,
            isHome = !openAsWebPage,
            parentTab = parentTab,
            groupId = groupId,
            inheritParentGroup = inheritParentGroup
        )
        val createdTab = tabs.lastOrNull()
        binding.webContainer.addView(wv, 0)
        if (switchTo) {
            switchToTab(tabs.lastIndex)
        } else {
            wv.visibility = View.INVISIBLE
            wv.isClickable = false
            wv.isFocusable = false
            updateTabCount()
            if (createdTab?.groupId != null && createdTab.groupId == activeTab()?.groupId) {
                renderGroupTabStrip(scrollToTabId = createdTab.id)
            }
        }
        if (!url.isNullOrBlank() && createdTab != null) {
            loadInputOrUrl(url, createdTab)
        }
        if (createdTab?.groupId != null && createdTab.groupId == activeTab()?.groupId) {
            renderGroupTabStrip(scrollToTabId = createdTab.id)
        }
        schedulePersistTabs()
        return wv
    }

    private fun duplicateTab(index: Int) {
        if (index !in tabs.indices) return
        val sourceTab = tabs[index]
        val sourceWv = sourceTab.webView
        val sourceUrl = if (!sourceTab.isHome) {
            sourceWv?.url?.takeIf { it.isNotBlank() } ?: sourceTab.savedUrl
        } else {
            ""
        }
        val sourceTitle = if (!sourceTab.isHome) {
            sourceWv?.title?.takeIf { it.isNotBlank() } ?: sourceTab.savedTitle
        } else {
            ""
        }
        val validGroup = sourceTab.groupId?.let { gid -> tabGroups.firstOrNull { it.id == gid } }
        val clonedThumb = sourceTab.thumbnail
            ?.takeIf { !it.isRecycled }
            ?.let { bmp ->
                try {
                    bmp.copy(bmp.config ?: Bitmap.Config.ARGB_8888, false)
                } catch (_: Throwable) {
                    null
                }
            }

        val clonedFavicon = sourceTab.favicon
            ?.takeIf { !it.isRecycled }
            ?.let { bmp ->
                try {
                    val cfg = bmp.config
                    if (cfg != null && cfg != Bitmap.Config.HARDWARE) bmp.copy(cfg, false) else bmp
                } catch (_: Throwable) {
                    bmp
                }
            }

        val dupTab = BrowserTab(
            profileId = sourceTab.profileId,
            webView = null,
            isHome = sourceTab.isHome,
            isIncognito = sourceTab.isIncognito,
            parentTab = sourceTab,
            groupId = validGroup?.id,
            thumbnail = clonedThumb,
            favicon = clonedFavicon,
            faviconVersion = sourceTab.faviconVersion,
            currentHost = sourceTab.currentHost,
            savedUrl = sourceUrl,
            savedTitle = sourceTitle
        )

        val insertIndex = (index + 1).coerceIn(0, tabs.size)
        tabs.add(insertIndex, dupTab)
        if (insertIndex <= activeTabIndex) {
            activeTabIndex += 1
        }
        validGroup?.let { group ->
            if (dupTab.id !in group.tabIds) {
                val srcGroupPos = group.tabIds.indexOf(sourceTab.id)
                if (srcGroupPos >= 0) {
                    group.tabIds.add(srcGroupPos + 1, dupTab.id)
                } else {
                    group.tabIds.add(dupTab.id)
                }
            }
        }

        val dupWv = attachWebViewToTab(dupTab)
        dupWv.visibility = View.INVISIBLE
        dupWv.isClickable = false
        dupWv.isFocusable = false
        dupWv.isFocusableInTouchMode = false
        binding.webContainer.addView(dupWv, 0)

        if (!sourceTab.isHome) {
            val stateBundle = Bundle()
            val saved = sourceWv?.saveState(stateBundle)
            if (saved != null && !stateBundle.isEmpty) {
                dupWv.restoreState(stateBundle)
            } else if (sourceUrl.isNotBlank()) {
                dupWv.loadUrl(sourceUrl)
            }
        }

        updateTabCount()
        renderGroupTabStrip(scrollToTabId = dupTab.id)
        if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
            renderTabCards()
        }
        schedulePersistTabs()
    }

    private fun switchToTab(index: Int) {
        if (index !in tabs.indices) return
        // M30: a failed tab switch must never take the browser down (private-tab crash guard).
        try {
            switchToTabInternal(index)
        } catch (t: Throwable) {
            EvoApplication.reportCaught(this, "switch-to-tab", t)
        }
    }

    private fun switchToTabInternal(index: Int) {
        val targetTab = tabs[index]
        activeTab()?.let { prev ->
            if (prev !== targetTab) {
                // M30: remember the private tab being left so long-press can return to it.
                if (prev.isIncognito) {
                    lastActiveIncognitoTabId = prev.id
                }
                if (!prev.isHome && prev.webView != null) {
                    captureTabThumbnail(prev)
                    val bgAllowed = if (::mediaSettings.isInitialized) {
                        mediaSettings.isBackgroundPlaybackAllowedForHost(prev.currentHost)
                    } else {
                        prefs.backgroundAudioEnabled
                    }
                    if (!bgAllowed && prev !== customVideoOwnerTab) {
                        VideoJsBridge.pauseAll(prev.webView, caller = "BrowserActivity.switchToTab")
                    }
                }
            }
        }
        activeTabIndex = index
        if (::webSelectionBubbleController.isInitialized) {
            webSelectionBubbleController.onTabOrUiContextChanged()
        }
        exitOmniboxEditState(clearFocus = true)
        hideSavePasswordBanner()
        hideAutofillBar()
        val switchedTab = activeTab()
        if (switchedTab != null && !switchedTab.isIncognito) {
            lastActiveNormalTabId = switchedTab.id
        }
        isImmersiveBarExplicitlyExpanded = false
        val active = switchedTab ?: return
        val activeWv = ensureTabWebView(active)
        attachWebViewScrollAndTouchHandlers(activeWv, active)
        val shouldFs = reconcileFullscreenForActiveTab(animated = false)
        if (!shouldFs) {
            setBarHiddenByScroll(hidden = false, animate = false)
        }

        tabs.forEachIndexed { i, tab ->
            val wv = tab.webView ?: return@forEachIndexed
            val isActiveWeb = (i == activeTabIndex && !tab.isHome)
            wv.visibility = if (isActiveWeb) View.VISIBLE else View.INVISIBLE
            wv.isClickable = isActiveWeb
            wv.isFocusable = isActiveWeb
            wv.isFocusableInTouchMode = isActiveWeb
            if (isActiveWeb) {
                wv.bringToFront()
            }
        }
        syncWebViewRendererPriorities()

        if (active.isHome) {
            binding.browserHomeView.visibility = View.VISIBLE
            binding.browserHomeView.bringToFront()
            binding.browserProgress.visibility = View.GONE
            clearPillLoadingProgressImmediate()
            syncOmniboxDisplay("", focused = false, isPage = false)
            binding.etHomeUrl.setText("")
        } else {
            binding.browserHomeView.visibility = View.GONE
            if (active.isLoading && active.loadProgress in 1..99) {
                updatePillLoadingProgress(active.loadProgress)
            } else {
                clearPillLoadingProgressImmediate()
            }
            val displayUrl = activeWv.url?.takeIf { it.isNotBlank() } ?: active.savedUrl
            syncOmniboxDisplay(formatAddressDisplay(displayUrl, false), focused = false, isPage = true)
        }

        applyVisualTheme()
        evaluateAppModeForTab(active, if (active.isHome) null else (activeWv.url ?: active.savedUrl), isFirstStartOfLoad = false)
        renderHomeShortcuts()
        renderFrequentlyVisited()
        updateTabCount()
        updateNavButtons()
        updateShieldUi()
        schedulePersistTabs()
    }

    private fun showHomeOnActiveTab() {
        val tab = activeTab() ?: return
        resetScrollMorphSequence()
        hideSavePasswordBanner()
        hideAutofillBar()
        if (!tab.isHome) captureTabThumbnail(tab)
        tab.isHome = true
        syncBackdropVideoPlaybackPulse()
        reconcileFullscreenForActiveTab(animated = false)
        tab.isLoading = false
        tab.loadProgress = 0
        tab.favicon = null
        tab.faviconVersion++
        tab.savedUrl = ""
        tab.savedTitle = ""
        tab.pendingStateRestore = false
        tab.lastAppModeRule = null
        tab.webView?.let { wv ->
            wv.stopLoading()
            wv.visibility = View.INVISIBLE
            wv.isClickable = false
            wv.isFocusable = false
        }
        binding.browserHomeView.visibility = View.VISIBLE
        binding.browserHomeView.bringToFront()
        binding.browserProgress.visibility = View.GONE
        clearPillLoadingProgressImmediate()
        syncOmniboxDisplay("", focused = false, isPage = false)
        binding.etHomeUrl.setText("")
        hideKeyboard()
        evaluateAppModeForTab(tab, null, isFirstStartOfLoad = false)
        toolbarContrastController.onTabSwitched(
            tabId = tab.id,
            webView = tab.webView,
            isHome = true,
            isLightMode = !isDarkUi(),
            isGlassSurface = EvoThemeTokens.isLiquidGlassSearchBar(prefs) &&
                !tab.isIncognito
        )
        updateOmniboxSecurityIcon()
        updateBarVisibilityForActiveTab()
        applyGlassBarSurfaceForActiveTab()
        updateNavButtons()
        updateShieldUi()
        renderFrequentlyVisited()
        schedulePersistTabs()
    }

    private fun leaveHomeOnTab(tab: BrowserTab) {
        val wasHome = tab.isHome
        tab.isHome = false
        if (wasHome) {
            tab.favicon = null
            tab.faviconVersion++
        }
        val wv = ensureTabWebView(tab)
        if (tab == activeTab()) {
            binding.browserHomeView.visibility = View.GONE
            wv.visibility = View.VISIBLE
            wv.isClickable = true
            wv.isFocusable = true
            wv.isFocusableInTouchMode = true
            wv.bringToFront()
            reconcileFullscreenForActiveTab(animated = false)
            evaluateAppModeForTab(tab, wv.url ?: tab.savedUrl, isFirstStartOfLoad = false)
        }
        updateOmniboxSecurityIcon()
        updateBarVisibilityForActiveTab()
        applyGlassBarSurfaceForActiveTab()
        updateNavButtons()
        if (tab.groupId != null && tab.groupId == activeTab()?.groupId) {
            updateGroupTabChipState(tab)
        }
        schedulePersistTabs()
    }

    private fun disposeTabResources(tab: BrowserTab) {
        MediaPlaybackCoordinator.onTabClosed(this, tab.id)
        if (tab == customVideoOwnerTab && customVideoView != null) {
            exitFullscreenVideo()
        }
        tab.thumbnail = null
        tab.favicon = null
        val wv = tab.webView
        tab.webView = null
        if (wv != null) {
            VideoJsBridge.detachFromWebView(wv)
            wv.webChromeClient = null
            wv.webViewClient = WebViewClient()
            wv.setDownloadListener(null)
            wv.setOnTouchListener(null)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                wv.setOnScrollChangeListener(null)
            }
            wv.stopLoading()
            wv.onPause()
            binding.webContainer.removeView(wv)
            if (tab.isIncognito) {
                wv.clearHistory()
                wv.clearFormData()
                wv.clearCache(true)
            }
            mainHandler.post {
                runCatching { wv.loadUrl("about:blank") }
                runCatching { wv.removeAllViews() }
                runCatching { wv.destroy() }
            }
        }
    }

    private fun updateGroupTabStripPosition(verticalMaxHeightPx: Int = 0) {
        val lp = binding.groupTabStripBar.layoutParams as? FrameLayout.LayoutParams ?: return
        val density = resources.displayMetrics.density
        val placement = prefs.tabBarPlacement
        val layoutMode = effectiveToolbarLayoutMode()
        val barH = visibleToolbarHeightPx(layoutMode)
        val gap = (8 * density).toInt()

        if (placement == PrefsManager.TabBarPlacement.LEFT_VERTICAL ||
            placement == PrefsManager.TabBarPlacement.RIGHT_VERTICAL
        ) {
            val isLeft = placement == PrefsManager.TabBarPlacement.LEFT_VERTICAL
            val railW = (48 * density).toInt()
            val sideEdgeMargin = if (isLeft) {
                maxOf(lastInsetLeftPx, (8 * density).toInt()) + (4 * density).toInt()
            } else {
                maxOf(lastInsetRightPx, (8 * density).toInt()) + (4 * density).toInt()
            }
            val desiredGravity = (if (isLeft) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
            val desiredMarginStart = if (isLeft) sideEdgeMargin else 0
            val desiredMarginEnd = if (isLeft) 0 else sideEdgeMargin
            val desiredHeight = when {
                verticalMaxHeightPx > 0 -> verticalMaxHeightPx
                lp.width == railW && lp.height > 0 -> lp.height
                else -> ViewGroup.LayoutParams.WRAP_CONTENT
            }
            if (lp.gravity != desiredGravity ||
                lp.width != railW ||
                lp.height != desiredHeight ||
                lp.marginStart != desiredMarginStart ||
                lp.marginEnd != desiredMarginEnd ||
                lp.topMargin != 0 ||
                lp.bottomMargin != 0
            ) {
                lp.gravity = desiredGravity
                lp.width = railW
                lp.height = desiredHeight
                lp.marginStart = desiredMarginStart
                lp.marginEnd = desiredMarginEnd
                lp.topMargin = 0
                lp.bottomMargin = 0
                binding.groupTabStripBar.layoutParams = lp
            }
            return
        }

        val horizontalH = (42 * density).toInt()
        val sideMarginH = maxOf(lastInsetLeftPx, lastInsetRightPx) + (16 * density).roundToInt()
        val effectiveBarH = if (isBarHiddenByScroll && prefs.scrollToolbarMode == PrefsManager.ScrollToolbarMode.MINIMIZE) {
            if (layoutMode == PrefsManager.BrowserBarLayout.BOTTOM) {
                barH
            } else {
                AddressBarMorphController.minimalHeightPx(density)
            }
        } else {
            barH
        }
        val isToolbarActuallyVisible = binding.evoToolbarContainer.visibility == View.VISIBLE &&
            !(isBarHiddenByScroll && prefs.scrollToolbarMode == PrefsManager.ScrollToolbarMode.HIDE)
        if (placement == PrefsManager.TabBarPlacement.TOP_HORIZONTAL) {
            val desiredTop = if (layoutMode == PrefsManager.BrowserBarLayout.TOP && isToolbarActuallyVisible) {
                lastInsetTopPx + barVerticalGapPx(layoutMode) + effectiveBarH + gap
            } else {
                lastInsetTopPx + (10 * density).toInt()
            }
            if (lp.gravity != (Gravity.TOP or Gravity.CENTER_HORIZONTAL) ||
                lp.width != ViewGroup.LayoutParams.WRAP_CONTENT ||
                lp.height != horizontalH ||
                lp.topMargin != desiredTop ||
                lp.bottomMargin != 0 ||
                lp.marginStart != sideMarginH ||
                lp.marginEnd != sideMarginH
            ) {
                lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                lp.height = horizontalH
                lp.marginStart = sideMarginH
                lp.marginEnd = sideMarginH
                lp.topMargin = desiredTop
                lp.bottomMargin = 0
                binding.groupTabStripBar.layoutParams = lp
            }
        } else {
            val desiredBottom = if (layoutMode != PrefsManager.BrowserBarLayout.TOP && isToolbarActuallyVisible) {
                bottomToolbarGapPx() + effectiveBarH + gap
            } else {
                lastSystemBottomPx + (12 * density).toInt()
            }
            if (lp.gravity != (Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL) ||
                lp.width != ViewGroup.LayoutParams.WRAP_CONTENT ||
                lp.height != horizontalH ||
                lp.bottomMargin != desiredBottom ||
                lp.topMargin != 0 ||
                lp.marginStart != sideMarginH ||
                lp.marginEnd != sideMarginH
            ) {
                lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                lp.height = horizontalH
                lp.marginStart = sideMarginH
                lp.marginEnd = sideMarginH
                lp.topMargin = 0
                lp.bottomMargin = desiredBottom
                binding.groupTabStripBar.layoutParams = lp
            }
        }
    }

    private fun bindGroupTabChipFavicon(
        iv: ImageView,
        tab: BrowserTab,
        dark: Boolean,
        secondaryText: Int
    ) {
        val urlStr = tab.webView?.url ?: tab.savedUrl
        val liveFav = if (!tab.isHome) tab.favicon?.takeIf { !it.isRecycled } else null
        val webFav = if (!tab.isHome) tab.webView?.favicon?.takeIf { !it.isRecycled } else null
        val cached = if (!tab.isHome && liveFav == null && webFav == null && urlStr.isNotBlank()) {
            loadCachedFavicon(urlStr)?.takeIf { !it.isRecycled }
        } else {
            null
        }
        val restoreWebFaviconBounds: () -> Unit = {
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.clipToOutline = true
            iv.setPadding(0, 0, 0, 0)
            val stdSize = (18 * iv.resources.displayMetrics.density).toInt()
            val lp = iv.layoutParams
            if (lp != null && (lp.width != stdSize || lp.height != stdSize)) {
                lp.width = stdSize
                lp.height = stdSize
                iv.layoutParams = lp
            }
        }
        when {
            tab.isIncognito -> {
                restoreWebFaviconBounds()
                iv.setImageResource(R.drawable.ic_incognito)
                iv.imageTintList = ColorStateList.valueOf(privateAccentColor(dark))
            }
            tab.isHome -> {
                iv.scaleType = ImageView.ScaleType.FIT_CENTER
                iv.clipToOutline = false
                iv.setPadding(0, 0, 0, 0)
                (iv.parent as? FrameLayout)?.let { chipParent ->
                    val targetSize = (chipParent.layoutParams?.width ?: 0).takeIf { it > 0 }
                        ?.let { (it * 0.76f).roundToInt() }
                        ?: (24 * iv.resources.displayMetrics.density).toInt()
                    val lp = iv.layoutParams
                    if (lp != null && (lp.width != targetSize || lp.height != targetSize)) {
                        lp.width = targetSize
                        lp.height = targetSize
                        iv.layoutParams = lp
                    }
                }
                iv.setImageResource(R.drawable.ic_brand_square)
                iv.imageTintList = null
            }
            liveFav != null -> {
                restoreWebFaviconBounds()
                iv.setImageBitmap(liveFav)
                iv.imageTintList = null
            }
            webFav != null -> {
                restoreWebFaviconBounds()
                iv.setImageBitmap(webFav)
                iv.imageTintList = null
            }
            cached != null -> {
                restoreWebFaviconBounds()
                iv.setImageBitmap(cached)
                iv.imageTintList = null
            }
            else -> {
                restoreWebFaviconBounds()
                iv.setImageResource(R.drawable.ic_globe)
                iv.imageTintList = ColorStateList.valueOf(secondaryText)
            }
        }
    }

    private fun persistTabFaviconAsync(tab: BrowserTab, rawUrl: String?, icon: Bitmap) {
        if (tab.isIncognito || rawUrl.isNullOrBlank() || icon.isRecycled) return
        val host = try {
            Uri.parse(rawUrl).host?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } ?: return
        val copyForIo = try {
            val cfg = icon.config
            if (cfg != null && cfg != Bitmap.Config.HARDWARE) {
                icon.copy(cfg, false)
            } else {
                Bitmap.createBitmap(icon.width.coerceAtLeast(1), icon.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888).also { dst ->
                    android.graphics.Canvas(dst).drawBitmap(icon, 0f, 0f, null)
                }
            }
        } catch (_: Throwable) {
            null
        } ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val file = faviconFileForHost(host)
                FileOutputStream(file).use { out ->
                    copyForIo.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
            } catch (_: Exception) {
            } finally {
                copyForIo.recycle()
            }
        }
    }

    private fun publishGroupTabStripSnapshot(
        groupId: String?,
        activeTabId: String?,
        orderedTabs: List<BrowserTab>,
        pendingScrollToTabId: String? = null
    ) {
        val nextGen = ++groupTabsRenderGeneration
        lastAppliedGroupStripGeneration = nextGen
        val items = orderedTabs.map { tab ->
            GroupTabStripItemSnapshot(
                tabId = tab.id,
                isActive = tab.id == activeTabId,
                isHome = tab.isHome,
                isIncognito = tab.isIncognito,
                isLoading = tab.isLoading,
                loadProgress = tab.loadProgress,
                url = tab.webView?.url ?: tab.savedUrl,
                faviconVersion = tab.faviconVersion
            )
        }.toList()
        groupTabsStateFlow.value = GroupTabStripSnapshot(
            groupId = groupId,
            activeTabId = activeTabId,
            items = items,
            pendingScrollToTabId = pendingScrollToTabId,
            generation = nextGen
        )
    }

    private fun updateGroupTabChipFavicon(tab: BrowserTab) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread { updateGroupTabChipFavicon(tab) }
            return
        }
        if (isFinishing || isDestroyed) return
        val active = activeTab()
        val pair = groupTabChipViewsById[tab.id]
        if (pair != null &&
            binding.groupTabStripBar.visibility == View.VISIBLE &&
            active?.groupId != null &&
            tab.groupId == active.groupId &&
            !isTabBarDragging &&
            !isTabChipDragging &&
            !isTabChipDragSettling
        ) {
            val dark = isDarkUi()
            val secondaryText = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
            val (chip, ivFavicon) = pair
            chip.contentDescription = tabDisplayTitle(tab)
            bindGroupTabChipFavicon(ivFavicon, tab, dark, secondaryText)
            val group = tabGroups.firstOrNull { it.id == active.groupId }
            if (group != null) {
                val ordered = orderedTabsForGroup(group)
                publishGroupTabStripSnapshot(group.id, active.id, ordered)
            }
            return
        }
        renderGroupTabStrip()
    }

    private fun updateGroupTabChipState(tab: BrowserTab) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread { updateGroupTabChipState(tab) }
            return
        }
        if (isFinishing || isDestroyed) return
        val active = activeTab()
        val pair = groupTabChipViewsById[tab.id]
        if (pair != null &&
            binding.groupTabStripBar.visibility == View.VISIBLE &&
            active?.groupId != null &&
            tab.groupId == active.groupId &&
            !isTabBarDragging &&
            !isTabChipDragging &&
            !isTabChipDragSettling
        ) {
            val dark = isDarkUi()
            val secondaryText = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
            val group = tabGroups.firstOrNull { it.id == active.groupId } ?: return
            val (chip, ivFavicon) = pair
            chip.configureChip(
                active = tab.id == active.id,
                dark = dark,
                accent = group.color,
                style = prefs.tabBarProgressStyle,
                loading = tab.isLoading,
                progress = tab.loadProgress
            )
            chip.contentDescription = tabDisplayTitle(tab)
            bindGroupTabChipFavicon(ivFavicon, tab, dark, secondaryText)
            publishGroupTabStripSnapshot(group.id, active.id, orderedTabsForGroup(group))
            return
        }
        renderGroupTabStrip()
    }

    private fun orderedTabsForGroup(group: TabGroup): List<BrowserTab> {
        val seen = HashSet<String>()
        val result = ArrayList<BrowserTab>(group.tabIds.size)
        for (tid in group.tabIds) {
            val t = tabs.firstOrNull { it.id == tid && it.groupId == group.id }
            if (t != null && seen.add(tid)) {
                result.add(t)
            }
        }
        for (t in tabs) {
            if (t.groupId == group.id && seen.add(t.id)) {
                result.add(t)
            }
        }
        return result
    }

    private fun scrollGroupStripToTab(
        row: LinearLayout,
        targetChip: View,
        revealTrailingAddChip: Boolean,
        isVertical: Boolean
    ) {
        val scrollAction = Runnable {
            if (isFinishing || isDestroyed || !targetChip.isAttachedToWindow) return@Runnable
            if (isVertical) {
                val sv = binding.groupTabStripVerticalScroll
                val scrollH = sv.height
                val rowH = row.height
                if (scrollH > 0 && rowH > scrollH) {
                    val targetY = if (revealTrailingAddChip) {
                        (rowH - scrollH).coerceAtLeast(0)
                    } else {
                        (targetChip.top + targetChip.height / 2 - scrollH / 2).coerceAtLeast(0)
                    }
                    sv.smoothScrollTo(0, targetY)
                }
            } else {
                val hsv = binding.groupTabStripScroll
                val scrollW = hsv.width
                val rowW = row.width
                if (scrollW > 0 && rowW > scrollW) {
                    val targetX = if (revealTrailingAddChip) {
                        (rowW - scrollW).coerceAtLeast(0)
                    } else {
                        (targetChip.left + targetChip.width / 2 - scrollW / 2).coerceAtLeast(0)
                    }
                    hsv.smoothScrollTo(targetX, 0)
                }
            }
        }

        val viewport = if (isVertical) binding.groupTabStripVerticalScroll else binding.groupTabStripScroll
        pendingGroupStripGlobalLayoutListener?.let { prevListener ->
            if (row.viewTreeObserver.isAlive) {
                row.viewTreeObserver.removeOnGlobalLayoutListener(prevListener)
            }
            pendingGroupStripGlobalLayoutListener = null
        }
        if (row.isLayoutRequested || viewport.height == 0 || viewport.width == 0 || row.childCount == 0) {
            val listener = object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    if (pendingGroupStripGlobalLayoutListener === this) {
                        pendingGroupStripGlobalLayoutListener = null
                    }
                    if (row.viewTreeObserver.isAlive) {
                        row.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    }
                    viewport.post(scrollAction)
                }
            }
            pendingGroupStripGlobalLayoutListener = listener
            row.viewTreeObserver.addOnGlobalLayoutListener(listener)
        } else {
            viewport.post(scrollAction)
        }
    }

    private fun clearGroupTabStripRows() {
        for (i in 0 until binding.groupTabStripRow.childCount) {
            binding.groupTabStripRow.getChildAt(i)?.animate()?.cancel()
        }
        for (i in 0 until binding.groupTabStripVerticalRow.childCount) {
            binding.groupTabStripVerticalRow.getChildAt(i)?.animate()?.cancel()
        }
        binding.groupTabStripRow.removeAllViews()
        binding.groupTabStripVerticalRow.removeAllViews()
    }

    private fun renderGroupTabStrip(
        scrollToTabId: String? = null,
        fromStateCollector: Boolean = false
    ) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread { renderGroupTabStrip(scrollToTabId, fromStateCollector) }
            return
        }
        if (isFinishing || isDestroyed) return
        if (isTabBarDragging || isTabChipDragging || isTabChipDragSettling) return
        val active = activeTab()
        val groupId = active?.groupId
        val group = groupId?.let { gid -> tabGroups.firstOrNull { it.id == gid } }
        val placement = prefs.tabBarPlacement
        val isVertical = placement == PrefsManager.TabBarPlacement.LEFT_VERTICAL ||
            placement == PrefsManager.TabBarPlacement.RIGHT_VERTICAL
        val layoutMode = effectiveToolbarLayoutMode()
        val shouldHide = active == null ||
            group == null ||
            isFullscreenVideoActive() ||
            shouldHideBarForIme() ||
            binding.tabSwitcherOverlay.visibility == View.VISIBLE ||
            binding.bottomSheetMenuOverlay.visibility == View.VISIBLE ||
            binding.shieldsOverlay.visibility == View.VISIBLE ||
            binding.managerOverlay.visibility == View.VISIBLE

        if (shouldHide || group == null) {
            val wasVisible = binding.groupTabStripBar.visibility == View.VISIBLE
            if (binding.groupTabStripBar.visibility != View.GONE) {
                binding.groupTabStripBar.visibility = View.GONE
            }
            if (binding.tabBarDockHandle.visibility != View.GONE) {
                binding.tabBarDockHandle.animate().cancel()
                binding.tabBarDockHandle.visibility = View.GONE
            }
            clearGroupTabStripRows()
            if (wasVisible) {
                applyHomeContentPadding()
            }
            groupTabChipViewsById.clear()
            activeGroupChipView = null
            lastGroupStripActiveTabId = null
            lastGroupStripTabIds = emptyList()
            if (!fromStateCollector) {
                publishGroupTabStripSnapshot(null, null, emptyList())
            }
            updateUndoCloseBannerPosition()
            return
        }

        val orderedGroupTabs = orderedTabsForGroup(group)

        if (orderedGroupTabs.isEmpty()) {
            binding.groupTabStripBar.visibility = View.GONE
            if (binding.tabBarDockHandle.visibility != View.GONE) {
                binding.tabBarDockHandle.animate().cancel()
                binding.tabBarDockHandle.visibility = View.GONE
            }
            clearGroupTabStripRows()
            groupTabChipViewsById.clear()
            activeGroupChipView = null
            lastGroupStripActiveTabId = null
            lastGroupStripTabIds = emptyList()
            if (!fromStateCollector) {
                publishGroupTabStripSnapshot(group.id, active.id, emptyList())
            }
            updateUndoCloseBannerPosition()
            return
        }

        if (prefs.isTabBarDocked && !isTabBarRestoringFromDock) {
            tabBarDockController.syncPersistedDocked(true)
            val wasVisible = binding.groupTabStripBar.visibility == View.VISIBLE
            if (!isTabBarCollapsingToDock && binding.groupTabStripBar.visibility != View.GONE) {
                binding.groupTabStripBar.visibility = View.GONE
            }
            if (wasVisible) {
                applyHomeContentPadding()
            }
            updateTabBarDockHandlePosition(prefs.tabBarDockEdge)
            if (binding.tabBarDockHandle.visibility != View.VISIBLE) {
                binding.tabBarDockHandle.visibility = View.VISIBLE
            }
            activeGroupChipView = null
            lastGroupStripActiveTabId = active.id
            lastGroupStripTabIds = orderedGroupTabs.map { it.id }
            if (!fromStateCollector) {
                publishGroupTabStripSnapshot(group.id, active.id, orderedGroupTabs)
            }
            updateUndoCloseBannerPosition()
            return
        }
        if (binding.tabBarDockHandle.visibility != View.GONE && !isTabBarRestoringFromDock) {
            binding.tabBarDockHandle.visibility = View.GONE
        }

        val dark = isDarkUi()
        val density = resources.displayMetrics.density
        val accent = group.color
        val primaryText = if (dark) Color.WHITE else Color.parseColor("#111114")
        val secondaryText = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#55555E")
        val cornerDp = if (isVertical) 24f else 21f
        val useBlurTabBar = !prefs.liteModeEnabled && prefs.tabBarStyle.isBlurLike()
        val useLiquidTabBar = EvoThemeTokens.isLiquidGlassTabBar(prefs)
        val progressStyle = prefs.tabBarProgressStyle
        val opaqueTabBarColor = opaqueSurfaceColorForTheme(dark, active.isIncognito)
        val accentTint = if (!active.isIncognito && prefs.glassTintMode == PrefsManager.GlassTintMode.ACCENT) {
            activeAccentColor()
        } else {
            null
        }

        if (useLiquidTabBar) {
            val tabBarStyle = if (useBlurTabBar) {
                prefs.tabBarStyle
            } else {
                PrefsManager.SurfaceStyle.OPAQUE
            }
            binding.groupTabStripBar.background = null
            applyLiquidGlassFrostedSurface(
                view = binding.groupTabStripBar,
                backdropSource = binding.browserBackdropSource,
                style = tabBarStyle,
                isDark = dark,
                isIncognito = active.isIncognito,
                opaqueSurfaceColor = opaqueTabBarColor,
                blurRadiusDp = 9.5f,
                topCornerRadiusDp = cornerDp,
                bottomCornerRadiusDp = cornerDp,
                borderMode = FrostedBackdropView.BorderMode.ALL,
                accentTintColor = accentTint,
                forceLiquidGlass = true
            )
            EvoGlassHelper.applySoftShadow(binding.groupTabStripBar, if (dark) 6f else 0f, isDark = dark)
        } else {
            binding.groupTabStripBar.background = null
            EvoGlassHelper.applyFrostedBackdropSurface(
                view = binding.groupTabStripBar,
                backdropSource = binding.browserBackdropSource,
                style = PrefsManager.SurfaceStyle.OPAQUE,
                isDark = dark,
                isIncognito = active.isIncognito,
                opaqueSurfaceColor = opaqueTabBarColor,
                blurRadiusDp = 22f,
                topCornerRadiusDp = cornerDp,
                bottomCornerRadiusDp = cornerDp,
                borderMode = FrostedBackdropView.BorderMode.ALL,
                accentTintColor = accentTint
            )
            EvoGlassHelper.applySoftShadow(binding.groupTabStripBar, 0f, isDark = dark)
        }
        binding.browserFrameWrapper.configureGroupTabBarGlow(
            enabled = !dark && prefs.opaqueRimGlowEnabled,
            cornerDp = cornerDp
        )

        binding.groupTabStripScroll.visibility = if (isVertical) View.GONE else View.VISIBLE
        binding.groupTabStripVerticalScroll.visibility = if (isVertical) View.VISIBLE else View.GONE
        val row = if (isVertical) binding.groupTabStripVerticalRow else binding.groupTabStripRow
        clearGroupTabStripRows()
        groupTabChipViewsById.clear()

        val prevTabIds = lastGroupStripTabIds
        val currentTabIds = orderedGroupTabs.map { it.id }
        val newlyInsertedTabId = currentTabIds.lastOrNull { it !in prevTabIds }
        val chipScale = prefs.tabBarChipScalePercent / 100f
        val chipSize = ((if (isVertical) 34f else 30f) * density * chipScale).toInt().coerceAtLeast(1)
        val faviconSize = (18f * density * chipScale).toInt().coerceAtLeast(1)
        val chipGap = (3 * density).toInt()
        var activeChipView: GroupTabChipView? = null

        orderedGroupTabs.forEach { tab ->
            val isActiveChip = tab.id == active.id
            val chip = GroupTabChipView(this).apply {
                layoutParams = LinearLayout.LayoutParams(chipSize, chipSize).apply {
                    if (isVertical) {
                        topMargin = chipGap
                        bottomMargin = chipGap
                    } else {
                        marginStart = chipGap
                        marginEnd = chipGap
                    }
                }
                configureChip(
                    active = isActiveChip,
                    dark = dark,
                    accent = accent,
                    style = progressStyle,
                    loading = tab.isLoading,
                    progress = tab.loadProgress
                )
                isClickable = true
                isFocusable = true
                isLongClickable = true
                contentDescription = tabDisplayTitle(tab)
                setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        tabChipDownRawX = event.rawX
                        tabChipDownRawY = event.rawY
                    }
                    false
                }
                setOnClickListener {
                    try {
                        if (!isTabChipDragging && !isTabChipDragSettling && !isTabBarDragging) {
                            dismissGroupChipTrashPopup()
                            val targetTabId = tab.id
                            mainHandler.post {
                                if (isFinishing || isDestroyed || isTabChipDragging || isTabChipDragSettling || isTabBarDragging) {
                                    return@post
                                }
                                val liveIdx = tabs.indexOfFirst { it.id == targetTabId }
                                if (liveIdx >= 0 && liveIdx != activeTabIndex) {
                                    switchToTab(liveIdx)
                                }
                            }
                        }
                    } catch (t: Throwable) {
                        EvoApplication.reportCaught(this@BrowserActivity, "group-chip-click", t)
                    }
                }
                setOnLongClickListener { view ->
                    try {
                        if (isTabBarDragging || isTabChipDragging || isTabChipDragSettling || isAddressBarDragging || tab.id in closingTabIds) {
                            return@setOnLongClickListener false
                        }
                        val chipView = view as? GroupTabChipView ?: return@setOnLongClickListener false
                        if (!chipView.isAttachedToWindow || binding.groupTabStripBar.visibility != View.VISIBLE) {
                            return@setOnLongClickListener false
                        }
                        chipView.parent?.requestDisallowInterceptTouchEvent(true)
                        startTabChipDrag(
                            anchorChip = chipView,
                            tab = tab,
                            group = group,
                            orderedGroupTabs = orderedGroupTabs,
                            row = row,
                            isVertical = isVertical
                        )
                    } catch (t: Throwable) {
                        EvoApplication.reportCaught(this@BrowserActivity, "group-chip-longpress", t)
                    }
                    true
                }
            }

            val ivFavicon = ImageView(this).apply {
                layoutParams = FrameLayout.LayoutParams(faviconSize, faviconSize, Gravity.CENTER)
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        if (view.width > 0 && view.height > 0) {
                            outline.setOval(0, 0, view.width, view.height)
                        }
                    }
                }
            }
            chip.addView(ivFavicon)
            bindGroupTabChipFavicon(ivFavicon, tab, dark, secondaryText)
            row.addView(chip)
            groupTabChipViewsById[tab.id] = chip to ivFavicon
            if (tab.id == newlyInsertedTabId && prevTabIds.isNotEmpty()) {
                chip.scaleX = 0.78f
                chip.scaleY = 0.78f
                chip.alpha = 0f
                chip.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(140L)
                    .start()
            }
            if (isActiveChip) {
                activeChipView = chip
            }
        }

        // Trailing "+" chip to open a new tab directly inside this group, or long-press to drag-reposition
        val addChip = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(chipSize, chipSize).apply {
                if (isVertical) {
                    topMargin = (4 * density).toInt()
                    bottomMargin = chipGap
                } else {
                    marginStart = (4 * density).toInt()
                    marginEnd = chipGap
                }
            }
            val addFrost = EvoThemeTokens.blurFrostScale(prefs.evoBlurTransparency)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(if (dark) Color.argb((46 * addFrost).toInt(), 255, 255, 255) else Color.argb((32 * addFrost).toInt(), 0, 0, 0))
                setStroke((0.5f * density).toInt().coerceAtLeast(1), Color.parseColor("#25FFFFFF"))
            }
            isClickable = true
            isFocusable = true
            isLongClickable = true
            contentDescription = "New tab in group"
            setOnClickListener { btn ->
                if (!isTabBarDragging && !isTabChipDragging && !isTabChipDragSettling) {
                    btn.isEnabled = false
                    val isIncognitoGroup = active.isIncognito
                    val targetGroupId = group.id
                    mainHandler.post {
                        if (!isFinishing && !isDestroyed && !isTabBarDragging && !isTabChipDragging && !isTabChipDragSettling) {
                            openNewTab(
                                url = null,
                                switchTo = true,
                                isIncognito = isIncognitoGroup,
                                groupId = targetGroupId
                            )
                        }
                    }
                }
            }
            setOnLongClickListener { view ->
                if (isTabBarDragging || isTabChipDragging || isTabChipDragSettling || isAddressBarDragging) {
                    return@setOnLongClickListener false
                }
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                view.parent?.requestDisallowInterceptTouchEvent(true)
                startTabBarDragReposition(view, active.isIncognito, group.color)
                true
            }
            setOnTouchListener { view, event ->
                tabBarLastTouchRawX = event.rawX
                tabBarLastTouchRawY = event.rawY
                if (!isTabBarDragging) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                        updateTabBarDragPosition(event.rawX, event.rawY)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        finishTabBarDragReposition(view, commit = true, rawX = event.rawX, rawY = event.rawY)
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        finishTabBarDragReposition(view, commit = false, rawX = event.rawX, rawY = event.rawY)
                        true
                    }
                    else -> false
                }
            }
        }
        val plusIcon = ImageView(this).apply {
            val iconSz = (16 * density).toInt()
            layoutParams = FrameLayout.LayoutParams(iconSz, iconSz, Gravity.CENTER)
            setImageResource(R.drawable.ic_plus)
            imageTintList = ColorStateList.valueOf(primaryText)
        }
        addChip.addView(plusIcon)
        row.addView(addChip)

        var verticalRailHeightPx = 0
        if (isVertical) {
            val screenH = resources.displayMetrics.heightPixels
            val topReserve = lastInsetTopPx + (72 * density).toInt()
            val bottomReserve = lastSystemBottomPx + (92 * density).toInt()
            val maxRailH = (screenH - topReserve - bottomReserve).coerceAtLeast((140 * density).toInt())
            val chipCount = orderedGroupTabs.size + 1
            val contentH = (12 * density).toInt() + chipCount * (chipSize + chipGap * 2) + (4 * density).toInt()
            verticalRailHeightPx = contentH.coerceAtMost(maxRailH)
        }

        updateGroupTabStripPosition(verticalRailHeightPx)
        val wasGone = binding.groupTabStripBar.visibility != View.VISIBLE
        if (wasGone) {
            binding.groupTabStripBar.visibility = View.VISIBLE
        }
        if (wasGone || isVertical) {
            applyHomeContentPadding()
        }
        row.requestLayout()
        updateUndoCloseBannerPosition()

        activeGroupChipView = activeChipView
        val activeChanged = lastGroupStripActiveTabId != active.id
        lastGroupStripActiveTabId = active.id
        lastGroupStripTabIds = currentTabIds

        if (!fromStateCollector) {
            publishGroupTabStripSnapshot(
                groupId = group.id,
                activeTabId = active.id,
                orderedTabs = orderedGroupTabs,
                pendingScrollToTabId = scrollToTabId ?: newlyInsertedTabId
            )
        }

        val targetIdToScroll = scrollToTabId ?: newlyInsertedTabId ?: if (activeChanged) active.id else null
        if (targetIdToScroll != null) {
            val targetChip = groupTabChipViewsById[targetIdToScroll]?.first
            if (targetChip != null) {
                val isLastChipInGroup = targetIdToScroll == currentTabIds.lastOrNull() &&
                    (scrollToTabId != null || newlyInsertedTabId != null)
                scrollGroupStripToTab(
                    row = row,
                    targetChip = targetChip,
                    revealTrailingAddChip = isLastChipInGroup,
                    isVertical = isVertical
                )
            }
        }
    }

    /**
     * M8 touch-target spec: address-bar controls (capsule, omnibox, nav row,
     * compact tabs/menu) get >= 48x48dp touch zones via [ExpandingTouchDelegate]
     * without changing their visual layout. Real-bound taps keep normal
     * dispatch, so existing behaviour is untouched.
     */
    private fun installAddressBarTouchTargets() {
        val minPx = (48 * resources.displayMetrics.density + 0.5f).toInt()
        val content = findViewById<ViewGroup>(android.R.id.content) ?: return
        val ids = intArrayOf(
            R.id.btnCapsuleTabs,
            R.id.btnCapsuleShare,
            R.id.btnUnifiedShield,
            R.id.btnCapsuleReload,
            R.id.btnCapsuleMenu,
            R.id.btnOmniboxPaste,
            R.id.btnOmniboxShare,
            R.id.btnBrowserReload,
            R.id.btnNavBarTabs,
            R.id.btnNavBarForward,
            R.id.btnNavBarHome,
            R.id.btnNavBarMenu,
            R.id.btnCompactTabs,
            R.id.btnBrowserMenu,
        )
        val zones = mutableListOf<ExpandingTouchDelegate.Zone>()
        for (id in ids) {
            val view = findViewById<View>(id)
            if (view != null) {
                zones.add(ExpandingTouchDelegate.Zone(view, minPx))
            }
        }
        if (zones.isEmpty()) return
        val delegate = ExpandingTouchDelegate(content, zones)
        val refresh: () -> Unit = {
            for (zone in zones) {
                zone.refresh(content)
            }
            content.touchDelegate = delegate
        }
        content.viewTreeObserver.addOnGlobalLayoutListener { refresh() }
        refresh()
    }

    private fun setupTabBarDockControls() {
        binding.tabBarDockHandle.setOnClickListener {
            try {
                restoreTabBarFromDockHandle()
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this@BrowserActivity, "tabbar-dock-handle", t)
            }
        }
        val stripGestureDetector = tabBarDockController.createLongPressDetector(this) { ev ->
            if (isTabBarDragging || isTabChipDragging || prefs.isTabBarDocked) return@createLongPressDetector
            val active = activeTab() ?: return@createLongPressDetector
            val groupId = active.groupId ?: return@createLongPressDetector
            val group = tabGroups.firstOrNull { it.id == groupId } ?: return@createLongPressDetector
            tabBarLastTouchRawX = ev.rawX
            tabBarLastTouchRawY = ev.rawY
            binding.groupTabStripBar.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            startTabBarDragReposition(binding.groupTabStripBar, active.isIncognito, group.color)
        }
        val stripTouchListener = View.OnTouchListener { view, event ->
            tabBarLastTouchRawX = event.rawX
            tabBarLastTouchRawY = event.rawY
            if (isTabBarDragging) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> updateTabBarDragPosition(event.rawX, event.rawY)
                    MotionEvent.ACTION_UP -> finishTabBarDragReposition(view, commit = true, rawX = event.rawX, rawY = event.rawY)
                    MotionEvent.ACTION_CANCEL -> finishTabBarDragReposition(view, commit = false, rawX = event.rawX, rawY = event.rawY)
                }
                return@OnTouchListener true
            }
            stripGestureDetector.onTouchEvent(event)
            false
        }
        binding.groupTabStripBar.setOnTouchListener(stripTouchListener)
        binding.groupTabStripScroll.setOnTouchListener(stripTouchListener)
        binding.groupTabStripVerticalScroll.setOnTouchListener(stripTouchListener)
    }

    private fun updateTabBarDockHandlePosition(edge: PrefsManager.TabBarPlacement) {
        val density = resources.displayMetrics.density
        val layoutMode = effectiveToolbarLayoutMode()
        val barH = visibleToolbarHeightPx(layoutMode)
        val barVisible = binding.evoToolbarContainer.visibility == View.VISIBLE && !isBarHiddenByScroll
        val inlineOnHomepage = isHomepageTabBarInline(edge)
        val topMarginPx = if (layoutMode == PrefsManager.BrowserBarLayout.TOP && barVisible && !inlineOnHomepage) {
            lastInsetTopPx + barVerticalGapPx(layoutMode) + barH + (2 * density).roundToInt()
        } else {
            lastInsetTopPx + (4 * density).roundToInt()
        }
        val bottomMarginPx = if (layoutMode != PrefsManager.BrowserBarLayout.TOP && barVisible && !inlineOnHomepage) {
            bottomToolbarGapPx() + barH + (2 * density).roundToInt()
        } else {
            lastSystemBottomPx + (4 * density).roundToInt()
        }
        val leftMarginPx = lastInsetLeftPx + (2 * density).roundToInt()
        val rightMarginPx = lastInsetRightPx + (2 * density).roundToInt()
        binding.tabBarDockHandle.updateEdgePosition(
            edge = edge,
            isDark = isDarkUi(),
            topMarginPx = topMarginPx,
            bottomMarginPx = bottomMarginPx,
            leftMarginPx = leftMarginPx,
            rightMarginPx = rightMarginPx
        )
    }

    private fun collapseTabBarToDockEdge(edge: PrefsManager.TabBarPlacement) {
        val strip = binding.groupTabStripBar
        val density = resources.displayMetrics.density
        val slidePx = 28f * density
        val targetTx = when (edge) {
            PrefsManager.TabBarPlacement.LEFT_VERTICAL -> -slidePx
            PrefsManager.TabBarPlacement.RIGHT_VERTICAL -> slidePx
            else -> 0f
        }
        val targetTy = when (edge) {
            PrefsManager.TabBarPlacement.TOP_HORIZONTAL -> -slidePx
            PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL -> slidePx
            else -> 0f
        }

        prefs.tabBarPlacement = edge
        prefs.tabBarDockEdge = edge
        prefs.isTabBarDocked = true
        isTabBarCollapsingToDock = true

        updateTabBarDockHandlePosition(edge)
        binding.tabBarDockHandle.showAnimated(edge)

        strip.animate().cancel()
        strip.animate()
            .alpha(0f)
            .scaleX(0.76f)
            .scaleY(0.76f)
            .translationX(targetTx)
            .translationY(targetTy)
            .setDuration(TabBarDockController.DOCK_ANIMATION_DURATION_MS)
            .setInterpolator(TabBarDockController.DOCK_EASING)
            .setUpdateListener { binding.browserFrameWrapper.invalidate() }
            .withEndAction {
                isTabBarCollapsingToDock = false
                strip.visibility = View.GONE
                strip.alpha = 1f
                strip.scaleX = 1f
                strip.scaleY = 1f
                strip.translationX = 0f
                strip.translationY = 0f
                applyHomeContentPadding()
                updateUndoCloseBannerPosition()
            }
            .start()
    }

    private fun restoreTabBarFromDockHandle() {
        if (tabBarDockController.state != TabBarDockController.DockState.DOCKED && !prefs.isTabBarDocked) return
        if (!tabBarDockController.transitionTo(TabBarDockController.DockState.RESTORING)) {
            tabBarDockController.syncPersistedDocked(false)
        }
        val restoredEdge = prefs.tabBarDockEdge
        isTabBarRestoringFromDock = true
        prefs.isTabBarDocked = false
        prefs.tabBarPlacement = restoredEdge

        val haptic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        binding.tabBarDockHandle.performHapticFeedback(haptic)
        binding.tabBarDockHandle.hideAnimated()

        renderGroupTabStrip()
        val strip = binding.groupTabStripBar
        if (strip.visibility == View.VISIBLE) {
            val density = resources.displayMetrics.density
            val slidePx = 24f * density
            strip.animate().cancel()
            strip.alpha = 0f
            strip.scaleX = 0.84f
            strip.scaleY = 0.84f
            strip.translationX = when (restoredEdge) {
                PrefsManager.TabBarPlacement.LEFT_VERTICAL -> -slidePx
                PrefsManager.TabBarPlacement.RIGHT_VERTICAL -> slidePx
                else -> 0f
            }
            strip.translationY = when (restoredEdge) {
                PrefsManager.TabBarPlacement.TOP_HORIZONTAL -> -slidePx
                PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL -> slidePx
                else -> 0f
            }
            strip.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationX(0f)
                .translationY(0f)
                .setDuration(TabBarDockController.DOCK_ANIMATION_DURATION_MS)
                .setInterpolator(TabBarDockController.DOCK_EASING)
                .withEndAction {
                    isTabBarRestoringFromDock = false
                    tabBarDockController.transitionTo(TabBarDockController.DockState.IDLE)
                }
                .start()
        } else {
            isTabBarRestoringFromDock = false
            tabBarDockController.transitionTo(TabBarDockController.DockState.IDLE)
        }
        applyHomeContentPadding()
        updateUndoCloseBannerPosition()
    }

    private fun startTabBarDragReposition(
        anchorView: View,
        isIncognito: Boolean,
        groupColor: Int
    ) {
        if (isFinishing || isDestroyed || isTabBarDragging || isTabChipDragging || isTabChipDragSettling || isAddressBarDragging) return
        dismissGroupChipTrashPopup()
        cleanupTabBarDragOverlay()

        val host = binding.browserFrameWrapper
        val density = resources.displayMetrics.density
        val dark = isDarkUi()
        val primaryText = if (dark) Color.WHITE else Color.parseColor("#111114")
        val layoutMode = effectiveToolbarLayoutMode()
        val barH = measuredBarHeightPx(layoutMode)
        val gap = (8 * density).toInt()

        isTabBarDragging = true
        tabBarDragAccentColor = groupColor
        tabBarDockController.beginLongPress(tabBarLastTouchRawX, tabBarLastTouchRawY)
        binding.groupTabStripBar.animate()
            .scaleX(1.05f)
            .scaleY(1.05f)
            .setDuration(140L)
            .setInterpolator(TabBarDockController.DOCK_EASING)
            .start()

        val overlay = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.TRANSPARENT)
            elevation = 34f * density
            isClickable = false
            isFocusable = false
        }

        fun makeSnapZone(
            label: String,
            widthDp: Int,
            heightDp: Int,
            gravity: Int,
            marginStartPx: Int = 0,
            marginTopPx: Int = 0,
            marginEndPx: Int = 0,
            marginBottomPx: Int = 0
        ): TextView {
            return TextView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    (widthDp * density).toInt(),
                    (heightDp * density).toInt(),
                    gravity
                ).apply {
                    marginStart = marginStartPx
                    topMargin = marginTopPx
                    marginEnd = marginEndPx
                    bottomMargin = marginBottomPx
                }
                text = label
                textSize = 11.5f
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
                setTextColor(primaryText)
                this.gravity = Gravity.CENTER
            }
        }

        val effectiveBarH = if (isBarHiddenByScroll && prefs.scrollToolbarMode == PrefsManager.ScrollToolbarMode.MINIMIZE) {
            if (layoutMode == PrefsManager.BrowserBarLayout.BOTTOM) barH else AddressBarMorphController.minimalHeightPx(density)
        } else {
            barH
        }
        val isToolbarActuallyVisible = binding.evoToolbarContainer.visibility == View.VISIBLE &&
            !(isBarHiddenByScroll && prefs.scrollToolbarMode == PrefsManager.ScrollToolbarMode.HIDE)
        val topMarginZone = if (layoutMode == PrefsManager.BrowserBarLayout.TOP && isToolbarActuallyVisible) {
            lastInsetTopPx + barVerticalGapPx(layoutMode) + effectiveBarH + gap
        } else {
            lastInsetTopPx + (10 * density).toInt()
        }
        val bottomMarginZone = if (layoutMode != PrefsManager.BrowserBarLayout.TOP && isToolbarActuallyVisible) {
            bottomToolbarGapPx() + effectiveBarH + gap
        } else {
            lastSystemBottomPx + (12 * density).toInt()
        }
        val leftMarginZone = maxOf(lastInsetLeftPx, (8 * density).toInt()) + (4 * density).toInt()
        val rightMarginZone = maxOf(lastInsetRightPx, (8 * density).toInt()) + (4 * density).toInt()

        val zoneTop = makeSnapZone("Top", 196, 42, Gravity.TOP or Gravity.CENTER_HORIZONTAL, marginTopPx = topMarginZone)
        val zoneBottom = makeSnapZone("Bottom", 196, 42, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, marginBottomPx = bottomMarginZone)
        val zoneLeft = makeSnapZone("L", 48, 176, Gravity.START or Gravity.CENTER_VERTICAL, marginStartPx = leftMarginZone)
        val zoneRight = makeSnapZone("R", 48, 176, Gravity.END or Gravity.CENTER_VERTICAL, marginEndPx = rightMarginZone)

        val zones = mapOf(
            PrefsManager.TabBarPlacement.TOP_HORIZONTAL to zoneTop,
            PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL to zoneBottom,
            PrefsManager.TabBarPlacement.LEFT_VERTICAL to zoneLeft,
            PrefsManager.TabBarPlacement.RIGHT_VERTICAL to zoneRight
        )
        zones.values.forEach { overlay.addView(it) }

        val edgeDockThicknessPx = (TabBarDockController.DOCK_ZONE_EDGE_DP * density).roundToInt()
        fun makeEdgeDockZone(
            widthPx: Int,
            heightPx: Int,
            gravity: Int
        ): FrameLayout {
            return FrameLayout(this).apply {
                layoutParams = FrameLayout.LayoutParams(widthPx, heightPx, gravity)
                val isVert = gravity and Gravity.HORIZONTAL_GRAVITY_MASK == Gravity.START ||
                    gravity and Gravity.HORIZONTAL_GRAVITY_MASK == Gravity.END
                val pill = View(this@BrowserActivity).apply {
                    val longPx = (44 * density).roundToInt()
                    val shortPx = (5 * density).roundToInt()
                    layoutParams = FrameLayout.LayoutParams(
                        if (isVert) shortPx else longPx,
                        if (isVert) longPx else shortPx,
                        Gravity.CENTER
                    )
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                        cornerRadius = 999f
                        setColor(Color.argb(115, 255, 255, 255))
                    }
                }
                addView(pill)
            }
        }
        val edgeZones = mapOf(
            PrefsManager.TabBarPlacement.TOP_HORIZONTAL to makeEdgeDockZone(
                ViewGroup.LayoutParams.MATCH_PARENT,
                edgeDockThicknessPx,
                Gravity.TOP
            ),
            PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL to makeEdgeDockZone(
                ViewGroup.LayoutParams.MATCH_PARENT,
                edgeDockThicknessPx,
                Gravity.BOTTOM
            ),
            PrefsManager.TabBarPlacement.LEFT_VERTICAL to makeEdgeDockZone(
                edgeDockThicknessPx,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.START
            ),
            PrefsManager.TabBarPlacement.RIGHT_VERTICAL to makeEdgeDockZone(
                edgeDockThicknessPx,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.END
            )
        )
        edgeZones.values.forEach { overlay.addView(it) }

        val ghostSize = (46 * density).toInt()
        val ghost = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(ghostSize, ghostSize, Gravity.TOP or Gravity.START)
            background = EvoGlassHelper.makeGlassSurface(
                context = this@BrowserActivity,
                isDark = dark,
                cornerDp = 23f,
                accentColor = groupColor,
                borderAlpha = 210,
                isIncognito = isIncognito,
                fillOverride = ColorUtils.blendARGB(
                    if (dark) Color.argb(230, 30, 30, 36) else Color.argb(242, 248, 248, 252),
                    groupColor,
                    0.22f
                )
            )
            elevation = 34f * density
            scaleX = 1.12f
            scaleY = 1.12f
        }
        val ghostIcon = ImageView(this).apply {
            val iconSz = (18 * density).toInt()
            layoutParams = FrameLayout.LayoutParams(iconSz, iconSz, Gravity.CENTER)
            setImageResource(R.drawable.ic_plus)
            imageTintList = ColorStateList.valueOf(primaryText)
        }
        ghost.addView(ghostIcon)
        overlay.addView(ghost)

        val hostLoc = IntArray(2)
        val anchorLoc = IntArray(2)
        host.getLocationOnScreen(hostLoc)
        anchorView.getLocationOnScreen(anchorLoc)
        ghost.translationX = (anchorLoc[0] - hostLoc[0] + (anchorView.width - ghostSize) / 2f)
        ghost.translationY = (anchorLoc[1] - hostLoc[1] + (anchorView.height - ghostSize) / 2f)

        host.addView(overlay)
        tabBarDragOverlay = overlay
        tabBarDragGhost = ghost
        tabBarDragZones = zones
        tabBarEdgeDockZones = edgeZones
        hoveredTabBarPlacement = prefs.tabBarPlacement
        hoveredEdgeDockPlacement = null
        applyTabBarSnapZoneHighlight(prefs.tabBarPlacement)
        applyTabBarEdgeDockHighlight(null)

        showDragBackdropBlur(
            focusedView = binding.groupTabStripBar,
            extraBringToFrontView = overlay
        )
        overlay.alpha = 0f
        overlay.animate().alpha(1f).setDuration(150L).start()
    }

    private fun resolveTabBarSnapPlacement(rawX: Float, rawY: Float): PrefsManager.TabBarPlacement {
        val overlay = tabBarDragOverlay ?: return prefs.tabBarPlacement
        val w = overlay.width.coerceAtLeast(1).toFloat()
        val h = overlay.height.coerceAtLeast(1).toFloat()
        val loc = IntArray(2)
        overlay.getLocationOnScreen(loc)
        val lx = (rawX - loc[0]).coerceIn(0f, w)
        val ly = (rawY - loc[1]).coerceIn(0f, h)

        val dTop = ly / h
        val dBottom = (h - ly) / h
        val dLeft = lx / w
        val dRight = (w - lx) / w

        val candidates = listOf(
            PrefsManager.TabBarPlacement.TOP_HORIZONTAL to dTop,
            PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL to dBottom,
            PrefsManager.TabBarPlacement.LEFT_VERTICAL to dLeft,
            PrefsManager.TabBarPlacement.RIGHT_VERTICAL to dRight
        )
        return candidates.minByOrNull { it.second }?.first ?: prefs.tabBarPlacement
    }

    private fun applyTabBarSnapZoneHighlight(activePlacement: PrefsManager.TabBarPlacement?) {
        val density = resources.displayMetrics.density
        val dark = isDarkUi()
        val accent = tabBarDragAccentColor
        tabBarDragZones.forEach { (placement, view) ->
            val isActive = placement == activePlacement
            val isVert = placement == PrefsManager.TabBarPlacement.LEFT_VERTICAL ||
                placement == PrefsManager.TabBarPlacement.RIGHT_VERTICAL
            val corner = if (isVert) 24f * density else 21f * density
            val fill = if (isActive) {
                ColorUtils.setAlphaComponent(accent, if (dark) 92 else 64)
            } else {
                if (dark) Color.argb(120, 32, 32, 40) else Color.argb(175, 244, 244, 248)
            }
            val strokeColor = if (isActive) accent else Color.parseColor("#45FFFFFF")
            val strokeWidth = if (isActive) (1.75f * density).toInt().coerceAtLeast(2) else (0.75f * density).toInt().coerceAtLeast(1)
            view.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = corner
                setColor(fill)
                setStroke(strokeWidth, strokeColor)
            }
            view.scaleX = if (isActive) 1.05f else 1f
            view.scaleY = if (isActive) 1.05f else 1f
            view.alpha = if (isActive) 1f else 0.72f
        }
    }

    private fun applyTabBarEdgeDockHighlight(activeEdge: PrefsManager.TabBarPlacement?) {
        val accent = tabBarDragAccentColor
        tabBarEdgeDockZones.forEach { (placement, view) ->
            val isActive = placement == activeEdge
            view.setBackgroundColor(
                if (isActive) ColorUtils.setAlphaComponent(accent, 52) else Color.TRANSPARENT
            )
            view.alpha = if (isActive) 1f else 0.48f
        }
    }

    private fun updateTabBarDragPosition(rawX: Float, rawY: Float) {
        val overlay = tabBarDragOverlay ?: return
        val ghost = tabBarDragGhost ?: return
        val loc = IntArray(2)
        overlay.getLocationOnScreen(loc)
        val lx = rawX - loc[0]
        val ly = rawY - loc[1]
        ghost.translationX = lx - ghost.width / 2f
        ghost.translationY = ly - ghost.height / 2f

        tabBarDockController.maybeAdvanceToDragging(rawX, rawY, this)
        val edgeDock = if (tabBarDockController.state == TabBarDockController.DockState.DRAGGING) {
            tabBarDockController.resolveEdgeDockTarget(rawX, rawY, overlay)
        } else {
            null
        }
        if (edgeDock != null) {
            if (hoveredEdgeDockPlacement != edgeDock) {
                hoveredEdgeDockPlacement = edgeDock
                hoveredTabBarPlacement = null
                applyTabBarSnapZoneHighlight(null)
                applyTabBarEdgeDockHighlight(edgeDock)
                overlay.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            return
        }
        if (hoveredEdgeDockPlacement != null) {
            hoveredEdgeDockPlacement = null
            applyTabBarEdgeDockHighlight(null)
        }
        val next = resolveTabBarSnapPlacement(rawX, rawY)
        if (next != hoveredTabBarPlacement) {
            hoveredTabBarPlacement = next
            applyTabBarSnapZoneHighlight(next)
            overlay.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun finishTabBarDragReposition(
        sourceView: View,
        commit: Boolean,
        rawX: Float,
        rawY: Float
    ) {
        if (!isTabBarDragging) return
        val overlay = tabBarDragOverlay
        val wasDragging = tabBarDockController.state == TabBarDockController.DockState.DRAGGING
        val dockEdge = if (commit && wasDragging && overlay != null) {
            tabBarDockController.resolveEdgeDockTarget(rawX, rawY, overlay)
        } else {
            null
        }
        val targetPlacement = if (commit && wasDragging && dockEdge == null) {
            resolveTabBarSnapPlacement(rawX, rawY)
        } else {
            prefs.tabBarPlacement
        }
        isTabBarDragging = false
        cleanupTabBarDragOverlay()
        binding.groupTabStripBar.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(140L)
            .start()

        if (commit && dockEdge != null && tabBarDockController.transitionTo(TabBarDockController.DockState.DOCKED)) {
            val haptic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.KEYBOARD_TAP
            }
            sourceView.performHapticFeedback(haptic)
            collapseTabBarToDockEdge(dockEdge)
            return
        }

        tabBarDockController.transitionTo(TabBarDockController.DockState.IDLE)
        if (commit && wasDragging) {
            val haptic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.KEYBOARD_TAP
            }
            sourceView.performHapticFeedback(haptic)
            if (prefs.tabBarPlacement != targetPlacement) {
                prefs.tabBarPlacement = targetPlacement
            }
        }
        renderGroupTabStrip()
        updateUndoCloseBannerPosition()
    }

    private fun startTabChipDrag(
        anchorChip: GroupTabChipView,
        tab: BrowserTab,
        group: TabGroup,
        orderedGroupTabs: List<BrowserTab>,
        row: LinearLayout,
        isVertical: Boolean
    ) {
        if (isFinishing || isDestroyed || isTabChipDragging || isTabChipDragSettling || isTabBarDragging) return
        dismissGroupChipTrashPopup()
        cleanupTabChipDragOverlay()

        val host = binding.browserFrameWrapper
        val density = resources.displayMetrics.density
        val dark = isDarkUi()
        val primaryText = if (dark) Color.WHITE else Color.parseColor("#111114")
        val secondaryText = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val dangerColor = Color.parseColor("#FF3B30")

        anchorChip.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        cancelIdleAutoMinimize()

        val slotViews = mutableListOf<GroupTabChipView>()
        val slotCenters = mutableListOf<Float>()
        val locTmp = IntArray(2)
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i) as? GroupTabChipView ?: continue
            child.animate().cancel()
            child.translationX = 0f
            child.translationY = 0f
            child.getLocationOnScreen(locTmp)
            slotViews.add(child)
            val center = if (isVertical) {
                locTmp[1] + child.height * 0.5f
            } else {
                locTmp[0] + child.width * 0.5f
            }
            slotCenters.add(center)
        }
        val origIdx = slotViews.indexOf(anchorChip)
        if (origIdx < 0 || orderedGroupTabs.size != slotViews.size) {
            return
        }

        isTabChipDragging = true
        tabChipDragTabId = tab.id
        tabChipDragGroupId = group.id
        tabChipDragSourceView = anchorChip
        tabChipDragAccentColor = group.color
        tabChipDragIsVertical = isVertical
        tabChipDragOriginalIndex = origIdx
        tabChipDragCurrentIndex = origIdx
        tabChipDragTrashHovered = false
        tabChipDragSlotViews.clear()
        tabChipDragSlotViews.addAll(slotViews)
        tabChipDragOrderedTabIds.clear()
        tabChipDragOrderedTabIds.addAll(orderedGroupTabs.map { it.id })
        tabChipDragSlotCenters.clear()
        tabChipDragSlotCenters.addAll(slotCenters)
        tabChipDragSlotStepPx = if (slotCenters.size >= 2) {
            (slotCenters[1] - slotCenters[0]).coerceAtLeast(1f)
        } else {
            (anchorChip.width.takeIf { it > 0 } ?: (32 * density).toInt()) + (6 * density)
        }

        val anchorLoc = IntArray(2)
        anchorChip.getLocationOnScreen(anchorLoc)
        val anchorCenterX = anchorLoc[0] + anchorChip.width * 0.5f
        val anchorCenterY = anchorLoc[1] + anchorChip.height * 0.5f
        tabChipDragPointerOffsetX = if (tabChipDownRawX > 0f) (tabChipDownRawX - anchorCenterX) else 0f
        tabChipDragPointerOffsetY = if (tabChipDownRawY > 0f) (tabChipDownRawY - anchorCenterY) else 0f

        val overlay = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.TRANSPARENT)
            elevation = 34f * density
            isClickable = false
            isFocusable = false
        }

        val hostLoc = IntArray(2)
        host.getLocationOnScreen(hostLoc)

        val layoutMode = effectiveToolbarLayoutMode()
        val placement = prefs.tabBarPlacement
        val trashW = (146f * density).roundToInt()
        val trashH = (44f * density).roundToInt()
        val gapPx = (10f * density).roundToInt()
        val trashLp = FrameLayout.LayoutParams(trashW, trashH)

        val toolbarVisible = binding.evoToolbarContainer.visibility == View.VISIBLE
        if (layoutMode != PrefsManager.BrowserBarLayout.TOP && toolbarVisible) {
            val barView = if (binding.blurFlushBarSurface.height > 0) {
                binding.blurFlushBarSurface
            } else {
                binding.evoToolbarContainer
            }
            val barLoc = IntArray(2)
            barView.getLocationOnScreen(barLoc)
            var anchorTopInHost = barLoc[1] - hostLoc[1]
            if (placement == PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL &&
                binding.groupTabStripBar.visibility == View.VISIBLE
            ) {
                val stripLoc = IntArray(2)
                binding.groupTabStripBar.getLocationOnScreen(stripLoc)
                anchorTopInHost = minOf(anchorTopInHost, stripLoc[1] - hostLoc[1])
            }
            trashLp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            trashLp.topMargin = (anchorTopInHost - trashH - gapPx)
                .coerceAtLeast(lastInsetTopPx + (12f * density).roundToInt())
        } else if (placement == PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL &&
            binding.groupTabStripBar.visibility == View.VISIBLE
        ) {
            val stripLoc = IntArray(2)
            binding.groupTabStripBar.getLocationOnScreen(stripLoc)
            val stripTopInHost = stripLoc[1] - hostLoc[1]
            trashLp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            trashLp.topMargin = (stripTopInHost - trashH - gapPx)
                .coerceAtLeast(lastInsetTopPx + (12f * density).roundToInt())
        } else {
            trashLp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            trashLp.bottomMargin = lastSystemBottomPx + (22f * density).roundToInt()
        }

        val trashPill = FrameLayout(this).apply {
            layoutParams = trashLp
            elevation = 35f * density
            isClickable = false
            isFocusable = false
        }
        val trashRow = LinearLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val trashIcon = ImageView(this).apply {
            val iconSz = (18 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(iconSz, iconSz).apply {
                marginEnd = (6 * density).toInt()
            }
            setImageResource(R.drawable.ic_delete)
            imageTintList = ColorStateList.valueOf(dangerColor)
        }
        val trashLabel = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            text = "Close tab"
            textSize = 12.5f
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
            setTextColor(dangerColor)
        }
        trashRow.addView(trashIcon)
        trashRow.addView(trashLabel)
        trashPill.addView(trashRow)
        overlay.addView(trashPill)

        val ghostW = anchorChip.width.coerceAtLeast((32 * density).toInt())
        val ghostH = anchorChip.height.coerceAtLeast((32 * density).toInt())
        val ghost = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(ghostW, ghostH, Gravity.TOP or Gravity.START)
            elevation = 36f * density
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                outlineAmbientShadowColor = ColorUtils.setAlphaComponent(group.color, 180)
                outlineSpotShadowColor = ColorUtils.setAlphaComponent(group.color, 210)
            }
        }
        val ghostChip = GroupTabChipView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            configureChip(
                active = tab.id == activeTab()?.id,
                dark = dark,
                accent = group.color,
                style = prefs.tabBarProgressStyle,
                loading = tab.isLoading,
                progress = tab.loadProgress
            )
        }
        val faviconSize = (18 * density).toInt()
        val ghostFavicon = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(faviconSize, faviconSize, Gravity.CENTER)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
            }
        }
        ghostChip.addView(ghostFavicon)
        bindGroupTabChipFavicon(ghostFavicon, tab, dark, secondaryText)
        ghost.addView(ghostChip)
        overlay.addView(ghost)

        ghost.translationX = (anchorLoc[0] - hostLoc[0]).toFloat()
        ghost.translationY = (anchorLoc[1] - hostLoc[1]).toFloat()

        host.addView(overlay)
        tabChipDragOverlay = overlay
        tabChipDragGhost = ghost
        tabChipDragTrashPill = trashPill
        tabChipDragTrashIcon = trashIcon
        tabChipDragTrashLabel = trashLabel

        applyTabChipTrashHoverState(hovered = false, animated = false)
        anchorChip.alpha = 0f

        showDragBackdropBlur(
            focusedView = binding.groupTabStripBar,
            extraBringToFrontView = overlay
        )
        overlay.alpha = 0f
        overlay.animate().alpha(1f).setDuration(180L).start()

        trashPill.scaleX = 0.6f
        trashPill.scaleY = 0.6f
        trashPill.alpha = 0f
        trashPill.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .start()

        ghost.scaleX = 1f
        ghost.scaleY = 1f
        ghost.animate()
            .scaleX(1.12f)
            .scaleY(1.12f)
            .setDuration(120L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun applyTabChipTrashHoverState(hovered: Boolean, animated: Boolean = true) {
        val pill = tabChipDragTrashPill ?: return
        val icon = tabChipDragTrashIcon
        val label = tabChipDragTrashLabel
        val dark = isDarkUi()
        val dangerColor = Color.parseColor("#FF3B30")
        val fill = if (hovered) {
            dangerColor
        } else {
            if (dark) Color.argb(228, 42, 24, 28) else Color.argb(240, 255, 240, 242)
        }
        pill.background = EvoGlassHelper.makeGlassSurface(
            context = this,
            isDark = dark,
            cornerDp = 22f,
            accentColor = dangerColor,
            borderAlpha = if (hovered) 255 else 150,
            isIncognito = false,
            fillOverride = fill
        )
        val fgColor = if (hovered) Color.WHITE else dangerColor
        icon?.imageTintList = ColorStateList.valueOf(fgColor)
        label?.setTextColor(fgColor)

        val targetPillScale = if (hovered) 1.12f else 1f
        val targetIconScale = if (hovered) 1.25f else 1f
        if (animated) {
            pill.animate()
                .scaleX(targetPillScale)
                .scaleY(targetPillScale)
                .setDuration(130L)
                .setInterpolator(DecelerateInterpolator())
                .start()
            icon?.animate()
                ?.scaleX(targetIconScale)
                ?.scaleY(targetIconScale)
                ?.setDuration(130L)
                ?.setInterpolator(DecelerateInterpolator())
                ?.start()
            tabChipDragGhost?.animate()
                ?.scaleX(if (hovered) 0.90f else 1.12f)
                ?.scaleY(if (hovered) 0.90f else 1.12f)
                ?.alpha(if (hovered) 0.85f else 1f)
                ?.setDuration(130L)
                ?.start()
        } else {
            pill.scaleX = targetPillScale
            pill.scaleY = targetPillScale
            icon?.scaleX = targetIconScale
            icon?.scaleY = targetIconScale
        }
    }

    private fun isPointInTabChipTrashZone(rawX: Float, rawY: Float): Boolean {
        val pill = tabChipDragTrashPill ?: return false
        if (pill.width <= 0 || pill.height <= 0) return false
        val loc = IntArray(2)
        pill.getLocationOnScreen(loc)
        val pad = (14 * resources.displayMetrics.density).toInt()
        val rect = Rect(
            loc[0] - pad,
            loc[1] - pad,
            loc[0] + pill.width + pad,
            loc[1] + pill.height + pad
        )
        return rect.contains(rawX.toInt(), rawY.toInt())
    }

    private fun animateTabChipSlotsForIndex(targetIndex: Int) {
        val orig = tabChipDragOriginalIndex
        val step = tabChipDragSlotStepPx
        val interp = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        tabChipDragSlotViews.forEachIndexed { idx, chip ->
            if (idx == orig) return@forEachIndexed
            val shift = when {
                orig < targetIndex && idx in (orig + 1)..targetIndex -> -step
                orig > targetIndex && idx in targetIndex until orig -> step
                else -> 0f
            }
            val anim = chip.animate().setDuration(160L).setInterpolator(interp)
            if (tabChipDragIsVertical) {
                anim.translationY(shift)
            } else {
                anim.translationX(shift)
            }
            anim.start()
        }
    }

    private fun updateTabChipDragPosition(rawX: Float, rawY: Float) {
        if (!isTabChipDragging) return
        val overlay = tabChipDragOverlay ?: return
        val ghost = tabChipDragGhost ?: return
        val overlayLoc = IntArray(2)
        overlay.getLocationOnScreen(overlayLoc)

        val desiredCenterScreenX = rawX - tabChipDragPointerOffsetX
        val desiredCenterScreenY = rawY - tabChipDragPointerOffsetY
        ghost.translationX = (desiredCenterScreenX - overlayLoc[0]) - ghost.width * 0.5f
        ghost.translationY = (desiredCenterScreenY - overlayLoc[1]) - ghost.height * 0.5f

        val inTrash = isPointInTabChipTrashZone(rawX, rawY)
        if (inTrash != tabChipDragTrashHovered) {
            tabChipDragTrashHovered = inTrash
            applyTabChipTrashHoverState(hovered = inTrash, animated = true)
            overlay.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }

        if (inTrash) {
            if (tabChipDragCurrentIndex != tabChipDragOriginalIndex) {
                tabChipDragCurrentIndex = tabChipDragOriginalIndex
                animateTabChipSlotsForIndex(tabChipDragOriginalIndex)
            }
            return
        }

        if (tabChipDragSlotCenters.size <= 1) return

        val stripLoc = IntArray(2)
        binding.groupTabStripBar.getLocationOnScreen(stripLoc)
        val density = resources.displayMetrics.density
        val stripCenterPerp = if (tabChipDragIsVertical) {
            stripLoc[0] + binding.groupTabStripBar.width * 0.5f
        } else {
            stripLoc[1] + binding.groupTabStripBar.height * 0.5f
        }
        val pointerPerp = if (tabChipDragIsVertical) desiredCenterScreenX else desiredCenterScreenY
        val perpDist = kotlin.math.abs(pointerPerp - stripCenterPerp)

        val nextIdx = if (perpDist > 84f * density) {
            tabChipDragOriginalIndex
        } else {
            val axisPos = if (tabChipDragIsVertical) desiredCenterScreenY else desiredCenterScreenX
            var bestIdx = tabChipDragCurrentIndex
            var bestDist = Float.MAX_VALUE
            tabChipDragSlotCenters.forEachIndexed { idx, center ->
                val d = kotlin.math.abs(axisPos - center)
                if (d < bestDist) {
                    bestDist = d
                    bestIdx = idx
                }
            }
            bestIdx
        }

        if (nextIdx != tabChipDragCurrentIndex) {
            tabChipDragCurrentIndex = nextIdx
            animateTabChipSlotsForIndex(nextIdx)
            overlay.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun reorderTabInGroup(
        groupId: String,
        orderedIds: List<String>,
        fromIndex: Int,
        toIndex: Int
    ) {
        if (fromIndex == toIndex) return
        if (fromIndex !in orderedIds.indices || toIndex !in orderedIds.indices) return
        val group = tabGroups.firstOrNull { it.id == groupId } ?: return
        val mutableIds = orderedIds.toMutableList()
        val movedId = mutableIds.removeAt(fromIndex)
        mutableIds.add(toIndex, movedId)

        group.tabIds.clear()
        group.tabIds.addAll(mutableIds)

        val currentActive = activeTab()
        val groupTabIndices = tabs.indices.filter { tabs[it].groupId == groupId }
        val reorderedGroupTabs = mutableIds.mapNotNull { tid -> tabs.firstOrNull { it.id == tid && it.groupId == groupId } }
        if (groupTabIndices.size == reorderedGroupTabs.size) {
            for (k in groupTabIndices.indices) {
                tabs[groupTabIndices[k]] = reorderedGroupTabs[k]
            }
            currentActive?.let { active ->
                val updatedIdx = tabs.indexOf(active)
                if (updatedIdx >= 0) {
                    activeTabIndex = updatedIdx
                }
            }
        }
        schedulePersistTabs(delayMs = 150L)
    }

    private fun finishTabChipDrag(commit: Boolean, rawX: Float, rawY: Float) {
        if (!isTabChipDragging) return
        val draggedTabId = tabChipDragTabId
        val groupId = tabChipDragGroupId
        val origIdx = tabChipDragOriginalIndex
        val targetIdx = tabChipDragCurrentIndex
        val orderedIds = tabChipDragOrderedTabIds.toList()
        val dropInTrash = commit && (tabChipDragTrashHovered || isPointInTabChipTrashZone(rawX, rawY))
        val ghost = tabChipDragGhost
        val overlay = tabChipDragOverlay
        val trashPill = tabChipDragTrashPill

        isTabChipDragging = false
        hideDragBackdropBlur(binding.groupTabStripBar)

        if (dropInTrash && draggedTabId != null) {
            val haptic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.KEYBOARD_TAP
            }
            (overlay ?: binding.groupTabStripBar).performHapticFeedback(haptic)
            trashPill?.animate()?.alpha(0f)?.setDuration(140L)?.start()

            if (ghost != null && overlay != null && trashPill != null && trashPill.width > 0) {
                val overlayLoc = IntArray(2)
                val trashLoc = IntArray(2)
                overlay.getLocationOnScreen(overlayLoc)
                trashPill.getLocationOnScreen(trashLoc)
                val destX = (trashLoc[0] - overlayLoc[0]) + (trashPill.width - ghost.width) * 0.5f
                val destY = (trashLoc[1] - overlayLoc[1]) + (trashPill.height - ghost.height) * 0.5f
                isTabChipDragSettling = true
                var finalized = false
                fun completeTrashClose(performClose: Boolean) {
                    if (finalized) return
                    finalized = true
                    ghost.animate().setListener(null)
                    trashPill.animate().setListener(null)
                    mainHandler.post {
                        isTabChipDragSettling = false
                        if (isFinishing || isDestroyed) return@post
                        if (tabChipDragOverlay === overlay) {
                            cleanupTabChipDragOverlay()
                        } else {
                            ghost.animate().setListener(null).cancel()
                            trashPill.animate().setListener(null).cancel()
                            overlay.animate().setListener(null).cancel()
                            (overlay.parent as? ViewGroup)?.removeView(overlay)
                        }
                        if (performClose && tabs.any { it.id == draggedTabId }) {
                            closeTabById(draggedTabId, allowUndo = true)
                        } else {
                            renderGroupTabStrip()
                        }
                    }
                }
                ghost.animate()
                    .translationX(destX)
                    .translationY(destY)
                    .scaleX(0.25f)
                    .scaleY(0.25f)
                    .alpha(0f)
                    .setDuration(140L)
                    .setInterpolator(DecelerateInterpolator())
                    .setListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            completeTrashClose(performClose = true)
                        }

                        override fun onAnimationCancel(animation: android.animation.Animator) {
                            completeTrashClose(performClose = false)
                        }
                    })
                    .start()
            } else {
                cleanupTabChipDragOverlay()
                if (tabs.any { it.id == draggedTabId }) {
                    closeTabById(draggedTabId, allowUndo = true)
                } else {
                    renderGroupTabStrip()
                }
            }
            scheduleIdleAutoMinimize()
            return
        }

        if (commit && groupId != null && targetIdx != origIdx) {
            reorderTabInGroup(
                groupId = groupId,
                orderedIds = orderedIds,
                fromIndex = origIdx,
                toIndex = targetIdx
            )
            (overlay ?: binding.groupTabStripBar).performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }

        val settleSlot = tabChipDragSlotViews.getOrNull(if (commit) targetIdx else origIdx)
        trashPill?.animate()?.alpha(0f)?.setDuration(120L)?.start()
        if (commit && ghost != null && overlay != null && settleSlot != null) {
            val overlayLoc = IntArray(2)
            val slotLoc = IntArray(2)
            overlay.getLocationOnScreen(overlayLoc)
            val slotCenterAxis = tabChipDragSlotCenters.getOrNull(targetIdx)
            settleSlot.getLocationOnScreen(slotLoc)
            val destX = if (!tabChipDragIsVertical && slotCenterAxis != null) {
                (slotCenterAxis - overlayLoc[0]) - ghost.width * 0.5f
            } else {
                (slotLoc[0] - overlayLoc[0]).toFloat()
            }
            val destY = if (tabChipDragIsVertical && slotCenterAxis != null) {
                (slotCenterAxis - overlayLoc[1]) - ghost.height * 0.5f
            } else {
                (slotLoc[1] - overlayLoc[1]).toFloat()
            }
            isTabChipDragSettling = true
            var finalized = false
            fun completeSettle() {
                if (finalized) return
                finalized = true
                ghost.animate().setListener(null)
                trashPill?.animate()?.setListener(null)
                mainHandler.post {
                    isTabChipDragSettling = false
                    if (isFinishing || isDestroyed) return@post
                    if (tabChipDragOverlay === overlay) {
                        cleanupTabChipDragOverlay()
                    } else {
                        ghost.animate().setListener(null).cancel()
                        trashPill?.animate()?.setListener(null)?.cancel()
                        overlay.animate().setListener(null).cancel()
                        (overlay.parent as? ViewGroup)?.removeView(overlay)
                    }
                    renderGroupTabStrip()
                }
            }
            ghost.animate()
                .translationX(destX)
                .translationY(destY)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(135L)
                .setInterpolator(DecelerateInterpolator())
                .setListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        completeSettle()
                    }

                    override fun onAnimationCancel(animation: android.animation.Animator) {
                        completeSettle()
                    }
                })
                .start()
        } else {
            cleanupTabChipDragOverlay()
            renderGroupTabStrip()
        }
        scheduleIdleAutoMinimize()
    }

    private fun cleanupTabChipDragOverlay() {
        isTabChipDragSettling = false
        if (dragBlurFocusedView === binding.groupTabStripBar) {
            hideDragBackdropBlur(binding.groupTabStripBar)
        }
        tabChipDragSourceView?.alpha = 1f
        tabChipDragSourceView = null
        tabChipDragSlotViews.forEach { chip ->
            chip.animate().cancel()
            chip.translationX = 0f
            chip.translationY = 0f
        }
        tabChipDragSlotViews.clear()
        tabChipDragOrderedTabIds.clear()
        tabChipDragSlotCenters.clear()
        tabChipDragGhost?.animate()?.setListener(null)?.cancel()
        tabChipDragTrashPill?.animate()?.setListener(null)?.cancel()
        tabChipDragTrashIcon?.animate()?.setListener(null)?.cancel()
        tabChipDragTrashLabel?.animate()?.setListener(null)?.cancel()
        tabChipDragOverlay?.let { overlay ->
            overlay.animate().setListener(null).cancel()
            (overlay.parent as? ViewGroup)?.removeView(overlay)
        }
        tabChipDragOverlay = null
        tabChipDragGhost = null
        tabChipDragTrashPill = null
        tabChipDragTrashIcon = null
        tabChipDragTrashLabel = null
        tabChipDragTabId = null
        tabChipDragGroupId = null
        tabChipDragTrashHovered = false
    }

    private fun cleanupTabBarDragOverlay() {
        hideDragBackdropBlur(binding.groupTabStripBar)
        tabBarDragGhost?.animate()?.setListener(null)?.cancel()
        tabBarDragOverlay?.let { overlay ->
            overlay.animate().setListener(null).cancel()
            (overlay.parent as? ViewGroup)?.removeView(overlay)
        }
        tabBarDragOverlay = null
        tabBarDragGhost = null
        tabBarDragZones = emptyMap()
        tabBarEdgeDockZones = emptyMap()
        hoveredTabBarPlacement = null
        hoveredEdgeDockPlacement = null
    }

    private fun showDragBackdropBlur(
        focusedView: View?,
        extraBringToFrontView: View? = null
    ) {
        val density = resources.displayMetrics.density
        val blurOverlay = binding.dragBackdropBlurOverlay
        blurOverlay.animate().setListener(null).cancel()

        // Keep dragBackdropBlurOverlay as a lightweight translucent scrim rather than attaching
        // BlurView.setupWith(browserBlurTarget) while BackdropSourceLayout + FrostedBackdropView
        // are mutating during tab-chip drag/close, avoiding RenderNodeBlurController conflicts.
        if (blurOverlay.getTag(R.id.tag_blur_initialized) == true) {
            blurOverlay.setBlurAutoUpdate(false)
        }
        blurOverlay.setBlurEnabled(false)
        blurOverlay.setBackgroundColor(
            if (prefs.liteModeEnabled) Color.parseColor("#B8000000") else Color.parseColor("#66000000")
        )

        if (blurOverlay.visibility != View.VISIBLE) {
            blurOverlay.alpha = 0f
            blurOverlay.visibility = View.VISIBLE
        }
        blurOverlay.elevation = 27f * density
        blurOverlay.bringToFront()

        if (focusedView != null) {
            if (dragBlurFocusedView !== focusedView) {
                dragBlurFocusedView?.elevation = dragBlurSavedElevation
                dragBlurSavedElevation = focusedView.elevation
                dragBlurFocusedView = focusedView
            }
            focusedView.elevation = 32f * density
            focusedView.bringToFront()
        }
        extraBringToFrontView?.bringToFront()

        blurOverlay.animate()
            .alpha(1f)
            .setDuration(180L)
            .start()
    }

    private fun hideDragBackdropBlur(focusedView: View? = dragBlurFocusedView) {
        val blurOverlay = binding.dragBackdropBlurOverlay
        blurOverlay.animate().cancel()
        val target = focusedView ?: dragBlurFocusedView
        if (target != null && target === dragBlurFocusedView) {
            target.elevation = dragBlurSavedElevation
            dragBlurFocusedView = null
        }
        if (blurOverlay.visibility != View.VISIBLE) {
            if (blurOverlay.getTag(R.id.tag_blur_initialized) == true) {
                blurOverlay.setBlurAutoUpdate(false)
                blurOverlay.setBlurEnabled(false)
            }
            return
        }
        if (blurOverlay.getTag(R.id.tag_blur_initialized) == true) {
            blurOverlay.setBlurAutoUpdate(false)
        }
        blurOverlay.animate()
            .alpha(0f)
            .setDuration(150L)
            .withEndAction {
                blurOverlay.visibility = View.GONE
                blurOverlay.alpha = 0f
                if (blurOverlay.getTag(R.id.tag_blur_initialized) == true) {
                    blurOverlay.setBlurAutoUpdate(false)
                    blurOverlay.setBlurEnabled(false)
                }
            }
            .start()
    }

    private fun startAddressBarDragReposition(anchor: View) {
        if (isFinishing || isDestroyed || isAddressBarDragging) return
        if (isOmniboxEditing || binding.etBrowserUrl.hasFocus()) return

        cancelIdleAutoMinimize()
        val bar = binding.evoToolbarContainer
        bar.animate().cancel()
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        anchor.parent?.requestDisallowInterceptTouchEvent(true)

        isAddressBarDragging = true
        bar.isDragInterceptActive = true

        val host = binding.browserFrameWrapper
        val density = resources.displayMetrics.density
        val dark = isDarkUi()
        val primaryText = if (dark) Color.WHITE else Color.parseColor("#111114")

        val loc = IntArray(2)
        bar.getLocationOnScreen(loc)
        val fallbackY = loc[1] + bar.height * 0.5f
        addressBarDragAnchorRawY = bar.lastDownRawY.takeIf { it > 0f } ?: fallbackY

        val overlay = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.TRANSPARENT)
            elevation = 29f * density
            isClickable = false
            isFocusable = false
        }

        val barH = measuredBarHeightPx(prefs.browserBarLayout)
        val zoneTop = TextView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                (220 * density).toInt(),
                barH.coerceAtLeast((42 * density).toInt()),
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply {
                topMargin = lastInsetTopPx + barVerticalGapPx(PrefsManager.BrowserBarLayout.TOP)
            }
            text = "↑ Top"
            textSize = 12f
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
            setTextColor(primaryText)
            gravity = Gravity.CENTER
        }
        val zoneBottom = TextView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                (220 * density).toInt(),
                barH.coerceAtLeast((42 * density).toInt()),
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = bottomToolbarGapPx()
            }
            text = "↓ Bottom"
            textSize = 12f
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
            setTextColor(primaryText)
            gravity = Gravity.CENTER
        }

        overlay.addView(zoneTop)
        overlay.addView(zoneBottom)
        host.addView(overlay)

        addressBarDragOverlay = overlay
        addressBarDragZoneTop = zoneTop
        addressBarDragZoneBottom = zoneBottom
        hoveredAddressBarTop = prefs.browserBarLayout == PrefsManager.BrowserBarLayout.TOP
        applyAddressBarSnapZoneHighlight(hoveredAddressBarTop)

        showDragBackdropBlur(focusedView = bar, extraBringToFrontView = null)
        overlay.alpha = 0f
        overlay.animate().alpha(1f).setDuration(150L).start()

        val flush = binding.blurFlushBarSurface
        if (flush.height > 0) {
            bar.pivotX = bar.width * 0.5f
            bar.pivotY = flush.top + flush.height * 0.5f
        }
        bar.animate()
            .scaleX(1.05f)
            .scaleY(1.05f)
            .setDuration(130L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun applyAddressBarSnapZoneHighlight(isTop: Boolean) {
        val density = resources.displayMetrics.density
        val dark = isDarkUi()
        val accent = activeAccentColor()

        fun styleZone(view: TextView?, active: Boolean) {
            view ?: return
            val fill = if (active) {
                ColorUtils.setAlphaComponent(accent, if (dark) 92 else 64)
            } else {
                if (dark) Color.argb(120, 32, 32, 40) else Color.argb(175, 244, 244, 248)
            }
            val strokeColor = if (active) accent else Color.parseColor("#45FFFFFF")
            val strokeWidth = if (active) (1.75f * density).toInt().coerceAtLeast(2) else (0.75f * density).toInt().coerceAtLeast(1)
            view.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 22f * density
                setColor(fill)
                setStroke(strokeWidth, strokeColor)
            }
            view.scaleX = if (active) 1.04f else 1f
            view.scaleY = if (active) 1.04f else 1f
            view.alpha = if (active) 1f else 0.72f
        }

        styleZone(addressBarDragZoneTop, isTop)
        styleZone(addressBarDragZoneBottom, !isTop)
    }

    private fun updateAddressBarDragPosition(rawY: Float) {
        if (!isAddressBarDragging) return
        val bar = binding.evoToolbarContainer
        val host = binding.browserFrameWrapper
        val hostHeight = host.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val hostLoc = IntArray(2)
        host.getLocationOnScreen(hostLoc)

        val deltaY = rawY - addressBarDragAnchorRawY
        val maxDown = (hostHeight - bar.top - bar.height - bottomToolbarGapPx()).toFloat()
        val minUp = (lastInsetTopPx + barVerticalGapPx(PrefsManager.BrowserBarLayout.TOP) - bar.top).toFloat()
        val low = minOf(minUp, maxDown)
        val high = maxOf(minUp, maxDown)
        bar.translationY = deltaY.coerceIn(low, high)

        val localY = rawY - hostLoc[1]
        val isTopHalf = localY < hostHeight * 0.5f
        if (isTopHalf != hoveredAddressBarTop) {
            hoveredAddressBarTop = isTopHalf
            applyAddressBarSnapZoneHighlight(isTopHalf)
            bar.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun finishAddressBarDragReposition(commit: Boolean, rawY: Float) {
        if (!isAddressBarDragging) return
        val bar = binding.evoToolbarContainer
        val host = binding.browserFrameWrapper
        val hostHeight = host.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val hostLoc = IntArray(2)
        host.getLocationOnScreen(hostLoc)
        val targetTop = if (commit) (rawY - hostLoc[1]) < hostHeight * 0.5f else (prefs.browserBarLayout == PrefsManager.BrowserBarLayout.TOP)

        isAddressBarDragging = false
        bar.isDragInterceptActive = false

        addressBarDragOverlay?.let { overlay ->
            overlay.animate().cancel()
            (overlay.parent as? ViewGroup)?.removeView(overlay)
        }
        addressBarDragOverlay = null
        addressBarDragZoneTop = null
        addressBarDragZoneBottom = null

        hideDragBackdropBlur(bar)

        if (commit) {
            val haptic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.KEYBOARD_TAP
            }
            bar.performHapticFeedback(haptic)

            val currentlyTop = prefs.browserBarLayout == PrefsManager.BrowserBarLayout.TOP
            if (targetTop && !currentlyTop) {
                lastBottomBarLayout = prefs.browserBarLayout
                prefs.toolbarPosition = PrefsManager.BrowserBarLayout.TOP
            } else if (!targetTop && currentlyTop) {
                val restoredBottom = if (lastBottomBarLayout == PrefsManager.BrowserBarLayout.TOP) {
                    PrefsManager.BrowserBarLayout.COMPACT
                } else {
                    lastBottomBarLayout
                }
                prefs.toolbarPosition = restoredBottom
            }
            bar.animate().cancel()
            bar.translationY = 0f
            bar.scaleX = 1f
            bar.scaleY = 1f
            bar.pivotX = bar.width * 0.5f
            bar.pivotY = bar.height * 0.5f
            applyToolbarLayout()
            updateWebContainerBounds()
            applyGlassBarSurfaceForActiveTab()
            updateBarVisibilityForActiveTab()
            renderGroupTabStrip()
            updateUndoCloseBannerPosition()
        } else {
            bar.animate()
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(150L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    bar.pivotX = bar.width * 0.5f
                    bar.pivotY = bar.height * 0.5f
                }
                .start()
        }
        scheduleIdleAutoMinimize()
    }

    private fun dismissGroupChipTrashPopup() {
        mainHandler.removeCallbacks(dismissGroupChipTrashRunnable)
        groupChipTrashPopup?.dismiss()
        groupChipTrashPopup = null
    }

    private fun showGroupChipTrashPopup(anchor: View, tab: BrowserTab) {
        if (!anchor.isAttachedToWindow || isFinishing || isDestroyed) return
        try {
            dismissGroupChipTrashPopup()

            val density = resources.displayMetrics.density
            val dark = isDarkUi()
            val dangerColor = Color.parseColor("#FF3B30")
            val placement = prefs.tabBarPlacement
            val isVertical = placement == PrefsManager.TabBarPlacement.LEFT_VERTICAL ||
                placement == PrefsManager.TabBarPlacement.RIGHT_VERTICAL
            val isTopStrip = placement == PrefsManager.TabBarPlacement.TOP_HORIZONTAL

            val pillSizeW = (44 * density).toInt()
            val pillSizeH = (40 * density).toInt()

            lateinit var popup: android.widget.PopupWindow

            val pillBtn = FrameLayout(this).apply {
                layoutParams = ViewGroup.LayoutParams(pillSizeW, pillSizeH)
                background = EvoGlassHelper.makeGlassSurface(
                    context = this@BrowserActivity,
                    isDark = dark,
                    cornerDp = 20f,
                    accentColor = dangerColor,
                    borderAlpha = 140,
                    isIncognito = tab.isIncognito,
                    fillOverride = if (dark) Color.argb(242, 34, 24, 28) else Color.argb(246, 255, 245, 246)
                )
                elevation = 14f * density
                isClickable = true
                isFocusable = true
                contentDescription = "Close tab"
                setOnClickListener { view ->
                    view.isEnabled = false
                    val haptic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        HapticFeedbackConstants.CONFIRM
                    } else {
                        HapticFeedbackConstants.CLOCK_TICK
                    }
                    view.performHapticFeedback(haptic)
                    dismissGroupChipTrashPopup()
                    closeTabById(tab.id)
                }
            }

            val trashIcon = ImageView(this).apply {
                val iconSz = (18 * density).toInt()
                layoutParams = FrameLayout.LayoutParams(iconSz, iconSz, Gravity.CENTER)
                setImageResource(R.drawable.ic_delete)
                imageTintList = ColorStateList.valueOf(dangerColor)
            }
            pillBtn.addView(trashIcon)

            popup = android.widget.PopupWindow(pillBtn, pillSizeW, pillSizeH, true).apply {
                isOutsideTouchable = true
                setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
                elevation = 16f * density
                setOnDismissListener {
                    mainHandler.removeCallbacks(dismissGroupChipTrashRunnable)
                    if (groupChipTrashPopup === this) {
                        groupChipTrashPopup = null
                    }
                }
            }
            groupChipTrashPopup = popup

            val loc = IntArray(2)
            anchor.getLocationInWindow(loc)
            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels
            val margin = (10 * density).toInt()
            val gap = (8 * density).toInt()

            val x: Int
            val y: Int
            if (isVertical) {
                x = if (placement == PrefsManager.TabBarPlacement.LEFT_VERTICAL) {
                    (loc[0] + anchor.width + gap).coerceIn(margin, (screenW - pillSizeW - margin).coerceAtLeast(margin))
                } else {
                    (loc[0] - pillSizeW - gap).coerceIn(margin, (screenW - pillSizeW - margin).coerceAtLeast(margin))
                }
                y = (loc[1] + (anchor.height - pillSizeH) / 2).coerceIn(
                    lastInsetTopPx + margin,
                    (screenH - lastSystemBottomPx - pillSizeH - margin).coerceAtLeast(lastInsetTopPx + margin)
                )
            } else {
                x = (loc[0] + (anchor.width - pillSizeW) / 2).coerceIn(
                    margin,
                    (screenW - pillSizeW - margin).coerceAtLeast(margin)
                )
                y = if (isTopStrip) {
                    (loc[1] + anchor.height + gap).coerceAtMost(
                        (screenH - lastSystemBottomPx - pillSizeH - margin).coerceAtLeast(lastInsetTopPx + margin)
                    )
                } else {
                    (loc[1] - pillSizeH - gap).coerceAtLeast(lastInsetTopPx + margin)
                }
            }

            popup.showAtLocation(binding.browserFrameWrapper, Gravity.NO_GRAVITY, x, y)
            mainHandler.removeCallbacks(dismissGroupChipTrashRunnable)
            mainHandler.postDelayed(dismissGroupChipTrashRunnable, 3000L)
        } catch (_: Throwable) {
        }
    }

    private fun updateUndoCloseBannerPosition() {
        val lp = binding.undoCloseTabBanner.layoutParams as? FrameLayout.LayoutParams ?: return
        val density = resources.displayMetrics.density
        val bottomOffset = if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
            lastSystemBottomPx + (74 * density).toInt()
        } else {
            val layoutMode = effectiveToolbarLayoutMode()
            val isBottomBarVisible = binding.evoToolbarContainer.visibility == View.VISIBLE &&
                layoutMode != PrefsManager.BrowserBarLayout.TOP
            val groupStripExtra = if (binding.groupTabStripBar.visibility == View.VISIBLE &&
                prefs.tabBarPlacement == PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL &&
                layoutMode != PrefsManager.BrowserBarLayout.TOP &&
                !isHomepageTabBarInline(PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL)
            ) {
                (50 * density).toInt()
            } else {
                0
            }
            if (isBottomBarVisible) {
                bottomToolbarGapPx() + visibleToolbarHeightPx(layoutMode) + groupStripExtra + (12 * density).toInt()
            } else {
                lastSystemBottomPx + (20 * density).toInt()
            }
        }
        if (lp.bottomMargin != bottomOffset) {
            lp.bottomMargin = bottomOffset
            binding.undoCloseTabBanner.layoutParams = lp
        }
    }

    private fun configureUndoCloseBannerSurface(dark: Boolean) {
        val isIncognito = activeTab()?.isIncognito == true
        val useLiquid = !prefs.liteModeEnabled && EvoThemeTokens.isLiquidGlassSearchBar(prefs)
        val style = if (useLiquid) {
            PrefsManager.SurfaceStyle.LIQUID_GLASS
        } else {
            PrefsManager.SurfaceStyle.OPAQUE
        }
        applyLiquidGlassFrostedSurface(
            view = binding.undoCloseTabBanner,
            backdropSource = binding.browserBackdropSource,
            style = style,
            isDark = dark,
            isIncognito = isIncognito,
            opaqueSurfaceColor = opaqueSurfaceColorForTheme(dark, isIncognito),
            blurRadiusDp = 24f,
            topCornerRadiusDp = 22f,
            bottomCornerRadiusDp = 22f,
            borderMode = FrostedBackdropView.BorderMode.ALL,
            forceLiquidGlass = useLiquid
        )
    }

    private fun hideUndoCloseTabBanner(animated: Boolean = true) {
        binding.undoCloseTabBanner.animate().cancel()
        if (!animated || binding.undoCloseTabBanner.visibility != View.VISIBLE) {
            binding.undoCloseTabBanner.visibility = View.GONE
            binding.undoCloseTabBanner.alpha = 1f
            binding.undoCloseTabBanner.translationY = 0f
            return
        }
        val slidePx = 14f * resources.displayMetrics.density
        binding.undoCloseTabBanner.animate()
            .alpha(0f)
            .translationY(slidePx)
            .setDuration(180L)
            .setInterpolator(PathInterpolator(0.32f, 0.72f, 0f, 1f))
            .withEndAction {
                binding.undoCloseTabBanner.visibility = View.GONE
                binding.undoCloseTabBanner.alpha = 1f
                binding.undoCloseTabBanner.translationY = 0f
            }
            .start()
    }

    private fun showUndoCloseTabBanner(tab: BrowserTab) {
        configureUndoCloseBannerSurface(isDarkUi())
        binding.tvUndoCloseTabLabel.text = "Tab closed"
        updateUndoCloseBannerPosition()
        val slidePx = 18f * resources.displayMetrics.density
        binding.undoCloseTabBanner.animate().cancel()
        binding.undoCloseTabBanner.alpha = 0f
        binding.undoCloseTabBanner.translationY = slidePx
        binding.undoCloseTabBanner.visibility = View.VISIBLE
        binding.undoCloseTabBanner.bringToFront()
        binding.undoCloseTabBanner.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(220L)
            .setInterpolator(PathInterpolator(0.32f, 0.72f, 0f, 1f))
            .start()
        mainHandler.removeCallbacks(undoCloseExpireRunnable)
        mainHandler.postDelayed(undoCloseExpireRunnable, 3500L)
    }

    private fun finalizePendingClosedTab() {
        mainHandler.removeCallbacks(undoCloseExpireRunnable)
        val pending = pendingClosedTab ?: return
        pendingClosedTab = null
        hideUndoCloseTabBanner(animated = true)
        disposeTabResources(pending.tab)
        if (pending.tab.isIncognito && tabs.none { it.isIncognito }) {
            FastDownloadEngine.clearIncognitoDownloads(this)
            incognitoDownloadNoticeShownInSession = false
        }
        schedulePersistTabs()
    }

    private fun restorePendingClosedTab() {
        mainHandler.removeCallbacks(undoCloseExpireRunnable)
        val pending = pendingClosedTab ?: return
        pendingClosedTab = null
        hideUndoCloseTabBanner(animated = true)

        val replacementId = pending.createdReplacementHomeTabId
        if (replacementId != null && tabs.size == 1 && tabs[0].id == replacementId && tabs[0].isHome) {
            val placeholder = tabs.removeAt(0)
            disposeTabResources(placeholder)
        }

        val restoreIdx = pending.originalIndex.coerceIn(0, tabs.size)
        tabs.add(restoreIdx, pending.tab)

        pending.tab.webView?.let { wv ->
            if (wv.parent == null) {
                binding.webContainer.addView(
                    wv,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
            wv.onResume()
        }

        val groupId = pending.previousGroupId
        if (groupId != null) {
            var group = tabGroups.firstOrNull { it.id == groupId }
            if (group == null && pending.previousGroupSnapshot != null) {
                group = pending.previousGroupSnapshot.copy(tabIds = mutableListOf())
                tabGroups.add(group)
            }
            if (group != null) {
                pending.tab.groupId = group.id
                if (!group.tabIds.contains(pending.tab.id)) {
                    group.tabIds.add(pending.groupOrderIndex.coerceIn(0, group.tabIds.size), pending.tab.id)
                }
            }
        }

        if (pending.wasActive || replacementId != null) {
            switchToTab(restoreIdx)
        } else {
            if (restoreIdx <= activeTabIndex) {
                activeTabIndex = (activeTabIndex + 1).coerceAtMost(tabs.lastIndex)
            }
            updateTabCount()
        }
        if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
            renderTabCards()
        }
        schedulePersistTabs()
    }

    private fun closeTabById(tabId: String, allowUndo: Boolean = true) {
        if (tabId in closingTabIds) return
        val liveIndex = tabs.indexOfFirst { it.id == tabId }
        if (liveIndex >= 0) {
            closeTab(liveIndex, allowUndo)
        }
    }

    private fun closeTab(index: Int, allowUndo: Boolean = true) {
        if (index !in tabs.indices) return
        val targetId = tabs[index].id
        if (!closingTabIds.add(targetId)) return
        try {
            if (allowUndo) {
                // Single-tab undo policy: closing another tab finalizes/disposes any prior pending tab immediately.
                finalizePendingClosedTab()
            }
            val liveIndex = tabs.indexOfFirst { it.id == targetId }
            if (liveIndex !in tabs.indices) return
            val wasActive = (liveIndex == activeTabIndex)
            val currentActive = activeTab()
            val prevGroupId = tabs[liveIndex].groupId
            val prevGroup = prevGroupId?.let { gId -> tabGroups.firstOrNull { it.id == gId } }
            val prevGroupSnapshot = prevGroup?.copy(tabIds = mutableListOf())
            val prevGroupOrderIdx = prevGroup?.tabIds?.indexOf(targetId)?.coerceAtLeast(0) ?: 0

            val removed = tabs.removeAt(liveIndex)
            if (wasActive) {
                activeTabIndex = -1
            } else if (liveIndex < activeTabIndex) {
                activeTabIndex = (activeTabIndex - 1).coerceAtLeast(0)
            }
            if (removed.id == lastActiveNormalTabId) {
                lastActiveNormalTabId = tabs.firstOrNull { !it.isIncognito }?.id
            }
            if (removed.id == lastActiveIncognitoTabId) {
                lastActiveIncognitoTabId = tabs.firstOrNull { it.isIncognito }?.id
            }
            toolbarContrastController.clearTabCache(removed.id)
            if (removed == customVideoOwnerTab && customVideoView != null) {
                exitFullscreenVideo()
            }

            if (allowUndo) {
                MediaPlaybackCoordinator.onTabClosed(this, removed.id)
                removed.webView?.let { wv ->
                    wv.onPause()
                    wv.visibility = View.INVISIBLE
                    wv.isClickable = false
                    wv.isFocusable = false
                }
            } else {
                disposeTabResources(removed)
            }

            removeTabFromGroup(removed, notifyStrip = false)

            var replacementId: String? = null
            val nextIndex = TabCloseHelper.resolveNeighbourIndex(
                remainingSize = tabs.size,
                closedIndex = liveIndex,
                wasActive = wasActive,
                parentIndex = removed.parentTab?.let { tabs.indexOf(it) } ?: -1,
                keptActiveIndex = currentActive?.let { tabs.indexOf(it) } ?: -1,
                fallbackActiveIndex = activeTabIndex
            )
            if (nextIndex < 0) {
                openNewTab(null, switchTo = true, isIncognito = false)
                replacementId = tabs.firstOrNull()?.id
            } else {
                switchToTab(nextIndex)
            }

            if (tabs.none { it.isIncognito }) {
                tabSwitcherFilterIncognito = false
            }

            if (allowUndo) {
                pendingClosedTab = PendingClosedTab(
                    tab = removed,
                    originalIndex = liveIndex,
                    wasActive = wasActive,
                    previousGroupId = prevGroupId,
                    previousGroupSnapshot = prevGroupSnapshot,
                    groupOrderIndex = prevGroupOrderIdx,
                    createdReplacementHomeTabId = replacementId
                )
                showUndoCloseTabBanner(removed)
            } else {
                if (tabs.none { it.isIncognito }) {
                    FastDownloadEngine.clearIncognitoDownloads(this)
                    incognitoDownloadNoticeShownInSession = false
                }
                schedulePersistTabs()
            }
        } finally {
            closingTabIds.remove(targetId)
        }
    }

    private fun removeTabFromGroup(tab: BrowserTab, notifyStrip: Boolean = true) {
        val gId = tab.groupId ?: return
        tab.groupId = null
        val group = tabGroups.firstOrNull { it.id == gId } ?: return
        group.tabIds.remove(tab.id)
        cleanupEmptyGroups()
        if (notifyStrip) {
            renderGroupTabStrip()
        }
    }

    private fun assignTabToGroup(tab: BrowserTab, targetGroupId: String?) {
        if (tab.groupId == targetGroupId) return
        removeTabFromGroup(tab, notifyStrip = false)
        if (targetGroupId != null) {
            val group = tabGroups.firstOrNull { it.id == targetGroupId } ?: return
            tab.groupId = group.id
            if (tab.id !in group.tabIds) {
                group.tabIds.add(tab.id)
            }
        }
        renderGroupTabStrip(scrollToTabId = if (targetGroupId != null && targetGroupId == activeTab()?.groupId) tab.id else null)
        schedulePersistTabs()
    }

    private fun cleanupEmptyGroups() {
        val liveIds = tabs.mapTo(HashSet()) { it.id }
        val iter = tabGroups.iterator()
        while (iter.hasNext()) {
            val g = iter.next()
            g.tabIds.retainAll(liveIds)
            if (g.tabIds.isEmpty()) {
                iter.remove()
            }
        }
    }

    private fun groupPaletteColors(): IntArray = intArrayOf(
        Color.parseColor("#0A84FF"),
        Color.parseColor("#30D158"),
        Color.parseColor("#FF9F0A"),
        Color.parseColor("#FF453A"),
        Color.parseColor("#BF5AF2"),
        Color.parseColor("#64D2FF")
    )

    private fun nextDefaultGroupColor(): Int {
        val palette = groupPaletteColors()
        return palette[tabGroups.size % palette.size]
    }

    private fun closeAllIncognitoTabs() {
        finalizePendingClosedTab()
        val incognitoIndices = tabs.indices.filter { tabs[it].isIncognito }.sortedDescending()
        for (idx in incognitoIndices) {
            val removed = tabs.removeAt(idx)
            removeTabFromGroup(removed, notifyStrip = false)
            disposeTabResources(removed)
        }
        runCatching { ProfileManager.getCookieManager(activeProfileId).flush() }
        FastDownloadEngine.clearIncognitoDownloads(this)
        incognitoDownloadNoticeShownInSession = false
        MediaPlaybackCoordinator.onIncognitoClosed(this)
        if (tabs.isEmpty()) {
            openNewTab(null, switchTo = true, isIncognito = false)
        } else {
            switchToTab(activeTabIndex.coerceIn(0, tabs.lastIndex))
        }
        schedulePersistTabs()
        EvoToast.show(this,R.string.closed_private_session, Toast.LENGTH_SHORT)
    }

    private fun closeAllTabs() {
        finalizePendingClosedTab()
        val all = tabs.toList()
        tabs.clear()
        tabGroups.clear()
        for (tab in all) {
            disposeTabResources(tab)
        }
        runCatching { ProfileManager.getCookieManager(activeProfileId).flush() }
        FastDownloadEngine.clearIncognitoDownloads(this)
        incognitoDownloadNoticeShownInSession = false
        MediaPlaybackCoordinator.stopAndClose(this)
        TabSessionStore.clearSessionAsync(this, activeProfileId)
        openNewTab(null, switchTo = true, isIncognito = false)
        EvoToast.show(this,R.string.closed_all_tabs, Toast.LENGTH_SHORT)
    }

    private fun updateTabCount() {
        val countText = tabs.size.toString()
        binding.tvTabCount.text = countText
        binding.tvCompactTabCount.text = countText
        binding.tvNavBarTabCount.text = countText
        binding.unifiedCapsuleContent.tvCapsuleTabCount.text = countText
    }

    private fun updateNavButtons() {
        val tab = activeTab()
        val canFwd = tab?.isHome == false && (tab.webView?.canGoForward() == true)
        val fwdAlpha = if (canFwd) 1f else 0.45f
        binding.btnBrowserForward.alpha = fwdAlpha
        binding.btnNavBarForward.alpha = fwdAlpha
    }

    private enum class ShieldState { FULL, PARTIAL, OFF }

    private fun currentShieldState(host: String? = activeTab()?.currentHost): ShieldState {
        if (!prefs.adBlockEnabled) return ShieldState.OFF
        val siteEnabled = prefs.isSiteShieldsEnabled(host)
        val allCoreOn = siteEnabled &&
            prefs.adBlockCosmeticEnabled &&
            prefs.adBlockPopupEnabled &&
            prefs.adBlockTrackerStripEnabled
        return if (allCoreOn) ShieldState.FULL else ShieldState.PARTIAL
    }

    private fun shieldStateColor(state: ShieldState = currentShieldState()): Int {
        return when (state) {
            ShieldState.FULL -> EvoGlassHelper.EMERALD_SECURITY
            ShieldState.PARTIAL -> Color.parseColor("#F59E0B")
            ShieldState.OFF -> Color.parseColor("#8E8E93")
        }
    }

    private fun updateShieldUi(count: Int = totalBlockedCount.get()) {
        val tab = activeTab()
        val state = currentShieldState(tab?.currentHost)
        val stateColor = shieldStateColor(state)
        val siteEnabled = prefs.isSiteShieldsEnabled(tab?.currentHost)
        val pageCount = tab?.blockedOnPage?.get() ?: 0
        val displayCount = if (tab?.isHome == false) pageCount else count

        binding.ivShield.setColorFilter(stateColor)
        binding.ivMiniShield.setColorFilter(stateColor)
        binding.ivShieldsPanelIcon.setColorFilter(stateColor)

        val currentUrl = tab?.webView?.url ?: tab?.savedUrl.orEmpty()
        val isSiteInsecure = tab?.isHome == false && (
            tab.hasSecurityError || currentUrl.startsWith("http://", ignoreCase = true)
            )
        val evoBadgeFgColor: Int
        when {
            state == ShieldState.OFF || !siteEnabled -> {
                evoBadgeFgColor = Color.parseColor("#FF3B30")
            }
            isSiteInsecure -> {
                evoBadgeFgColor = Color.parseColor("#FF9500")
            }
            state == ShieldState.PARTIAL -> {
                evoBadgeFgColor = Color.parseColor("#FF9500")
            }
            else -> {
                evoBadgeFgColor = Color.parseColor("#34C759")
            }
        }
        binding.unifiedCapsuleContent.btnUnifiedShield.background = null
        binding.unifiedCapsuleContent.ivUnifiedShield.setImageResource(R.drawable.ic_shield_evo)
        binding.unifiedCapsuleContent.ivUnifiedShield.setColorFilter(evoBadgeFgColor)
        binding.unifiedCapsuleContent.tvUnifiedEvoLabel.setTextColor(evoBadgeFgColor)

        binding.privacyDashboardCard.privacyAnalogArc.setTelemetry(
            blockedCount = prefs.totalBlockedLifetime + count,
            shieldsActive = prefs.adBlockEnabled
        )

        if (siteEnabled && displayCount > 0) {
            val badgeText = if (displayCount > 99) "99+" else displayCount.toString()
            binding.tvBlockedBadge.visibility = View.VISIBLE
            binding.tvBlockedBadge.setTextColor(stateColor)
            binding.tvBlockedBadge.text = badgeText
            binding.unifiedCapsuleContent.tvUnifiedBlockedBadge.visibility = View.GONE
        } else {
            binding.tvBlockedBadge.visibility = View.GONE
            binding.unifiedCapsuleContent.tvUnifiedBlockedBadge.visibility = View.GONE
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

    private fun promptAllowInsecureHttpOnce(view: WebView?, host: String, httpUrl: String) {
        val secondary = if (isDarkUi()) {
            Color.parseColor("#8E8E93")
        } else {
            Color.parseColor("#6E6E73")
        }
        val accent = activeAccentColor()
        showStyledModal(
            title = "HTTPS-Only Blocked",
            buildBody = { body ->
                body.addView(TextView(this).apply {
                    text = "$host attempted to load over an unencrypted HTTP connection. Open anyway for this session?"
                    textSize = 13.5f
                    setTextColor(if (isDarkUi()) Color.WHITE else Color.BLACK)
                })
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Go Back", secondary, secondary) {
                    closeCustomModal()
                })
                footer.addView(makeModalButton("Allow HTTP", Color.parseColor("#FF9500"), accent) {
                    sessionAllowedHttpHosts.add(host)
                    closeCustomModal()
                    view?.loadUrl(httpUrl)
                })
            }
        )
    }

    /**
     * M16: input must OPEN as a site whenever it is host-shaped — never fall through to
     * the search engine (a copied/pasted link must load the page itself, not a results page).
     */
    private fun isDirectUrlInput(input: String): Boolean {
        if (input.startsWith("http://", ignoreCase = true) || input.startsWith("https://", ignoreCase = true)) return true
        if (input.contains(' ') || input.contains('\n')) return false
        if (Patterns.WEB_URL.matcher(input).matches()) return true
        // Bare host with a path/query: WEB_URL can be strict — accept host-shaped input.
        val hostPart = input.substringBefore('/').substringBefore('?').substringBefore('#')
        val hostOnly = hostPart.substringBefore(':')
        if (!hostOnly.contains('.')) return false
        if (hostOnly.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))) return true
        val tld = hostOnly.substringAfterLast('.', "")
        if (tld.length < 2 || !tld.all { it.isLetter() }) return false
        return hostOnly.all { it.isLetterOrDigit() || it == '.' || it == '-' }
    }

    private fun loadInputOrUrl(rawInput: String, targetTab: BrowserTab? = activeTab()) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || targetTab == null) return

        binding.blurSuggestionsCard.visibility = View.GONE
        exitOmniboxEditState(clearFocus = true)
        val isDirectUrl = isDirectUrlInput(trimmed)

        val finalUrl = when {
            trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> {
                val host = try { Uri.parse(trimmed).host?.lowercase(Locale.US).orEmpty() } catch (_: Exception) { "" }
                if ((prefs.httpsOnlyMode || prefs.httpsUpgradeEnabled) &&
                    trimmed.startsWith("http://", ignoreCase = true) &&
                    host !in sessionAllowedHttpHosts
                ) {
                    if (prefs.httpsOnlyMode && host.isNotBlank()) recentlyUpgradedHttpsHosts.add(host)
                    trimmed.replaceFirst("http://", "https://", ignoreCase = true)
                } else {
                    trimmed
                }
            }
            isDirectUrl -> "https://$trimmed"
            prefs.youtubeSearchMode && targetTab.isHome ->
                "https://www.youtube.com/results?search_query=${URLEncoder.encode(trimmed, "UTF-8")}"
            else -> prefs.searchEngine.searchUrl + URLEncoder.encode(trimmed, "UTF-8")
        }
        val cleaned = AdBlockEngine.stripTrackingParams(finalUrl, prefs)
        val wv = ensureTabWebView(targetTab)
        applyDesktopModeSettings(wv.settings, prefs.browserDesktopMode)
        targetTab.savedUrl = cleaned
        targetTab.isLoading = true
        targetTab.loadProgress = 8
        if (targetTab == activeTab() && binding.browserHomeView.visibility == View.VISIBLE && binding.homeSearchPill.visibility == View.VISIBLE) {
            homeSearchProgressDrawable?.setProgress(8)
        }
        leaveHomeOnTab(targetTab)
        if (DebugPerfMonitor.isEnabled && targetTab == activeTab()) {
            val navHost = try { Uri.parse(cleaned).host } catch (_: Exception) { null }
            val upgraded = trimmed.startsWith("http://", ignoreCase = true) &&
                cleaned.startsWith("https://", ignoreCase = true)
            val cacheModeName = when (wv.settings.cacheMode) {
                WebSettings.LOAD_NO_CACHE -> "LOAD_NO_CACHE"
                WebSettings.LOAD_CACHE_ELSE_NETWORK -> "LOAD_CACHE_ELSE_NETWORK"
                WebSettings.LOAD_CACHE_ONLY -> "LOAD_CACHE_ONLY"
                else -> "LOAD_DEFAULT"
            }
            DebugPerfMonitor.onNavigationStart(
                host = navHost,
                httpsUpgraded = upgraded,
                httpsOnly = prefs.httpsOnlyMode,
                dnsMode = prefs.secureDnsProvider.name,
                cacheMode = cacheModeName,
                dohStats = SecureDnsEngine.getDebugDohStats()
            )
        }
        wv.loadUrl(cleaned)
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
                    result.add(HomeShortcut(id = id, title = title, url = url))
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun saveCustomShortcuts(list: List<HomeShortcut>) {
        val arr = JSONArray()
        list.filter { !it.isAddButton }.forEach { item ->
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

    private fun faviconDirForProfile(profileId: String = activeProfileId): File {
        val clean = ProfileManager.sanitizeProfileId(profileId)
        val dir = if (clean == ProfileManager.DEFAULT_PROFILE_ID) {
            File(filesDir, "favicons")
        } else {
            File(File(File(filesDir, "profiles"), clean), "favicons")
        }
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun faviconFileForHost(host: String): File {
        val dir = faviconDirForProfile(activeProfileId)
        return File(dir, "${host.lowercase(Locale.US).hashCode()}.png")
    }

    private fun loadCachedFavicon(url: String): Bitmap? {
        val host = try {
            Uri.parse(url).host?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } ?: return null
        val file = faviconFileForHost(host)
        if (!file.exists()) return null
        return try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFaviconIfMissing(url: String) {
        val host = try {
            Uri.parse(url).host?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } ?: return
        val file = faviconFileForHost(host)
        if (file.exists() || !faviconInFlight.add(host)) return

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val candidates = listOf(
                    "https://www.google.com/s2/favicons?domain=${URLEncoder.encode(host, "UTF-8")}&sz=128",
                    "https://$host/favicon.ico"
                )
                var savedBmp: Bitmap? = null
                for (iconUrl in candidates) {
                    try {
                        val conn = SecureDnsEngine.openConnection(iconUrl, this@BrowserActivity).apply {
                            connectTimeout = 4000
                            readTimeout = 4000
                            setRequestProperty("User-Agent", "Mozilla/5.0")
                        }
                        if (conn.responseCode in 200..299) {
                            val bmp = BitmapFactory.decodeStream(conn.inputStream)
                            if (bmp != null && bmp.width >= 16 && bmp.height >= 16) {
                                savedBmp = bmp
                                conn.disconnect()
                                break
                            }
                        }
                        conn.disconnect()
                    } catch (_: Exception) {
                    }
                }
                if (savedBmp != null) {
                    FileOutputStream(file).use { out ->
                        savedBmp.compress(Bitmap.CompressFormat.PNG, 95, out)
                    }
                    savedBmp.recycle()
                    withContext(Dispatchers.Main) {
                        if (!isFinishing && !isDestroyed) {
                            if (activeTab()?.isHome == true) {
                                renderHomeShortcuts()
                            }
                            val activeGid = activeTab()?.groupId
                            if (activeGid != null) {
                                val matchingTab = tabs.firstOrNull { tab ->
                                    tab.groupId == activeGid && !tab.isHome && !tab.isIncognito &&
                                        run {
                                            val u = tab.webView?.url ?: tab.savedUrl
                                            try {
                                                Uri.parse(u).host.equals(host, ignoreCase = true)
                                            } catch (_: Exception) {
                                                false
                                            }
                                        }
                                }
                                if (matchingTab != null) {
                                    matchingTab.faviconVersion++
                                    updateGroupTabChipFavicon(matchingTab)
                                }
                            }
                        }
                    }
                }
            } finally {
                faviconInFlight.remove(host)
            }
        }
    }

    private fun renderHomeShortcuts() {
        val container = binding.homeShortcutsContainer
        container.removeAllViews()

        val shortcuts = loadCustomShortcuts()
        shortcuts.add(HomeShortcut("add", getString(R.string.browser_add_shortcut), "", isAddButton = true))

        val dark = isDarkUi()
        val accentColor = activeAccentColor()
        val density = resources.displayMetrics.density
        val columns = prefs.homeFavoritesColumns
        val tileGap = ((if (columns == 5) 6 else 10) * density).toInt()
        val rowGap = (14 * density).toInt()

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

    private fun canonicalHostKey(rawUrl: String): String {
        return try {
            val host = Uri.parse(rawUrl).host?.lowercase(Locale.US)?.trimEnd('.').orEmpty()
            if (host.isNotBlank()) host.removePrefix("www.").removePrefix("m.") else rawUrl.lowercase(Locale.US)
        } catch (_: Exception) {
            rawUrl.lowercase(Locale.US)
        }
    }

    private fun renderFrequentlyVisited() {
        val countLimit = prefs.homeFrequentCount
        val sectionEnabled = prefs.isHomeSectionEnabled(PrefsManager.HomeSectionId.FREQUENTLY_VISITED)
        if (!sectionEnabled || countLimit <= 0) {
            binding.homeFrequentSection.visibility = View.GONE
            return
        }
        val favoriteHosts = loadCustomShortcuts()
            .map { canonicalHostKey(it.url) }
            .toSet()
        val dismissed = prefs.dismissedFrequentHosts
        val filteredFrequent = latestFrequent.filterNot { entry ->
            val key = canonicalHostKey(entry.url)
            BrowserViewModel.isSearchResultUrl(entry.url) ||
                key in favoriteHosts ||
                key in dismissed
        }
        if (filteredFrequent.isEmpty()) {
            binding.homeFrequentSection.visibility = View.GONE
            return
        }
        binding.homeFrequentSection.visibility = View.VISIBLE
        val container = binding.homeFrequentContainer
        container.removeAllViews()

        val dark = computeHomeIsDark()
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density
        val isIncognito = activeTab()?.isIncognito == true
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) liquidGlassPalette(dark, isIncognito) else null
        val primary = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.BLACK
        val secondary = glassPalette?.secondaryTextColor ?: if (dark) Color.parseColor("#98989D") else Color.parseColor("#8E8E93")
        val dividerCol = if (dark) Color.parseColor("#30FFFFFF") else Color.parseColor("#15000000")

        container.background = makeStartPageGlassDrawable(dark, 18f)
        container.clipToOutline = true
        container.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (view.width > 0 && view.height > 0) {
                    val r = minOf(18f * density, minOf(view.width, view.height) * 0.5f)
                    outline.setRoundRect(0, 0, view.width, view.height, r)
                }
            }
        }

        val items = filteredFrequent.take(countLimit)
        items.forEachIndexed { idx, entry ->
            val host = try {
                Uri.parse(entry.url).host?.removePrefix("www.") ?: entry.url
            } catch (_: Exception) {
                entry.url
            }
            val hostKey = canonicalHostKey(entry.url)
            val row = LinearLayout(this).apply {
            pressSpring()
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                setPadding((12 * density).toInt(), (10 * density).toInt(), (8 * density).toInt(), (10 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                setOnClickListener { loadInputOrUrl(entry.url) }
                setOnLongClickListener {
                    prefs.dismissFrequentHost(hostKey)
                    renderFrequentlyVisited()
                    EvoToast.show(this@BrowserActivity,(this@BrowserActivity).getString(R.string.removed_host, host), Toast.LENGTH_SHORT)
                    true
                }
            }

            val cachedFavicon = loadCachedFavicon(entry.url)
            val iconBoxSize = (36 * density).toInt()
            val iconSquircle = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(iconBoxSize, iconBoxSize).apply {
                    marginEnd = (12 * density).toInt()
                }
                background = if (cachedFavicon != null) null else makeStartPageGlassDrawable(dark, 11f)
                clipToOutline = true
                outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        if (view.width > 0 && view.height > 0) {
                            val r = minOf(11f * density, minOf(view.width, view.height) * 0.5f)
                            outline.setRoundRect(0, 0, view.width, view.height, r)
                        }
                    }
                }
            }
            if (cachedFavicon != null) {
                val iv = ImageView(this).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setPadding(0, 0, 0, 0)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageBitmap(cachedFavicon)
                }
                iconSquircle.addView(iv)
            } else {
                fetchFaviconIfMissing(entry.url)
                val letter = entry.title.ifBlank { host }.firstOrNull()?.uppercaseChar()?.toString() ?: "W"
                val badge = TextView(this).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    gravity = Gravity.CENTER
                    text = letter
                    textSize = 14f
                    setTextColor(primary)
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
                }
                iconSquircle.addView(badge)
            }

            val textCol = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                orientation = LinearLayout.VERTICAL
            }
            val tvTitle = TextView(this).apply {
                text = entry.title.ifBlank { host }
                textSize = 13.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(primary)
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 500)
            }
            val tvHost = TextView(this).apply {
                text = host
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(secondary)
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
            }
            textCol.addView(tvTitle)
            textCol.addView(tvHost)

            val btnRemove = android.widget.ImageButton(this).apply {
                val sz = (30 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                background = null
                setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
                setImageResource(R.drawable.ic_close)
                imageTintList = ColorStateList.valueOf(secondary)
                contentDescription = getString(R.string.browser_remove)
                setOnClickListener {
                    prefs.dismissFrequentHost(hostKey)
                    renderFrequentlyVisited()
                }
            }
            row.addView(iconSquircle)
            row.addView(textCol)
            row.addView(btnRemove)
            container.addView(row)

            if (idx < items.lastIndex) {
                val divider = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (0.5f * density).toInt().coerceAtLeast(1)
                    ).apply {
                        marginStart = (60 * density).toInt()
                        marginEnd = (12 * density).toInt()
                    }
                    setBackgroundColor(dividerCol)
                }
                container.addView(divider)
            }
        }
    }

    private fun buildShortcutTile(
        item: HomeShortcut,
        dark: Boolean,
        accentColor: Int,
        density: Float
    ): View {
        val homeDark = computeHomeIsDark(dark = dark, accentColor = accentColor)
        val tileBinding = ItemFavoriteSquircleBinding.inflate(layoutInflater)
        val cachedFavicon = if (item.isAddButton) null else loadCachedFavicon(item.url)
        val iconBoxSize = (48 * density).toInt()
        val squircleRadiusPx = 14f * density
        val iconLp = tileBinding.favoriteSquircleIconFrame.layoutParams
        iconLp.width = iconBoxSize
        iconLp.height = iconBoxSize
        tileBinding.favoriteSquircleIconFrame.layoutParams = iconLp
        val useGlassBackdrop = item.isAddButton || cachedFavicon == null
        tileBinding.favoriteSquircleIconFrame.background =
            if (useGlassBackdrop) makeStartPageGlassDrawable(homeDark, 14f) else null
        tileBinding.favoriteSquircleIconFrame.elevation = if (item.isAddButton || !useGlassBackdrop) 0f else 2.5f * density
        tileBinding.favoriteSquircleIconFrame.clipToOutline = true
        tileBinding.favoriteSquircleIconFrame.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, squircleRadiusPx)
            }
        }

        val homePalette = if (EvoThemeTokens.isLiquidGlass(prefs)) {
            liquidGlassPalette(homeDark, activeTab()?.isIncognito == true)
        } else {
            null
        }
        val labelColor = homePalette?.primaryTextColor ?: if (homeDark) Color.WHITE else Color.BLACK
        val mutedIconColor = labelColor

        if (item.isAddButton) {
            tileBinding.ivFavoriteAddPlus.visibility = View.VISIBLE
            tileBinding.ivFavoriteAddPlus.imageTintList = ColorStateList.valueOf(mutedIconColor)
            tileBinding.ivFavoriteFavicon.visibility = View.GONE
            tileBinding.tvFavoriteMonogram.visibility = View.GONE
        } else {
            tileBinding.ivFavoriteAddPlus.visibility = View.GONE
            if (cachedFavicon != null) {
                tileBinding.ivFavoriteFavicon.visibility = View.VISIBLE
                tileBinding.ivFavoriteFavicon.setPadding(0, 0, 0, 0)
                tileBinding.ivFavoriteFavicon.scaleType = ImageView.ScaleType.CENTER_CROP
                tileBinding.ivFavoriteFavicon.setImageBitmap(cachedFavicon)
                tileBinding.tvFavoriteMonogram.visibility = View.GONE
            } else {
                fetchFaviconIfMissing(item.url)
                tileBinding.ivFavoriteFavicon.visibility = View.GONE
                tileBinding.tvFavoriteMonogram.visibility = View.VISIBLE
                tileBinding.tvFavoriteMonogram.text =
                    item.title.firstOrNull()?.uppercaseChar()?.toString() ?: "W"
                tileBinding.tvFavoriteMonogram.setTextColor(labelColor)
                FontManager.applyTextStyle(tileBinding.tvFavoriteMonogram, this, weight = 700)
            }
        }

        tileBinding.tvFavoriteLabel.text = item.title
        tileBinding.tvFavoriteLabel.setTextColor(labelColor)
        FontManager.applyTextStyle(tileBinding.tvFavoriteLabel, this, weight = 700)
        tileBinding.tvFavoriteLabel.visibility = if (prefs.homeFavoritesLabels) View.VISIBLE else View.GONE

        val showRemoveBadge = isHomeFavoritesEditing && !item.isAddButton
        tileBinding.btnFavoriteRemoveBadge.visibility = if (showRemoveBadge) View.VISIBLE else View.GONE
        if (showRemoveBadge) {
            tileBinding.btnFavoriteRemoveBadge.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FF3B30"))
                setStroke((1.5f * density).toInt().coerceAtLeast(1), if (homeDark) Color.BLACK else Color.WHITE)
            }
            tileBinding.ivFavoriteRemoveIcon.imageTintList = ColorStateList.valueOf(Color.WHITE)
            tileBinding.btnFavoriteRemoveBadge.setOnClickListener {
                val updated = loadCustomShortcuts().filterNot { it.id == item.id }
                saveCustomShortcuts(updated)
                renderHomeShortcuts()
                renderFrequentlyVisited()
            }
        } else {
            tileBinding.btnFavoriteRemoveBadge.setOnClickListener(null)
        }

        tileBinding.root.setOnClickListener {
            if (item.isAddButton) {
                showShortcutEditorModal(existing = null)
            } else if (isHomeFavoritesEditing) {
                showShortcutEditorModal(existing = item)
            } else {
                loadInputOrUrl(item.url)
            }
        }

        if (!item.isAddButton) {
            tileBinding.root.setOnLongClickListener {
                showShortcutEditorModal(existing = item)
                true
            }
        }

        return tileBinding.root
    }

    private fun updateFavoritesEditButtonStyle(
        homeDark: Boolean,
        labelColor: Int = if (homeDark) Color.WHITE else Color.BLACK
    ) {
        FontManager.applyTextStyle(binding.btnFavoritesEdit, this, weight = 700)
        if (isHomeFavoritesEditing) {
            binding.btnFavoritesEdit.text = "Done"
            binding.btnFavoritesEdit.setTextColor(labelColor)
            val fill = if (homeDark) Color.argb(56, 255, 255, 255) else Color.argb(32, 0, 0, 0)
            binding.btnFavoritesEdit.background = makeStartPageGlassDrawable(homeDark, 999f, labelColor, fill)
        } else {
            binding.btnFavoritesEdit.text = "Edit"
            binding.btnFavoritesEdit.setTextColor(labelColor)
            binding.btnFavoritesEdit.background = makeStartPageGlassDrawable(homeDark, 999f)
        }
    }

    private fun setupCustomModalOverlay() {
        binding.customModalOverlay.setOnClickListener { closeCustomModal() }
        binding.customModalCard.setOnClickListener { }
        binding.btnCustomModalClose.setOnClickListener { closeCustomModal() }
    }

    private fun closeCustomModal() {
        binding.customModalOverlay.visibility = View.GONE
        binding.customModalBody.removeAllViews()
        binding.customModalFooter.removeAllViews()
        hideKeyboard()
        updateBarVisibilityForActiveTab()
        if (isAppModeFullscreenActive && canAutoHideAppModeBar()) {
            mainHandler.removeCallbacks(appModeHideRunnable)
            mainHandler.postDelayed(appModeHideRunnable, 1200L)
        }
    }

    private fun showStyledModal(
        title: String,
        buildBody: (LinearLayout) -> Unit,
        buildFooter: (LinearLayout) -> Unit
    ) {
        applyVisualTheme()
        binding.tvCustomModalTitle.text = title
        binding.customModalBody.removeAllViews()
        binding.customModalFooter.removeAllViews()
        buildBody(binding.customModalBody)
        buildFooter(binding.customModalFooter)
        FontManager.applyToViewTree(binding.customModalOverlay, this, "BrowserActivity.Modal")
        binding.customModalOverlay.visibility = View.VISIBLE
        binding.customModalOverlay.bringToFront()
        updateBarVisibilityForActiveTab()
    }

    private fun showClearBrowsingDataDialog() {
        val density = resources.displayMetrics.density
        val dark = isDarkUi()
        val isIncognito = activeTab()?.isIncognito == true
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) liquidGlassPalette(dark, isIncognito) else null
        val primary = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.BLACK
        val secondary = glassPalette?.secondaryTextColor ?: if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val danger = Color.parseColor("#FF3B30")
        val accent = activeAccentColor()

        val ranges = ClearBrowsingDataHelper.HistoryTimeRange.entries
        var selectedRange = ClearBrowsingDataHelper.HistoryTimeRange.ALL_TIME

        lateinit var cbHistory: CheckBox
        lateinit var cbCache: CheckBox
        lateinit var btnConfirm: TextView

        fun currentSelection(): ClearBrowsingDataHelper.ClearSelection {
            return ClearBrowsingDataHelper.ClearSelection(
                history = cbHistory.isChecked,
                cache = cbCache.isChecked,
                cookies = false,
                siteStorage = false,
                sitePermissions = false,
                autofillFormData = false,
                httpAuth = false,
                downloadList = false,
                historyTimeRange = selectedRange
            )
        }

        fun refreshState() {
            val count = (if (cbHistory.isChecked) 1 else 0) + (if (cbCache.isChecked) 1 else 0)
            btnConfirm.text = if (count > 0) "Clear ($count)" else "Clear"
            btnConfirm.isEnabled = count > 0
            btnConfirm.alpha = if (count > 0) 1f else 0.45f
        }

        fun makeCheck(label: String, checked: Boolean): CheckBox {
            return CheckBox(this).apply {
                text = label
                isChecked = checked
                textSize = 14f
                setTextColor(primary)
                buttonTintList = ColorStateList.valueOf(accent)
                setPadding((4 * density).toInt(), (6 * density).toInt(), 0, (6 * density).toInt())
                setOnCheckedChangeListener { _, _ -> refreshState() }
            }
        }

        showStyledModal(
            title = "Clear history & cache",
            buildBody = { body ->
                val content = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                }

                content.addView(TextView(this).apply {
                    text = "History time range"
                    textSize = 12f
                    setTextColor(secondary)
                })
                val spinner = Spinner(this).apply {
                    // M33: the time-range dropdown rides the transparency slider — frost-glass
                    // popup (same overlayColor fill as the menu sheet) instead of the opaque
                    // system popup.
                    setPopupBackgroundDrawable(
                        android.graphics.drawable.GradientDrawable().apply {
                            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                            cornerRadius = 14f * density
                            setColor(EvoGlassHelper.overlayColor(this@BrowserActivity, dark, isIncognito))
                            setStroke(
                                (1f * density).roundToInt().coerceAtLeast(1),
                                EvoThemeTokens.rimColor(dark)
                            )
                        }
                    )
                    val labels = ranges.map { it.label }
                    adapter = object : ArrayAdapter<String>(
                        this@BrowserActivity,
                        android.R.layout.simple_spinner_dropdown_item,
                        labels
                    ) {
                        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                            val v = super.getView(position, convertView, parent) as TextView
                            v.setTextColor(primary)
                            v.textSize = 13.5f
                            FontManager.applyTextStyle(v, this@BrowserActivity, weight = 400)
                            return v
                        }

                        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                            val v = super.getDropDownView(position, convertView, parent) as TextView
                            v.setTextColor(if (dark) Color.WHITE else Color.BLACK)
                            // M33: transparent items so the frost popup background shows through.
                            v.setBackgroundColor(Color.TRANSPARENT)
                            FontManager.applyTextStyle(v, this@BrowserActivity, weight = 400)
                            return v
                        }
                    }
                    setSelection(ranges.indexOf(ClearBrowsingDataHelper.HistoryTimeRange.ALL_TIME))
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                            selectedRange = ranges[position]
                        }
                        override fun onNothingSelected(parent: AdapterView<*>?) {}
                    }
                }
                content.addView(spinner)

                content.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        1
                    ).apply {
                        topMargin = (6 * density).toInt()
                        bottomMargin = (6 * density).toInt()
                    }
                    setBackgroundColor(if (dark) Color.argb(40, 255, 255, 255) else Color.argb(26, 0, 0, 0))
                })

                cbHistory = makeCheck("History", true)
                cbCache = makeCheck("Cache", true)
                content.addView(cbHistory)
                content.addView(cbCache)

                content.addView(TextView(this).apply {
                    text = "Keeps cookies, logins, bookmarks, open tabs, wallpaper, and settings."
                    textSize = 11.5f
                    setTextColor(secondary)
                    setPadding((4 * density).toInt(), (8 * density).toInt(), 0, 0)
                })

                body.addView(content)
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) {
                    closeCustomModal()
                })
                btnConfirm = makeModalButton("Clear (2)", danger, danger) {
                    val sel = currentSelection()
                    if (!sel.history && !sel.cache) return@makeModalButton
                    closeCustomModal()
                    ClearBrowsingDataHelper.executeClear(
                        context = this,
                        webViews = tabs.mapNotNull { it.webView },
                        viewModel = viewModel,
                        prefs = prefs,
                        selection = sel,
                        profileId = activeProfileId
                    ) { clearedLabels ->
                        runOnUiThread {
                            if (sel.history) {
                                if (sel.historyTimeRange == ClearBrowsingDataHelper.HistoryTimeRange.ALL_TIME) {
                                    latestFrequent = emptyList()
                                    latestHistory = emptyList()
                                }
                                renderFrequentlyVisited()
                                updateNavButtons()
                            }
                            val msg = if (clearedLabels.isEmpty()) {
                                "Nothing selected"
                            } else {
                                "Cleared ${clearedLabels.joinToString(" & ")}"
                            }
                            EvoToast.show(this, msg, Toast.LENGTH_SHORT)
                        }
                    }
                }
                footer.addView(btnConfirm)
                refreshState()
            }
        )
    }

    private fun makeModalButton(label: String, textColor: Int, borderAccent: Int, onClick: () -> Unit): TextView {
        val density = resources.displayMetrics.density
        val dark = isDarkUi()
        return TextView(this).apply {
            text = label
            textSize = 13f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(textColor)
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
            background = makeGlassCardDrawable(dark, borderAccent, 12f, 65)
            gravity = Gravity.CENTER
            setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = (8 * density).toInt()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeModalInput(hintText: String, initialValue: String = "", multiLine: Boolean = false): EditText {
        val density = resources.displayMetrics.density
        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val hintColor = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val inputFill = if (dark) Color.parseColor("#2C2C2E") else Color.parseColor("#F2F2F7")
        return EditText(this).apply {
            hint = hintText
            setText(initialValue)
            setTextColor(primary)
            setHintTextColor(hintColor)
            textSize = 14f
            background = makeGlassCardDrawable(dark, activeAccentColor(), 12f, 30, inputFill)
            setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
            if (!multiLine) {
                setSingleLine()
            } else {
                minLines = 4
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (10 * density).toInt()
            }
        }
    }

    private fun showShortcutEditorModal(existing: HomeShortcut?) {
        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density

        lateinit var etName: EditText
        lateinit var etUrl: EditText

        showStyledModal(
            title = if (existing == null) {
                getString(R.string.browser_add_shortcut_title)
            } else {
                getString(R.string.browser_edit_shortcut_title)
            },
            buildBody = { body ->
                etName = makeModalInput(getString(R.string.browser_shortcut_name_hint), existing?.title.orEmpty())
                etUrl = makeModalInput(getString(R.string.browser_shortcut_url_hint), existing?.url.orEmpty())
                body.addView(etName)
                body.addView(etUrl)

                if (existing != null) {
                    val reorderRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, (4 * density).toInt(), 0, 0)
                    }
                    val tvPos = TextView(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        text = "Position"
                        textSize = 13f
                        setTextColor(secondary)
                    }
                    val btnLeft = makeModalButton("◀ Left", primary, accent) {
                        val list = loadCustomShortcuts()
                        val idx = list.indexOfFirst { it.id == existing.id }
                        if (idx > 0) {
                            val item = list.removeAt(idx)
                            list.add(idx - 1, item)
                            saveCustomShortcuts(list)
                            renderHomeShortcuts()
                        }
                    }
                    val btnRight = makeModalButton("Right ▶", primary, accent) {
                        val list = loadCustomShortcuts()
                        val idx = list.indexOfFirst { it.id == existing.id }
                        if (idx >= 0 && idx < list.lastIndex) {
                            val item = list.removeAt(idx)
                            list.add(idx + 1, item)
                            saveCustomShortcuts(list)
                            renderHomeShortcuts()
                        }
                    }
                    val btnDrag = makeModalButton("Reorder", primary, accent) {
                        closeCustomModal()
                        showReorderFavoritesModal()
                    }
                    reorderRow.addView(tvPos)
                    reorderRow.addView(btnLeft)
                    reorderRow.addView(btnRight)
                    reorderRow.addView(btnDrag)
                    body.addView(reorderRow)
                }
            },
            buildFooter = { footer ->
                if (existing != null) {
                    footer.addView(makeModalButton(getString(R.string.browser_remove), Color.parseColor("#FF3B30"), Color.parseColor("#FF3B30")) {
                        val updated = loadCustomShortcuts().filterNot { it.id == existing.id }
                        saveCustomShortcuts(updated)
                        closeCustomModal()
                        renderHomeShortcuts()
                        renderFrequentlyVisited()
                    })
                }
                footer.addView(makeModalButton("Cancel", secondary, secondary) {
                    closeCustomModal()
                })
                footer.addView(makeModalButton(getString(R.string.browser_add), accent, accent) {
                    val rawTitle = etName.text?.toString()?.trim().orEmpty()
                    val rawUrl = etUrl.text?.toString()?.trim().orEmpty()
                    if (rawUrl.isBlank()) return@makeModalButton
                    val normalizedUrl = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) {
                        rawUrl
                    } else {
                        "https://$rawUrl"
                    }
                    val title = rawTitle.ifBlank { Uri.parse(normalizedUrl).host ?: normalizedUrl }
                    val list = loadCustomShortcuts()
                    if (existing == null) {
                        list.add(
                            HomeShortcut(
                                id = "custom_${System.currentTimeMillis()}",
                                title = title,
                                url = normalizedUrl
                            )
                        )
                    } else {
                        val idx = list.indexOfFirst { it.id == existing.id }
                        if (idx >= 0) {
                            list[idx] = existing.copy(title = title, url = normalizedUrl)
                        }
                    }
                    saveCustomShortcuts(list)
                    closeCustomModal()
                    renderHomeShortcuts()
                    renderFrequentlyVisited()
                })
            }
        )
    }

    private fun showReorderFavoritesModal() {
        val list = loadCustomShortcuts()
        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density

        showStyledModal(
            title = "Reorder Favorites",
            buildBody = { body ->
                val hint = TextView(this).apply {
                    text = "Drag rows to reorder, or tap delete to remove."
                    textSize = 12f
                    setTextColor(secondary)
                    setPadding(0, 0, 0, (8 * density).toInt())
                }
                body.addView(hint)

                val rv = RecyclerView(this).apply {
                    layoutManager = LinearLayoutManager(this@BrowserActivity)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (resources.displayMetrics.heightPixels * 0.42f).toInt()
                    )
                }

                lateinit var touchHelper: ItemTouchHelper
                val adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                    override fun getItemCount(): Int = list.size
                    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                        val row = LinearLayout(parent.context).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            background = makeGlassCardDrawable(dark, accent, 12f, 24)
                            setPadding((12 * density).toInt(), (10 * density).toInt(), (8 * density).toInt(), (10 * density).toInt())
                            layoutParams = RecyclerView.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply {
                                bottomMargin = (6 * density).toInt()
                            }
                        }
                        val tvHandle = TextView(parent.context).apply {
                            id = android.R.id.icon1
                            text = "≡"
                            textSize = 18f
                            setTextColor(secondary)
                            setPadding(0, 0, (10 * density).toInt(), 0)
                            FontManager.applyTextStyle(this, parent.context, weight = 400)
                        }
                        val tvTitle = TextView(parent.context).apply {
                            id = android.R.id.text1
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            textSize = 13.5f
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                            setTextColor(primary)
                            FontManager.applyTextStyle(this, parent.context, weight = 400)
                        }
                        val btnDel = android.widget.ImageButton(parent.context).apply {
                            id = android.R.id.button1
                            val sz = (30 * density).toInt()
                            layoutParams = LinearLayout.LayoutParams(sz, sz)
                            background = null
                            setImageResource(R.drawable.ic_close)
                            imageTintList = ColorStateList.valueOf(Color.parseColor("#FF453A"))
                            setPadding((7 * density).toInt(), (7 * density).toInt(), (7 * density).toInt(), (7 * density).toInt())
                        }
                        row.addView(tvHandle)
                        row.addView(tvTitle)
                        row.addView(btnDel)
                        return object : RecyclerView.ViewHolder(row) {}
                    }

                    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                        val item = list[position]
                        val row = holder.itemView as LinearLayout
                        row.findViewById<TextView>(android.R.id.text1).text = item.title
                        row.findViewById<TextView>(android.R.id.icon1).setOnTouchListener { _, ev ->
                            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                                touchHelper.startDrag(holder)
                            }
                            false
                        }
                        row.setOnLongClickListener {
                            touchHelper.startDrag(holder)
                            true
                        }
                        row.findViewById<android.widget.ImageButton>(android.R.id.button1).setOnClickListener { btn ->
                            val pos = holder.bindingAdapterPosition
                            if (pos != RecyclerView.NO_POSITION && pos in list.indices) {
                                btn.isEnabled = false
                                list.removeAt(pos)
                                notifyItemRemoved(pos)
                            }
                        }
                    }
                }

                touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
                    ItemTouchHelper.UP or ItemTouchHelper.DOWN,
                    0
                ) {
                    override fun onMove(
                        recyclerView: RecyclerView,
                        viewHolder: RecyclerView.ViewHolder,
                        target: RecyclerView.ViewHolder
                    ): Boolean {
                        val from = viewHolder.bindingAdapterPosition
                        val to = target.bindingAdapterPosition
                        if (from in list.indices && to in list.indices) {
                            Collections.swap(list, from, to)
                            adapter.notifyItemMoved(from, to)
                            return true
                        }
                        return false
                    }

                    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
                })
                touchHelper.attachToRecyclerView(rv)
                rv.adapter = adapter
                body.addView(rv)
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) {
                    closeCustomModal()
                })
                footer.addView(makeModalButton("Save", accent, accent) {
                    saveCustomShortcuts(list)
                    closeCustomModal()
                    renderHomeShortcuts()
                    renderFrequentlyVisited()
                })
            }
        )
    }

    private fun hideKeyboard() {
        isOmniboxEditing = false
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etBrowserUrl.windowToken, 0)
        imm.hideSoftInputFromWindow(binding.etHomeUrl.windowToken, 0)
        binding.etBrowserUrl.clearFocus()
        binding.etHomeUrl.clearFocus()
        binding.blurSuggestionsCard.visibility = View.GONE
        updateAddressBarTextForCurrentFocus()
        applyToolbarLayout()
        updateOmniboxSecurityIcon()
    }

    private fun setupBottomSheetMenu() {
        binding.bottomSheetDimScrim.setOnClickListener {
            if (isToolsFolderOpen) {
                closeToolsFolderOverlay()
            } else {
                closeBottomSheetMenu()
            }
        }
        binding.btnSheetClose.setOnClickListener { closeBottomSheetMenu() }
        binding.toolsFolderOverlay.setOnClickListener { closeToolsFolderOverlay() }
        binding.toolsFolderCard.setOnClickListener { }
        binding.btnToolsFolderClose.setOnClickListener { closeToolsFolderOverlay() }

        binding.btnSheetEditToggle.setOnClickListener { setSheetEditMode(!isSheetEditMode) }
        binding.btnToolsFolderEdit.setOnClickListener { setSheetEditMode(!isSheetEditMode) }
        binding.btnSheetResetDefault.setOnClickListener {
            sheetDragController?.cancelIfDragging()
            val (defaultMain, defaultTools) = prefs.resetSheetLayoutToDefault()
            sheetMainTiles.clear()
            sheetMainTiles.addAll(defaultMain)
            sheetToolsTiles.clear()
            sheetToolsTiles.addAll(defaultTools)
            if (isToolsFolderOpen) {
                closeToolsFolderOverlay(immediate = true)
            }
            renderBottomSheetMenu()
            updateBottomSheetMetrics()
            EvoToast.show(this, getString(R.string.sheet_reset_done), Toast.LENGTH_SHORT)
        }

        binding.bottomSheetContent.sheetSurface = binding.blurBottomSheetMenu
        binding.bottomSheetContent.scrimView = binding.bottomSheetDimScrim
        binding.bottomSheetContent.scrollableChild = binding.sheetMenuRecycler
        binding.bottomSheetContent.canStartSheetDrag = {
            !isSheetEditMode && !isToolsFolderOpen && sheetDragController?.isDragging != true
        }
        binding.bottomSheetContent.onDismissRequested = { closeBottomSheetMenu() }

        val themeProvider: () -> SheetTileGridAdapter.ThemeSnapshot = {
            val isIncognito = activeTab()?.isIncognito == true
            val dark = isDarkUi()
            val palette = if (EvoThemeTokens.isLiquidGlass(prefs)) liquidGlassPalette(dark, isIncognito) else null
            SheetTileGridAdapter.ThemeSnapshot(
                isDark = dark,
                isIncognito = isIncognito,
                primaryText = palette?.primaryTextColor ?: if (dark) Color.WHITE else Color.BLACK,
                secondaryText = palette?.secondaryTextColor ?: if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#55555E"),
                accentColor = activeAccentColor()
            )
        }

        val mainAdapter = SheetTileGridAdapter(
            context = this,
            isToolsFolderAdapter = false,
            tileSpecProvider = { id -> buildSheetTileSpec(id) },
            toolsPreviewProvider = { sheetToolsTiles.toList() },
            themeProvider = themeProvider,
            showLabelsProvider = { prefs.showMenuSheetLabels },
            onTileClick = { id ->
                if (id == PrefsManager.SheetTileId.TOOLS) {
                    openToolsFolderOverlay()
                } else if (!isSheetEditMode) {
                    triggerSheetTileAction(id)
                }
            },
            onRequestStartDrag = { id, tileView, rawX, rawY, enterEditFirst ->
                if (tileView.isAttachedToWindow) {
                    try {
                        sheetDragController?.startDrag(
                            tileId = id,
                            sourceTileView = tileView,
                            rawX = rawX,
                            rawY = rawY,
                            fromToolsFolder = false,
                            enterEditFirst = enterEditFirst && !isSheetEditMode
                        )
                    } catch (e: Exception) {
                        
                    }
                }
            }
        )

        val toolsAdapter = SheetTileGridAdapter(
            context = this,
            isToolsFolderAdapter = true,
            tileSpecProvider = { id -> buildSheetTileSpec(id) },
            toolsPreviewProvider = { emptyList() },
            themeProvider = themeProvider,
            showLabelsProvider = { prefs.showMenuSheetLabels },
            onTileClick = { id ->
                if (!isSheetEditMode) {
                    closeToolsFolderOverlay(immediate = true)
                    triggerSheetTileAction(id)
                }
            },
            onRequestStartDrag = { id, tileView, rawX, rawY, enterEditFirst ->
                if (tileView.isAttachedToWindow) {
                    try {
                        sheetDragController?.startDrag(
                            tileId = id,
                            sourceTileView = tileView,
                            rawX = rawX,
                            rawY = rawY,
                            fromToolsFolder = true,
                            enterEditFirst = enterEditFirst && !isSheetEditMode
                        )
                    } catch (e: Exception) {
                        
                    }
                }
            }
        )

        sheetMainAdapter = mainAdapter
        sheetToolsAdapter = toolsAdapter

        binding.sheetMenuRecycler.apply {
            layoutManager = GridLayoutManager(this@BrowserActivity, sheetColumnCount.coerceAtLeast(5))
            adapter = mainAdapter
            itemAnimator = null
            setHasFixedSize(false)
        }
        binding.toolsFolderRecycler.apply {
            layoutManager = GridLayoutManager(this@BrowserActivity, 4)
            adapter = toolsAdapter
            itemAnimator = null
            setHasFixedSize(false)
        }

        sheetDragController = SheetTileDragController(
            context = this,
            dragHost = binding.bottomSheetMenuOverlay,
            dragLayer = binding.sheetDragLayer,
            mainRecycler = binding.sheetMenuRecycler,
            toolsRecycler = binding.toolsFolderRecycler,
            toolsCard = binding.toolsFolderCard,
            mainAdapter = mainAdapter,
            toolsAdapter = toolsAdapter,
            isToolsFolderOpen = { isToolsFolderOpen },
            onEnterEditModeAfterDragStart = {
                setSheetEditMode(true, cancelDragIfActive = false)
            },
            onCloseToolsFolderMidDrag = {
                closeToolsFolderOverlay(immediate = true)
            },
            onMoveIntoTools = { tileId ->
                if (tileId != PrefsManager.SheetTileId.TOOLS) {
                    sheetMainTiles.remove(tileId)
                    if (tileId !in sheetToolsTiles) {
                        sheetToolsTiles.add(tileId)
                    }
                    syncAdaptersFromBackingLists()
                }
            },
            onDragOutFromToolsToMain = { tileId, targetIdx ->
                sheetToolsTiles.remove(tileId)
                sheetMainTiles.remove(tileId)
                val insertAt = targetIdx.coerceIn(0, sheetMainTiles.size)
                sheetMainTiles.add(insertAt, tileId)
                syncAdaptersFromBackingLists()
            },
            onLayoutChangedPersist = {
                syncBackingListsFromAdapters()
                prefs.saveSheetLayout(sheetMainTiles, sheetToolsTiles)
            }
        )

        reloadSheetLayoutFromPrefs()
        renderBottomSheetMenu()
    }

    private fun reloadSheetLayoutFromPrefs() {
        val (loadedMain, loadedTools) = prefs.getSheetLayout()
        sheetMainTiles.clear()
        sheetMainTiles.addAll(loadedMain)
        sheetToolsTiles.clear()
        sheetToolsTiles.addAll(loadedTools)
    }

    private fun visibleMainTiles(): List<PrefsManager.SheetTileId> = sheetMainTiles.toList()

    private fun visibleToolsTiles(): List<PrefsManager.SheetTileId> = sheetToolsTiles.toList()

    private fun syncAdaptersFromBackingLists() {
        sheetMainAdapter?.let { adapter ->
            adapter.items.clear()
            adapter.items.addAll(visibleMainTiles())
            adapter.notifyDataSetChanged()
        }
        sheetToolsAdapter?.let { adapter ->
            adapter.items.clear()
            adapter.items.addAll(visibleToolsTiles())
            adapter.notifyDataSetChanged()
        }
    }

    private fun syncBackingListsFromAdapters() {
        sheetMainAdapter?.let { adapter ->
            sheetMainTiles.clear()
            sheetMainTiles.addAll(adapter.items)
        }
        sheetToolsAdapter?.let { adapter ->
            sheetToolsTiles.clear()
            sheetToolsTiles.addAll(adapter.items)
        }
    }

    private fun setSheetEditMode(editing: Boolean, cancelDragIfActive: Boolean = true) {
        if (!editing) {
            if (cancelDragIfActive) {
                sheetDragController?.cancelIfDragging()
            }
            syncBackingListsFromAdapters()
            prefs.saveSheetLayout(sheetMainTiles, sheetToolsTiles)
        }
        isSheetEditMode = editing
        sheetMainAdapter?.isEditMode = editing
        sheetToolsAdapter?.isEditMode = editing
        binding.btnSheetEditToggle.text = getString(if (editing) R.string.sheet_done else R.string.sheet_edit)
        binding.btnToolsFolderEdit.text = getString(if (editing) R.string.sheet_done else R.string.sheet_edit)
        binding.btnSheetResetDefault.visibility = if (editing) View.VISIBLE else View.GONE
        binding.tvToolsFolderHint.visibility = if (editing && isToolsFolderOpen) View.VISIBLE else View.GONE
        renderBottomSheetMenu()
        updateBottomSheetMetrics()
    }

    private fun buildSheetTileSpec(id: PrefsManager.SheetTileId): SheetTileSpec {
        return when (id) {
            PrefsManager.SheetTileId.TOOLS -> SheetTileSpec(id, getString(R.string.sheet_tools_title), R.drawable.ic_tools_folder)
            PrefsManager.SheetTileId.NEW_TAB -> SheetTileSpec(id, getString(R.string.browser_new_tab), R.drawable.ic_plus)
            PrefsManager.SheetTileId.PRIVATE_TAB -> SheetTileSpec(id, getString(R.string.menu_private_tab), R.drawable.ic_incognito, fixedTint = privateAccentColor())
            PrefsManager.SheetTileId.SHIELDS -> SheetTileSpec(id, getString(R.string.browser_adblock_shields), R.drawable.ic_shield, fixedTint = shieldStateColor())
            PrefsManager.SheetTileId.ADD_BOOKMARK -> SheetTileSpec(id, getString(R.string.browser_bookmark_this), R.drawable.ic_bookmark_add)
            PrefsManager.SheetTileId.ADD_TO_HOME -> SheetTileSpec(id, getString(R.string.browser_add_to_home_screen), R.drawable.ic_home_pin)
            PrefsManager.SheetTileId.DESKTOP_SITE -> SheetTileSpec(id, getString(R.string.menu_desktop_site), R.drawable.ic_desktop, isToggle = true, isChecked = prefs.browserDesktopMode)
            PrefsManager.SheetTileId.FIND_IN_PAGE -> SheetTileSpec(id, getString(R.string.browser_find_in_page), R.drawable.ic_find)
            PrefsManager.SheetTileId.READER -> SheetTileSpec(id, getString(R.string.menu_reader), R.drawable.ic_reader)
            PrefsManager.SheetTileId.SETTINGS -> SheetTileSpec(id, getString(R.string.menu_themes_settings), R.drawable.ic_appearance)
            PrefsManager.SheetTileId.TRANSLATE -> SheetTileSpec(id, getString(R.string.selection_action_translate), R.drawable.ic_translate)
            PrefsManager.SheetTileId.SCREENSHOT -> SheetTileSpec(id, getString(R.string.browser_screenshot), R.drawable.ic_screenshot)
            PrefsManager.SheetTileId.VIEW_SOURCE -> SheetTileSpec(id, getString(R.string.menu_view_source), R.drawable.ic_code)
            PrefsManager.SheetTileId.AUTO_FULLSCREEN_SITE -> SheetTileSpec(
                id = id,
                title = getString(R.string.browser_menu_fullscreen),
                iconRes = R.drawable.ic_fullscreen,
                isToggle = true,
                isChecked = shouldPersistentlyFullscreenTab()
            )
            PrefsManager.SheetTileId.BLOCK_IMAGES -> SheetTileSpec(id, getString(R.string.menu_block_images), R.drawable.ic_data_saver, isToggle = true, isChecked = prefs.dataSaverEnabled)
            PrefsManager.SheetTileId.CLEAR_DATA -> SheetTileSpec(id, getString(R.string.browser_clear_cache), R.drawable.ic_delete, fixedTint = Color.parseColor("#FF3B30"))
            PrefsManager.SheetTileId.BOOKMARKS -> SheetTileSpec(id, getString(R.string.browser_bookmarks), R.drawable.ic_bookmark)
            PrefsManager.SheetTileId.HISTORY -> SheetTileSpec(id, getString(R.string.browser_history), R.drawable.ic_history)
            PrefsManager.SheetTileId.DOWNLOADS -> SheetTileSpec(id, getString(R.string.section_downloads), R.drawable.ic_download)
            PrefsManager.SheetTileId.SAVED_PASSWORDS -> SheetTileSpec(id, getString(R.string.saved_passwords_title), R.drawable.ic_key)
            PrefsManager.SheetTileId.TIME_MACHINE -> SheetTileSpec(id, getString(R.string.time_machine_title), R.drawable.ic_fast_rewind)
            PrefsManager.SheetTileId.DEEP_SEARCH -> SheetTileSpec(id, getString(R.string.deep_search_title), R.drawable.ic_search)
            PrefsManager.SheetTileId.SITE_SETTINGS -> SheetTileSpec(id, getString(R.string.menu_page_info_site_settings), R.drawable.ic_info)
            PrefsManager.SheetTileId.SECURE_DNS -> SheetTileSpec(id, getString(R.string.menu_secure_dns), R.drawable.ic_shield, fixedTint = activeAccentColor())
            PrefsManager.SheetTileId.CUSTOMIZE_START_PAGE -> SheetTileSpec(id, getString(R.string.start_page_settings_title), R.drawable.ic_appearance)
            PrefsManager.SheetTileId.THEME_TOGGLE -> SheetTileSpec(
                id = id,
                title = getString(R.string.tool_theme_light_dark),
                iconRes = R.drawable.ic_theme_light_dark,
                isToggle = true,
                isChecked = isDarkUi()
            )
            PrefsManager.SheetTileId.PROFILES -> SheetTileSpec(
                id = id,
                title = getString(R.string.menu_profiles),
                iconRes = R.drawable.ic_profiles,
                fixedTint = ProfileManager.getProfileById(this, activeProfileId)?.colorInt ?: activeAccentColor()
            )
        }
    }

    // ===================== EVO TIME MACHINE =====================

    private fun showTimeMachineDialog() {
        lifecycleScope.launch {
            val snaps = withContext(Dispatchers.IO) {
                EvoSnapshotStore.listSnapshotsBlocking(this@BrowserActivity, activeProfileId)
            }
            if (isFinishing || isDestroyed) return@launch
            if (snaps.isEmpty()) {
                MaterialAlertDialogBuilder(this@BrowserActivity)
                    .setTitle(R.string.time_machine_title)
                    .setMessage(R.string.time_machine_empty)
                    .setPositiveButton(R.string.time_machine_save_now) { _, _ ->
                        saveTimeMachineSnapshot()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                return@launch
            }
            val timeFormat = java.text.DateFormat.getDateTimeInstance(
                java.text.DateFormat.SHORT,
                java.text.DateFormat.SHORT
            )
            val labels = snaps.map { s ->
                getString(
                    R.string.time_machine_item,
                    s.label,
                    timeFormat.format(java.util.Date(s.createdAtMs)),
                    s.tabCount
                )
            }.toTypedArray()
            MaterialAlertDialogBuilder(this@BrowserActivity)
                .setTitle(R.string.time_machine_title)
                .setItems(labels) { _, which -> showTimeMachineActions(snaps[which]) }
                .setPositiveButton(R.string.time_machine_save_now) { _, _ ->
                    saveTimeMachineSnapshot()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun showTimeMachineActions(meta: EvoSnapshotStore.SnapshotMeta) {
        val actions = arrayOf(
            getString(R.string.time_machine_restore),
            getString(R.string.time_machine_rename),
            getString(R.string.time_machine_delete)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(meta.label)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> confirmTimeMachineRestore(meta)
                    1 -> promptTimeMachineRename(meta)
                    2 -> confirmTimeMachineDelete(meta)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun saveTimeMachineSnapshot() {
        // WebView.saveState must run on the main thread while alive.
        val snapshot = buildCurrentTabSaveSnapshot()
        if (snapshot == null) {
            EvoToast.show(this@BrowserActivity, getString(R.string.time_machine_nothing_to_save), Toast.LENGTH_SHORT)
            return
        }
        val active = activeTab()
        val activeTitle = active?.webView?.title?.takeIf { it.isNotBlank() } ?: active?.savedTitle.orEmpty()
        val activeUrl = TabSessionStore.sanitizeRestorableUrl(active?.webView?.url ?: active?.savedUrl)
        val label = activeTitle.takeIf { it.isNotBlank() } ?: getString(R.string.time_machine_default_label)
        val tabCount = snapshot.entries.size
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                TabSessionStore.saveSnapshotBlocking(this@BrowserActivity, snapshot, activeProfileId)
                EvoSnapshotStore.saveSnapshotBlocking(
                    this@BrowserActivity,
                    activeProfileId,
                    label,
                    tabCount,
                    activeUrl,
                    activeTitle
                )
            }
            if (isFinishing || isDestroyed) return@launch
            if (saved != null) {
                EvoToast.show(this@BrowserActivity, getString(R.string.time_machine_saved), Toast.LENGTH_SHORT)
            } else {
                EvoToast.show(this@BrowserActivity, getString(R.string.time_machine_nothing_to_save), Toast.LENGTH_SHORT)
            }
        }
    }

    private fun confirmTimeMachineRestore(meta: EvoSnapshotStore.SnapshotMeta) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.time_machine_restore)
            .setMessage(getString(R.string.time_machine_restore_confirm, meta.label))
            .setPositiveButton(R.string.time_machine_restore) { _, _ ->
                performTimeMachineRestore(meta)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun performTimeMachineRestore(meta: EvoSnapshotStore.SnapshotMeta) {
        if (isProfileSwitching) return
        // Captured on the main thread: WebView state may only be read here.
        val currentSnapshot = buildCurrentTabSaveSnapshot()
        val currentActive = activeTab()
        val currentTitle = currentActive?.webView?.title?.takeIf { it.isNotBlank() }
            ?: currentActive?.savedTitle.orEmpty()
        val currentUrl = TabSessionStore.sanitizeRestorableUrl(
            currentActive?.webView?.url ?: currentActive?.savedUrl
        )
        val currentCount = currentSnapshot?.entries?.size ?: 0

        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                //1. Persist the live session, then auto-back it up so a
                //    restore can always be undone from Time Machine.
                if (currentSnapshot != null) {
                    TabSessionStore.saveSnapshotBlocking(
                        this@BrowserActivity, currentSnapshot, activeProfileId
                    )
                    EvoSnapshotStore.saveSnapshotBlocking(
                        this@BrowserActivity,
                        activeProfileId,
                        getString(R.string.time_machine_auto_backup),
                        currentCount,
                        currentUrl,
                        currentTitle
                    )
                }
                // 2. Swap the chosen snapshot into the live session directory.
                if (!EvoSnapshotStore.prepareRestoreBlocking(
                        this@BrowserActivity, activeProfileId, meta.id
                    )
                ) {
                    null
                } else {
                    // 3. Parse through the existing session loader.
                    TabSessionStore.loadSession(this@BrowserActivity, activeProfileId)
                }
            }
            if (isFinishing || isDestroyed) return@launch
            if (saved == null || saved.tabs.isEmpty()) {
                EvoToast.show(this@BrowserActivity, getString(R.string.time_machine_restore_failed), Toast.LENGTH_SHORT)
                return@launch
            }

            // 4. Dispose current tabs/WebViews cleanly (same sequence as
            //    profile switching — media, overlays, then per-tab teardown).
            mainHandler.removeCallbacks(persistTabsRunnable)
            runCatching { ProfileManager.getCookieManager(activeProfileId).flush() }
            MediaPlaybackCoordinator.stopAndClose(
                this@BrowserActivity,
                reason = com.evo.evorez.media.MediaPauseReason.USER,
                detail = "time_machine_restore"
            )
            exitFullscreenVideo()
            hideSavePasswordBanner()
            hideAutofillBar()
            closeFindInPageBarIfOpen()

            val oldTabs = tabs.toList()
            tabs.clear()
            tabGroups.clear()
            pendingClosedTab = null
            lastActiveNormalTabId = null
            activeTabIndex = 0
            for (tab in oldTabs) {
                tab.thumbnail?.recycle()
                tab.thumbnail = null
                tab.favicon?.recycle()
                tab.favicon = null
                tab.webView?.let { wv ->
                    runCatching { VideoJsBridge.detachFromWebView(wv) }
                    runCatching { wv.stopLoading() }
                    runCatching { wv.onPause() }
                    binding.webContainer.removeView(wv)
                    if (tab.isIncognito) {
                        runCatching { wv.clearHistory() }
                        runCatching { wv.clearFormData() }
                        runCatching { wv.clearCache(true) }
                    }
                    runCatching { wv.loadUrl("about:blank") }
                    runCatching { wv.removeAllViews() }
                    runCatching { wv.destroy() }
                }
                tab.webView = null
            }

            // 5. Apply the restored session through the shared restore path.
            val applied = applySavedTabSession(saved)
            if (!applied || tabs.isEmpty()) {
                openNewTab(null, switchTo = true, openAsWebPage = false)
            }
            updateTabCount()
            renderGroupTabStrip()
            applyHomepageCustomization()
            renderHomeShortcuts()
            renderFrequentlyVisited()
            if (binding.managerOverlay.visibility == View.VISIBLE) {
                renderManagerChips()
                renderManagerContent()
            }
            if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
                openTabSwitcher()
            }
            persistTabsNow()
            EvoToast.show(this@BrowserActivity, getString(R.string.time_machine_restored), Toast.LENGTH_SHORT)
        }
    }

    private fun promptTimeMachineRename(meta: EvoSnapshotStore.SnapshotMeta) {
        val input = EditText(this).apply {
            setText(meta.label)
            setSelection(text?.length ?: 0)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.time_machine_rename)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val newLabel = input.text?.toString()?.trim().orEmpty()
                if (newLabel.isEmpty()) return@setPositiveButton
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        EvoSnapshotStore.renameSnapshotBlocking(
                            this@BrowserActivity, activeProfileId, meta.id, newLabel
                        )
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmTimeMachineDelete(meta: EvoSnapshotStore.SnapshotMeta) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.time_machine_delete)
            .setMessage(getString(R.string.time_machine_delete_confirm, meta.label))
            .setPositiveButton(R.string.time_machine_delete) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        EvoSnapshotStore.deleteSnapshotBlocking(
                            this@BrowserActivity, activeProfileId, meta.id
                        )
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // =================== END EVO TIME MACHINE ===================

    private fun triggerSheetTileAction(id: PrefsManager.SheetTileId) {
        when (id) {
            PrefsManager.SheetTileId.TOOLS -> openToolsFolderOverlay()
            PrefsManager.SheetTileId.TIME_MACHINE -> {
                closeBottomSheetMenu()
                showTimeMachineDialog()
            }
            PrefsManager.SheetTileId.DEEP_SEARCH -> {
                closeBottomSheetMenu()
                showDeepSearchDialog()
            }
            PrefsManager.SheetTileId.NEW_TAB -> {
                closeBottomSheetMenu()
                openNewTab(null, switchTo = true, isIncognito = false)
            }
            PrefsManager.SheetTileId.PRIVATE_TAB -> {
                closeBottomSheetMenu()
                openNewTab(null, switchTo = true, isIncognito = true)
                EvoToast.show(this,R.string.private_tab_opened, Toast.LENGTH_SHORT)
            }
            PrefsManager.SheetTileId.SHIELDS -> {
                closeBottomSheetMenu()
                openShieldsPanel()
            }
            PrefsManager.SheetTileId.ADD_BOOKMARK -> {
                closeBottomSheetMenu()
                val tab = activeTab()
                val currentUrl = tab?.webView?.url ?: tab?.savedUrl
                if (tab == null || tab.isHome || currentUrl.isNullOrBlank()) {
                    EvoToast.show(this,R.string.open_a_webpage_first_to_bookmark, Toast.LENGTH_SHORT)
                } else {
                    val title = tab.webView?.title?.takeIf { it.isNotBlank() } ?: tab.savedTitle
                    showSaveBookmarkDialog(title, currentUrl)
                }
            }
            PrefsManager.SheetTileId.ADD_TO_HOME -> {
                closeBottomSheetMenu()
                openAddSiteToHomeScreenDialog()
            }
            PrefsManager.SheetTileId.DESKTOP_SITE -> {
                val enableDesktop = !prefs.browserDesktopMode
                prefs.browserDesktopMode = enableDesktop
                applyBrowserPreferencesToTabs()
                applyVisualTheme()
                val wv = activeWebView()
                if (activeTab()?.isHome == false && wv != null) {
                    applyDesktopViewportJs(wv, desktopEnabled = enableDesktop)
                    val rewritten = if (enableDesktop) rewriteMobileHostForDesktop(wv.url) else null
                    if (rewritten != null && rewritten != wv.url) {
                        wv.loadUrl(rewritten)
                    } else {
                        wv.reload()
                    }
                }
                renderBottomSheetMenu()
                closeBottomSheetMenu()
            }
            PrefsManager.SheetTileId.FIND_IN_PAGE -> {
                closeBottomSheetMenu()
                if (activeTab()?.isHome == false) {
                    binding.blurFindInPageBar.visibility = View.VISIBLE
                    binding.blurFindInPageBar.bringToFront()
                    binding.etFindInPage.requestFocus()
                } else {
                    EvoToast.show(this,R.string.open_a_webpage_first, Toast.LENGTH_SHORT)
                }
            }
            PrefsManager.SheetTileId.READER -> {
                closeBottomSheetMenu()
                val wv = activeWebView()
                if (activeTab()?.isHome == true || wv == null) {
                    EvoToast.show(this,R.string.open_an_article_first, Toast.LENGTH_SHORT)
                } else {
                    wv.evaluateJavascript("Boolean(window.__evoReaderActive)") { res ->
                        if (res == "true") {
                            wv.reload()
                        } else {
                            BrowserExtrasHelper.enterReaderMode(wv, isDarkUi(), prefs.fontSizePercent)
                        }
                    }
                }
            }
            PrefsManager.SheetTileId.SETTINGS -> {
                closeBottomSheetMenu()
                startActivity(Intent(this, SetupActivity::class.java))
            }
            PrefsManager.SheetTileId.TRANSLATE -> {
                closeBottomSheetMenu()
                val wv = activeWebView()
                if (activeTab()?.isHome == true || wv == null) {
                    EvoToast.show(this,R.string.open_a_webpage_first, Toast.LENGTH_SHORT)
                } else {
                    showTranslateDialog(wv)
                }
            }
            PrefsManager.SheetTileId.SCREENSHOT -> {
                closeBottomSheetMenu()
                val wv = activeWebView()
                if (activeTab()?.isHome == true || wv == null) {
                    EvoToast.show(this,R.string.open_a_webpage_first, Toast.LENGTH_SHORT)
                } else {
                    EvoToast.show(this,R.string.capturing_full_page, Toast.LENGTH_SHORT)
                    lifecycleScope.launch {
                        val saved = BrowserExtrasHelper.captureFullPageScreenshot(this@BrowserActivity, wv)
                        if (saved != null) {
                            EvoToast.show(this@BrowserActivity,R.string.saved_to_pictures_evo, Toast.LENGTH_LONG)
                        } else {
                            EvoToast.show(this@BrowserActivity,R.string.screenshot_failed, Toast.LENGTH_SHORT)
                        }
                    }
                }
            }
            PrefsManager.SheetTileId.VIEW_SOURCE -> {
                closeBottomSheetMenu()
                val wv = activeWebView()
                if (activeTab()?.isHome == true || wv == null) {
                    EvoToast.show(this,R.string.open_a_webpage_first, Toast.LENGTH_SHORT)
                } else {
                    BrowserExtrasHelper.fetchPageSource(wv) { html ->
                        binding.tvPageSourceContent.text = html.take(120_000)
                        binding.pageSourceOverlay.visibility = View.VISIBLE
                        binding.pageSourceOverlay.bringToFront()
                    }
                }
            }
            PrefsManager.SheetTileId.AUTO_FULLSCREEN_SITE -> {
                toggleImmersiveFullscreenMode()
            }
            PrefsManager.SheetTileId.BLOCK_IMAGES -> {
                prefs.dataSaverEnabled = !prefs.dataSaverEnabled
                applyBrowserPreferencesToTabs()
                applyVisualTheme()
                if (activeTab()?.isHome == false) activeWebView()?.reload()
                renderBottomSheetMenu()
                closeBottomSheetMenu()
            }
            PrefsManager.SheetTileId.CLEAR_DATA -> {
                closeBottomSheetMenu()
                showClearBrowsingDataDialog()
            }
            PrefsManager.SheetTileId.BOOKMARKS -> {
                closeToolsFolderOverlay(immediate = true)
                closeBottomSheetMenu(immediate = true)
                openManager(ManagerMode.BOOKMARKS)
            }
            PrefsManager.SheetTileId.HISTORY -> {
                closeToolsFolderOverlay(immediate = true)
                closeBottomSheetMenu(immediate = true)
                openManager(ManagerMode.HISTORY)
            }
            PrefsManager.SheetTileId.DOWNLOADS -> {
                closeToolsFolderOverlay(immediate = true)
                closeBottomSheetMenu(immediate = true)
                openManager(ManagerMode.DOWNLOADS)
            }
            PrefsManager.SheetTileId.SAVED_PASSWORDS -> {
                closeToolsFolderOverlay(immediate = true)
                closeBottomSheetMenu(immediate = true)
                startActivity(
                    Intent(this, SavedPasswordsActivity::class.java)
                        .putExtra(SavedPasswordsActivity.EXTRA_PROFILE_ID, activeProfileId)
                )
            }
            PrefsManager.SheetTileId.SITE_SETTINGS -> {
                closeToolsFolderOverlay(immediate = true)
                closeBottomSheetMenu(immediate = true)
                showPageInfoSiteSettingsModal()
            }
            PrefsManager.SheetTileId.SECURE_DNS -> {
                closeToolsFolderOverlay(immediate = true)
                closeBottomSheetMenu(immediate = true)
                openDnsQuickSwitcherSheet()
            }
            PrefsManager.SheetTileId.CUSTOMIZE_START_PAGE -> {
                closeToolsFolderOverlay(immediate = true)
                closeBottomSheetMenu(immediate = true)
                startActivity(Intent(this, StartPageSettingsActivity::class.java))
            }
            PrefsManager.SheetTileId.THEME_TOGGLE -> {
                closeToolsFolderOverlay(immediate = true)
                closeBottomSheetMenu(immediate = true)
                persistTabsNow()
                prefs.toggleLightDarkTheme(isDarkUi())
                applyVisualTheme()
                applyHomepageCustomization()
                applyBrowserPreferencesToTabs()
                applyToolbarLayout()
                applyGlassBarSurfaceForActiveTab()
                renderGroupTabStrip()
                renderHomeShortcuts()
                renderFrequentlyVisited()
            }
            PrefsManager.SheetTileId.PROFILES -> {
                closeToolsFolderOverlay(immediate = true)
                closeBottomSheetMenu(immediate = true)
                openProfileSheet()
            }
        }
    }

    private fun openToolsFolderOverlay() {
        isToolsFolderOpen = true
        syncAdaptersFromBackingLists()
        val isIncognito = activeTab()?.isIncognito == true
        val dark = isDarkUi()
        configureToolsFolderGlassSurface(dark, isIncognito, activeAccentColor())
        binding.tvToolsFolderHint.visibility = if (isSheetEditMode) View.VISIBLE else View.GONE
        binding.btnToolsFolderEdit.text = getString(if (isSheetEditMode) R.string.sheet_done else R.string.sheet_edit)
        val density = resources.displayMetrics.density
        binding.toolsFolderOverlay.updatePadding(
            left = lastInsetLeftPx + (16 * density).toInt(),
            top = (16 * density).toInt(),
            right = lastInsetRightPx + (16 * density).toInt(),
            bottom = sheetBottomInsetPx + (16 * density).toInt()
        )
        binding.toolsFolderOverlay.alpha = 0f
        binding.toolsFolderOverlay.visibility = View.VISIBLE
        binding.toolsFolderOverlay.bringToFront()
        binding.blurToolsFolderCard.scaleX = 0.94f
        binding.blurToolsFolderCard.scaleY = 0.94f
        binding.toolsFolderOverlay.animate().alpha(1f).setDuration(150L).start()
        binding.blurToolsFolderCard.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .setUpdateListener { binding.toolsFolderOverlay.invalidate() }
            .start()
    }

    private fun closeToolsFolderOverlay(immediate: Boolean = false) {
        if (!isToolsFolderOpen && binding.toolsFolderOverlay.visibility != View.VISIBLE) return
        isToolsFolderOpen = false
        binding.toolsFolderOverlay.animate().cancel()
        binding.blurToolsFolderCard.animate().cancel()
        if (immediate) {
            binding.toolsFolderOverlay.visibility = View.GONE
            binding.toolsFolderOverlay.alpha = 1f
            binding.blurToolsFolderCard.scaleX = 1f
            binding.blurToolsFolderCard.scaleY = 1f
            return
        }
        binding.toolsFolderOverlay.animate()
            .alpha(0f)
            .setDuration(140L)
            .withEndAction {
                binding.toolsFolderOverlay.visibility = View.GONE
                binding.toolsFolderOverlay.alpha = 1f
                binding.blurToolsFolderCard.scaleX = 1f
                binding.blurToolsFolderCard.scaleY = 1f
            }
            .start()
    }

    private fun renderBottomSheetMenu() {
        if (sheetMainTiles.isEmpty()) {
            reloadSheetLayoutFromPrefs()
        }
        syncAdaptersFromBackingLists()
    }

    private fun computeSheetRowHeightPx(): Int {
        val density = resources.displayMetrics.density
        if (!prefs.showMenuSheetLabels) {
            return (56f * density).toInt()
        }
        val screenW = binding.browserFrameWrapper.width.takeIf { it > 0 }
            ?: resources.displayMetrics.widthPixels
        val screenH = binding.browserFrameWrapper.height.takeIf { it > 0 }
            ?: resources.displayMetrics.heightPixels
        val isShortOrLandscape = screenW > screenH || screenH < (600 * density)
        val baseRowDp = if (isShortOrLandscape) 68f else 78f
        val fontScale = resources.configuration.fontScale.coerceAtLeast(1f)
        val scaledMinDp = 44f + 14f + (10f * fontScale * 2f * 1.25f) + 10f
        return (maxOf(baseRowDp, scaledMinDp) * density).toInt()
    }

    private fun updateBottomSheetMetrics() {
        val density = resources.displayMetrics.density
        val screenW = binding.browserFrameWrapper.width.takeIf { it > 0 }
            ?: resources.displayMetrics.widthPixels
        val screenH = binding.browserFrameWrapper.height.takeIf { it > 0 }
            ?: resources.displayMetrics.heightPixels

        val usableW = (screenW - lastInsetLeftPx - lastInsetRightPx).coerceAtLeast(1)
        val newCols = if (usableW >= (560 * density)) 6 else 5
        if (newCols != sheetColumnCount) {
            sheetColumnCount = newCols
            (binding.sheetMenuRecycler.layoutManager as? GridLayoutManager)?.spanCount = newCols
        }

        val itemCount = visibleMainTiles().size.coerceAtLeast(1)
        val rowCount = ((itemCount + sheetColumnCount - 1) / sheetColumnCount).coerceAtLeast(1)
        val rowHeightPx = computeSheetRowHeightPx()
        val desiredRecyclerHeightPx = rowCount * rowHeightPx + (4 * density).toInt()

        val bottomSafePx = sheetBottomInsetPx + (12 * density).toInt()
        val chromeOverheadPx = (162 * density).toInt() + bottomSafePx
        val maxSheetHeightPx = (screenH * 0.72f).toInt()
            .coerceAtLeast((240 * density).toInt())
        val maxRecyclerHeightPx = (maxSheetHeightPx - chromeOverheadPx)
            .coerceAtLeast((96 * density).toInt())
        val finalRecyclerHeightPx = minOf(desiredRecyclerHeightPx, maxRecyclerHeightPx)

        (binding.sheetMenuRecycler.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            if (lp.height != finalRecyclerHeightPx) {
                lp.height = finalRecyclerHeightPx
                binding.sheetMenuRecycler.layoutParams = lp
            }
        }
        (binding.bottomSheetContent.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            var changed = false
            if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT) {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                changed = true
            }
            if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                changed = true
            }
            if (changed) {
                binding.bottomSheetContent.layoutParams = lp
            }
        }
        (binding.blurBottomSheetMenu.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            val targetGravity = Gravity.BOTTOM
            var changed = false
            if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT) {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                changed = true
            }
            if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                changed = true
            }
            if (lp.gravity != targetGravity) {
                lp.gravity = targetGravity
                changed = true
            }
            if (changed) {
                binding.blurBottomSheetMenu.layoutParams = lp
            }
        }
    }

    private fun configureBottomSheetGlassClipAndBase(
        isDark: Boolean,
        isIncognito: Boolean,
        accentColor: Int
    ) {
        val style = prefs.menuSheetStyle
        val allowSheetBlur = style.isBlurLike() &&
            !isFullscreenVideoActive()
        val useLiquidMenu = EvoThemeTokens.isLiquidGlassMenuSheets(prefs)
        val effectiveStyle = if (allowSheetBlur) {
            PrefsManager.SurfaceStyle.LIQUID_GLASS
        } else {
            PrefsManager.SurfaceStyle.OPAQUE
        }
        val opaqueColor = opaqueSurfaceColorForTheme(isDark, isIncognito, isSheetSurface = true)
        val accentTint = if (prefs.glassTintMode == PrefsManager.GlassTintMode.ACCENT) accentColor else null
        val isLiveBlurMenuSheet = allowSheetBlur &&
            useLiquidMenu &&
            EvoGlassHelper.isBlurAllowed(this, prefs)

        binding.bottomSheetContent.background = if (isLiveBlurMenuSheet) {
            EvoThemeTokens.makeMenuSheetNeutralScrimDrawable(this, isDark)
        } else {
            null
        }
        binding.blurBottomSheetMenu.background = null
        applyLiquidGlassFrostedSurface(
            view = binding.blurBottomSheetMenu,
            backdropSource = binding.browserBackdropSource,
            style = effectiveStyle,
            isDark = isDark,
            isIncognito = isIncognito,
            opaqueSurfaceColor = opaqueColor,
            blurRadiusDp = 44f,
            topCornerRadiusDp = 28f,
            bottomCornerRadiusDp = 0f,
            borderMode = FrostedBackdropView.BorderMode.TOP_AND_SIDES,
            accentTintColor = accentTint,
            forceLiquidGlass = useLiquidMenu,
            isSheetSurface = true
        )
        EvoGlassHelper.applySoftShadow(binding.blurBottomSheetMenu, if (isDark) 10f else 0f, isDark = isDark)
        binding.bottomSheetMenuOverlay.configureSheetGlow(
            targetId = R.id.blurBottomSheetMenu,
            enabled = !isDark && prefs.opaqueRimGlowEnabled,
            topCornerDp = 28f,
            bottomCornerDp = 0f
        )
    }

    private fun configureToolsFolderGlassSurface(
        isDark: Boolean,
        isIncognito: Boolean,
        accentColor: Int
    ) {
        val style = prefs.menuSheetStyle
        val useLiquidMenu = EvoThemeTokens.isLiquidGlassMenuSheets(prefs)
        val allowSheetBlur = shouldAllowLiveBarBlur() &&
            useLiquidMenu &&
            style.isBlurLike()
        val effectiveStyle = if (allowSheetBlur) {
            PrefsManager.SurfaceStyle.LIQUID_GLASS
        } else {
            PrefsManager.SurfaceStyle.OPAQUE
        }
        val opaqueColor = opaqueSurfaceColorForTheme(isDark, isIncognito, isSheetSurface = true)
        val accentTint = if (prefs.glassTintMode == PrefsManager.GlassTintMode.ACCENT) accentColor else null

        binding.blurToolsFolderCard.background = null
        applyLiquidGlassFrostedSurface(
            view = binding.blurToolsFolderCard,
            backdropSource = binding.browserBackdropSource,
            style = effectiveStyle,
            isDark = isDark,
            isIncognito = isIncognito,
            opaqueSurfaceColor = opaqueColor,
            blurRadiusDp = 44f,
            topCornerRadiusDp = 24f,
            bottomCornerRadiusDp = 24f,
            borderMode = FrostedBackdropView.BorderMode.ALL,
            accentTintColor = accentTint,
            forceLiquidGlass = useLiquidMenu,
            isSheetSurface = true
        )
        EvoGlassHelper.applySoftShadow(binding.blurToolsFolderCard, if (isDark) 12f else 0f, isDark = isDark)
        binding.toolsFolderOverlay.configureSheetGlow(
            targetId = R.id.blurToolsFolderCard,
            enabled = !isDark && prefs.opaqueRimGlowEnabled,
            topCornerDp = 24f,
            bottomCornerDp = 24f
        )
    }

    private fun openBottomSheetMenu() {
        mainHandler.removeCallbacks(appModeHideRunnable)
        if (::webSelectionBubbleController.isInitialized) {
            webSelectionBubbleController.onTabOrUiContextChanged()
        }
        hideKeyboard()
        val density = resources.displayMetrics.density
        binding.bottomSheetContent.updatePadding(
            left = lastInsetLeftPx + (14 * density).toInt(),
            top = (10 * density).toInt(),
            right = lastInsetRightPx + (14 * density).toInt(),
            bottom = sheetBottomInsetPx + (12 * density).toInt()
        )
        isSheetEditMode = false
        sheetMainAdapter?.isEditMode = false
        sheetToolsAdapter?.isEditMode = false
        binding.btnSheetEditToggle.text = getString(R.string.sheet_edit)
        binding.btnToolsFolderEdit.text = getString(R.string.sheet_edit)
        binding.btnSheetResetDefault.visibility = View.GONE
        closeToolsFolderOverlay(immediate = true)
        reloadSheetLayoutFromPrefs()

        applyVisualTheme()
        renderBottomSheetMenu()
        updateBottomSheetMetrics()
        binding.sheetMenuRecycler.scrollToPosition(0)

        val dark = isDarkUi()
        val isIncognito = activeTab()?.isIncognito == true
        val accentColor = activeAccentColor()
        configureBottomSheetGlassClipAndBase(dark, isIncognito, accentColor)

        val decor = window.decorView
        val rootW = binding.bottomSheetMenuOverlay.width.takeIf { it > 0 } ?: decor.width
        val rootH = binding.bottomSheetMenuOverlay.height.takeIf { it > 0 } ?: decor.height
        val maxSheetHeightPx = if (rootH > 0) {
            (rootH * 0.72f).toInt().coerceAtLeast((240 * density).toInt())
        } else {
            (400 * density).toInt()
        }

        var measuredSheetH = (380 * density).toInt().coerceAtMost(maxSheetHeightPx)
        if (rootW > 0 && rootH > 0) {
            binding.bottomSheetContent.measure(
                View.MeasureSpec.makeMeasureSpec(rootW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxSheetHeightPx, View.MeasureSpec.AT_MOST)
            )
            val contentH = binding.bottomSheetContent.measuredHeight
            if (contentH > 0) {
                measuredSheetH = contentH.coerceAtMost(maxSheetHeightPx)
            }
        }

        binding.bottomSheetMenuOverlay.visibility = View.VISIBLE
        binding.bottomSheetMenuOverlay.bringToFront()
        // Hide toolbar without layout reflow so it never ghosts behind the sheet.
        updateBarVisibilityForActiveTab()

        binding.bottomSheetDimScrim.animate().cancel()
        binding.blurBottomSheetMenu.animate().cancel()

        val startOffset = (measuredSheetH.takeIf { it > 0 }
            ?: binding.blurBottomSheetMenu.height.takeIf { it > 0 }
            ?: (380 * density).toInt()).toFloat()
        binding.bottomSheetDimScrim.alpha = 0f
        binding.blurBottomSheetMenu.translationY = startOffset

        binding.bottomSheetDimScrim.animate()
            .alpha(1f)
            .setDuration(220L)
            .start()
        binding.blurBottomSheetMenu.animate()
            .translationY(0f)
            .setDuration(240L)
            .setInterpolator(DecelerateInterpolator())
            .setUpdateListener { binding.bottomSheetMenuOverlay.invalidate() }
            .start()
    }

    private fun closeBottomSheetMenu(immediate: Boolean = false) {
        sheetDragController?.cancelIfDragging()
        if (isSheetEditMode) {
            setSheetEditMode(false)
        }
        closeToolsFolderOverlay(immediate = true)
        sheetMainAdapter?.clearAllAnimations()
        sheetToolsAdapter?.clearAllAnimations()

        if (binding.bottomSheetMenuOverlay.visibility != View.VISIBLE) {
            return
        }
        binding.bottomSheetDimScrim.animate().cancel()
        binding.blurBottomSheetMenu.animate().cancel()

        if (immediate) {
            binding.bottomSheetDimScrim.alpha = 0f
            binding.blurBottomSheetMenu.translationY = 0f
            binding.bottomSheetMenuOverlay.visibility = View.GONE
            updateBarVisibilityForActiveTab()
            return
        }

        val endOffset = (binding.blurBottomSheetMenu.height.takeIf { it > 0 }
            ?: (380 * resources.displayMetrics.density).toInt()).toFloat()
        binding.bottomSheetDimScrim.animate()
            .alpha(0f)
            .setDuration(180L)
            .start()
        binding.blurBottomSheetMenu.animate()
            .translationY(endOffset)
            .setDuration(200L)
            .setUpdateListener { binding.bottomSheetMenuOverlay.invalidate() }
            .withEndAction {
                binding.blurBottomSheetMenu.translationY = 0f
                binding.bottomSheetMenuOverlay.visibility = View.GONE
                updateBarVisibilityForActiveTab()
                if (isAppModeFullscreenActive && canAutoHideAppModeBar()) {
                    mainHandler.removeCallbacks(appModeHideRunnable)
                    mainHandler.postDelayed(appModeHideRunnable, 1500L)
                }
            }
            .start()
    }

    private fun showDuplicateDownloadModal(
        match: DownloadFilenameResolver.DuplicateMatch,
        request: EvoDownloadHandler.PendingDownloadRequest
    ) {
        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()
        val renamedCandidate = EvoDownloadHandler.buildRenamedCandidate(this, request.fileName)

        showStyledModal(
            title = if (match.isActiveInFlight) "Download already in progress" else "File already exists",
            buildBody = { body ->
                body.addView(TextView(this).apply {
                    text = match.fileName
                    textSize = 15f
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
                    setTextColor(primary)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.MIDDLE
                })
                body.addView(TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (6 * resources.displayMetrics.density).toInt() }
                    text = if (match.isActiveInFlight) {
                        "This file is already downloading. Download another copy as \"$renamedCandidate\"?"
                    } else {
                        "A file with this name already exists on your device. Open the existing file or download again as \"$renamedCandidate\"."
                    }
                    textSize = 13.5f
                    setTextColor(secondary)
                })
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) {
                    closeCustomModal()
                })
                footer.addView(makeModalButton("Download again", accent, accent) {
                    closeCustomModal()
                    EvoDownloadHandler.enqueueConfirmed(
                        context = this,
                        request = request,
                        overrideFileName = renamedCandidate,
                        onDownloadStarted = { dlId, fileName ->
                            maybeShowIncognitoDownloadNotice(request.isIncognito)
                            binding.punchHoleDownloadIndicator.onDownloadStarted(dlId, fileName)
                        }
                    )
                })
                footer.addView(makeModalButton("Open", accent, accent) {
                    closeCustomModal()
                    if (match.isActiveInFlight) {
                        openManager(ManagerMode.DOWNLOADS)
                    } else {
                        val matchedItem = match.downloadId?.let { id ->
                            FastDownloadEngine.getItems(this).firstOrNull { it.id == id }
                        } ?: FastDownloadEngine.DownloadItem(
                            id = "dup_${System.currentTimeMillis()}",
                            url = request.url,
                            fileName = match.fileName,
                            mimeType = match.mimeType,
                            userAgent = request.userAgent,
                            status = FastDownloadEngine.Status.COMPLETED,
                            contentUri = match.contentUri
                        )
                        openDownloadedItem(matchedItem)
                    }
                })
            }
        )
    }

    private fun openDownloadedItem(entry: FastDownloadEngine.DownloadItem) {
        if (FastDownloadEngine.isApkDownload(entry)) {
            if (::apkInstallHelper.isInitialized) {
                apkInstallHelper.requestInstall(entry.id)
            }
            return
        }
        if (entry.contentUri.isBlank()) {
            EvoToast.show(this,R.string.file_unavailable, Toast.LENGTH_SHORT)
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
            EvoToast.show(this,this.getString(R.string.no_app_found_to_open_entry_filename, entry.fileName), Toast.LENGTH_SHORT)
        }
    }

    private fun showPageInfoSiteSettingsModal() {
        val density = resources.displayMetrics.density
        val tab = activeTab()
        val isHome = tab == null || tab.isHome
        val currentUrl = tab?.webView?.url ?: tab?.savedUrl.orEmpty()
        val host = tab?.currentHost?.lowercase(Locale.US)?.trimEnd('.')
            ?: try { Uri.parse(currentUrl).host?.lowercase(Locale.US)?.trimEnd('.') } catch (_: Exception) { null }
        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()
        val danger = Color.parseColor("#FF3B30")

        showStyledModal(
            title = "Page Info & Site Settings",
            buildBody = { body ->
                val titleText = if (isHome) getString(R.string.browser_home_title) else tabDisplayTitle(tab!!)
                body.addView(TextView(this).apply {
                    text = titleText
                    textSize = 15f
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
                    setTextColor(primary)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                })

                val urlLabel = if (isHome) "evo://start-page" else currentUrl.ifBlank { "New Tab" }
                body.addView(TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (4 * density).toInt() }
                    text = urlLabel
                    textSize = 12f
                    setTextColor(secondary)
                    maxLines = 3
                    ellipsize = TextUtils.TruncateAt.MIDDLE
                })

                val securityStatus = when {
                    isHome -> "Internal Start Page"
                    tab?.hasSecurityError == true -> "Certificate warning on this page"
                    currentUrl.startsWith("https://", ignoreCase = true) -> "Connection is secure (HTTPS)"
                    currentUrl.startsWith("http://", ignoreCase = true) -> "Connection is not secure (HTTP)"
                    else -> "Local / App content"
                }
                val securityColor = when {
                    tab?.hasSecurityError == true || currentUrl.startsWith("http://", ignoreCase = true) -> danger
                    currentUrl.startsWith("https://", ignoreCase = true) -> EvoGlassHelper.EMERALD_SECURITY
                    else -> secondary
                }
                body.addView(TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (10 * density).toInt() }
                    text = securityStatus
                    textSize = 13f
                    setTextColor(securityColor)
                })

                if (!host.isNullOrBlank() && !isHome) {
                    val swSiteShields = androidx.appcompat.widget.SwitchCompat(this).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = (12 * density).toInt() }
                        text = "Shields for $host"
                        textSize = 14f
                        setTextColor(primary)
                        isChecked = prefs.isSiteShieldsEnabled(host)
                        setOnCheckedChangeListener { _, checked ->
                            prefs.setSiteShieldsEnabled(host, checked)
                            updateShieldUi()
                            activeWebView()?.reload()
                        }
                    }
                    body.addView(swSiteShields)

                    val swSiteBgAudio = androidx.appcompat.widget.SwitchCompat(this).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = (8 * density).toInt() }
                        text = "Background playback for $host"
                        textSize = 14f
                        setTextColor(primary)
                        isChecked = mediaSettings.isBackgroundPlaybackAllowedForHost(host)
                        setOnCheckedChangeListener { _, checked ->
                            mediaSettings.setSiteBackgroundPolicy(
                                host,
                                if (checked) MediaSettingsRepository.SiteMediaPolicy.ALLOW
                                else MediaSettingsRepository.SiteMediaPolicy.BLOCK
                            )
                            syncWebViewRendererPriorities()
                        }
                    }
                    body.addView(swSiteBgAudio)
                }

                val summaryText = buildString {
                    append("Desktop Site: ").append(if (prefs.browserDesktopMode) "On" else "Off")
                    append(" · Block Images: ").append(if (prefs.dataSaverEnabled) "On" else "Off")
                    append("\nCookies: ").append(
                        when (prefs.cookiePolicy) {
                            PrefsManager.CookiePolicy.ALLOW_ALL -> "Allow All"
                            PrefsManager.CookiePolicy.BLOCK_THIRD_PARTY -> "Block 3rd-Party"
                            PrefsManager.CookiePolicy.CLEAR_ON_EXIT -> "Clear on Exit"
                        }
                    )
                }
                body.addView(TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (10 * density).toInt() }
                    text = summaryText
                    textSize = 12f
                    setTextColor(secondary)
                })
            },
            buildFooter = { footer ->
                if (!host.isNullOrBlank() && !isHome) {
                    footer.addView(makeModalButton("Clear Site Data", danger, danger) {
                        closeCustomModal()
                        ClearBrowsingDataHelper.clearSiteData(prefs, host, currentUrl, activeProfileId)
                        activeWebView()?.reload()
                        EvoToast.show(this,this.getString(R.string.cleared_site_data_for_host, host), Toast.LENGTH_SHORT)
                    })
                }
                footer.addView(makeModalButton("Shields", accent, accent) {
                    closeCustomModal()
                    openShieldsPanel()
                })
                footer.addView(makeModalButton("Done", secondary, secondary) {
                    closeCustomModal()
                })
            }
        )
    }

    private fun shareDownloadedItem(entry: FastDownloadEngine.DownloadItem) {
        if (entry.contentUri.isBlank()) {
            EvoToast.show(this,R.string.file_unavailable_to_share, Toast.LENGTH_SHORT)
            return
        }
        try {
            val uri = Uri.parse(entry.contentUri)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = entry.mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Share ${entry.fileName}"))
        } catch (_: Exception) {
            EvoToast.show(this,this.getString(R.string.unable_to_share_entry_filename, entry.fileName), Toast.LENGTH_SHORT)
        }
    }

    private fun shareCurrentUrl() {
        val url = activeWebView()?.url?.takeIf { activeTab()?.isHome == false }
        if (url.isNullOrBlank()) {
            EvoToast.show(this,R.string.open_a_webpage_to_share, Toast.LENGTH_SHORT)
            return
        }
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
        val dark = isDarkUi()
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()
        lateinit var etTitle: EditText
        lateinit var etFolder: EditText

        showStyledModal(
            title = getString(R.string.browser_bookmark_this),
            buildBody = { body ->
                etTitle = makeModalInput("Title", title)
                etFolder = makeModalInput("Folder (e.g. Favorites, Work, Reading)", "Favorites")
                body.addView(etTitle)
                body.addView(etFolder)
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                footer.addView(makeModalButton("Save", accent, accent) {
                    viewModel.saveBookmark(
                        etTitle.text?.toString().orEmpty(),
                        url,
                        etFolder.text?.toString().orEmpty().ifBlank { "Favorites" }
                    )
                    closeCustomModal()
                    EvoToast.show(this,R.string.bookmark_saved, Toast.LENGTH_SHORT)
                })
            }
        )
    }

    private fun openAddSiteToHomeScreenDialog() {
        val tab = activeTab()
        val rawUrl = tab?.webView?.url
        val safeUrl = SiteShortcutHelper.sanitizeHttpUrl(rawUrl)
        if (tab == null || tab.isHome || safeUrl == null) {
            EvoToast.show(this,R.string.open_an_http_https_webpage_first, Toast.LENGTH_SHORT)
            return
        }
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            EvoToast.show(this, R.string.pin_not_supported, Toast.LENGTH_LONG)
            return
        }

        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density
        val defaultTitle = SiteShortcutHelper.defaultLabelForSite(
            tab.webView?.title?.takeIf { it.isNotBlank() } ?: tab.savedTitle,
            safeUrl
        )

        var resolvedBitmap: Bitmap = SiteShortcutHelper.generateAdaptiveLetterIcon(
            defaultTitle,
            safeUrl,
            accent
        )
        lateinit var ivPreview: ImageView
        lateinit var etTitle: EditText

        showStyledModal(
            title = getString(R.string.browser_add_to_home_screen),
            buildBody = { body ->
                val previewRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (12 * density).toInt() }
                }
                val iconSz = (52 * density).toInt()
                ivPreview = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(iconSz, iconSz)
                    setImageBitmap(resolvedBitmap)
                    clipToOutline = true
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setOval(0, 0, view.width, view.height)
                        }
                    }
                }
                val metaCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = (12 * density).toInt()
                    }
                }
                metaCol.addView(TextView(this).apply {
                    text = Uri.parse(safeUrl).host?.removePrefix("www.") ?: safeUrl
                    textSize = 14f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
                    setTextColor(primary)
                })
                metaCol.addView(TextView(this).apply {
                    text = safeUrl
                    textSize = 11.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.MIDDLE
                    setTextColor(secondary)
                })
                previewRow.addView(ivPreview)
                previewRow.addView(metaCol)
                body.addView(previewRow)

                etTitle = makeModalInput("Shortcut name", defaultTitle)
                body.addView(etTitle)

                if (SiteShortcutHelper.isXiaomiOrHyperOsDevice()) {
                    body.addView(TextView(this).apply {
                        text = getString(R.string.browser_shortcut_hyperos_hint)
                        textSize = 11.5f
                        setTextColor(secondary)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = (8 * density).toInt() }
                    })
                }
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                footer.addView(makeModalButton("Add", accent, accent) {
                    val chosenTitle = etTitle.text?.toString()?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: defaultTitle
                    closeCustomModal()
                    handleSiteShortcutPinOrDuplicate(
                        safeUrl = safeUrl,
                        label = chosenTitle,
                        adaptiveBitmap = resolvedBitmap
                    )
                })
            }
        )

        val wv = tab.webView ?: return
        val webFavicon = wv.favicon?.takeIf { !it.isRecycled }
        val cachedFavicon = loadCachedFavicon(safeUrl)
        lifecycleScope.launch {
            val candidates = SiteShortcutHelper.extractIconCandidatesFromWebView(wv)
            val best = SiteShortcutHelper.resolveAdaptiveSiteBitmap(
                safeUrl = safeUrl,
                title = defaultTitle,
                accentColor = accent,
                candidates = candidates,
                webViewFavicon = webFavicon,
                cachedFavicon = cachedFavicon
            )
            if (!isFinishing && !isDestroyed && binding.customModalOverlay.visibility == View.VISIBLE) {
                resolvedBitmap = best
                ivPreview.setImageBitmap(best)
            }
        }
    }

    private fun handleSiteShortcutPinOrDuplicate(
        safeUrl: String,
        label: String,
        adaptiveBitmap: Bitmap
    ) {
        val baseId = SiteShortcutHelper.shortcutIdForUrl(safeUrl, activeProfileId)
        val existing = SiteShortcutHelper.findPinnedShortcut(this, baseId)
        if (existing == null) {
            pinSiteShortcutWithId(baseId, label, safeUrl, adaptiveBitmap, updateExisting = false)
            return
        }

        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()

        showStyledModal(
            title = "Shortcut already exists",
            buildBody = { body ->
                body.addView(TextView(this).apply {
                    text = "A Home screen shortcut for this page (\"${existing.shortLabel}\") is already pinned. Update it or create a new shortcut?"
                    textSize = 13.5f
                    setTextColor(primary)
                })
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                footer.addView(makeModalButton("Create New", primary, primary) {
                    closeCustomModal()
                    val uniqueId = "${baseId}_${System.currentTimeMillis()}"
                    pinSiteShortcutWithId(uniqueId, label, safeUrl, adaptiveBitmap, updateExisting = false)
                })
                footer.addView(makeModalButton("Update", accent, accent) {
                    closeCustomModal()
                    pinSiteShortcutWithId(baseId, label, safeUrl, adaptiveBitmap, updateExisting = true)
                })
            }
        )
    }

    private fun pinSiteShortcutWithId(
        shortcutId: String,
        label: String,
        safeUrl: String,
        adaptiveBitmap: Bitmap,
        updateExisting: Boolean
    ) {
        val shortcut = SiteShortcutHelper.buildShortcutInfo(
            context = this,
            shortcutId = shortcutId,
            label = label,
            safeUrl = safeUrl,
            adaptiveBitmap = adaptiveBitmap,
            profileId = activeProfileId
        )

        if (updateExisting) {
            val updated = ShortcutManagerCompat.updateShortcuts(this, listOf(shortcut))
            EvoToast.show(
                this,
                if (updated) "Shortcut updated" else "Could not update shortcut",
                Toast.LENGTH_SHORT
            )
            return
        }

        val xiaomiPerm = SiteShortcutHelper.checkXiaomiShortcutOp(this)
        if (xiaomiPerm == false) {
            showXiaomiShortcutPermissionModal()
            return
        }

        val callback = SiteShortcutHelper.createPinCallbackSender(this, shortcutId.hashCode())
        val requested = ShortcutManagerCompat.requestPinShortcut(this, shortcut, callback.intentSender)
        if (!requested) {
            if (SiteShortcutHelper.isXiaomiOrHyperOsDevice()) {
                showXiaomiShortcutPermissionModal()
            } else {
                EvoToast.show(this, R.string.pin_not_supported, Toast.LENGTH_LONG)
            }
        } else if (SiteShortcutHelper.isXiaomiOrHyperOsDevice() && xiaomiPerm == null) {
            EvoToast.show(
                this,R.string.shortcut_requested_allow_create_shortcuts_in_app_permissions,
                Toast.LENGTH_LONG
            )
        } else {
            EvoToast.show(this, R.string.pin_requested, Toast.LENGTH_SHORT)
        }
    }

    private fun showXiaomiShortcutPermissionModal() {
        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()

        showStyledModal(
            title = "Allow Home screen shortcuts",
            buildBody = { body ->
                body.addView(TextView(this).apply {
                    text = "HyperOS / MIUI may block Home screen shortcuts unless enabled.\n\nOpen App info → Other permissions → enable \"Home screen shortcuts\", then try again."
                    textSize = 13.5f
                    setTextColor(primary)
                })
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                footer.addView(makeModalButton("App Permissions", accent, accent) {
                    closeCustomModal()
                    try {
                        startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:$packageName")
                            )
                        )
                    } catch (_: Exception) {
                        EvoToast.show(this,R.string.open_settings_apps_evo_other_permissions, Toast.LENGTH_LONG)
                    }
                })
            }
        )
    }

    private fun showTranslateDialog(wv: WebView) {
        val languages = listOf(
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
        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density

        showStyledModal(
            title = "Translate Page To",
            buildBody = { body ->
                val scroll = android.widget.ScrollView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (260 * density).toInt()
                    )
                }
                val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                languages.forEach { (label, code) ->
                    val item = TextView(this).apply {
                        text = label
                        textSize = 14f
                        setTextColor(primary)
                        background = makeGlassCardDrawable(dark, accent, 12f, 28)
                        setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = (6 * density).toInt() }
                        setOnClickListener {
                            closeCustomModal()
                            EvoToast.show(this@BrowserActivity,(this@BrowserActivity).getString(R.string.translating_to_label, label), Toast.LENGTH_SHORT)
                            lifecycleScope.launch {
                                val ok = BrowserExtrasHelper.translatePage(wv, code)
                                EvoToast.show(
                                    this@BrowserActivity,
                                    if (ok) "Translated to $label" else "Translation unavailable",
                                    Toast.LENGTH_SHORT
                                )
                            }
                        }
                    }
                    listCol.addView(item)
                }
                scroll.addView(listCol)
                body.addView(scroll)
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
            }
        )
    }

    private fun showSelectionTranslateDialog(selectedText: String) {
        val languages = listOf(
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
        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density

        showStyledModal(
            title = "Translate Selection To",
            buildBody = { body ->
                val scroll = android.widget.ScrollView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (260 * density).toInt()
                    )
                }
                val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                languages.forEach { (label, code) ->
                    val item = TextView(this).apply {
                        text = label
                        textSize = 14f
                        setTextColor(primary)
                        background = makeGlassCardDrawable(dark, accent, 12f, 28)
                        setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = (6 * density).toInt() }
                        setOnClickListener {
                            closeCustomModal()
                            EvoToast.show(this@BrowserActivity,(this@BrowserActivity).getString(R.string.translating_to_label, label), Toast.LENGTH_SHORT)
                            lifecycleScope.launch {
                                val translated = BrowserExtrasHelper.translateSnippet(selectedText, code)
                                if (translated.isNullOrBlank()) {
                                    EvoToast.show(this@BrowserActivity,R.string.translation_unavailable, Toast.LENGTH_SHORT)
                                } else {
                                    showSelectionTranslationResultModal(label, translated)
                                }
                            }
                        }
                    }
                    listCol.addView(item)
                }
                scroll.addView(listCol)
                body.addView(scroll)
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
            }
        )
    }

    private fun showSelectionTranslationResultModal(languageLabel: String, translatedText: String) {
        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.BLACK
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density

        showStyledModal(
            title = "Translated ($languageLabel)",
            buildBody = { body ->
                val scroll = android.widget.ScrollView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                val tv = TextView(this).apply {
                    text = translatedText
                    textSize = 14f
                    setTextColor(primary)
                    setTextIsSelectable(true)
                    setPadding((4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (8 * density).toInt())
                }
                scroll.addView(tv)
                body.addView(scroll)
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Copy", accent, accent) {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Translation", translatedText))
                    closeCustomModal()
                    EvoToast.show(this,R.string.copied_translation, Toast.LENGTH_SHORT)
                })
                footer.addView(makeModalButton("Close", secondary, secondary) { closeCustomModal() })
            }
        )
    }

    private fun setupFindInPage() {
        binding.btnFindClose.setOnClickListener {
            binding.blurFindInPageBar.visibility = View.GONE
            activeWebView()?.clearMatches()
            binding.etFindInPage.setText("")
            hideKeyboard()
        }
        binding.btnFindNext.setOnClickListener { activeWebView()?.findNext(true) }
        binding.btnFindPrev.setOnClickListener { activeWebView()?.findNext(false) }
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
            EvoToast.show(this,R.string.copied_source, Toast.LENGTH_SHORT)
        }
    }

    private fun setupManagerOverlay() {
        binding.btnManagerClose.setOnClickListener { closeManagerOverlay() }
        binding.managerOverlay.setOnClickListener { closeManagerOverlay() }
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
        isDownloadSelectDeleteMode = false
        selectedDownloadIds.clear()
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
                    exportBookmarksLauncher.launch("evo_bookmarks.html")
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
                binding.btnManagerAction2.visibility = View.VISIBLE
                updateDownloadManagerTopButtons()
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

    private fun updateDownloadManagerTopButtons() {
        binding.btnManagerAction1.text = "Clear History"
        binding.btnManagerAction1.setOnClickListener {
            confirmClearDownloadHistoryOnly()
        }
        if (isDownloadSelectDeleteMode) {
            binding.btnManagerAction2.text = if (selectedDownloadIds.isEmpty()) "Cancel Select" else "Delete (${selectedDownloadIds.size})"
            binding.btnManagerAction2.setOnClickListener {
                if (selectedDownloadIds.isEmpty()) {
                    isDownloadSelectDeleteMode = false
                    updateDownloadManagerTopButtons()
                    renderManagerContent()
                } else {
                    confirmDeleteSelectedFiles(selectedDownloadIds.toList())
                }
            }
        } else {
            binding.btnManagerAction2.text = "Delete Files"
            binding.btnManagerAction2.setOnClickListener {
                val hasCompleted = FastDownloadEngine.getItems(this).any {
                    it.status == FastDownloadEngine.Status.COMPLETED
                }
                if (!hasCompleted) {
                    EvoToast.show(this,R.string.no_completed_files_to_delete, Toast.LENGTH_SHORT)
                    return@setOnClickListener
                }
                isDownloadSelectDeleteMode = true
                selectedDownloadIds.clear()
                updateDownloadManagerTopButtons()
                renderManagerContent()
            }
        }
    }

    private fun confirmClearDownloadHistoryOnly() {
        val dark = isDarkUi()
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()
        showStyledModal(
            title = "Clear Download History Only",
            buildBody = { body ->
                body.addView(TextView(this).apply {
                    text = "This removes finished records from Evo's download list. Your downloaded files will remain untouched on your device."
                    textSize = 13.5f
                    setTextColor(secondary)
                })
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                footer.addView(makeModalButton("Clear History", accent, accent) {
                    FastDownloadEngine.clearHistoryOnly(this)
                    closeCustomModal()
                    renderManagerContent()
                    EvoToast.show(this,R.string.download_history_cleared_files_kept, Toast.LENGTH_SHORT)
                })
            }
        )
    }

    private fun confirmDeleteSingleFile(item: FastDownloadEngine.DownloadItem) {
        val dark = isDarkUi()
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val red = Color.parseColor("#FF3B30")
        showStyledModal(
            title = "Delete Downloaded File",
            buildBody = { body ->
                body.addView(TextView(this).apply {
                    text = "Permanently delete \"${item.fileName}\" from device storage? This cannot be undone."
                    textSize = 13.5f
                    setTextColor(secondary)
                })
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                footer.addView(makeModalButton("Delete File", red, red) {
                    val deleted = FastDownloadEngine.deleteDownloadedFileAndRecord(this, item.id)
                    closeCustomModal()
                    renderManagerContent()
                    EvoToast.show(
                        this,
                        if (deleted) "Deleted file from storage" else "Removed record (file missing)",
                        Toast.LENGTH_SHORT
                    )
                })
            }
        )
    }

    private fun confirmDeleteSelectedFiles(ids: List<String>) {
        val dark = isDarkUi()
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val red = Color.parseColor("#FF3B30")
        showStyledModal(
            title = "Delete ${ids.size} Downloaded File(s)",
            buildBody = { body ->
                body.addView(TextView(this).apply {
                    text = "Permanently delete the ${ids.size} selected file(s) from device storage? This cannot be undone."
                    textSize = 13.5f
                    setTextColor(secondary)
                })
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                footer.addView(makeModalButton("Delete Files", red, red) {
                    val deletedCount = FastDownloadEngine.deleteSelectedFiles(this, ids)
                    isDownloadSelectDeleteMode = false
                    selectedDownloadIds.clear()
                    closeCustomModal()
                    updateDownloadManagerTopButtons()
                    renderManagerContent()
                    EvoToast.show(this,this.getString(R.string.deleted_deletedcount_file_s, deletedCount), Toast.LENGTH_SHORT)
                })
            }
        )
    }

    private fun closeManagerOverlay() {
        managerMode = ManagerMode.NONE
        isDownloadSelectDeleteMode = false
        selectedDownloadIds.clear()
        binding.managerOverlay.visibility = View.GONE
        hideKeyboard()
        updateBarVisibilityForActiveTab()
    }

    private fun renderManagerChips() {
        val row = binding.managerChipsRow
        row.removeAllViews()
        val dark = isDarkUi()
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density
        val primary = if (dark) Color.WHITE else Color.BLACK

        val items: List<Pair<String, String>> = when (managerMode) {
            ManagerMode.BOOKMARKS -> listOf("All" to "All") + latestFolders.map { it to it }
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
                textSize = 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(if (selected) accent else primary)
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
                background = makeGlassCardDrawable(dark, accent, 14f, if (selected) 150 else 28)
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
        val dark = isDarkUi()
        val isIncognito = activeTab()?.isIncognito == true
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) liquidGlassPalette(dark, isIncognito) else null
        val accent = activeAccentColor()
        val primary = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.BLACK
        val secondary = glassPalette?.secondaryTextColor ?: if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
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
                    container.addView(makeEmptyStateText(getString(R.string.no_bookmarks_found), secondary, density))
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
                    container.addView(makeEmptyStateText(getString(R.string.no_browsing_history), secondary, density))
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
                            makeEmptyStateText(getString(R.string.no_playable_video_audio_detected_on_current_tab),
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
                            actionLabel = "Download",
                            dark = dark,
                            accent = accent,
                            primary = primary,
                            secondary = secondary,
                            density = density,
                            onOpen = {
                                val tab = activeTab()
                                val item = FastDownloadEngine.enqueue(
                                    context = this,
                                    url = media.url,
                                    fileName = media.fileName,
                                    mimeType = media.mimeType,
                                    userAgent = activeWebView()?.settings?.userAgentString ?: defaultSystemUa,
                                    referer = tab?.savedUrl.orEmpty(),
                                    isIncognito = tab?.isIncognito == true,
                                    profileId = tab?.profileId ?: activeProfileId
                                )
                                binding.punchHoleDownloadIndicator.onDownloadStarted(item.id, item.fileName)
                            },
                            onAction = {
                                val tab = activeTab()
                                val item = FastDownloadEngine.enqueue(
                                    context = this,
                                    url = media.url,
                                    fileName = media.fileName,
                                    mimeType = media.mimeType,
                                    userAgent = activeWebView()?.settings?.userAgentString ?: defaultSystemUa,
                                    referer = tab?.savedUrl.orEmpty(),
                                    isIncognito = tab?.isIncognito == true,
                                    profileId = tab?.profileId ?: activeProfileId
                                )
                                binding.punchHoleDownloadIndicator.onDownloadStarted(item.id, item.fileName)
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
                    container.addView(makeEmptyStateText(getString(R.string.no_downloads_in_this_category), secondary, density))
                    return
                }
                items.forEach { item ->
                    container.addView(buildDownloadManagerCard(item, dark, accent, primary, secondary, density))
                }
            }
            ManagerMode.NONE -> Unit
        }
    }

    private fun buildDownloadManagerCard(
        item: FastDownloadEngine.DownloadItem,
        dark: Boolean,
        accent: Int,
        primary: Int,
        secondary: Int,
        density: Float
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeGlassCardDrawable(dark, accent, 14f, 24)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (8 * density).toInt()
            }
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        if (isDownloadSelectDeleteMode && item.status == FastDownloadEngine.Status.COMPLETED) {
            val cb = CheckBox(this).apply {
                isChecked = selectedDownloadIds.contains(item.id)
                buttonTintList = ColorStateList.valueOf(accent)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedDownloadIds.add(item.id) else selectedDownloadIds.remove(item.id)
                    updateDownloadManagerTopButtons()
                }
            }
            topRow.addView(cb)
        }

        val infoCol = LinearLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            orientation = LinearLayout.VERTICAL
        }

        val pct = if (item.totalBytes > 0L) {
            ((item.downloadedBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
        } else 0

        val meta = when (item.status) {
            FastDownloadEngine.Status.QUEUED -> "Queued…"
            FastDownloadEngine.Status.PROBING -> item.errorMessage.ifBlank { "Connecting…" }
            FastDownloadEngine.Status.DOWNLOADING -> {
                val base =
                    "${item.threadsUsed}x · ${formatBytes(item.speedBytesPerSec)}/s · ${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)} ($pct%)"
                val eta = item.etaSeconds?.let { " · ${formatEtaSeconds(it)} left" } ?: ""
                base + eta
            }
            FastDownloadEngine.Status.COMPLETED ->
                "${item.category.label} · ${formatBytes(item.totalBytes)} · Completed"
            FastDownloadEngine.Status.PAUSED ->
                if (item.errorMessage.isNotBlank()) {
                    "${item.errorMessage} · ${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)}"
                } else {
                    "Paused · ${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)}"
                }
            FastDownloadEngine.Status.FAILED ->
                "Failed: ${item.errorMessage}"
            FastDownloadEngine.Status.CANCELED ->
                "Canceled (partial file deleted)"
        }

        infoCol.addView(TextView(this).apply {
            text = item.fileName
            textSize = 13.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
            setTextColor(primary)
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
        })
        infoCol.addView(TextView(this).apply {
            text = meta
            textSize = 11.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(secondary)
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
        })
        topRow.addView(infoCol)
        card.addView(topRow)

        if (item.status == FastDownloadEngine.Status.DOWNLOADING ||
            item.status == FastDownloadEngine.Status.PROBING ||
            item.status == FastDownloadEngine.Status.QUEUED ||
            item.status == FastDownloadEngine.Status.PAUSED
        ) {
            card.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (4 * density).toInt()
                ).apply { topMargin = (6 * density).toInt() }
                max = 100
                isIndeterminate = item.status == FastDownloadEngine.Status.PROBING ||
                    item.status == FastDownloadEngine.Status.QUEUED ||
                    item.totalBytes <= 0L
                progress = pct
                progressTintList = ColorStateList.valueOf(accent)
            })
        }

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, (8 * density).toInt(), 0, 0)
        }

        fun makeActionChip(label: String, color: Int, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = label
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(color)
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
                background = makeGlassCardDrawable(dark, color, 10f, 65)
                setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = (6 * density).toInt() }
                setOnClickListener { onClick() }
            }
        }

        val green = Color.parseColor("#34C759")
        val red = Color.parseColor("#FF3B30")

        when (item.status) {
            FastDownloadEngine.Status.COMPLETED -> {
                val primaryActionLabel = if (FastDownloadEngine.isApkDownload(item)) "Install" else "Open"
                actionsRow.addView(makeActionChip(primaryActionLabel, accent) { openDownloadedItem(item) })
                actionsRow.addView(makeActionChip("Share", primary) { shareDownloadedItem(item) })
                actionsRow.addView(makeActionChip("Remove History", secondary) {
                    FastDownloadEngine.removeFromHistoryOnly(this, item.id)
                    EvoToast.show(this,R.string.removed_from_history_file_kept, Toast.LENGTH_SHORT)
                })
                actionsRow.addView(makeActionChip("Delete File", red) {
                    confirmDeleteSingleFile(item)
                })
            }
            FastDownloadEngine.Status.DOWNLOADING,
            FastDownloadEngine.Status.PROBING,
            FastDownloadEngine.Status.QUEUED -> {
                actionsRow.addView(makeActionChip("Pause", accent) {
                    FastDownloadEngine.pause(this, item.id)
                })
                actionsRow.addView(makeActionChip("Cancel", red) {
                    FastDownloadEngine.cancel(this, item.id)
                })
            }
            FastDownloadEngine.Status.PAUSED, FastDownloadEngine.Status.FAILED -> {
                actionsRow.addView(makeActionChip("Resume", green) {
                    FastDownloadEngine.resume(this, item.id)
                })
                actionsRow.addView(makeActionChip("Cancel", red) {
                    FastDownloadEngine.cancel(this, item.id)
                })
            }
            FastDownloadEngine.Status.CANCELED -> {
                actionsRow.addView(makeActionChip("Remove Task", secondary) {
                    FastDownloadEngine.removeCancelledOrPartialTask(this, item.id)
                })
            }
        }

        card.addView(actionsRow)

        // M5 — expose the real SHA-256 recorded while saving: long-press a
        // completed download to copy it for manual checksum verification.
        if (item.status == FastDownloadEngine.Status.COMPLETED && item.sha256.isNotBlank()) {
            card.setOnLongClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("SHA-256", item.sha256))
                EvoToast.show(this,R.string.sha_256_copied, Toast.LENGTH_SHORT)
                true
            }
        }
        return card
    }

    private fun formatEtaSeconds(seconds: Long): String = when {
        seconds >= 3600 -> "${seconds / 3600}h ${(seconds % 3600) / 60}m"
        seconds >= 60 -> "${seconds / 60}m ${seconds % 60}s"
        else -> "${seconds}s"
    }

    private fun makeEmptyStateText(msg: String, color: Int, density: Float): TextView {
        return TextView(this).apply {
            text = msg
            textSize = 13.5f
            setTextColor(color)
            gravity = Gravity.CENTER
            setPadding(0, (36 * density).toInt(), 0, (36 * density).toInt())
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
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
            pressSpring()
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeGlassCardDrawable(dark, accent, 14f, 24)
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
            textSize = 13.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(primary)
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
        }
        val tvSub = TextView(this).apply {
            text = subtitle
            textSize = 11.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
            setTextColor(secondary)
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
        }
        textCol.addView(tvTitle)
        textCol.addView(tvSub)

        val btn = TextView(this).apply {
            text = actionLabel
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(accent)
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
            setPadding((10 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
            setOnClickListener { onAction() }
        }

        row.addView(textCol)
        row.addView(btn)
        return row
    }

    private fun visibleSwitcherTabs(): List<IndexedValue<BrowserTab>> {
        val base = tabs.withIndex().filter { it.value.isIncognito == tabSwitcherFilterIncognito }
        val query = tabSearchQuery
        if (query.isEmpty()) return base
        return base.filter { indexed ->
            val tab = indexed.value
            val currentUrl = tab.webView?.url ?: tab.savedUrl
            tabDisplayTitle(tab).contains(query, ignoreCase = true) ||
                currentUrl.contains(query, ignoreCase = true)
        }
    }

    private fun enterTabSelectionMode(initialTabId: String? = null) {
        if (visibleSwitcherTabs().isEmpty()) return
        binding.tabSortPopupOverlay.visibility = View.GONE
        isTabSelectionMode = true
        selectedTabIds.clear()
        if (initialTabId != null) {
            selectedTabIds.add(initialTabId)
        }
        renderTabCards()
    }

    private fun exitTabSelectionMode(rerender: Boolean = false) {
        isTabSelectionMode = false
        selectedTabIds.clear()
        if (rerender && binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
            renderTabCards()
        }
    }

    private fun selectAllVisibleTabs() {
        val visibleIds = visibleSwitcherTabs().map { it.value.id }
        if (visibleIds.isEmpty()) return
        val allSelected = visibleIds.all { it in selectedTabIds }
        selectedTabIds.clear()
        if (!allSelected) {
            selectedTabIds.addAll(visibleIds)
        }
        renderTabCards()
    }

    private fun closeSelectedTabs() {
        finalizePendingClosedTab()
        val targetIncognito = tabSwitcherFilterIncognito
        val indicesToClose = tabs.indices
            .filter { idx ->
                val tab = tabs[idx]
                tab.isIncognito == targetIncognito && tab.id in selectedTabIds
            }
            .sortedDescending()
        if (indicesToClose.isEmpty()) return

        val currentActive = activeTab()
        var closedIncognito = false
        for (idx in indicesToClose) {
            val removed = tabs.removeAt(idx)
            removeTabFromGroup(removed, notifyStrip = false)
            disposeTabResources(removed)
            if (removed.isIncognito) closedIncognito = true
        }

        if (closedIncognito) {
            runCatching { ProfileManager.getCookieManager(activeProfileId).flush() }
            if (tabs.none { it.isIncognito }) {
                FastDownloadEngine.clearIncognitoDownloads(this)
                incognitoDownloadNoticeShownInSession = false
                MediaPlaybackCoordinator.onIncognitoClosed(this)
            }
        }

        isTabSelectionMode = false
        selectedTabIds.clear()

        if (tabs.isEmpty()) {
            tabSwitcherFilterIncognito = false
            openNewTab(null, switchTo = true, isIncognito = false)
        } else {
            val keptIdx = currentActive?.let { tabs.indexOf(it) } ?: -1
            val sameGroupIdx = tabs.indexOfFirst { it.isIncognito == targetIncognito }
            val nextIndex = when {
                keptIdx >= 0 -> keptIdx
                sameGroupIdx >= 0 -> sameGroupIdx
                else -> activeTabIndex.coerceIn(0, tabs.lastIndex)
            }
            switchToTab(nextIndex)
        }
        schedulePersistTabs()

        val closedCount = indicesToClose.size
        EvoToast.show(
            this,this.getString(R.string.closed_closedcount_if_closedcount_1_tab_else_tabs, closedCount, if (closedCount == 1) "tab" else "tabs"),
            Toast.LENGTH_SHORT
        )

        if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
            renderTabCards()
        }
    }

    private fun setupTabSwitcherOverlay() {
        ensureTabSwitcherProfilePill()

        // M16: live tab search box above the Normal/Private filter row.
        val switcherParent = binding.tabGroupFilterRow.parent as? LinearLayout
        if (switcherParent != null && switcherParent.findViewWithTag<View>("tab_search_box") == null) {
            val searchDensity = resources.displayMetrics.density
            fun searchDp(v: Int): Int = (v * searchDensity + 0.5f).toInt()
            val tabSearch = EditText(this).apply {
                tag = "tab_search_box"
                hint = getString(R.string.tab_search_hint)
                setSingleLine(true)
                inputType = android.text.InputType.TYPE_CLASS_TEXT
                val ta = obtainStyledAttributes(intArrayOf(android.R.attr.textColorPrimary))
                setTextColor(ta.getColor(0, Color.WHITE))
                ta.recycle()
                setHintTextColor(Color.argb(150, 142, 142, 146))
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 99f * searchDensity
                    setColor(if (isDarkUi()) Color.argb(40, 255, 255, 255) else Color.argb(28, 0, 0, 0))
                }
                setPadding(searchDp(16), searchDp(10), searchDp(16), searchDp(10))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = searchDp(8) }
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        tabSearchQuery = s?.toString()?.trim().orEmpty()
                        renderTabCards()
                    }
                    override fun afterTextChanged(s: android.text.Editable?) {}
                })
            }
            val filterIdx = switcherParent.indexOfChild(binding.tabGroupFilterRow)
            switcherParent.addView(tabSearch, filterIdx.coerceAtLeast(0))
        }
        binding.btnTabsDone.setOnClickListener {
            exitTabSelectionMode(rerender = false)
            binding.tabSortPopupOverlay.visibility = View.GONE
            closeTabSwitcherAnimated()
            updateBarVisibilityForActiveTab()
        }

        binding.btnTabsAddNormal.setOnClickListener {
            try {
                exitTabSelectionMode(rerender = false)
                binding.tabSortPopupOverlay.visibility = View.GONE
                closeTabSwitcherAnimated()
                openNewTab(null, switchTo = true, isIncognito = false)
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this@BrowserActivity, "tabs-add-normal", t)
            }
        }

        binding.btnTabsAddIncognito.setOnClickListener {
            try {
                exitTabSelectionMode(rerender = false)
                binding.tabSortPopupOverlay.visibility = View.GONE
                closeTabSwitcherAnimated()
                openNewTab(null, switchTo = true, isIncognito = true)
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this@BrowserActivity, "tabs-add-incognito", t)
            }
        }

        binding.btnTabsClosePrivate.setOnClickListener {
            try {
                exitTabSelectionMode(rerender = false)
                closeAllIncognitoTabs()
                tabSwitcherFilterIncognito = false
                if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
                    renderTabCards()
                }
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this@BrowserActivity, "tabs-close-private", t)
            }
        }

        binding.btnTabFilterNormal.pressSpring()
        binding.btnTabFilterPrivate.pressSpring()

        binding.btnTabFilterNormal.setOnClickListener {
            if (tabSwitcherFilterIncognito) {
                tabSwitcherFilterIncognito = false
                applyVisualTheme()
                exitTabSelectionMode(rerender = true)
            }
        }

        binding.btnTabFilterPrivate.setOnClickListener {
            if (!tabSwitcherFilterIncognito) {
                tabSwitcherFilterIncognito = true
                applyVisualTheme()
                exitTabSelectionMode(rerender = true)
            }
        }

        binding.btnTabsSelect.setOnClickListener {
            if (isTabSelectionMode) {
                exitTabSelectionMode(rerender = true)
            } else {
                enterTabSelectionMode()
            }
        }

        binding.btnTabsSelectAll.setOnClickListener {
            selectAllVisibleTabs()
        }

        binding.btnTabsGroupSelected.setOnClickListener {
            try {
                val targetIncognito = tabSwitcherFilterIncognito
                val selectedTabs = tabs.filter { it.isIncognito == targetIncognito && it.id in selectedTabIds }
                if (selectedTabs.isEmpty()) return@setOnClickListener
                showGroupPickerDialog(
                    targetIncognito = targetIncognito,
                    includeUngroupOption = selectedTabs.any { it.groupId != null }
                ) { chosenGroupId ->
                    for (t in selectedTabs) {
                        assignTabToGroup(t, chosenGroupId)
                    }
                    exitTabSelectionMode(rerender = true)
                }
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this@BrowserActivity, "tabs-group-selected", t)
            }
        }

        binding.btnTabsCloseSelected.setOnClickListener {
            try {
                closeSelectedTabs()
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this@BrowserActivity, "tabs-close-selected", t)
            }
        }

        binding.btnTabsSort.setOnClickListener {
            try {
                toggleTabSortPopup()
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this@BrowserActivity, "tabs-sort", t)
            }
        }

        binding.btnTabsCountPill.setOnClickListener {
            toggleTabSortPopup()
        }

        binding.btnTabsCountPill.setOnLongClickListener {
            toggleTabSortPopup(forceShow = true)
            true
        }

        binding.tabSortPopupOverlay.setOnClickListener {
            binding.tabSortPopupOverlay.visibility = View.GONE
        }
        binding.tabSortPopupCard.setOnClickListener { }

        binding.btnArrangeTabsByTitle.setOnClickListener {
            try {
                binding.tabSortPopupOverlay.visibility = View.GONE
                sortTabsByTitle()
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this@BrowserActivity, "tabs-sort-by-title", t)
            }
        }

        binding.btnArrangeTabsByWebsite.setOnClickListener {
            try {
                binding.tabSortPopupOverlay.visibility = View.GONE
                sortTabsByWebsite()
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this@BrowserActivity, "tabs-sort-by-website", t)
            }
        }

        binding.btnCloseAllTabs.setOnClickListener {
            try {
                binding.tabSortPopupOverlay.visibility = View.GONE
                closeTabSwitcherAnimated()
                closeAllTabs()
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this@BrowserActivity, "tabs-close-all", t)
            }
        }
    }

    private fun toggleTabSortPopup(forceShow: Boolean = false) {
        val show = if (forceShow) true else binding.tabSortPopupOverlay.visibility != View.VISIBLE
        binding.tabSortPopupOverlay.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            binding.tabSortPopupOverlay.bringToFront()
        }
    }

    private fun tabDisplayTitle(tab: BrowserTab): String {
        return when {
            tab.isHome && tab.isIncognito -> "Private Start Page"
            tab.isHome -> "Start Page"
            else -> tab.webView?.title?.takeIf { it.isNotBlank() }
                ?: tab.savedTitle.takeIf { it.isNotBlank() }
                ?: Uri.parse(tab.webView?.url ?: tab.savedUrl).host?.removePrefix("www.")
                ?: "New Tab"
        }
    }

    private fun tabDisplayHost(tab: BrowserTab): String {
        if (tab.isHome) return ""
        return try {
            Uri.parse(tab.webView?.url ?: tab.savedUrl).host?.removePrefix("www.").orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun sortTabsByTitle() {
        val current = activeTab() ?: return
        tabs.sortWith(compareBy<BrowserTab> { it.isHome }.thenBy { tabDisplayTitle(it).lowercase() })
        activeTabIndex = tabs.indexOf(current).coerceAtLeast(0)
        schedulePersistTabs()
        renderTabCards()
    }

    private fun sortTabsByWebsite() {
        val current = activeTab() ?: return
        tabs.sortWith(
            compareBy<BrowserTab> { it.isHome }
                .thenBy { tabDisplayHost(it).lowercase() }
                .thenBy { tabDisplayTitle(it).lowercase() }
        )
        activeTabIndex = tabs.indexOf(current).coerceAtLeast(0)
        schedulePersistTabs()
        renderTabCards()
    }

    private fun applyTabSwitcherBackdropStyle(
        winBg: android.graphics.drawable.Drawable? = window.decorView.background,
        isDark: Boolean = isDarkUi(),
        isIncognito: Boolean = activeTab()?.isIncognito == true || tabSwitcherFilterIncognito,
        accentColor: Int = activeAccentColor()
    ) {
        val baseColor = when {
            isIncognito && !isDark -> Color.parseColor("#E8E8EE")
            isIncognito -> Color.parseColor("#121118")
            isDark -> Color.BLACK
            else -> Color.WHITE
        }
        val effectiveAccent = if (isIncognito) privateAccentColor(isDark) else accentColor
        val effectiveBgStyle = if (prefs.liteModeEnabled && prefs.tabSwitcherBgStyle == PrefsManager.TabSwitcherBgStyle.LIQUID_GLASS) {
            PrefsManager.TabSwitcherBgStyle.OPAQUE
        } else {
            prefs.tabSwitcherBgStyle
        }
        when (effectiveBgStyle) {
            PrefsManager.TabSwitcherBgStyle.LIQUID_GLASS -> {
                val palette = liquidGlassPalette(isDark, isIncognito)
                val canBlur = palette.blurAllowed && !isFullscreenVideoActive()
                EvoGlassHelper.applyBlurSurface(
                    blurView = binding.tabSwitcherOverlay,
                    target = binding.browserBlurTarget,
                    windowBackground = winBg,
                    isDark = isDark,
                    cornerDp = 0f,
                    blurEnabled = canBlur,
                    isIncognito = isIncognito,
                    borderAlpha = 0,
                    shadowDp = 0f,
                    blurRadiusDp = 25f
                )
                if (canBlur) {
                    binding.tabSwitcherOverlay.setOverlayColor(palette.liveTintColor)
                    binding.tabSwitcherScrim.setBackgroundColor(Color.TRANSPARENT)
                } else {
                    binding.tabSwitcherScrim.setBackgroundColor(palette.scrimColor)
                }
            }
            PrefsManager.TabSwitcherBgStyle.OPAQUE -> {
                binding.tabSwitcherOverlay.setBlurAutoUpdate(false)
                binding.tabSwitcherOverlay.setBlurEnabled(false)
                binding.tabSwitcherOverlay.setBackgroundColor(baseColor)
                binding.tabSwitcherOverlay.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                binding.tabSwitcherOverlay.elevation = 16f * resources.displayMetrics.density
                binding.tabSwitcherScrim.setBackgroundColor(Color.TRANSPARENT)
            }
            PrefsManager.TabSwitcherBgStyle.ACCENT -> {
                binding.tabSwitcherOverlay.setBlurAutoUpdate(false)
                binding.tabSwitcherOverlay.setBlurEnabled(false)
                binding.tabSwitcherOverlay.setBackgroundColor(baseColor)
                binding.tabSwitcherOverlay.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                binding.tabSwitcherOverlay.elevation = 16f * resources.displayMetrics.density
                val washTop = Color.argb(
                    41, // ~16% alpha
                    Color.red(effectiveAccent),
                    Color.green(effectiveAccent),
                    Color.blue(effectiveAccent)
                )
                val washMid = Color.argb(
                    26, // ~10% alpha
                    Color.red(effectiveAccent),
                    Color.green(effectiveAccent),
                    Color.blue(effectiveAccent)
                )
                binding.tabSwitcherScrim.background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(washTop, washMid, Color.TRANSPARENT)
                )
            }
        }
    }

    private var tabSwitcherCloseSeq = 0

    private fun closeTabSwitcherAnimated() {
        val v = binding.tabSwitcherOverlay
        if (v.visibility != View.VISIBLE) return
        val seq = ++tabSwitcherCloseSeq
        v.animate().cancel()
        v.animate()
            .alpha(0f)
            .scaleX(0.96f)
            .scaleY(0.96f)
            .setDuration(160L)
            .setInterpolator(AccelerateInterpolator())
            .start()
        v.postDelayed({
            if (seq == tabSwitcherCloseSeq && v.alpha <= 0.5f) {
                v.visibility = View.GONE
                v.alpha = 1f
                v.scaleX = 1f
                v.scaleY = 1f
            }
        }, 190L)
    }

    private fun openTabSwitcher() {
        // M30: opening the tab switcher must never crash the browser (private-tab crash guard).
        try {
            openTabSwitcherInternal()
        } catch (t: Throwable) {
            runCatching {
                tabSwitcherCloseSeq++
                binding.tabSwitcherOverlay.visibility = View.GONE
            }
            EvoApplication.reportCaught(this, "open-tab-switcher", t)
        }
    }

    private fun openTabSwitcherInternal() {
        tabSwitcherCloseSeq++
        activeTab()?.let { if (!it.isHome) captureTabThumbnail(it) }
        tabSwitcherFilterIncognito = activeTab()?.isIncognito == true
        tabSearchQuery = ""
        (binding.tabGroupFilterRow.parent as? LinearLayout)
            ?.findViewWithTag<EditText>("tab_search_box")
            ?.setText("")
        isTabSelectionMode = false
        selectedTabIds.clear()
        binding.tabSortPopupOverlay.visibility = View.GONE
        applyVisualTheme()
        applyTabSwitcherBackdropStyle()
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

        val normalCount = tabs.count { !it.isIncognito }
        val privateCount = tabs.count { it.isIncognito }
        val visibleTabs = visibleSwitcherTabs()
        val visibleIds = visibleTabs.mapTo(hashSetOf()) { it.value.id }
        // Ensure selection stays strictly scoped to the currently active/visible tab group.
        selectedTabIds.retainAll(visibleIds)
        if (isTabSelectionMode && visibleTabs.isEmpty()) {
            isTabSelectionMode = false
            selectedTabIds.clear()
        }

        val hasIncognito = privateCount > 0
        binding.btnTabsClosePrivate.visibility =
            if (hasIncognito && !isTabSelectionMode) View.VISIBLE else View.GONE
        binding.btnTabsSort.visibility = if (isTabSelectionMode) View.GONE else View.VISIBLE
        binding.btnTabsSelect.visibility =
            if (visibleTabs.isNotEmpty() || isTabSelectionMode) View.VISIBLE else View.GONE
        binding.btnTabsSelect.setText(
            if (isTabSelectionMode) R.string.browser_tabs_cancel else R.string.browser_tabs_select
        )

        binding.tabSwitcherBottomBar.visibility = if (isTabSelectionMode) View.GONE else View.VISIBLE
        binding.tabSelectionActionBar.visibility = if (isTabSelectionMode) View.VISIBLE else View.GONE

        val selectedCount = selectedTabIds.size
        val countLabel = "${tabs.size} ${if (tabs.size == 1) "Tab" else "Tabs"}"
        binding.tvTabSwitcherTitle.text = if (isTabSelectionMode) {
            "$selectedCount selected"
        } else {
            countLabel
        }
        binding.tvTabPillCount.text = countLabel

        if (isTabSelectionMode) {
            val allVisibleSelected = visibleTabs.isNotEmpty() && visibleTabs.all { it.value.id in selectedTabIds }
            binding.btnTabsSelectAll.setText(
                if (allVisibleSelected) R.string.browser_tabs_deselect_all else R.string.browser_tabs_select_all
            )
            binding.btnTabsGroupSelected.alpha = if (selectedCount > 0) 1f else 0.45f
            binding.btnTabsGroupSelected.isEnabled = selectedCount > 0
            binding.btnTabsCloseSelected.text = if (selectedCount > 0) {
                "${getString(R.string.browser_tabs_close_selected)} ($selectedCount)"
            } else {
                getString(R.string.browser_tabs_close_selected)
            }
            binding.btnTabsCloseSelected.alpha = if (selectedCount > 0) 1f else 0.45f
            binding.btnTabsCloseSelected.isEnabled = selectedCount > 0
        }

        val dark = isDarkUi()
        val isIncognito = activeTab()?.isIncognito == true || tabSwitcherFilterIncognito
        val isLiquidGlass = EvoThemeTokens.isLiquidGlass(prefs)
        val glassPalette = if (isLiquidGlass) liquidGlassPalette(dark, isIncognito) else null
        val accent = activeAccentColor()
        val privatePurple = privateAccentColor(dark)
        val primaryText = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.BLACK
        val secondaryText = glassPalette?.secondaryTextColor ?: if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        updateTabSwitcherProfilePill(dark, primaryText)

        binding.btnTabFilterNormal.text = "${getString(R.string.browser_tabs_group_normal)} ($normalCount)"
        binding.btnTabFilterPrivate.text = "${getString(R.string.browser_tabs_group_private)} ($privateCount)"
        binding.btnTabFilterNormal.background = if (isLiquidGlass) {
            EvoThemeTokens.makeGlassDrawable(liquidGlassPalette(dark, false), resources.displayMetrics.density, 17f).apply {
                if (!tabSwitcherFilterIncognito) {
                    setStroke((1.5f * resources.displayMetrics.density).roundToInt().coerceAtLeast(1), accent)
                }
            }
        } else {
            makeGlassCardDrawable(
                dark = dark,
                accentColor = accent,
                cornerDp = 17f,
                borderAlpha = if (!tabSwitcherFilterIncognito) 160 else 28
            )
        }
        binding.btnTabFilterNormal.setTextColor(if (!tabSwitcherFilterIncognito) accent else secondaryText)
        binding.btnTabFilterPrivate.background = if (isLiquidGlass) {
            EvoThemeTokens.makeGlassDrawable(liquidGlassPalette(dark, true), resources.displayMetrics.density, 17f).apply {
                if (tabSwitcherFilterIncognito) {
                    setStroke((1.5f * resources.displayMetrics.density).roundToInt().coerceAtLeast(1), privatePurple)
                }
            }
        } else {
            makeGlassCardDrawable(
                dark = dark,
                accentColor = privatePurple,
                cornerDp = 17f,
                borderAlpha = if (tabSwitcherFilterIncognito) 160 else 28
            )
        }
        binding.btnTabFilterPrivate.setTextColor(if (tabSwitcherFilterIncognito) privatePurple else secondaryText)

        val density = resources.displayMetrics.density
        if (visibleTabs.isEmpty()) {
            val emptyView = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (48 * density).toInt()
                }
                gravity = Gravity.CENTER
                text = when {
                    tabSearchQuery.isNotEmpty() -> getString(R.string.tab_switcher_no_match, tabSearchQuery)
                    tabSwitcherFilterIncognito -> getString(R.string.tab_switcher_no_private_tabs)
                    else -> getString(R.string.tab_switcher_no_normal_tabs)
                }
                textSize = 14f
                setTextColor(secondaryText)
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
            }
            container.addView(emptyView)
            return
        }

        cleanupEmptyGroups()
        val indexedById = visibleTabs.associateBy { it.value.id }
        val groupedEntries = mutableListOf<Pair<TabGroup, List<IndexedValue<BrowserTab>>>>()
        val assignedToRenderedGroup = HashSet<String>()

        for (group in tabGroups) {
            val members = group.tabIds.mapNotNull { id -> indexedById[id] }
            if (members.isNotEmpty()) {
                groupedEntries.add(group to members)
                members.forEach { assignedToRenderedGroup.add(it.value.id) }
            }
        }
        val ungroupedTabs = visibleTabs.filter { it.value.id !in assignedToRenderedGroup }

        val gap = (12 * density).toInt()
        groupedEntries.forEachIndexed { sectionIdx, (group, members) ->
            val header = buildTabGroupHeader(
                group = group,
                memberCount = members.size,
                dark = dark,
                primaryText = primaryText,
                secondaryText = secondaryText,
                density = density
            ).apply {
                (layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                    if (sectionIdx > 0) lp.topMargin = (14 * density).toInt()
                }
            }
            container.addView(header)
            if (!group.isCollapsed) {
                renderTabGridRows(container, members, dark, accent, density, gap)
            }
        }

        if (ungroupedTabs.isNotEmpty()) {
            if (groupedEntries.isNotEmpty()) {
                val ungroupedHeader = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = (16 * density).toInt()
                        bottomMargin = (8 * density).toInt()
                    }
                    text = "Ungrouped (${ungroupedTabs.size})"
                    textSize = 12.5f
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
                    setTextColor(secondaryText)
                }
                container.addView(ungroupedHeader)
            }
            renderTabGridRows(container, ungroupedTabs, dark, accent, density, gap)
        }
    }

    private fun renderTabGridRows(
        container: LinearLayout,
        items: List<IndexedValue<BrowserTab>>,
        dark: Boolean,
        accent: Int,
        density: Float,
        gap: Int
    ) {
        val pairs = items.chunked(2)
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

    private fun buildTabGroupHeader(
        group: TabGroup,
        memberCount: Int,
        dark: Boolean,
        primaryText: Int,
        secondaryText: Int,
        density: Float
    ): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (8 * density).toInt()
            }
            setPadding(
                (12 * density).toInt(),
                (8 * density).toInt(),
                (8 * density).toInt(),
                (8 * density).toInt()
            )
            background = if (EvoThemeTokens.isLiquidGlass(prefs)) {
                makeLiquidGlassCardDrawable(dark, tabSwitcherFilterIncognito || activeTab()?.isIncognito == true, 16f)
            } else {
                makeGlassCardDrawable(
                    dark = dark,
                    accentColor = group.color,
                    cornerDp = 16f,
                    borderAlpha = 110
                )
            }
            setOnClickListener {
                try {
                    group.isCollapsed = !group.isCollapsed
                    schedulePersistTabs()
                    renderTabCards()
                } catch (t: Throwable) {
                    EvoApplication.reportCaught(this@BrowserActivity, "group-header-collapse", t)
                }
            }
        }

        val dotSize = (10 * density).toInt()
        val dot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                marginEnd = (8 * density).toInt()
            }
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(group.color)
            }
        }
        val titleView = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            text = "${group.name} ($memberCount)"
            textSize = 13.5f
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
            setTextColor(primaryText)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val collapseLabel = TextView(this).apply {
            text = if (group.isCollapsed) "▸" else "▾"
            textSize = 14f
            setTextColor(secondaryText)
            setPadding((6 * density).toInt(), 0, (6 * density).toInt(), 0)
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
        }
        val btnAddInGroup = TextView(this).apply {
            text = "+"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(group.color)
            setPadding((8 * density).toInt(), (2 * density).toInt(), (8 * density).toInt(), (2 * density).toInt())
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
            contentDescription = getString(R.string.menu_open_tab_in_group)
            setOnClickListener {
                try {
                    exitTabSelectionMode(rerender = false)
                    binding.tabSortPopupOverlay.visibility = View.GONE
                    closeTabSwitcherAnimated()
                    openNewTab(
                        url = null,
                        switchTo = true,
                        isIncognito = tabSwitcherFilterIncognito,
                        groupId = group.id
                    )
                } catch (t: Throwable) {
                    EvoApplication.reportCaught(this@BrowserActivity, "group-add-tab", t)
                }
            }
        }
        val btnGroupMenu = TextView(this).apply {
            text = "⋯"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(secondaryText)
            setPadding((8 * density).toInt(), (2 * density).toInt(), (8 * density).toInt(), (2 * density).toInt())
            contentDescription = "Group options"
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
            setOnClickListener {
                try {
                    showGroupOptionsDialog(group, tabSwitcherFilterIncognito)
                } catch (t: Throwable) {
                    EvoApplication.reportCaught(this@BrowserActivity, "group-menu", t)
                }
            }
        }

        header.addView(dot)
        header.addView(titleView)
        header.addView(collapseLabel)
        header.addView(btnAddInGroup)
        header.addView(btnGroupMenu)
        return header
    }

    private fun closeTabGroup(groupId: String, targetIncognito: Boolean) {
        finalizePendingClosedTab()
        val indicesToClose = tabs.indices
            .filter { idx ->
                val t = tabs[idx]
                t.groupId == groupId && t.isIncognito == targetIncognito
            }
            .sortedDescending()
        if (indicesToClose.isEmpty()) return

        val currentActive = activeTab()
        var closedIncognito = false
        for (idx in indicesToClose) {
            val removed = tabs.removeAt(idx)
            removeTabFromGroup(removed, notifyStrip = false)
            disposeTabResources(removed)
            if (removed.isIncognito) closedIncognito = true
        }
        if (closedIncognito) {
            runCatching { ProfileManager.getCookieManager(activeProfileId).flush() }
            if (tabs.none { it.isIncognito }) {
                FastDownloadEngine.clearIncognitoDownloads(this)
                incognitoDownloadNoticeShownInSession = false
                MediaPlaybackCoordinator.onIncognitoClosed(this)
            }
        }
        selectedTabIds.clear()
        isTabSelectionMode = false

        if (tabs.isEmpty()) {
            tabSwitcherFilterIncognito = false
            openNewTab(null, switchTo = true, isIncognito = false)
        } else {
            val keptIdx = currentActive?.let { tabs.indexOf(it) } ?: -1
            val sameModeIdx = tabs.indexOfFirst { it.isIncognito == targetIncognito }
            val nextIdx = when {
                keptIdx >= 0 -> keptIdx
                sameModeIdx >= 0 -> sameModeIdx
                else -> activeTabIndex.coerceIn(0, tabs.lastIndex)
            }
            switchToTab(nextIdx)
        }
        schedulePersistTabs()
        if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
            renderTabCards()
        }
    }

    private fun openNewTabInActiveOrSelectedGroup() {
        val current = activeTab()
        val isIncognito = current?.isIncognito == true
        val activeGroupId = current?.groupId?.takeIf { id -> tabGroups.any { it.id == id } }
        if (activeGroupId != null) {
            openNewTab(url = null, switchTo = true, isIncognito = isIncognito, groupId = activeGroupId)
            return
        }
        showGroupPickerDialog(targetIncognito = isIncognito, includeUngroupOption = false) { chosenGroupId ->
            if (chosenGroupId != null) {
                if (current != null) {
                    // Move ONLY the active tab into the chosen group without spawning an extra Start Page tab.
                    assignTabToGroup(current, chosenGroupId)
                    val currentIdx = tabs.indexOfFirst { it.id == current.id }
                    if (currentIdx >= 0 && currentIdx != activeTabIndex) {
                        switchToTab(currentIdx)
                    }
                } else {
                    openNewTab(url = null, switchTo = true, isIncognito = isIncognito, groupId = chosenGroupId)
                }
            }
        }
    }

    /**
     * M32: group dialogs ride the one transparency slider — window fill is the same
     * frost-scaled overlay color as the 3-dots menu sheet (overlayColor applies
     * blurFrostScale internally), shaped as a rounded card with a rim stroke.
     */
    private fun applyGlassDialogBackground(dialog: android.app.Dialog) {
        val dark = isDarkUi()
        val density = resources.displayMetrics.density
        val fill = EvoGlassHelper.overlayColor(this, dark, activeTab()?.isIncognito == true)
        val window = dialog.window ?: return
        val gd = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 26f * density
            setColor(fill)
            setStroke(
                (1f * density).roundToInt().coerceAtLeast(1),
                EvoThemeTokens.rimColor(dark)
            )
        }
        val padH = (18 * density).toInt()
        val padV = (14 * density).toInt()
        window.setBackgroundDrawable(
            android.graphics.drawable.InsetDrawable(gd, padH, padV, padH, padV)
        )
    }

    private fun showGroupPickerDialog(
        targetIncognito: Boolean,
        includeUngroupOption: Boolean,
        onPicked: (String?) -> Unit
    ) {
        val matchingGroups = tabGroups.filter { group ->
            tabs.any { it.id in group.tabIds && it.isIncognito == targetIncognito }
        }
        val labels = mutableListOf<String>()
        val actionIds = mutableListOf<String?>()
        for (g in matchingGroups) {
            val cnt = tabs.count { it.id in g.tabIds && it.isIncognito == targetIncognito }
            labels.add("${g.name} ($cnt)")
            actionIds.add(g.id)
        }
        labels.add("+ New Group")
        actionIds.add("__CREATE__")
        if (includeUngroupOption) {
            labels.add("Remove from group")
            actionIds.add(null)
        }

        val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(if (targetIncognito) "Private Tab Groups" else "Tab Groups")
            .setItems(labels.toTypedArray()) { _, which ->
                try {
                    val action = actionIds[which]
                    if (action == "__CREATE__") {
                        showCreateOrEditGroupDialog(existingGroup = null) { name, color ->
                            val created = TabGroup(name = name, color = color)
                            tabGroups.add(created)
                            onPicked(created.id)
                        }
                    } else {
                        onPicked(action)
                    }
                } catch (t: Throwable) {
                    EvoApplication.reportCaught(this@BrowserActivity, "group-picker", t)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
        val dialog = FontManager.showStyled(builder, this, "BrowserActivity.GroupPicker")
        applyGlassDialogBackground(dialog)
    }

    private fun showGroupOptionsDialog(group: TabGroup, targetIncognito: Boolean) {
        val options = arrayOf("Rename & Color", "Ungroup tabs", "Close group")
        val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(group.name)
            .setItems(options) { _, which ->
                try {
                    when (which) {
                        0 -> showCreateOrEditGroupDialog(existingGroup = group) { newName, newColor ->
                            group.name = newName
                            group.color = newColor
                            schedulePersistTabs()
                            renderTabCards()
                        }
                        1 -> {
                            val members = tabs.filter { it.groupId == group.id && it.isIncognito == targetIncognito }
                            members.forEach { removeTabFromGroup(it) }
                            schedulePersistTabs()
                            renderTabCards()
                        }
                        2 -> closeTabGroup(group.id, targetIncognito)
                    }
                } catch (t: Throwable) {
                    EvoApplication.reportCaught(this@BrowserActivity, "group-options", t)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
        val dialog = FontManager.showStyled(builder, this, "BrowserActivity.GroupOptions")
        applyGlassDialogBackground(dialog)
    }

    private fun showCreateOrEditGroupDialog(
        existingGroup: TabGroup?,
        onSaved: (String, Int) -> Unit
    ) {
        val density = resources.displayMetrics.density
        val palette = groupPaletteColors()
        var chosenColor = existingGroup?.color ?: nextDefaultGroupColor()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * density).toInt()
            setPadding(pad, (12 * density).toInt(), pad, (4 * density).toInt())
        }
        val input = EditText(this).apply {
            hint = "Group name"
            setSingleLine(true)
            setText(existingGroup?.name ?: "Group ${tabGroups.size + 1}")
            selectAll()
        }
        container.addView(input)

        val swatchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (14 * density).toInt() }
        }
        val swatchViews = mutableListOf<View>()
        fun refreshSwatches() {
            swatchViews.forEachIndexed { idx, v ->
                val c = palette[idx]
                val selected = (c == chosenColor)
                v.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(c)
                    if (selected) {
                        setStroke((2.5f * density).toInt().coerceAtLeast(2), if (isDarkUi()) Color.WHITE else Color.BLACK)
                    }
                }
            }
        }
        val swatchSize = (30 * density).toInt()
        palette.forEach { colorValue ->
            val swatch = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(swatchSize, swatchSize).apply {
                    marginEnd = (10 * density).toInt()
                }
                setOnClickListener {
                    chosenColor = colorValue
                    refreshSwatches()
                }
            }
            swatchViews.add(swatch)
            swatchRow.addView(swatch)
        }
        refreshSwatches()
        container.addView(swatchRow)

        val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(if (existingGroup == null) "New Tab Group" else "Edit Tab Group")
            .setView(container)
            .setPositiveButton(if (existingGroup == null) "Create" else "Save") { _, _ ->
                val cleanName = input.text?.toString()?.trim()?.ifEmpty { "Group" } ?: "Group"
                onSaved(cleanName, chosenColor)
            }
            .setNegativeButton(android.R.string.cancel, null)
        val dialog = FontManager.showStyled(builder, this, "BrowserActivity.EditGroup")
        applyGlassDialogBackground(dialog)
    }

    private fun buildTabCard(
        index: Int,
        tab: BrowserTab,
        dark: Boolean,
        accent: Int,
        density: Float
    ): View {
        val isActive = index == activeTabIndex
        val isSelected = isTabSelectionMode && tab.id in selectedTabIds
        val groupColor = tab.groupId?.let { id -> tabGroups.firstOrNull { it.id == id }?.color }
        val cardColor = groupColor ?: if (tab.isIncognito) privateAccentColor(dark) else accent

        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            pressSpring()
            setOnClickListener {
                try {
                    if (isTabSelectionMode) {
                        if (!selectedTabIds.add(tab.id)) {
                            selectedTabIds.remove(tab.id)
                        }
                        renderTabCards()
                    } else {
                        binding.tabSortPopupOverlay.visibility = View.GONE
                        closeTabSwitcherAnimated()
                        switchToTab(index)
                    }
                } catch (t: Throwable) {
                    EvoApplication.reportCaught(this@BrowserActivity, "tab-card-click", t)
                }
            }
            setOnLongClickListener { view ->
                try {
                    if (!isTabSelectionMode) {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        showTabCardContextMenu(view, tab)
                    } else {
                        if (!selectedTabIds.add(tab.id)) {
                            selectedTabIds.remove(tab.id)
                        }
                        renderTabCards()
                    }
                } catch (t: Throwable) {
                    EvoApplication.reportCaught(this@BrowserActivity, "tab-card-longpress", t)
                }
                true
            }
        }

        val isLiquidGlass = EvoThemeTokens.isLiquidGlass(prefs)
        val glassPalette = if (isLiquidGlass) liquidGlassPalette(dark, tab.isIncognito) else null
        val cardBg = if (glassPalette != null) {
            EvoThemeTokens.makeGlassDrawable(glassPalette, density, 22f).apply {
                if (isSelected || isActive) {
                    setStroke((1.5f * density).roundToInt().coerceAtLeast(1), cardColor)
                }
            }
        } else {
            EvoGlassHelper.makeGlassSurface(
                context = this,
                isDark = dark,
                cornerDp = 22f,
                accentColor = cardColor,
                borderAlpha = when {
                    isSelected -> 235
                    isActive -> 200
                    else -> -1
                },
                isIncognito = tab.isIncognito
            )
        }

        val previewCard = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (160 * density).toInt()
            )
            background = cardBg
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            EvoGlassHelper.applySoftShadow(this, if (isActive) 4f else 2f)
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
            previewCard.addView(iv)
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
                if (tab.isIncognito) {
                    val sz = (28 * density).toInt()
                    layoutParams = LinearLayout.LayoutParams(sz, sz)
                    setImageResource(R.drawable.ic_incognito)
                    imageTintList = ColorStateList.valueOf(cardColor)
                } else {
                    layoutParams = LinearLayout.LayoutParams(
                        (76 * density).toInt(),
                        (26 * density).toInt()
                    )
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageResource(R.drawable.ic_brand_mark)
                    EvoGlassHelper.applyBrandLogoSurface(this, isDark = dark)
                }
            }
            val sub = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6 * density).toInt() }
                text = when {
                    tab.isIncognito -> "PRIVATE"
                    tab.isHome -> "START PAGE"
                    tab.webView == null -> "SAVED TAB"
                    else -> "LOADING"
                }
                textSize = 9.5f
                setTextColor(cardColor)
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
            }
            badge.addView(icon)
            badge.addView(sub)
            previewCard.addView(badge)
        }

        val primaryText = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.BLACK
        val secondaryText = glassPalette?.secondaryTextColor ?: if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        if (isTabSelectionMode) {
            val checkCircle = FrameLayout(this).apply {
                val sz = (24 * density).toInt()
                layoutParams = FrameLayout.LayoutParams(sz, sz, Gravity.TOP or Gravity.START).apply {
                    topMargin = (8 * density).toInt()
                    marginStart = (8 * density).toInt()
                }
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    if (isSelected) {
                        setColor(cardColor)
                        setStroke((1.5f * density).toInt(), Color.WHITE)
                    } else {
                        setColor(
                            if (dark) Color.argb(175, 28, 28, 30)
                            else Color.argb(200, 255, 255, 255)
                        )
                        setStroke((1.5f * density).toInt(), secondaryText)
                    }
                }
            }
            if (isSelected) {
                val ivCheck = ImageView(this).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    val pad = (5 * density).toInt()
                    setPadding(pad, pad, pad, pad)
                    setImageResource(R.drawable.ic_check)
                    setColorFilter(Color.WHITE)
                }
                checkCircle.addView(ivCheck)
            }
            previewCard.addView(checkCircle)
        } else {
            val closeCircle = FrameLayout(this).apply {
                val sz = (24 * density).toInt()
                layoutParams = FrameLayout.LayoutParams(sz, sz, Gravity.TOP or Gravity.END).apply {
                    topMargin = (8 * density).toInt()
                    marginEnd = (8 * density).toInt()
                }
                background = EvoGlassHelper.makeGlassSurface(
                    context = this@BrowserActivity,
                    isDark = dark,
                    cornerDp = 12f,
                    fillOverride = if (dark) Color.argb(185, 28, 28, 30) else Color.argb(200, 255, 255, 255)
                )
                setOnClickListener { closeBtn ->
                    try {
                        closeBtn.isEnabled = false
                        closeTabById(tab.id)
                        renderTabCards()
                    } catch (t: Throwable) {
                        EvoApplication.reportCaught(this@BrowserActivity, "tab-card-close", t)
                    }
                }
            }
            val ivX = ImageView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                val pad = (6 * density).toInt()
                setPadding(pad, pad, pad, pad)
                setImageResource(R.drawable.ic_close)
                setColorFilter(primaryText)
            }
            closeCircle.addView(ivX)
            previewCard.addView(closeCircle)
        }
        wrapper.addView(previewCard)

        // Favicon + Title under each rounded preview card
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (7 * density).toInt()
                bottomMargin = (4 * density).toInt()
            }
            setPadding((4 * density).toInt(), 0, (4 * density).toInt(), 0)
        }

        val faviconSize = (15 * density).toInt()
        val ivFavicon = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(faviconSize, faviconSize)
            val urlStr = tab.webView?.url ?: tab.savedUrl
            val cached = if (!tab.isHome && urlStr.isNotBlank()) loadCachedFavicon(urlStr) else null
            val webFav = if (!tab.isHome) tab.webView?.favicon else null
            when {
                tab.isIncognito -> {
                    setImageResource(R.drawable.ic_incognito)
                    imageTintList = ColorStateList.valueOf(privateAccentColor(dark))
                }
                tab.isHome -> {
                    layoutParams = LinearLayout.LayoutParams((20 * density).toInt(), faviconSize)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(0, 0, 0, 0)
                    setImageResource(R.drawable.ic_brand_square)
                    imageTintList = null
                }
                webFav != null && !webFav.isRecycled -> setImageBitmap(webFav)
                cached != null && !cached.isRecycled -> setImageBitmap(cached)
                else -> {
                    setImageResource(R.drawable.ic_globe)
                    imageTintList = ColorStateList.valueOf(secondaryText)
                }
            }
        }

        val titleText = tabDisplayTitle(tab)
        val tvTitle = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = (6 * density).toInt()
            }
            text = titleText
            textSize = 12.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(if (isActive) cardColor else primaryText)
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
        }

        footer.addView(ivFavicon)
        footer.addView(tvTitle)
        wrapper.addView(footer)
        return wrapper
    }

    private fun setupShieldsOverlay() {
        binding.shieldsOverlay.setOnClickListener { closeShieldsPanel() }
        binding.shieldsCard.setOnClickListener { }
        binding.btnShieldsClose.setOnClickListener { closeShieldsPanel() }
        binding.btnShieldsCustomRules.setOnClickListener { showCustomRulesDialog() }
        binding.btnShieldsAddToHome.setOnClickListener {
            closeShieldsPanel()
            openAddSiteToHomeScreenDialog()
        }
        binding.btnShieldsClearSiteData.setOnClickListener {
            val tab = activeTab() ?: return@setOnClickListener
            val host = tab.currentHost ?: return@setOnClickListener
            ClearBrowsingDataHelper.clearSiteData(prefs, host, tab.webView?.url ?: tab.savedUrl, tab.profileId)
            shieldsDirtyReload = true
            closeShieldsPanel()
            EvoToast.show(
                this,this.getString(R.string.cleared_cookies_storage_permissions_for_host_cache_is_global, host),
                Toast.LENGTH_LONG
            )
        }
        binding.btnShieldsUpdateLists.setOnClickListener {
            AdBlockUpdateWorker.runNow(this)
            EvoToast.show(this,R.string.updating_easylist_easyprivacy, Toast.LENGTH_SHORT)
            mainHandler.postDelayed({ updateShieldsTelemetryText() }, 2500L)
        }
    }

    private fun openShieldsPanel() {
        shieldsDirtyReload = false
        applyVisualTheme()
        updateShieldsTelemetryText()

        val active = activeTab()
        val host = active?.currentHost
        val canPinHome = active != null && !active.isHome &&
            SiteShortcutHelper.sanitizeHttpUrl(active.webView?.url ?: active.savedUrl) != null
        binding.rowSiteShields.visibility = if (host.isNullOrBlank()) View.GONE else View.VISIBLE
        binding.btnShieldsAddToHome.visibility = if (canPinHome) View.VISIBLE else View.GONE
        binding.btnShieldsClearSiteData.visibility = if (host.isNullOrBlank()) View.GONE else View.VISIBLE
        if (!host.isNullOrBlank()) {
            binding.tvSiteShieldTitle.text = "Shields for $host"
            binding.btnShieldsClearSiteData.text = "Clear data for $host"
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
            updateShieldUi()
            updateShieldsTelemetryText()
        }
        binding.swShieldsPopups.setOnCheckedChangeListener { _, isChecked ->
            prefs.adBlockPopupEnabled = isChecked
            shieldsDirtyReload = true
            updateShieldUi()
            updateShieldsTelemetryText()
        }
        binding.swShieldsTracking.setOnCheckedChangeListener { _, isChecked ->
            prefs.adBlockTrackerStripEnabled = isChecked
            shieldsDirtyReload = true
            updateShieldUi()
            updateShieldsTelemetryText()
        }
        binding.swShieldsCookies.setOnCheckedChangeListener { _, isChecked ->
            prefs.adBlockBlockThirdPartyCookies = isChecked
            tabs.forEach { tab ->
                tab.webView?.let { wv ->
                    ProfileManager.getCookieManager(tab.profileId)
                        .setAcceptThirdPartyCookies(wv, !prefs.adBlockBlockThirdPartyCookies)
                }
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
        updateBarVisibilityForActiveTab()
    }

    private fun updateShieldsTelemetryText() {
        val tab = activeTab()
        val pageBlocked = tab?.blockedOnPage?.get() ?: 0
        val state = currentShieldState(tab?.currentHost)
        val stateColor = shieldStateColor(state)
        val stateLabel = when (state) {
            ShieldState.FULL -> "ON"
            ShieldState.PARTIAL -> "PARTIAL"
            ShieldState.OFF -> "OFF"
        }
        binding.tvShieldsTelemetry.text =
            "$pageBlocked page · ${totalBlockedCount.get()} session · ${prefs.totalBlockedLifetime} total · $stateLabel"
        binding.tvShieldsTelemetry.setTextColor(stateColor)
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
                                if (it.isHome) "Start Page" else (it.webView?.title?.takeIf { t -> t.isNotBlank() } ?: it.savedTitle.ifBlank { "Tab ${nextIdx + 1}" })
                            } ?: ""
                            binding.tabSwipeHud.text = "← [${nextIdx + 1}/${tabs.size}] ${title.take(18)}"
                        } else if (dx <= -swipeThresholdPx) {
                            val nextIdx = (activeTabIndex + 1) % tabs.size
                            switchToTab(nextIdx)
                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            anchorX = event.rawX
                            val title = activeTab()?.let {
                                if (it.isHome) "Start Page" else (it.webView?.title?.takeIf { t -> t.isNotBlank() } ?: it.savedTitle.ifBlank { "Tab ${nextIdx + 1}" })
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
            try {
                closeBottomSheetMenu(immediate = true)
                openTabSwitcher()
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this, "browser-tabs-click", t)
            }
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
            EvoToast.show(this,R.string.voice_search_unavailable_on_device, Toast.LENGTH_SHORT)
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

    private enum class ClipboardPromptKind {
        PASTE,
        PASTE_AND_GO
    }

    private fun clipboardPromptKind(): ClipboardPromptKind? {
        return try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
            if (!cm.hasPrimaryClip()) return null
            val desc = cm.primaryClipDescription ?: return null
            val hasText = desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
            if (!hasText) return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                desc.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE &&
                desc.getConfidenceScore(TextClassifier.TYPE_URL) >= 0.5f
            ) {
                ClipboardPromptKind.PASTE_AND_GO
            } else {
                ClipboardPromptKind.PASTE
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readClipboardTextOnUserTap(): String? {
        return try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
            val clip = cm.primaryClip ?: return null
            if (clip.itemCount <= 0) return null
            clip.getItemAt(0)?.coerceToText(this)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun updateHomePasteButtonVisibility() {
        binding.btnHomePaste.visibility = if (clipboardPromptKind() != null) View.VISIBLE else View.GONE
    }

    private fun setupSuggestionListeners(editText: EditText, isAddressBar: Boolean) {
        editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (isAddressBar) {
                    cancelIdleAutoMinimize()
                    updateOmniboxEditActions()
                }
                if (!editText.hasFocus()) {
                    binding.blurSuggestionsCard.visibility = View.GONE
                    return
                }
                val q = s?.toString()?.trim().orEmpty()
                suggestionJob?.cancel()
                if (q.length < 2) {
                    renderUrlSuggestions(emptyList(), editText)
                    return
                }
                suggestionJob = lifecycleScope.launch {
                    delay(180L)
                    val list = viewModel.getCombinedSuggestions(q)
                    renderUrlSuggestions(list, editText)
                }
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        editText.setOnFocusChangeListener { _, hasFocus ->
            if (isAddressBar) {
                if (hasFocus) {
                    isOmniboxEditing = true
                    cancelIdleAutoMinimize()
                    mainHandler.removeCallbacks(appModeHideRunnable)
                    setBarHiddenByScroll(hidden = false, animate = false)
                } else {
                    isOmniboxEditing = false
                    if (isAppModeFullscreenActive && canAutoHideAppModeBar()) {
                        mainHandler.removeCallbacks(appModeHideRunnable)
                        mainHandler.postDelayed(appModeHideRunnable, 1800L)
                    }
                    scheduleIdleAutoMinimize()
                }
                updateAddressBarTextForCurrentFocus()
                updateOmniboxSecurityIcon()
            } else if (hasFocus) {
                updateHomePasteButtonVisibility()
            }
            applyToolbarLayout()
            updateBarVisibilityForActiveTab()
            if (hasFocus) {
                renderUrlSuggestions(emptyList(), editText)
            } else {
                mainHandler.postDelayed({
                    if (!binding.etBrowserUrl.hasFocus() && !binding.etHomeUrl.hasFocus()) {
                        binding.blurSuggestionsCard.visibility = View.GONE
                    }
                }, 150L)
            }
        }

        editText.setOnEditorActionListener { _, actionId, event ->
            val isEnter = actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_SEARCH ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isEnter) {
                loadInputOrUrl(editText.text?.toString().orEmpty())
                hideKeyboard()
                true
            } else {
                false
            }
        }
    }

    private fun showAddressBarPositionMenu(anchor: View) {
        if (isFinishing || isDestroyed) return
        addressBarPosPopup?.let { existing ->
            if (existing.isShowing) existing.dismiss()
        }
        anchor.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)

        val density = resources.displayMetrics.density
        val isIncognito = activeTab()?.isIncognito == true
        val dark = isDarkUi()
        val isLiquidGlass = EvoThemeTokens.isLiquidGlass(prefs)
        val glassPalette = if (isLiquidGlass) liquidGlassPalette(dark, isIncognito) else null
        val accent = activeAccentColor()
        val textColor = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.parseColor("#111114")
        val isTop = prefs.browserBarLayout == PrefsManager.BrowserBarLayout.TOP

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(
                (14 * density).toInt(),
                (11 * density).toInt(),
                (16 * density).toInt(),
                (11 * density).toInt()
            )
            background = if (glassPalette != null) {
                EvoThemeTokens.makeGlassDrawable(glassPalette, density, 18f)
            } else {
                EvoGlassHelper.makeGlassSurface(
                    context = this@BrowserActivity,
                    isDark = dark,
                    cornerDp = 18f,
                    accentColor = accent,
                    borderAlpha = 110,
                    isIncognito = isIncognito,
                    fillOverride = if (dark) Color.argb(242, 30, 30, 36) else Color.argb(245, 248, 248, 252)
                )
            }
            elevation = 14f * density
        }

        val iconView = ImageView(this).apply {
            val sz = (18 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(sz, sz)
            setImageResource(if (isTop) R.drawable.ic_arrow_down else R.drawable.ic_arrow_up)
            imageTintList = ColorStateList.valueOf(accent)
        }
        val labelView = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (10 * density).toInt() }
            text = getString(if (isTop) R.string.move_address_bar_to_bottom else R.string.move_address_bar_to_top)
            textSize = 13.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(textColor)
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
        }
        card.addView(iconView)
        card.addView(labelView)

        card.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val popupW = card.measuredWidth.coerceAtLeast((190 * density).toInt())
        val popupH = card.measuredHeight.coerceAtLeast((44 * density).toInt())

        val popup = android.widget.PopupWindow(card, popupW, popupH, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = 16f * density
            setOnDismissListener {
                if (addressBarPosPopup === this) {
                    addressBarPosPopup = null
                }
            }
        }
        addressBarPosPopup = popup

        card.setOnClickListener {
            anchor.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            popup.dismiss()
            if (isTop) {
                prefs.browserBarLayout = lastBottomBarLayout
            } else {
                lastBottomBarLayout = prefs.browserBarLayout
                prefs.browserBarLayout = PrefsManager.BrowserBarLayout.TOP
            }
            applyToolbarLayout()
            updateWebContainerBounds()
            applyGlassBarSurfaceForActiveTab()
            updateBarVisibilityForActiveTab()
            if (isAppModeFullscreenActive) {
                revealAppModeBarTemporarily(3500L)
            }
        }

        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        val screenW = resources.displayMetrics.widthPixels
        val x = (loc[0] + (anchor.width - popupW) / 2).coerceIn(
            (12 * density).toInt(),
            (screenW - popupW - (12 * density).toInt()).coerceAtLeast((12 * density).toInt())
        )
        val gap = (8 * density).toInt()
        val y = if (isTop) {
            loc[1] + anchor.height + gap
        } else {
            (loc[1] - popupH - gap).coerceAtLeast(lastInsetTopPx + (8 * density).toInt())
        }
        popup.showAtLocation(binding.browserFrameWrapper, Gravity.NO_GRAVITY, x, y)
    }

    private fun showTabCardContextMenu(anchor: View, tab: BrowserTab) {
        if (!anchor.isAttachedToWindow || isFinishing || isDestroyed) return
        try {
            tabCardContextPopup?.dismiss()
            tabCardContextPopup = null

            val density = resources.displayMetrics.density
            val dark = isDarkUi()
            val accent = if (tab.isIncognito) privateAccentColor(dark) else activeAccentColor()
            val textColor = if (dark) Color.WHITE else Color.parseColor("#111114")
            val dangerColor = Color.parseColor("#FF453A")

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(
                    (8 * density).toInt(),
                    (6 * density).toInt(),
                    (8 * density).toInt(),
                    (6 * density).toInt()
                )
                background = EvoGlassHelper.makeGlassSurface(
                    context = this@BrowserActivity,
                    isDark = dark,
                    cornerDp = 18f,
                    accentColor = accent,
                    borderAlpha = 110,
                    isIncognito = tab.isIncognito,
                    fillOverride = if (dark) Color.argb(244, 30, 30, 36) else Color.argb(246, 248, 248, 252)
                )
                elevation = 14f * density
            }

            lateinit var popup: android.widget.PopupWindow

            fun addAction(title: String, iconRes: Int, tint: Int, textOverride: Int = textColor, action: () -> Unit) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    pressSpring()
                    setPadding(
                        (12 * density).toInt(),
                        (10 * density).toInt(),
                        (16 * density).toInt(),
                        (10 * density).toInt()
                    )
                    setOnClickListener {
                        if (anchor.isAttachedToWindow) {
                            anchor.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        popup.dismiss()
                        action()
                    }
                }
                val iv = ImageView(this).apply {
                    val sz = (17 * density).toInt()
                    layoutParams = LinearLayout.LayoutParams(sz, sz)
                    setImageResource(iconRes)
                    imageTintList = ColorStateList.valueOf(tint)
                }
                val tv = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = (10 * density).toInt() }
                    text = title
                    textSize = 13.5f
                    setTextColor(textOverride)
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
                }
                row.addView(iv)
                row.addView(tv)
                card.addView(row)
            }

            addAction(getString(R.string.duplicate_tab), R.drawable.ic_copy, accent) {
                val idx = tabs.indexOfFirst { it.id == tab.id }
                if (idx >= 0) {
                    duplicateTab(idx)
                }
            }
            addAction(getString(R.string.select_tabs), R.drawable.ic_check, textColor) {
                enterTabSelectionMode(initialTabId = tab.id)
            }
            addAction(getString(R.string.close_tab), R.drawable.ic_close, dangerColor, textOverride = dangerColor) {
                closeTabById(tab.id)
                if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
                    renderTabCards()
                }
            }

            card.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val popupW = card.measuredWidth.coerceAtLeast((182 * density).toInt())
            val popupH = card.measuredHeight.coerceAtLeast((116 * density).toInt())

            popup = android.widget.PopupWindow(card, popupW, popupH, true).apply {
                isOutsideTouchable = true
                setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
                elevation = 16f * density
                setOnDismissListener {
                    if (tabCardContextPopup === this) {
                        tabCardContextPopup = null
                    }
                }
            }
            tabCardContextPopup = popup

            val loc = IntArray(2)
            anchor.getLocationInWindow(loc)
            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels
            val margin = (12 * density).toInt()
            val x = (loc[0] + (anchor.width - popupW) / 2).coerceIn(
                margin,
                (screenW - popupW - margin).coerceAtLeast(margin)
            )
            val preferredAbove = loc[1] - popupH - (6 * density).toInt()
            val minTop = lastInsetTopPx + (12 * density).toInt()
            val maxBottom = screenH - lastSystemBottomPx - popupH - (12 * density).toInt()
            val y = if (preferredAbove >= minTop) {
                preferredAbove
            } else {
                (loc[1] + (anchor.height - popupH) / 2).coerceIn(minTop, maxBottom.coerceAtLeast(minTop))
            }
            popup.showAtLocation(binding.browserFrameWrapper, Gravity.NO_GRAVITY, x, y)
        } catch (_: Throwable) {
        }
    }

    private fun attachWebViewLinkLongPressHandler(wv: WebView, tabRef: BrowserTab) {
        wv.setOnLongClickListener {
            if (tabRef != activeTab() || wv != activeWebView() || tabRef.isHome || customVideoView != null) {
                return@setOnLongClickListener false
            }
            val hit = wv.hitTestResult
            when (hit.type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                    val raw = hit.extra?.trim().orEmpty()
                    val scheme = classifyLinkMenuScheme(raw, wv.url) ?: return@setOnLongClickListener false
                    wv.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    showWebLinkContextMenu(wv, tabRef, raw, scheme)
                    true
                }
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                    val hrefHandler = Handler(Looper.getMainLooper()) { message ->
                        if (isFinishing || isDestroyed || tabRef != activeTab() || wv != activeWebView()) {
                            return@Handler true
                        }
                        val linkUrl = message.data?.getString("url")?.trim().orEmpty()
                        val scheme = classifyLinkMenuScheme(linkUrl, wv.url) ?: return@Handler true
                        wv.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        showWebLinkContextMenu(wv, tabRef, linkUrl, scheme)
                        true
                    }
                    wv.requestFocusNodeHref(Message.obtain(hrefHandler))
                    true
                }
                else -> false
            }
        }
    }

    private enum class LinkMenuSchemeMode {
        FULL_HTTP,
        EXTERNAL_LIMITED
    }

    private fun classifyLinkMenuScheme(rawUrl: String, pageUrl: String?): LinkMenuSchemeMode? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed == "#" || trimmed.startsWith("#")) return null
        val pageBase = pageUrl?.trim()?.substringBefore("#").orEmpty()
        if (pageBase.isNotEmpty() && trimmed == "$pageBase#") return null
        val lower = trimmed.lowercase(Locale.US)
        if (lower.startsWith("javascript:") || lower.startsWith("blob:")) return null
        val scheme = try {
            Uri.parse(trimmed).scheme?.lowercase(Locale.US).orEmpty()
        } catch (_: Exception) {
            ""
        }
        return when (scheme) {
            "http", "https" -> LinkMenuSchemeMode.FULL_HTTP
            "mailto", "tel", "geo", "intent" -> LinkMenuSchemeMode.EXTERNAL_LIMITED
            else -> null
        }
    }

    private fun showWebLinkContextMenu(
        anchor: View,
        sourceTab: BrowserTab,
        linkUrl: String,
        mode: LinkMenuSchemeMode
    ) {
        if (!anchor.isAttachedToWindow || isFinishing || isDestroyed) return
        try {
            linkContextPopup?.dismiss()
            linkContextPopup = null

            val density = resources.displayMetrics.density
            val dark = isDarkUi()
            val accent = if (sourceTab.isIncognito) privateAccentColor(dark) else activeAccentColor()
            val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) {
                liquidGlassPalette(dark, sourceTab.isIncognito)
            } else {
                null
            }
            val textColor = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.parseColor("#111114")
            val secondaryColor = glassPalette?.secondaryTextColor ?: if (dark) Color.parseColor("#D4D4DC") else Color.parseColor("#4A4A55")

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(
                    (8 * density).toInt(),
                    (6 * density).toInt(),
                    (8 * density).toInt(),
                    (6 * density).toInt()
                )
                background = if (glassPalette != null) {
                    makeLiquidGlassCardDrawable(dark, sourceTab.isIncognito, 18f)
                } else {
                    EvoGlassHelper.makeGlassSurface(
                        context = this@BrowserActivity,
                        isDark = dark,
                        cornerDp = 18f,
                        accentColor = accent,
                        borderAlpha = 110,
                        isIncognito = sourceTab.isIncognito,
                        fillOverride = if (dark) Color.argb(244, 24, 24, 30) else Color.argb(248, 249, 249, 252)
                    )
                }
                elevation = 14f * density
            }

            val urlHeader = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                setPadding(
                    (12 * density).toInt(),
                    (6 * density).toInt(),
                    (12 * density).toInt(),
                    (6 * density).toInt()
                )
                text = linkUrl
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                setTextColor(secondaryColor)
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 500)
            }
            card.addView(urlHeader)

            val divider = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (1 * density).toInt().coerceAtLeast(1)
                ).apply {
                    marginStart = (10 * density).toInt()
                    marginEnd = (10 * density).toInt()
                    bottomMargin = (2 * density).toInt()
                }
                setBackgroundColor(if (dark) Color.argb(38, 255, 255, 255) else Color.argb(26, 0, 0, 0))
            }
            card.addView(divider)

            lateinit var popup: android.widget.PopupWindow

            fun addAction(title: String, iconRes: Int, tint: Int, action: () -> Unit) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    pressSpring()
                    setPadding(
                        (12 * density).toInt(),
                        (10 * density).toInt(),
                        (16 * density).toInt(),
                        (10 * density).toInt()
                    )
                    setOnClickListener {
                        if (anchor.isAttachedToWindow) {
                            anchor.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        popup.dismiss()
                        action()
                    }
                }
                val iv = ImageView(this).apply {
                    val sz = (17 * density).toInt()
                    layoutParams = LinearLayout.LayoutParams(sz, sz)
                    setImageResource(iconRes)
                    imageTintList = ColorStateList.valueOf(tint)
                }
                val tv = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = (10 * density).toInt() }
                    text = title
                    textSize = 13.5f
                    setTextColor(textColor)
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
                }
                row.addView(iv)
                row.addView(tv)
                card.addView(row)
            }

            fun inheritedSourceGroupId(): String? {
                if (sourceTab.isIncognito || !prefs.linkOpenInSourceGroup) return null
                return sourceTab.groupId?.takeIf { gid -> tabGroups.any { it.id == gid } }
            }

            fun openWithChooser() {
                try {
                    val viewIntent = if (linkUrl.startsWith("intent:", ignoreCase = true)) {
                        Intent.parseUri(linkUrl, Intent.URI_INTENT_SCHEME).apply {
                            addCategory(Intent.CATEGORY_BROWSABLE)
                            component = null
                            selector = null
                        }
                    } else {
                        Intent(Intent.ACTION_VIEW, Uri.parse(linkUrl)).apply {
                            addCategory(Intent.CATEGORY_BROWSABLE)
                        }
                    }
                    val selfComponents = try {
                        packageManager.queryIntentActivities(viewIntent, PackageManager.MATCH_DEFAULT_ONLY)
                            .mapNotNull { ri ->
                                val ai = ri.activityInfo ?: return@mapNotNull null
                                if (ai.packageName == packageName) ComponentName(ai.packageName, ai.name) else null
                            }
                    } catch (_: Exception) {
                        emptyList()
                    } + ComponentName(this, BrowserActivity::class.java)

                    val chooser = Intent.createChooser(viewIntent, "Open with").apply {
                        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, selfComponents.distinct().toTypedArray())
                    }
                    startActivity(chooser)
                } catch (_: ActivityNotFoundException) {
                    EvoToast.show(this,R.string.no_app_found_to_open_this_link, Toast.LENGTH_SHORT)
                } catch (_: Exception) {
                    EvoToast.show(this,R.string.unable_to_open_this_link, Toast.LENGTH_SHORT)
                }
            }

            fun shareLink() {
                try {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, linkUrl)
                    }
                    startActivity(Intent.createChooser(shareIntent, "Share link"))
                } catch (_: Exception) {
                    EvoToast.show(this,R.string.no_app_available_to_share, Toast.LENGTH_SHORT)
                }
            }

            fun copyUrl() {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("URL", linkUrl))
                EvoToast.show(this,R.string.url_copied, Toast.LENGTH_SHORT)
            }

            if (mode == LinkMenuSchemeMode.FULL_HTTP) {
                // Alphabetical order: Background tab, Copy URL, Group tab, Incognito, New tab, Open with, Share
                addAction(getString(R.string.background_tab), R.drawable.ic_tabs, accent) {
                    val grp = inheritedSourceGroupId()
                    openNewTab(
                        url = linkUrl,
                        switchTo = false,
                        openAsWebPage = true,
                        isIncognito = sourceTab.isIncognito,
                        parentTab = sourceTab,
                        groupId = grp,
                        inheritParentGroup = grp != null
                    )
                    EvoToast.show(this,R.string.opened_in_background, Toast.LENGTH_SHORT)
                }
                addAction(getString(R.string.copy_url), R.drawable.ic_copy, textColor) { copyUrl() }
                addAction(getString(R.string.group_tab), R.drawable.ic_tools_folder, accent) {
                    if (sourceTab.isIncognito) {
                        val grpId = sourceTab.groupId?.takeIf { gid ->
                            tabGroups.any { it.id == gid } &&
                                tabs.none { it.groupId == gid && !it.isIncognito }
                        } ?: run {
                            val created = TabGroup(
                                name = "Group ${tabGroups.size + 1}",
                                color = nextDefaultGroupColor()
                            )
                            tabGroups.add(created)
                            assignTabToGroup(sourceTab, created.id)
                            created.id
                        }
                        openNewTab(
                            url = linkUrl,
                            switchTo = true,
                            openAsWebPage = true,
                            isIncognito = true,
                            parentTab = sourceTab,
                            groupId = grpId,
                            inheritParentGroup = true
                        )
                    } else {
                        val grpId = sourceTab.groupId?.takeIf { gid -> tabGroups.any { it.id == gid } } ?: run {
                            val created = TabGroup(
                                name = "Group ${tabGroups.size + 1}",
                                color = nextDefaultGroupColor()
                            )
                            tabGroups.add(created)
                            assignTabToGroup(sourceTab, created.id)
                            created.id
                        }
                        openNewTab(
                            url = linkUrl,
                            switchTo = true,
                            openAsWebPage = true,
                            isIncognito = false,
                            parentTab = sourceTab,
                            groupId = grpId,
                            inheritParentGroup = true
                        )
                    }
                }
                addAction(getString(R.string.incognito), R.drawable.ic_incognito, accent) {
                    openNewTab(
                        url = linkUrl,
                        switchTo = true,
                        openAsWebPage = true,
                        isIncognito = true,
                        parentTab = null,
                        groupId = null,
                        inheritParentGroup = false
                    )
                }
                addAction(getString(R.string.link_intel_title), R.drawable.ic_globe, accent) {
                    showLinkIntelligenceDialog(linkUrl, sourceTab)
                }
                addAction(getString(R.string.new_tab), R.drawable.ic_plus, textColor) {
                    val grp = inheritedSourceGroupId()
                    openNewTab(
                        url = linkUrl,
                        switchTo = true,
                        openAsWebPage = true,
                        isIncognito = sourceTab.isIncognito,
                        parentTab = sourceTab,
                        groupId = grp,
                        inheritParentGroup = grp != null
                    )
                }
                addAction(getString(R.string.open_with), R.drawable.ic_launch, textColor) { openWithChooser() }
                addAction(getString(R.string.browser_share), R.drawable.ic_share, textColor) { shareLink() }
            } else {
                // mailto / tel / geo / intent: Copy URL, Open with, Share (A-Z)
                addAction(getString(R.string.copy_url), R.drawable.ic_copy, textColor) { copyUrl() }
                addAction(getString(R.string.open_with), R.drawable.ic_launch, accent) { openWithChooser() }
                addAction(getString(R.string.browser_share), R.drawable.ic_share, textColor) { shareLink() }
            }

            val maxCardWidth = (resources.displayMetrics.widthPixels - (32 * density).toInt())
                .coerceAtLeast((210 * density).toInt())
                .coerceAtMost((260 * density).toInt())
            card.measure(
                View.MeasureSpec.makeMeasureSpec(maxCardWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val popupW = card.measuredWidth.coerceIn((200 * density).toInt(), maxCardWidth)
            val popupH = card.measuredHeight.coerceAtLeast((116 * density).toInt())

            popup = android.widget.PopupWindow(card, popupW, popupH, true).apply {
                isOutsideTouchable = true
                setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
                elevation = 16f * density
                setOnDismissListener {
                    if (linkContextPopup === this) {
                        linkContextPopup = null
                    }
                }
            }
            linkContextPopup = popup

            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels
            val margin = (12 * density).toInt()
            val x = (lastWebLongPressWindowX - popupW / 2).coerceIn(
                margin,
                (screenW - popupW - margin).coerceAtLeast(margin)
            )
            val minTop = lastInsetTopPx + (12 * density).toInt()
            val maxBottom = (screenH - lastSystemBottomPx - popupH - (12 * density).toInt()).coerceAtLeast(minTop)
            val preferredAbove = lastWebLongPressWindowY - popupH - (16 * density).toInt()
            val y = if (preferredAbove >= minTop) {
                preferredAbove
            } else {
                (lastWebLongPressWindowY + (16 * density).toInt()).coerceIn(minTop, maxBottom)
            }
            popup.showAtLocation(binding.root, Gravity.NO_GRAVITY, x, y)
        } catch (_: Throwable) {
        }
    }

    // ===================== EVO LINK INTELLIGENCE =====================

    private fun showLinkIntelligenceDialog(rawUrl: String, sourceTab: BrowserTab) {
        val result = LinkSanitizer.clean(rawUrl)
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()
        val dark = isDarkUi()
        val valueColor = if (dark) Color.WHITE else Color.parseColor("#111114")
        val labelColor = if (dark) Color.parseColor("#8E8E96") else Color.parseColor("#6E6E76")

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(4))
        }

        fun addSection(label: String, body: String, bodyColor: Int = valueColor) {
            container.addView(TextView(this).apply {
                text = label
                textSize = 11f
                setTextColor(labelColor)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
            })
            container.addView(TextView(this).apply {
                text = body
                textSize = 13f
                setTextIsSelectable(true)
                setTextColor(bodyColor)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(2) }
            })
        }

        addSection(getString(R.string.link_intel_original), result.original)
        if (result.changed) {
            addSection(getString(R.string.link_intel_cleaned), result.cleaned, Color.parseColor("#34C759"))
            addSection(getString(R.string.link_intel_removed), result.removedParams.joinToString(", "))
        } else {
            addSection(getString(R.string.link_intel_cleaned), getString(R.string.link_intel_no_tracking))
        }

        val hostBody = if (result.isIdnSuspicious) {
            val ascii = if (result.host != result.displayHost) "\n(${result.host})" else ""
            getString(R.string.link_intel_host_suspicious, result.displayHost) + ascii
        } else {
            result.displayHost.ifEmpty { "-" }
        }
        addSection(
            getString(R.string.link_intel_host),
            hostBody,
            if (result.isIdnSuspicious) Color.parseColor("#FF9F0A") else valueColor
        )
        if (result.protocolRisk == "http") {
            addSection(
                getString(R.string.link_intel_risk),
                getString(R.string.link_intel_risk_http),
                Color.parseColor("#FF453A")
            )
        }

        container.addView(TextView(this).apply {
            text = getString(R.string.link_intel_redirects)
            textSize = 11f
            setTextColor(labelColor)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        })
        val redirectView = TextView(this).apply {
            text = getString(R.string.link_intel_inspecting)
            textSize = 13f
            setTextColor(valueColor)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        }
        container.addView(redirectView)

        val scroll = android.widget.ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            isFillViewport = true
            addView(container)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.link_intel_title)
            .setView(scroll)
            .setPositiveButton(if (result.changed) R.string.link_intel_open_cleaned else R.string.link_intel_open) { _, _ ->
                val target = if (result.changed) result.cleaned else result.original
                val grp = if (!sourceTab.isIncognito && prefs.linkOpenInSourceGroup) {
                    sourceTab.groupId?.takeIf { gid -> tabGroups.any { it.id == gid } }
                } else {
                    null
                }
                openNewTab(
                    url = target,
                    switchTo = true,
                    isIncognito = sourceTab.isIncognito,
                    parentTab = sourceTab,
                    groupId = grp,
                    inheritParentGroup = grp != null
                )
            }
            .setNeutralButton(R.string.link_intel_copy) { _, _ ->
                val payload = if (result.changed) result.cleaned else result.original
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("URL", payload))
                EvoToast.show(this, getString(R.string.link_intel_copied), Toast.LENGTH_SHORT)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()

        // Redirect inspection runs locally in the background; no cookies or
        // credentials are ever attached (LinkInspector contract).
        lifecycleScope.launch {
            val trace = withContext(Dispatchers.IO) { LinkInspector.inspect(result.original) }
            if (isFinishing || isDestroyed || !redirectView.isAttachedToWindow) return@launch
            val reason = trace.indeterminateReason
            val finalUrl = trace.finalUrl
            redirectView.text = when {
                reason == LinkInspector.REASON_TIMEOUT ->
                    getString(R.string.link_intel_timeout)
                reason == LinkInspector.REASON_HOP_CAP ->
                    getString(R.string.link_intel_hop_cap, LinkInspector.MAX_HOPS)
                reason == LinkInspector.REASON_BLOCKED_SCHEME ->
                    getString(R.string.link_intel_blocked)
                reason == LinkInspector.REASON_MISSING_LOCATION ->
                    getString(R.string.link_intel_missing_location)
                reason != null ->
                    getString(R.string.link_intel_error, reason)
                finalUrl != null && trace.hops.size <= 1 ->
                    getString(R.string.link_intel_no_redirects, finalUrl)
                else -> {
                    val chain = trace.hops.joinToString("\n") { hop ->
                        if (hop.nextUrl != null) {
                            "${hop.status} → ${hop.nextUrl}"
                        } else {
                            "${hop.status} ${hop.url}"
                        }
                    }
                    val tail = finalUrl?.let { "\n→ $it" } ?: ""
                    chain + tail
                }
            }
        }
    }

    // ===================== EVO DEEP SEARCH =====================

    private fun showDeepSearchDialog() {
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val input = EditText(this).apply {
            hint = getString(R.string.deep_search_hint)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        container.addView(input)

        val stored = prefs.deepSearchEngineNames
        val selectedNames = stored.ifEmpty { setOf(prefs.searchEngine.name) }
        val boxes = mutableListOf<Pair<PrefsManager.SearchEngine, android.widget.CheckBox>>()
        for (engine in PrefsManager.SearchEngine.entries) {
            val box = android.widget.CheckBox(this).apply {
                text = engine.label
                isChecked = engine.name in selectedNames
                setPadding(dp(4), dp(2), dp(4), dp(2))
            }
            boxes.add(engine to box)
            container.addView(box)
        }

        val scroll = android.widget.ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            isFillViewport = true
            addView(container)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.deep_search_title)
            .setView(scroll)
            .setPositiveButton(R.string.deep_search_go) { _, _ ->
                val query = input.text?.toString()?.trim().orEmpty()
                if (query.isEmpty()) {
                    EvoToast.show(this, getString(R.string.deep_search_need_query), Toast.LENGTH_SHORT)
                    return@setPositiveButton
                }
                val chosen = boxes.filter { it.second.isChecked }.map { it.first }
                if (chosen.isEmpty()) {
                    EvoToast.show(this, getString(R.string.deep_search_need_engine), Toast.LENGTH_SHORT)
                    return@setPositiveButton
                }
                prefs.deepSearchEngineNames = chosen.map { it.name }.toSet()
                for ((index, engine) in chosen.withIndex()) {
                    val url = engine.searchUrl + java.net.URLEncoder.encode(query, "UTF-8")
                    openNewTab(url = url, switchTo = index == 0)
                }
                EvoToast.show(
                    this,
                    getString(R.string.deep_search_opened, chosen.size),
                    Toast.LENGTH_SHORT
                )
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // =================== END BATCH2 FEATURES ===================

    private fun showMenuQuickActionsPopup(anchor: View) {
        if (!anchor.isAttachedToWindow || isFinishing || isDestroyed) return
        try {
            menuQuickPopup?.dismiss()
            menuQuickPopup = null
            addressBarPosPopup?.dismiss()
            addressBarPosPopup = null

            val density = resources.displayMetrics.density
            val isIncognito = activeTab()?.isIncognito == true
            val dark = isDarkUi()
            val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) liquidGlassPalette(dark, isIncognito) else null
            val accent = activeAccentColor()
            val privatePurple = privateAccentColor(dark)
            val textColor = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.parseColor("#111114")
            val isTop = effectiveToolbarLayoutMode() == PrefsManager.BrowserBarLayout.TOP

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(
                    (8 * density).toInt(),
                    (6 * density).toInt(),
                    (8 * density).toInt(),
                    (6 * density).toInt()
                )
                background = if (glassPalette != null) {
                    EvoThemeTokens.makeGlassDrawable(glassPalette, density, 18f)
                } else {
                    EvoGlassHelper.makeGlassSurface(
                        context = this@BrowserActivity,
                        isDark = dark,
                        cornerDp = 18f,
                        accentColor = accent,
                        borderAlpha = 110,
                        isIncognito = isIncognito,
                        fillOverride = if (dark) Color.argb(242, 30, 30, 36) else Color.argb(245, 248, 248, 252)
                    )
                }
                elevation = 14f * density
            }

            lateinit var popup: android.widget.PopupWindow

            fun addRow(title: String, iconRes: Int, tint: Int, action: () -> Unit) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    pressSpring()
                    setPadding(
                        (10 * density).toInt(),
                        (10 * density).toInt(),
                        (14 * density).toInt(),
                        (10 * density).toInt()
                    )
                    setOnClickListener {
                        if (anchor.isAttachedToWindow) {
                            anchor.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        popup.dismiss()
                        action()
                    }
                }
                val iv = ImageView(this).apply {
                    val sz = (17 * density).toInt()
                    layoutParams = LinearLayout.LayoutParams(sz, sz)
                    setImageResource(iconRes)
                    imageTintList = ColorStateList.valueOf(tint)
                }
                val tv = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = (10 * density).toInt() }
                    text = title
                    textSize = 13.5f
                    setTextColor(textColor)
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
                }
                row.addView(iv)
                row.addView(tv)
                card.addView(row)
            }

            addRow(getString(R.string.browser_new_tab), R.drawable.ic_plus, accent) {
                openNewTab(url = null, switchTo = true, isIncognito = false)
            }
            addRow(getString(R.string.menu_open_tab_in_group), R.drawable.ic_tabs, accent) {
                openNewTabInActiveOrSelectedGroup()
            }
            addRow(getString(R.string.browser_new_incognito), R.drawable.ic_incognito, privatePurple) {
                openNewTab(url = null, switchTo = true, isIncognito = true)
            }

            card.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val popupW = card.measuredWidth.coerceAtLeast((185 * density).toInt())
            val popupH = card.measuredHeight.coerceAtLeast((120 * density).toInt())

            popup = android.widget.PopupWindow(card, popupW, popupH, true).apply {
                isOutsideTouchable = true
                setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
                elevation = 16f * density
                setOnDismissListener {
                    if (menuQuickPopup === this) {
                        menuQuickPopup = null
                    }
                }
            }
            menuQuickPopup = popup

            val loc = IntArray(2)
            anchor.getLocationInWindow(loc)
            val screenW = resources.displayMetrics.widthPixels
            val margin = (12 * density).toInt()
            val anchorLeftSide = (loc[0] + anchor.width / 2) < (screenW / 2)
            val desiredX = if (anchorLeftSide) loc[0] else (loc[0] + anchor.width - popupW)
            val x = desiredX.coerceIn(
                margin,
                (screenW - popupW - margin).coerceAtLeast(margin)
            )
            val gap = (8 * density).toInt()
            val y = if (isTop) {
                loc[1] + anchor.height + gap
            } else {
                (loc[1] - popupH - gap).coerceAtLeast(lastInsetTopPx + (8 * density).toInt())
            }
            anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            popup.showAtLocation(binding.browserFrameWrapper, Gravity.NO_GRAVITY, x, y)
        } catch (t: Throwable) {
            
        }
    }

    private fun setupControls() {
        updateShieldUi()
        renderHomeShortcuts()
        setupTabGestureOnFolderButton()
        updateHomePasteButtonVisibility()

        val openOmniboxEditor: (View) -> Unit = {
            val isToolbarExpanded = !isBarHiddenByScroll &&
                addressBarMorphController.isExpanded &&
                !addressBarMorphController.isAnimating &&
                binding.evoToolbarContainer.visibility == View.VISIBLE
            if (isToolbarExpanded) {
                enterOmniboxEditState()
            } else {
                restoreToolbar(animated = true)
            }
        }
        binding.tvBrowserUrlDisplay.setOnClickListener(openOmniboxEditor)
        binding.blurOmniboxPill.setOnClickListener(openOmniboxEditor)
        binding.omniboxPill.setOnClickListener(openOmniboxEditor)
        binding.ivOmniboxIcon.setOnClickListener(openOmniboxEditor)
        binding.unifiedCapsuleContent.unifiedDomainGroup.setOnClickListener(openOmniboxEditor)
        binding.unifiedCapsuleContent.tvUnifiedDomainDisplay.setOnClickListener(openOmniboxEditor)
        binding.unifiedCapsuleContent.ivUnifiedOmniboxIcon.setOnClickListener {
            if (!addressBarMorphController.isExpanded || isBarHiddenByScroll || addressBarMorphController.isAnimating) {
                restoreToolbar(animated = true)
            } else {
                showPageInfoSiteSettingsModal()
            }
        }
        binding.etBrowserUrl.setOnClickListener {
            val isToolbarExpanded = !isBarHiddenByScroll &&
                addressBarMorphController.isExpanded &&
                !addressBarMorphController.isAnimating &&
                binding.evoToolbarContainer.visibility == View.VISIBLE
            if (!isToolbarExpanded) {
                restoreToolbar(animated = true)
            } else if (!isOmniboxEditing || !binding.etBrowserUrl.hasFocus()) {
                enterOmniboxEditState()
            }
        }
        binding.btnUrlClear.setOnClickListener {
            binding.etBrowserUrl.setText("")
            binding.etBrowserUrl.requestFocus()
            updateOmniboxEditActions()
            renderUrlSuggestions(emptyList(), binding.etBrowserUrl)
        }
        binding.btnOmniboxPaste.setOnClickListener {
            val pasted = readClipboardTextOnUserTap()
            if (pasted.isNullOrBlank()) {
                EvoToast.show(this,R.string.clipboard_is_empty, Toast.LENGTH_SHORT)
                return@setOnClickListener
            }
            binding.etBrowserUrl.requestFocus()
            binding.etBrowserUrl.setText(pasted)
            binding.etBrowserUrl.setSelection(pasted.length)
            updateOmniboxEditActions()
        }
        if (prefs.browserBarLayout != PrefsManager.BrowserBarLayout.TOP) {
            lastBottomBarLayout = prefs.browserBarLayout
        }
        val startBarDragAction: (View) -> Boolean = { anchor ->
            if (!isOmniboxEditing && !binding.etBrowserUrl.hasFocus()) {
                startAddressBarDragReposition(anchor)
                true
            } else {
                false
            }
        }
        binding.tvBrowserUrlDisplay.setOnLongClickListener(startBarDragAction)
        binding.unifiedCapsuleContent.unifiedDomainGroup.setOnLongClickListener(startBarDragAction)
        binding.unifiedCapsuleContent.tvUnifiedDomainDisplay.setOnLongClickListener(startBarDragAction)
        binding.blurOmniboxPill.setOnLongClickListener(startBarDragAction)
        binding.omniboxPill.setOnLongClickListener(startBarDragAction)
        binding.etBrowserUrl.setOnLongClickListener { v ->
            if (!binding.etBrowserUrl.hasFocus() && !isOmniboxEditing) {
                startAddressBarDragReposition(v)
                true
            } else {
                false
            }
        }
        binding.btnMiniToolbarPill.setOnLongClickListener(startBarDragAction)
        binding.blurMiniToolbarPill.setOnLongClickListener(startBarDragAction)

        binding.btnYoutubeToggle.setOnClickListener {
            prefs.youtubeSearchMode = !prefs.youtubeSearchMode
            updateYoutubeToggleUi()
        }
        binding.btnStartPageDnsChip.setOnClickListener {
            openDnsQuickSwitcherSheet()
        }
        binding.dnsSheetOverlay.setOnClickListener {
            closeDnsQuickSwitcherSheet()
        }
        binding.dnsSheetContent.setOnClickListener { }
        binding.btnDnsSheetClose.setOnClickListener {
            closeDnsQuickSwitcherSheet()
        }
        binding.externalRedirectSheetOverlay.setOnClickListener {
            dismissExternalRedirectSheet(recordDismiss = true)
        }
        binding.blurExternalRedirectCard.setOnClickListener { }
        binding.btnExternalRedirectCancel.setOnClickListener {
            dismissExternalRedirectSheet(recordDismiss = true)
        }
        binding.btnExternalRedirectOpen.setOnClickListener {
            confirmOpenExternalRedirect()
        }
        binding.btnDnsSheetApplyCustom.setOnClickListener {
            val raw = binding.etDnsSheetCustomUrl.text?.toString()?.trim().orEmpty()
            if (!prefs.isValidCustomDohUrl(raw)) {
                EvoToast.show(this,R.string.enter_a_valid_https_dns_query_url, Toast.LENGTH_SHORT)
                return@setOnClickListener
            }
            prefs.secureDnsCustomUrl = raw
            prefs.secureDnsProvider = PrefsManager.SecureDnsProvider.CUSTOM
            SecureDnsEngine.apply(this)
            updateStartPageDnsChipUi()
            closeDnsQuickSwitcherSheet()
            EvoToast.show(this,R.string.dns_custom_doh_active, Toast.LENGTH_SHORT)
        }

        binding.btnUndoCloseTab.setOnClickListener {
            restorePendingClosedTab()
        }
        binding.btnPasswordSaveConfirm.setOnClickListener {
            val curTab = activeTab()
            if (pendingSaveUrl.isNotBlank() && pendingSavePassword.isNotEmpty() && curTab?.isIncognito != true) {
                val outcome = PasswordVault.saveOrUpdateCredential(
                    context = this,
                    pageUrl = pendingSaveUrl,
                    username = pendingSaveUsername,
                    password = pendingSavePassword,
                    profileId = curTab?.profileId ?: activeProfileId
                )
                if (outcome == PasswordVault.SaveOutcome.ADDED || outcome == PasswordVault.SaveOutcome.UPDATED) {
                    EvoToast.show(
                        this,
                        if (outcome == PasswordVault.SaveOutcome.UPDATED) "Password updated" else "Password saved",
                        Toast.LENGTH_SHORT
                    )
                }
            }
            hideSavePasswordBanner()
        }
        binding.btnPasswordNeverSite.setOnClickListener {
            if (pendingSaveDomain.isNotBlank()) {
                PasswordVault.markDomainNeverSaved(this, pendingSaveDomain, activeTab()?.profileId ?: activeProfileId)
                EvoToast.show(this,this.getString(R.string.won_t_save_passwords_for_pendingsavedomain, pendingSaveDomain), Toast.LENGTH_SHORT)
            }
            hideSavePasswordBanner()
        }
        binding.btnPasswordSaveDismiss.setOnClickListener {
            hideSavePasswordBanner()
        }
        binding.btnAutofillDismiss.setOnClickListener {
            hideAutofillBar()
        }

        binding.btnBarEdgeHandle.setOnClickListener {
            restoreToolbar(animated = true)
        }
        binding.btnMiniToolbarPill.setOnClickListener {
            restoreToolbar(animated = true)
        }
        var handleDownY = 0f
        var handleSwiped = false
        binding.btnBarEdgeHandle.setOnTouchListener { v, event ->
            val swipePx = 16f * resources.displayMetrics.density
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    handleDownY = event.rawY
                    handleSwiped = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!handleSwiped) {
                        val dy = event.rawY - handleDownY
                        val isTop = prefs.browserBarLayout == PrefsManager.BrowserBarLayout.TOP
                        if ((isTop && dy >= swipePx) || (!isTop && dy <= -swipePx)) {
                            handleSwiped = true
                            v.performClick()
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!handleSwiped) {
                        v.performClick()
                    }
                }
            }
            true
        }

        binding.privacyDashboardCard.homePrivacyReportCard.setOnClickListener { openShieldsPanel() }

        binding.btnFavoritesEdit.setOnClickListener {
            isHomeFavoritesEditing = !isHomeFavoritesEditing
            val homeDark = computeHomeIsDark()
            updateFavoritesEditButtonStyle(homeDark)
            renderHomeShortcuts()
        }

        binding.homeContentColumn.setOnLongClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            startActivity(Intent(this, StartPageSettingsActivity::class.java))
            true
        }

        binding.ivHomeProfileAvatar.setOnClickListener {
            openProfileSheet()
        }

        binding.btnHomePaste.setOnClickListener {
            val pasted = readClipboardTextOnUserTap()
            if (pasted.isNullOrBlank()) {
                EvoToast.show(this,R.string.clipboard_is_empty, Toast.LENGTH_SHORT)
                updateHomePasteButtonVisibility()
                return@setOnClickListener
            }
            binding.etHomeUrl.requestFocus()
            binding.etHomeUrl.setText(pasted)
            binding.etHomeUrl.setSelection(pasted.length)
        }

        binding.btnHomeVoice.setOnClickListener { startVoiceSearch() }
        binding.btnVoiceSearch.setOnClickListener { startVoiceSearch() }
        binding.btnHomeQr.setOnClickListener { startQrScan() }
        binding.btnOmniboxShare.setOnClickListener {
            if (!addressBarMorphController.isExpanded || isBarHiddenByScroll || addressBarMorphController.isAnimating) {
                restoreToolbar(animated = true)
            } else {
                shareCurrentUrl()
            }
        }
        binding.unifiedCapsuleContent.btnCapsuleShare.setOnClickListener {
            if (!addressBarMorphController.isExpanded || isBarHiddenByScroll || addressBarMorphController.isAnimating) {
                restoreToolbar(animated = true)
            } else {
                shareCurrentUrl()
            }
        }

        binding.homeQuickAccessDock.btnQuickBookmarks.setOnClickListener { openManager(ManagerMode.BOOKMARKS) }
        binding.homeQuickAccessDock.btnQuickHistory.setOnClickListener { openManager(ManagerMode.HISTORY) }
        binding.homeQuickAccessDock.btnQuickDownloads.setOnClickListener { openManager(ManagerMode.DOWNLOADS) }

        setupSuggestionListeners(binding.etHomeUrl, isAddressBar = false)
        setupSuggestionListeners(binding.etBrowserUrl, isAddressBar = true)

        val reloadActionHandler: (View) -> Unit = {
            if (!addressBarMorphController.isExpanded || isBarHiddenByScroll || addressBarMorphController.isAnimating) {
                restoreToolbar(animated = true)
            } else {
                val tab = activeTab()
                if (tab != null) {
                    if (tab.isHome) {
                        renderHomeShortcuts()
                        renderFrequentlyVisited()
                    } else {
                        tab.webView?.reload()
                    }
                }
            }
        }
        binding.btnBrowserReload.setOnClickListener(reloadActionHandler)
        binding.unifiedCapsuleContent.btnCapsuleReload.setOnClickListener(reloadActionHandler)

        val openPrivateTabOnLongPress: (View) -> Boolean = { v ->
            val current = activeTab()
            closeBottomSheetMenu(immediate = true)
            if (current?.isIncognito == true) {
                val confirmHaptic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    HapticFeedbackConstants.CONFIRM
                } else {
                    HapticFeedbackConstants.LONG_PRESS
                }
                v.performHapticFeedback(confirmHaptic)
                val targetIndex = lastActiveNormalTabId?.let { prevId ->
                    tabs.indexOfFirst { it.id == prevId && !it.isIncognito }
                } ?: -1
                when {
                    targetIndex in tabs.indices -> switchToTab(targetIndex)
                    else -> {
                        val firstNormalIndex = tabs.indexOfFirst { !it.isIncognito }
                        if (firstNormalIndex in tabs.indices) {
                            switchToTab(firstNormalIndex)
                        } else {
                            openNewTab(url = null, switchTo = true, isIncognito = false)
                        }
                    }
                }
                EvoToast.show(this,R.string.returned_to_normal_tab, Toast.LENGTH_SHORT)
            } else {
                if (current != null && !current.isIncognito) {
                    lastActiveNormalTabId = current.id
                }
                // M30: if a private tab is already open, long-press returns to it instead of
                // spawning a new one — mirrors the return-to-normal branch above.
                val existingPrivateIndex = lastActiveIncognitoTabId
                    ?.let { pid -> tabs.indexOfFirst { it.id == pid && it.isIncognito } }
                    ?: -1
                if (existingPrivateIndex in tabs.indices) {
                    v.performHapticFeedback(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            HapticFeedbackConstants.CONFIRM
                        } else {
                            HapticFeedbackConstants.LONG_PRESS
                        }
                    )
                    switchToTab(existingPrivateIndex)
                    EvoToast.show(this, R.string.returned_to_private_tab, Toast.LENGTH_SHORT)
                } else {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    openNewTab(url = null, switchTo = true, isIncognito = true)
                    EvoToast.show(this,R.string.opened_private_tab, Toast.LENGTH_SHORT)
                }
            }
            true
        }

        binding.btnCompactTabs.setOnClickListener {
            openTabSwitcher()
        }
        binding.btnCompactTabs.setOnLongClickListener(openPrivateTabOnLongPress)
        binding.blurTabsPill.setOnClickListener {
            openTabSwitcher()
        }
        binding.blurTabsPill.setOnLongClickListener(openPrivateTabOnLongPress)
        binding.unifiedCapsuleContent.btnCapsuleTabs.setOnClickListener {
            // M35: the tabs icon must never take the browser down — restoreToolbar ran
            // unguarded beside the M30-wrapped openTabSwitcher; guard the whole path and
            // leave the real stack in crash_report.txt for the next round.
            try {
                if (!addressBarMorphController.isExpanded || isBarHiddenByScroll || addressBarMorphController.isAnimating) {
                    restoreToolbar(animated = true)
                } else {
                    openTabSwitcher()
                }
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this, "capsule-tabs-click", t)
            }
        }
        binding.unifiedCapsuleContent.btnCapsuleTabs.setOnLongClickListener { v ->
            try {
                if (!addressBarMorphController.isExpanded || isBarHiddenByScroll || addressBarMorphController.isAnimating) {
                    false
                } else {
                    openPrivateTabOnLongPress(v)
                }
            } catch (t: Throwable) {
                EvoApplication.reportCaught(this, "capsule-tabs-longpress", t)
                true
            }
        }

        binding.btnBrowserForward.setOnClickListener {
            closeBottomSheetMenu()
            val tab = activeTab() ?: return@setOnClickListener
            if (!tab.isHome && tab.webView?.canGoForward() == true) {
                tab.webView?.goForward()
            }
        }
        binding.btnNavBarForward.setOnClickListener {
            val tab = activeTab() ?: return@setOnClickListener
            if (!tab.isHome && tab.webView?.canGoForward() == true) {
                tab.webView?.goForward()
            }
        }

        binding.btnBrowserHome.setOnClickListener {
            closeBottomSheetMenu()
            showHomeOnActiveTab()
        }
        binding.btnNavBarHome.setOnClickListener {
            showHomeOnActiveTab()
        }
        binding.btnNavBarTabs.setOnClickListener {
            openTabSwitcher()
        }
        binding.btnNavBarTabs.setOnLongClickListener(openPrivateTabOnLongPress)
        val shieldClickHandler: (View) -> Unit = {
            if (!addressBarMorphController.isExpanded || isBarHiddenByScroll || addressBarMorphController.isAnimating) {
                restoreToolbar(animated = true)
            } else {
                openShieldsPanel()
            }
        }
        binding.btnShield.setOnClickListener(shieldClickHandler)
        binding.unifiedCapsuleContent.btnUnifiedShield.setOnClickListener(shieldClickHandler)

        val menuToggleHandler: (View) -> Unit = {
            if (binding.bottomSheetMenuOverlay.visibility == View.VISIBLE) {
                closeBottomSheetMenu()
            } else {
                openBottomSheetMenu()
            }
        }
        binding.btnBrowserMenu.setOnClickListener(menuToggleHandler)
        binding.btnNavBarMenu.setOnClickListener(menuToggleHandler)
        binding.unifiedCapsuleContent.btnCapsuleMenu.setOnClickListener {
            if (!addressBarMorphController.isExpanded || isBarHiddenByScroll || addressBarMorphController.isAnimating) {
                restoreToolbar(animated = true)
            } else {
                menuToggleHandler(it)
            }
        }
        val showMenuLongPressPopup: (View) -> Boolean = { anchor ->
            if (anchor.isAttachedToWindow && !isFinishing && !isDestroyed) {
                openNewTabInActiveOrSelectedGroup()
            }
            true
        }
        binding.btnBrowserMenu.setOnLongClickListener(showMenuLongPressPopup)
        binding.btnNavBarMenu.setOnLongClickListener(showMenuLongPressPopup)
        listOf(
            binding.btnBrowserMenu, binding.btnCompactTabs,
            binding.btnNavBarTabs, binding.btnNavBarForward,
            binding.btnNavBarHome, binding.btnNavBarMenu
        ).forEach { it.pressSpring() }
        binding.unifiedCapsuleContent.btnCapsuleMenu.setOnLongClickListener { anchor ->
            if (!addressBarMorphController.isExpanded || isBarHiddenByScroll || addressBarMorphController.isAnimating) {
                false
            } else {
                showMenuLongPressPopup(anchor)
            }
        }
    }

    private fun renderUrlSuggestions(items: List<BrowserViewModel.UrlSuggestion>, activeInput: EditText) {
        val card = binding.urlSuggestionsCard
        card.removeAllViews()
        val clipKind = if (activeInput.hasFocus()) clipboardPromptKind() else null
        if ((items.isEmpty() && clipKind == null) || !activeInput.hasFocus()) {
            binding.blurSuggestionsCard.visibility = View.GONE
            return
        }
        val dark = isDarkUi()
        val isIncognito = activeTab()?.isIncognito == true
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) liquidGlassPalette(dark, isIncognito) else null
        val primary = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.BLACK
        val secondary = glassPalette?.secondaryTextColor ?: if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density

        if (clipKind != null) {
            val isPasteAndGo = clipKind == ClipboardPromptKind.PASTE_AND_GO
            val pasteRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
                setOnClickListener {
                    val pasted = readClipboardTextOnUserTap()
                    if (pasted.isNullOrBlank()) {
                        EvoToast.show(this@BrowserActivity,R.string.clipboard_is_empty, Toast.LENGTH_SHORT)
                        binding.blurSuggestionsCard.visibility = View.GONE
                        return@setOnClickListener
                    }
                    if (isPasteAndGo) {
                        loadInputOrUrl(pasted)
                        hideKeyboard()
                    } else {
                        activeInput.requestFocus()
                        activeInput.setText(pasted)
                        activeInput.setSelection(pasted.length)
                    }
                }
            }
            val icon = ImageView(this).apply {
                val size = (16 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = (10 * density).toInt()
                }
                setImageResource(R.drawable.ic_paste)
                imageTintList = ColorStateList.valueOf(accent)
            }
            val tvMain = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = getString(if (isPasteAndGo) R.string.browser_paste_and_go else R.string.browser_paste)
                textSize = 13.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(accent)
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
            }
            val tvTag = TextView(this).apply {
                text = getString(R.string.browser_clipboard_tag)
                textSize = 11f
                setTextColor(secondary)
                setPadding((8 * density).toInt(), 0, 0, 0)
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
            }
            pasteRow.addView(icon)
            pasteRow.addView(tvMain)
            pasteRow.addView(tvTag)
            card.addView(pasteRow)
        }

        items.forEach { sug ->
            val row = LinearLayout(this).apply {
            pressSpring()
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
                textSize = 13.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(primary)
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
            }
            val tvTag = TextView(this).apply {
                text = sug.source
                textSize = 11f
                setTextColor(secondary)
                setPadding((8 * density).toInt(), 0, 0, 0)
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
            }
            row.addView(tvMain)
            row.addView(tvTag)
            card.addView(row)
        }
        binding.blurSuggestionsCard.visibility = View.VISIBLE
        binding.blurSuggestionsCard.bringToFront()
    }

    private fun openDnsQuickSwitcherSheet() {
        val isIncognito = activeTab()?.isIncognito == true
        val dark = isDarkUi()
        val accentColor = activeAccentColor()
        val sheetStyle = prefs.menuSheetStyle
        val allowLiveBlur = shouldAllowLiveBarBlur() && sheetStyle.isBlurLike()
        val useLiquidMenu = EvoThemeTokens.isLiquidGlassMenuSheets(prefs)
        val effectiveStyle = if (allowLiveBlur) {
            PrefsManager.SurfaceStyle.LIQUID_GLASS
        } else {
            PrefsManager.SurfaceStyle.OPAQUE
        }
        val opaqueColor = opaqueSurfaceColorForTheme(dark, isIncognito, isSheetSurface = true)
        val accentTint = if (prefs.glassTintMode == PrefsManager.GlassTintMode.ACCENT) accentColor else null

        applyLiquidGlassFrostedSurface(
            view = binding.blurDnsSheetCard,
            backdropSource = binding.browserBackdropSource,
            style = effectiveStyle,
            isDark = dark,
            isIncognito = isIncognito,
            opaqueSurfaceColor = opaqueColor,
            blurRadiusDp = 44f,
            topCornerRadiusDp = 28f,
            bottomCornerRadiusDp = 0f,
            borderMode = FrostedBackdropView.BorderMode.TOP_AND_SIDES,
            accentTintColor = accentTint,
            forceLiquidGlass = useLiquidMenu,
            isSheetSurface = true
        )
        EvoGlassHelper.applySoftShadow(binding.blurDnsSheetCard, if (dark) 8f else 0f, isDark = dark)
        binding.ivDnsSheetShield.imageTintList = ColorStateList.valueOf(accentColor)
        val density = resources.displayMetrics.density
        val btnFg = if (accentColor == Color.WHITE && dark) Color.BLACK else Color.WHITE
        binding.btnDnsSheetApplyCustom.setTextColor(btnFg)
        binding.btnDnsSheetApplyCustom.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 17f * density
            setColor(accentColor)
        }

        renderDnsQuickSwitcherRows()
        binding.dnsSheetOverlay.alpha = 0f
        binding.dnsSheetOverlay.visibility = View.VISIBLE
        binding.dnsSheetOverlay.bringToFront()
        binding.blurDnsSheetCard.translationY = 80f * density
        binding.dnsSheetOverlay.animate().alpha(1f).setDuration(160L).start()
        binding.blurDnsSheetCard.animate()
            .translationY(0f)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun closeDnsQuickSwitcherSheet() {
        if (binding.dnsSheetOverlay.visibility != View.VISIBLE) return
        hideKeyboard()
        binding.dnsSheetOverlay.animate().cancel()
        binding.blurDnsSheetCard.animate().cancel()
        binding.dnsSheetOverlay.animate()
            .alpha(0f)
            .setDuration(140L)
            .withEndAction {
                binding.dnsSheetOverlay.visibility = View.GONE
                binding.dnsSheetOverlay.alpha = 1f
                binding.blurDnsSheetCard.translationY = 0f
            }
            .start()
    }

    private inner class ProfileSheetAdapter(
        private val onRowTap: (ProfileManager.BrowserProfile) -> Unit,
        private val onRowMenuTap: (View, ProfileManager.BrowserProfile) -> Unit
    ) : RecyclerView.Adapter<ProfileSheetAdapter.VH>() {

        private var items: List<ProfileManager.BrowserProfile> = emptyList()
        private var currentActiveId: String = ProfileManager.DEFAULT_PROFILE_ID
        private var dark: Boolean = true
        private var accent: Int = Color.parseColor("#0A84FF")

        inner class VH(val row: LinearLayout) : RecyclerView.ViewHolder(row) {
            val avatar: ImageView = ImageView(row.context)
            val nameTv: TextView = TextView(row.context)
            val subTv: TextView = TextView(row.context)
            val tickIv: ImageView = ImageView(row.context)
            val moreBtn: ImageButton = ImageButton(row.context)
        }

        fun submit(
            list: List<ProfileManager.BrowserProfile>,
            activeId: String,
            isDark: Boolean,
            accentColor: Int
        ) {
            items = list
            currentActiveId = activeId
            dark = isDark
            accent = accentColor
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val density = ctx.resources.displayMetrics.density
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (6 * density).toInt()
                }
                setPadding(
                    (12 * density).toInt(),
                    (9 * density).toInt(),
                    (8 * density).toInt(),
                    (9 * density).toInt()
                )
                isClickable = true
                isFocusable = true
            }
            val vh = VH(row)
            val avatarDim = (36 * density).toInt()
            vh.avatar.layoutParams = LinearLayout.LayoutParams(avatarDim, avatarDim)
            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (12 * density).toInt()
                    marginEnd = (8 * density).toInt()
                }
            }
            vh.nameTv.apply {
                textSize = 14.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                FontManager.applyTextStyle(this, ctx, weight = 600)
            }
            vh.subTv.apply {
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                FontManager.applyTextStyle(this, ctx, weight = 400)
            }
            textCol.addView(vh.nameTv)
            textCol.addView(vh.subTv)

            val tickDim = (18 * density).toInt()
            vh.tickIv.apply {
                layoutParams = LinearLayout.LayoutParams(tickDim, tickDim).apply {
                    marginEnd = (4 * density).toInt()
                }
                setImageResource(R.drawable.ic_check)
                contentDescription = "Active"
            }

            val moreDim = (34 * density).toInt()
            vh.moreBtn.apply {
                layoutParams = LinearLayout.LayoutParams(moreDim, moreDim)
                setImageResource(R.drawable.ic_more_vert)
                setBackgroundColor(Color.TRANSPARENT)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding((7 * density).toInt(), (7 * density).toInt(), (7 * density).toInt(), (7 * density).toInt())
                contentDescription = "Profile options"
            }

            row.addView(vh.avatar)
            row.addView(textCol)
            row.addView(vh.tickIv)
            row.addView(vh.moreBtn)
            return vh
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val profile = items[position]
            val isActive = profile.id == currentActiveId
            val density = holder.row.resources.displayMetrics.density
            val primary = if (dark) Color.WHITE else Color.parseColor("#1C1C1E")
            val secondary = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#5C5C60")

            holder.row.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 14f * density
                if (isActive) {
                    setColor(ColorUtils.setAlphaComponent(accent, if (dark) 44 else 28))
                    setStroke((1 * density).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(accent, 140))
                } else {
                    setColor(if (dark) Color.argb(26, 255, 255, 255) else Color.argb(14, 0, 0, 0))
                }
            }

            val avatarSize = (36 * density).toInt().coerceAtLeast(24)
            holder.avatar.setImageBitmap(ProfileManager.createAvatarBitmap(holder.row.context, profile, avatarSize))
            holder.nameTv.text = profile.name
            holder.nameTv.setTextColor(primary)

            holder.subTv.text = when {
                isActive -> "Active • Tabs open: ${tabs.size}"
                profile.isDefault -> "Default profile"
                else -> "Tap to switch"
            }
            holder.subTv.setTextColor(secondary)

            holder.tickIv.visibility = if (isActive) View.VISIBLE else View.GONE
            holder.tickIv.imageTintList = ColorStateList.valueOf(accent)
            holder.moreBtn.imageTintList = ColorStateList.valueOf(secondary)

            holder.row.setOnClickListener { onRowTap(profile) }
            holder.moreBtn.setOnClickListener { onRowMenuTap(holder.moreBtn, profile) }
        }
    }

    private fun ensureProfileSheetBinding(): LayoutProfileSheetBinding {
        profileSheetBinding?.let { return it }
        val sheet = LayoutProfileSheetBinding.inflate(layoutInflater, binding.root, true)
        sheet.root.setOnClickListener {
            closeProfileSheet()
        }
        sheet.profileSheetContent.setOnClickListener { }
        sheet.btnProfileSheetClose.setOnClickListener {
            closeProfileSheet()
        }
        sheet.btnNewProfile.setOnClickListener {
            if (!ProfileManager.isMultiProfileSupported()) {
                EvoToast.show(
                    this,R.string.profile_isolation_is_not_supported_by_this_device_s_webview,
                    Toast.LENGTH_LONG
                )
                return@setOnClickListener
            }
            showCreateProfileModal()
        }
        profileSheetBinding = sheet
        return sheet
    }

    private fun openProfileSheet() {
        val sheet = ensureProfileSheetBinding()
        val isIncognito = activeTab()?.isIncognito == true
        val dark = isDarkUi()
        val accentColor = activeAccentColor()
        val sheetStyle = prefs.menuSheetStyle
        val allowLiveBlur = shouldAllowLiveBarBlur() && sheetStyle.isBlurLike()
        val useLiquidMenu = EvoThemeTokens.isLiquidGlassMenuSheets(prefs)
        val effectiveStyle = if (allowLiveBlur) {
            PrefsManager.SurfaceStyle.LIQUID_GLASS
        } else {
            PrefsManager.SurfaceStyle.OPAQUE
        }
        val opaqueColor = opaqueSurfaceColorForTheme(dark, isIncognito, isSheetSurface = true)
        val accentTint = if (prefs.glassTintMode == PrefsManager.GlassTintMode.ACCENT) accentColor else null

        applyLiquidGlassFrostedSurface(
            view = sheet.blurProfileSheetCard,
            backdropSource = binding.browserBackdropSource,
            style = effectiveStyle,
            isDark = dark,
            isIncognito = isIncognito,
            opaqueSurfaceColor = opaqueColor,
            blurRadiusDp = 44f,
            topCornerRadiusDp = 28f,
            bottomCornerRadiusDp = 0f,
            borderMode = FrostedBackdropView.BorderMode.TOP_AND_SIDES,
            accentTintColor = accentTint,
            forceLiquidGlass = useLiquidMenu,
            isSheetSurface = true
        )
        EvoGlassHelper.applySoftShadow(sheet.blurProfileSheetCard, if (dark) 8f else 0f, isDark = dark)

        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) liquidGlassPalette(dark, isIncognito) else null
        val primary = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.parseColor("#1C1C1E")
        val secondary = glassPalette?.secondaryTextColor ?: if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#5C5C60")
        sheet.tvProfileSheetTitle.setTextColor(primary)
        FontManager.applyTextStyle(sheet.tvProfileSheetTitle, this, weight = 700)
        sheet.ivProfileSheetIcon.imageTintList = ColorStateList.valueOf(accentColor)
        sheet.btnProfileSheetClose.imageTintList = ColorStateList.valueOf(secondary)
        sheet.tvProfileUnsupportedBanner.setTextColor(secondary)
        FontManager.applyTextStyle(sheet.tvProfileUnsupportedBanner, this, weight = 400)

        val supported = ProfileManager.isMultiProfileSupported()
        sheet.tvProfileUnsupportedBanner.visibility = if (supported) View.GONE else View.VISIBLE

        val density = resources.displayMetrics.density
        val btnFg = ProfileManager.contrastForegroundFor(accentColor)
        sheet.btnNewProfile.setTextColor(btnFg)
        FontManager.applyTextStyle(sheet.btnNewProfile, this, weight = 700)
        sheet.btnNewProfile.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 18f * density
            setColor(accentColor)
        }
        sheet.btnNewProfile.isEnabled = supported
        sheet.btnNewProfile.alpha = if (supported) 1f else 0.45f

        if (profileSheetAdapter == null) {
            sheet.rvProfilesList.layoutManager = LinearLayoutManager(this)
            profileSheetAdapter = ProfileSheetAdapter(
                onRowTap = { profile ->
                    closeProfileSheet()
                    requestSwitchProfile(profile.id)
                },
                onRowMenuTap = { anchor, profile ->
                    showProfileRowOptionsMenu(anchor, profile)
                }
            )
            sheet.rvProfilesList.adapter = profileSheetAdapter
        }

        renderProfileSheetRows()

        sheet.root.alpha = 0f
        sheet.root.visibility = View.VISIBLE
        sheet.root.bringToFront()
        sheet.blurProfileSheetCard.translationY = 80f * density
        sheet.root.animate().alpha(1f).setDuration(160L).start()
        sheet.blurProfileSheetCard.animate()
            .translationY(0f)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun renderProfileSheetRows() {
        val sheet = profileSheetBinding ?: return
        val dark = isDarkUi()
        val accentColor = activeAccentColor()
        val profiles = ProfileManager.getProfiles(this)
        profileSheetAdapter?.submit(profiles, activeProfileId, dark, accentColor)

        val density = resources.displayMetrics.density
        val maxHeightPx = (resources.displayMetrics.heightPixels * 0.48f).toInt().coerceAtLeast((220 * density).toInt())
        val desiredPx = (profiles.size * 62 * density + 4 * density).toInt()
        (sheet.rvProfilesList.layoutParams)?.let { lp ->
            lp.height = desiredPx.coerceAtMost(maxHeightPx)
            sheet.rvProfilesList.layoutParams = lp
        }
    }

    private fun closeProfileSheet() {
        val sheet = profileSheetBinding ?: return
        if (sheet.root.visibility != View.VISIBLE) return
        hideKeyboard()
        sheet.root.animate().cancel()
        sheet.blurProfileSheetCard.animate().cancel()
        sheet.root.animate()
            .alpha(0f)
            .setDuration(140L)
            .withEndAction {
                sheet.root.visibility = View.GONE
                sheet.root.alpha = 1f
                sheet.blurProfileSheetCard.translationY = 0f
            }
            .start()
    }

    private fun showProfileRowOptionsMenu(anchor: View, profile: ProfileManager.BrowserProfile) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "Rename")
        popup.menu.add(0, 2, 1, "Change icon")
        if (ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            popup.menu.add(0, 3, 2, "Pin to Home screen")
        }
        if (!profile.isDefault) {
            val deleteLabel = SpannableString("Delete profile").apply {
                setSpan(
                    ForegroundColorSpan(Color.parseColor("#FF3B30")),
                    0,
                    length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            popup.menu.add(0, 4, 3, deleteLabel)
        }
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    showRenameProfileModal(profile)
                    true
                }
                2 -> {
                    showEditProfileAppearanceModal(profile)
                    true
                }
                3 -> {
                    val requested = ProfileManager.requestPinProfileShortcut(this, profile)
                    if (!requested) {
                        EvoToast.show(this, R.string.pin_not_supported, Toast.LENGTH_SHORT)
                    }
                    true
                }
                4 -> {
                    showDeleteProfileConfirmModal(profile)
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun showDeleteProfileConfirmModal(profile: ProfileManager.BrowserProfile) {
        if (profile.isDefault) return
        val dark = isDarkUi()
        val secondary = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#5C5C60")
        val danger = Color.parseColor("#FF3B30")
        showStyledModal(
            title = "Delete ${profile.name}?",
            buildBody = { body ->
                body.addView(TextView(this).apply {
                    text = "Deletes this profile's open tabs, cookies, site storage, bookmarks, history, saved passwords, and download history. Files saved in device storage are kept."
                    textSize = 13.5f
                    setTextColor(secondary)
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
                })
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                footer.addView(makeModalButton("Delete", danger, danger) {
                    closeCustomModal()
                    if (activeProfileId == profile.id) {
                        performProfileSwitch(ProfileManager.DEFAULT_PROFILE_ID)
                    }
                    val deleted = ProfileManager.deleteProfileDataAndRegistry(this, profile.id)
                    if (deleted) {
                        ProfileManager.syncDynamicProfileShortcuts(this)
                        if (profileSheetBinding?.root?.visibility == View.VISIBLE) {
                            renderProfileSheetRows()
                        }
                        if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
                            renderTabCards()
                        }
                        EvoToast.show(this,this.getString(R.string.deleted_profile_name, profile.name), Toast.LENGTH_SHORT)
                    }
                })
            }
        )
    }

    private fun ensureTabSwitcherProfilePill() {
        if (tabSwitcherProfilePill != null) return
        val headerRow = binding.tvTabSwitcherTitle.parent as? LinearLayout ?: return
        val density = resources.displayMetrics.density
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "keep"
            isClickable = true
            isFocusable = true
            minimumHeight = (30 * density).toInt()
            setPadding((8 * density).toInt(), (5 * density).toInt(), (10 * density).toInt(), (5 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = (6 * density).toInt()
            }
            setOnClickListener {
                openProfileSheet()
            }
        }
        val avatar = ImageView(this).apply {
            val sz = (18 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                marginEnd = (6 * density).toInt()
            }
            scaleType = ImageView.ScaleType.CENTER_CROP
            tag = "keep"
        }
        val label = TextView(this).apply {
            maxWidth = (128 * density).toInt()
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            textSize = 12f
            tag = "keep"
            FontManager.applyTextStyle(this, this@BrowserActivity, weight = 600)
        }
        pill.addView(avatar)
        pill.addView(label)
        val titleIdx = headerRow.indexOfChild(binding.tvTabSwitcherTitle).coerceAtLeast(0)
        headerRow.addView(pill, titleIdx + 1)
        tabSwitcherProfilePill = pill
        tabSwitcherProfileAvatar = avatar
        tabSwitcherProfileLabel = label
    }

    private fun updateTabSwitcherProfilePill(dark: Boolean, primaryText: Int) {
        val pill = tabSwitcherProfilePill ?: return
        if (isTabSelectionMode) {
            pill.visibility = View.GONE
            return
        }
        val profile = ProfileManager.getProfileById(this, activeProfileId) ?: run {
            pill.visibility = View.GONE
            return
        }
        pill.visibility = View.VISIBLE
        val density = resources.displayMetrics.density
        val avatarSize = (18 * density).toInt().coerceAtLeast(18)
        tabSwitcherProfileAvatar?.setImageBitmap(ProfileManager.createAvatarBitmap(this, profile, avatarSize))
        tabSwitcherProfileLabel?.text = profile.name
        tabSwitcherProfileLabel?.setTextColor(primaryText)
        pill.background = if (EvoThemeTokens.isLiquidGlass(prefs)) {
            EvoThemeTokens.makeGlassDrawable(
                liquidGlassPalette(dark, activeTab()?.isIncognito == true || tabSwitcherFilterIncognito),
                density,
                15f
            ).apply {
                if (!profile.isDefault) {
                    setStroke((1.2f * density).roundToInt().coerceAtLeast(1), profile.colorInt)
                }
            }
        } else {
            makeGlassCardDrawable(
                dark = dark,
                accentColor = profile.colorInt,
                cornerDp = 15f,
                borderAlpha = if (profile.isDefault) 48 else 145
            )
        }
    }

    private fun showCreateProfileModal() {
        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.parseColor("#1C1C1E")
        val secondary = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#5C5C60")
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density

        var selectedColor = ProfileManager.PALETTE_HEX.first()
        var selectedEmoji = ""
        lateinit var etName: EditText
        val colorViews = mutableListOf<Pair<String, View>>()
        val emojiViews = mutableListOf<Pair<String, TextView>>()

        fun refreshSwatches() {
            colorViews.forEach { (hex, v) ->
                val c = Color.parseColor(hex)
                v.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(c)
                    if (hex == selectedColor) {
                        setStroke((3 * density).toInt(), primary)
                    } else {
                        setStroke((1 * density).toInt(), Color.argb(60, 128, 128, 128))
                    }
                }
            }
            emojiViews.forEach { (em, tv) ->
                val selected = em == selectedEmoji
                tv.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 10f * density
                    setColor(
                        if (selected) ColorUtils.setAlphaComponent(accent, 48)
                        else if (dark) Color.argb(28, 255, 255, 255)
                        else Color.argb(16, 0, 0, 0)
                    )
                    if (selected) {
                        setStroke((1.5f * density).toInt().coerceAtLeast(1), accent)
                    }
                }
            }
        }

        showStyledModal(
            title = "New profile",
            buildBody = { body ->
                etName = EditText(this).apply {
                    hint = "Profile name"
                    setTextColor(primary)
                    setHintTextColor(secondary)
                    textSize = 15f
                    setSingleLine(true)
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
                }
                body.addView(etName)

                body.addView(TextView(this).apply {
                    text = "Colour"
                    textSize = 12.5f
                    setTextColor(secondary)
                    setPadding(0, (12 * density).toInt(), 0, (6 * density).toInt())
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 600)
                })
                val colorRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val swatchDim = (28 * density).toInt()
                ProfileManager.PALETTE_HEX.forEach { hex ->
                    val swatch = View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(swatchDim, swatchDim).apply {
                            marginEnd = (8 * density).toInt()
                        }
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            selectedColor = hex
                            refreshSwatches()
                        }
                    }
                    colorViews.add(hex to swatch)
                    colorRow.addView(swatch)
                }
                body.addView(colorRow)

                body.addView(TextView(this).apply {
                    text = "Icon (optional emoji)"
                    textSize = 12.5f
                    setTextColor(secondary)
                    setPadding(0, (12 * density).toInt(), 0, (6 * density).toInt())
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 600)
                })
                val emojiScroll = HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                }
                val emojiRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                ProfileManager.PRESET_EMOJIS.forEach { em ->
                    val chip = TextView(this).apply {
                        text = if (em.isEmpty()) "A" else em
                        textSize = 15f
                        gravity = Gravity.CENTER
                        setTextColor(primary)
                        layoutParams = LinearLayout.LayoutParams((36 * density).toInt(), (36 * density).toInt()).apply {
                            marginEnd = (6 * density).toInt()
                        }
                        isClickable = true
                        isFocusable = true
                        FontManager.applyTextStyle(this, this@BrowserActivity, weight = 600)
                        setOnClickListener {
                            selectedEmoji = em
                            refreshSwatches()
                        }
                    }
                    emojiViews.add(em to chip)
                    emojiRow.addView(chip)
                }
                emojiScroll.addView(emojiRow)
                body.addView(emojiScroll)
                refreshSwatches()
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                footer.addView(makeModalButton("Create", accent, accent) {
                    val rawName = etName.text?.toString()?.trim().orEmpty()
                    if (rawName.isEmpty()) {
                        EvoToast.show(this,R.string.enter_a_profile_name, Toast.LENGTH_SHORT)
                        return@makeModalButton
                    }
                    val created = ProfileManager.createProfile(this, rawName, selectedEmoji, selectedColor)
                    closeCustomModal()
                    if (created != null) {
                        ProfileManager.syncDynamicProfileShortcuts(this)
                        if (profileSheetBinding?.root?.visibility == View.VISIBLE) {
                            renderProfileSheetRows()
                        }
                        closeProfileSheet()
                        requestSwitchProfile(created.id)
                    } else {
                        EvoToast.show(
                            this,R.string.profile_isolation_is_not_supported_by_this_device_s_webview,
                            Toast.LENGTH_LONG
                        )
                    }
                })
            }
        )
    }

    private fun showRenameProfileModal(profile: ProfileManager.BrowserProfile) {
        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.parseColor("#1C1C1E")
        val secondary = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#5C5C60")
        val accent = activeAccentColor()
        lateinit var etName: EditText

        showStyledModal(
            title = "Rename profile",
            buildBody = { body ->
                etName = EditText(this).apply {
                    setText(profile.name)
                    setSelection(profile.name.length)
                    setTextColor(primary)
                    setHintTextColor(secondary)
                    textSize = 15f
                    setSingleLine(true)
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
                }
                body.addView(etName)
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                footer.addView(makeModalButton("Save", accent, accent) {
                    val newName = etName.text?.toString()?.trim().orEmpty()
                    if (newName.isEmpty()) {
                        EvoToast.show(this,R.string.enter_a_profile_name, Toast.LENGTH_SHORT)
                        return@makeModalButton
                    }
                    ProfileManager.renameProfile(this, profile.id, newName)
                    ProfileManager.syncDynamicProfileShortcuts(this)
                    closeCustomModal()
                    if (profileSheetBinding?.root?.visibility == View.VISIBLE) {
                        renderProfileSheetRows()
                    }
                    if (profile.id == activeProfileId) {
                        applyHomepageCustomization()
                    }
                })
            }
        )
    }

    private fun showEditProfileAppearanceModal(profile: ProfileManager.BrowserProfile) {
        val dark = isDarkUi()
        val primary = if (dark) Color.WHITE else Color.parseColor("#1C1C1E")
        val secondary = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#5C5C60")
        val accent = activeAccentColor()
        val density = resources.displayMetrics.density

        var selectedColor = profile.colorHex
        var selectedEmoji = profile.emoji
        val colorViews = mutableListOf<Pair<String, View>>()
        val emojiViews = mutableListOf<Pair<String, TextView>>()

        fun refreshSwatches() {
            colorViews.forEach { (hex, v) ->
                val c = Color.parseColor(hex)
                v.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(c)
                    if (hex == selectedColor) {
                        setStroke((3 * density).toInt(), primary)
                    } else {
                        setStroke((1 * density).toInt(), Color.argb(60, 128, 128, 128))
                    }
                }
            }
            emojiViews.forEach { (em, tv) ->
                val selected = em == selectedEmoji
                tv.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 10f * density
                    setColor(
                        if (selected) ColorUtils.setAlphaComponent(accent, 48)
                        else if (dark) Color.argb(28, 255, 255, 255)
                        else Color.argb(16, 0, 0, 0)
                    )
                    if (selected) {
                        setStroke((1.5f * density).toInt().coerceAtLeast(1), accent)
                    }
                }
            }
        }

        showStyledModal(
            title = "Change icon",
            buildBody = { body ->
                body.addView(TextView(this).apply {
                    text = "Colour"
                    textSize = 12.5f
                    setTextColor(secondary)
                    setPadding(0, (4 * density).toInt(), 0, (6 * density).toInt())
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 600)
                })
                val colorRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val swatchDim = (28 * density).toInt()
                ProfileManager.PALETTE_HEX.forEach { hex ->
                    val swatch = View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(swatchDim, swatchDim).apply {
                            marginEnd = (8 * density).toInt()
                        }
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            selectedColor = hex
                            refreshSwatches()
                        }
                    }
                    colorViews.add(hex to swatch)
                    colorRow.addView(swatch)
                }
                body.addView(colorRow)

                body.addView(TextView(this).apply {
                    text = "Icon (optional emoji)"
                    textSize = 12.5f
                    setTextColor(secondary)
                    setPadding(0, (12 * density).toInt(), 0, (6 * density).toInt())
                    FontManager.applyTextStyle(this, this@BrowserActivity, weight = 600)
                })
                val emojiScroll = HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                }
                val emojiRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                ProfileManager.PRESET_EMOJIS.forEach { em ->
                    val chip = TextView(this).apply {
                        text = if (em.isEmpty()) profile.name.firstOrNull()?.uppercaseChar()?.toString() ?: "A" else em
                        textSize = 15f
                        gravity = Gravity.CENTER
                        setTextColor(primary)
                        layoutParams = LinearLayout.LayoutParams((36 * density).toInt(), (36 * density).toInt()).apply {
                            marginEnd = (6 * density).toInt()
                        }
                        isClickable = true
                        isFocusable = true
                        FontManager.applyTextStyle(this, this@BrowserActivity, weight = 600)
                        setOnClickListener {
                            selectedEmoji = em
                            refreshSwatches()
                        }
                    }
                    emojiViews.add(em to chip)
                    emojiRow.addView(chip)
                }
                emojiScroll.addView(emojiRow)
                body.addView(emojiScroll)
                refreshSwatches()
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                footer.addView(makeModalButton("Save", accent, accent) {
                    ProfileManager.updateProfileAppearance(this, profile.id, selectedEmoji, selectedColor)
                    ProfileManager.syncDynamicProfileShortcuts(this)
                    closeCustomModal()
                    if (profileSheetBinding?.root?.visibility == View.VISIBLE) {
                        renderProfileSheetRows()
                    }
                    if (profile.id == activeProfileId) {
                        applyHomepageCustomization()
                    }
                })
            }
        )
    }

    private fun requestSwitchProfile(targetProfileId: String) {
        val cleanTarget = ProfileManager.sanitizeProfileId(targetProfileId)
        if (cleanTarget == activeProfileId) return
        if (tabs.any { it.isIncognito }) {
            val dark = isDarkUi()
            val secondary = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#5C5C60")
            val accent = activeAccentColor()
            showStyledModal(
                title = "Incognito tabs will be closed",
                buildBody = { body ->
                    body.addView(TextView(this).apply {
                        text = "Switching profiles closes all active Private tabs."
                        textSize = 13.5f
                        setTextColor(secondary)
                        FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
                    })
                },
                buildFooter = { footer ->
                    footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                    footer.addView(makeModalButton("Continue", accent, accent) {
                        closeCustomModal()
                        performProfileSwitch(cleanTarget)
                    })
                }
            )
            return
        }
        performProfileSwitch(cleanTarget)
    }

    private fun performProfileSwitch(targetProfileId: String) {
        if (isProfileSwitching) return
        val prevProfileId = activeProfileId
        val cleanTarget = ProfileManager.sanitizeProfileId(targetProfileId)
        if (cleanTarget == prevProfileId) return

        isProfileSwitching = true
        mainHandler.removeCallbacks(persistTabsRunnable)
        val snapshot = buildCurrentTabSaveSnapshot()

        lifecycleScope.launch {
            try {
                // 1. Persist outgoing profile session off the main thread
                withContext(Dispatchers.IO) {
                    if (snapshot == null) {
                        TabSessionStore.clearSessionBlocking(this@BrowserActivity, prevProfileId)
                    } else {
                        TabSessionStore.saveSnapshotBlocking(this@BrowserActivity, snapshot, prevProfileId)
                    }
                }
                if (isFinishing || isDestroyed) return@launch

                // 2. Stop media & dispose outgoing tabs/WebViews cleanly on main thread
                runCatching { ProfileManager.getCookieManager(prevProfileId).flush() }
                MediaPlaybackCoordinator.stopAndClose(
                    this@BrowserActivity,
                    reason = com.evo.evorez.media.MediaPauseReason.USER,
                    detail = "profile_switch"
                )
                exitFullscreenVideo()
                hideSavePasswordBanner()
                hideAutofillBar()
                closeFindInPageBarIfOpen()

                val oldTabs = tabs.toList()
                tabs.clear()
                tabGroups.clear()
                pendingClosedTab = null
                lastActiveNormalTabId = null
                activeTabIndex = 0
                for (tab in oldTabs) {
                    tab.thumbnail?.recycle()
                    tab.thumbnail = null
                    tab.favicon?.recycle()
                    tab.favicon = null
                    tab.webView?.let { wv ->
                        runCatching { VideoJsBridge.detachFromWebView(wv) }
                        runCatching { wv.stopLoading() }
                        runCatching { wv.onPause() }
                        binding.webContainer.removeView(wv)
                        if (tab.isIncognito) {
                            runCatching { wv.clearHistory() }
                            runCatching { wv.clearFormData() }
                            runCatching { wv.clearCache(true) }
                        }
                        runCatching { wv.loadUrl("about:blank") }
                        runCatching { wv.removeAllViews() }
                        runCatching { wv.destroy() }
                    }
                    tab.webView = null
                }
                FastDownloadEngine.clearIncognitoDownloads(this@BrowserActivity)
                incognitoDownloadNoticeShownInSession = false

                ProfileManager.setActiveProfileId(this@BrowserActivity, cleanTarget)
                activeProfileId = ProfileManager.getActiveProfileId(this@BrowserActivity)
                viewModel.switchProfile(activeProfileId)

                // 3. Load incoming profile session off the main thread
                val saved = withContext(Dispatchers.IO) {
                    TabSessionStore.loadSession(this@BrowserActivity, activeProfileId)
                }
                if (isFinishing || isDestroyed) return@launch

                // 4. Apply restored tabs & update UI on main thread
                val restored = applySavedTabSession(saved)
                if (!restored || tabs.isEmpty()) {
                    openNewTab(null, switchTo = true, openAsWebPage = false)
                }

                updateTabCount()
                renderGroupTabStrip()
                applyHomepageCustomization()
                renderHomeShortcuts()
                renderFrequentlyVisited()
                if (binding.managerOverlay.visibility == View.VISIBLE) {
                    renderManagerChips()
                    renderManagerContent()
                }
                if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
                    openTabSwitcher()
                }
                if (profileSheetBinding?.root?.visibility == View.VISIBLE) {
                    renderProfileSheetRows()
                }
                ProfileManager.logSafe("switched from=$prevProfileId to=$activeProfileId tabs=${tabs.size}")
            } finally {
                isProfileSwitching = false
            }
        }
    }

    private fun closeFindInPageBarIfOpen() {
        if (binding.blurFindInPageBar.visibility == View.VISIBLE) {
            binding.blurFindInPageBar.visibility = View.GONE
            activeWebView()?.clearMatches()
        }
    }

    private fun getGenericBrowserPackages(): Set<String> {
        cachedBrowserPackages?.let { return it }
        val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val pkgs = try {
            packageManager.queryIntentActivities(probeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                .mapNotNull { it.activityInfo?.packageName }
                .toSet()
        } catch (_: Exception) {
            emptySet()
        }
        cachedBrowserPackages = pkgs
        return pkgs
    }

    private fun resolveExternalAppTarget(intent: Intent, excludeGenericBrowsers: Boolean): ResolveInfo? {
        val candidates = try {
            packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        } catch (_: Exception) {
            emptyList()
        }
        val browserPkgs = if (excludeGenericBrowsers) getGenericBrowserPackages() else emptySet()
        val filtered = candidates.filter { info ->
            val pkg = info.activityInfo?.packageName ?: return@filter false
            pkg != packageName && (!excludeGenericBrowsers || pkg !in browserPkgs)
        }
        if (filtered.isEmpty()) return null
        val explicitPkg = intent.`package`
        if (!explicitPkg.isNullOrBlank()) {
            filtered.firstOrNull { it.activityInfo?.packageName == explicitPkg }?.let { return it }
        }
        return filtered.firstOrNull { it.isDefault } ?: filtered.first()
    }

    private fun handleWebUrlExternalAppRedirect(
        view: WebView?,
        tab: BrowserTab,
        uri: Uri,
        rawUrl: String,
        hasGesture: Boolean
    ): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val target = resolveExternalAppTarget(intent, excludeGenericBrowsers = true) ?: return false
        intent.`package` = target.activityInfo?.packageName
        return dispatchExternalAppRedirect(
            view = view,
            tab = tab,
            intent = intent,
            rawUrl = rawUrl,
            fallbackUrl = null,
            resolveInfo = target,
            hostHint = uri.host?.takeIf { it.isNotBlank() } ?: rawUrl,
            hasGesture = hasGesture
        )
    }

    private fun handleNonWebExternalRedirect(
        view: WebView?,
        tab: BrowserTab,
        uri: Uri,
        rawUrl: String,
        scheme: String,
        hasGesture: Boolean
    ): Boolean {
        val intent: Intent
        var fallbackUrl: String? = null
        if (scheme == "intent") {
            intent = try {
                Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } catch (_: Exception) {
                return true
            }
            fallbackUrl = intent.getStringExtra("browser_fallback_url")
                ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
        } else {
            intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        val target = resolveExternalAppTarget(intent, excludeGenericBrowsers = false)
        if (target == null) {
            if (!fallbackUrl.isNullOrBlank()) {
                view?.loadUrl(fallbackUrl)
                return true
            }
            if (prefs.appRedirectMode == PrefsManager.AppRedirectMode.AUTO) {
                launchExternalAppIntentSafely(view, intent, fallbackUrl, showErrorToast = hasGesture)
            } else if (hasGesture) {
                EvoToast.show(this,R.string.no_app_installed_to_open_this_link, Toast.LENGTH_SHORT)
            }
            return true
        }

        val hostHint = uri.host?.takeIf { it.isNotBlank() }
            ?: intent.data?.host?.takeIf { it.isNotBlank() }
            ?: rawUrl
        return dispatchExternalAppRedirect(
            view = view,
            tab = tab,
            intent = intent,
            rawUrl = rawUrl,
            fallbackUrl = fallbackUrl,
            resolveInfo = target,
            hostHint = hostHint,
            hasGesture = hasGesture
        )
    }

    private fun dispatchExternalAppRedirect(
        view: WebView?,
        tab: BrowserTab,
        intent: Intent,
        rawUrl: String,
        fallbackUrl: String?,
        resolveInfo: ResolveInfo,
        hostHint: String,
        hasGesture: Boolean
    ): Boolean {
        if (prefs.appRedirectMode == PrefsManager.AppRedirectMode.AUTO) {
            launchExternalAppIntentSafely(view, intent, fallbackUrl, showErrorToast = hasGesture)
            return true
        }

        val key = "${tab.id}|$rawUrl"
        val dismissedAt = dismissedExternalRedirects[key]
        if (dismissedAt != null) {
            val elapsed = SystemClock.elapsedRealtime() - dismissedAt
            if (!hasGesture || elapsed < 3500L) {
                return true
            }
        }

        if (binding.externalRedirectSheetOverlay.visibility == View.VISIBLE &&
            pendingExternalRedirect?.rawUrl == rawUrl
        ) {
            return true
        }

        val pm = packageManager
        val appLabel = try {
            resolveInfo.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { "External App" }
        } catch (_: Exception) {
            "External App"
        }
        val appIcon = try {
            resolveInfo.loadIcon(pm)
        } catch (_: Exception) {
            null
        }

        pendingExternalRedirect = PendingExternalRedirect(
            tabId = tab.id,
            rawUrl = rawUrl,
            intent = intent,
            fallbackUrl = fallbackUrl,
            appLabel = appLabel,
            appIcon = appIcon,
            hostHint = hostHint
        )
        showExternalRedirectSheet()
        return true
    }

    private fun launchExternalAppIntentSafely(
        view: WebView?,
        intent: Intent,
        fallbackUrl: String?,
        showErrorToast: Boolean
    ) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            if (!fallbackUrl.isNullOrBlank()) {
                view?.loadUrl(fallbackUrl)
            } else if (showErrorToast) {
                EvoToast.show(this,R.string.no_app_installed_to_open_this_link, Toast.LENGTH_SHORT)
            }
        } catch (_: Exception) {
            if (!fallbackUrl.isNullOrBlank()) {
                view?.loadUrl(fallbackUrl)
            } else if (showErrorToast) {
                EvoToast.show(this,R.string.unable_to_open_external_app, Toast.LENGTH_SHORT)
            }
        }
    }

    private fun showExternalRedirectSheet() {
        val pending = pendingExternalRedirect ?: return
        hideKeyboard()
        val isIncognito = activeTab()?.isIncognito == true
        val dark = isDarkUi()
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) liquidGlassPalette(dark, isIncognito) else null
        val primary = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.BLACK
        val secondary = glassPalette?.secondaryTextColor ?: if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val accentColor = activeAccentColor()
        val sheetStyle = prefs.menuSheetStyle
        val allowLiveBlur = shouldAllowLiveBarBlur() && sheetStyle.isBlurLike()
        val useLiquidMenu = EvoThemeTokens.isLiquidGlassMenuSheets(prefs)
        val effectiveStyle = if (allowLiveBlur) {
            PrefsManager.SurfaceStyle.LIQUID_GLASS
        } else {
            PrefsManager.SurfaceStyle.OPAQUE
        }
        val opaqueColor = opaqueSurfaceColorForTheme(dark, isIncognito, isSheetSurface = true)
        val accentTint = if (prefs.glassTintMode == PrefsManager.GlassTintMode.ACCENT) accentColor else null
        val density = resources.displayMetrics.density

        applyLiquidGlassFrostedSurface(
            view = binding.blurExternalRedirectCard,
            backdropSource = binding.browserBackdropSource,
            style = effectiveStyle,
            isDark = dark,
            isIncognito = isIncognito,
            opaqueSurfaceColor = opaqueColor,
            blurRadiusDp = 44f,
            topCornerRadiusDp = 26f,
            bottomCornerRadiusDp = 26f,
            borderMode = FrostedBackdropView.BorderMode.ALL,
            accentTintColor = accentTint,
            forceLiquidGlass = useLiquidMenu,
            isSheetSurface = true
        )
        EvoGlassHelper.applySoftShadow(binding.blurExternalRedirectCard, if (dark) 10f else 0f, isDark = dark)

        binding.ivExternalRedirectAppIcon.imageTintList = null
        binding.ivExternalRedirectAppIcon.clipToOutline = true
        binding.ivExternalRedirectAppIcon.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, 12f * density)
            }
        }
        if (pending.appIcon != null) {
            binding.ivExternalRedirectAppIcon.setImageDrawable(pending.appIcon)
        } else {
            binding.ivExternalRedirectAppIcon.setImageResource(R.drawable.ic_launch)
            binding.ivExternalRedirectAppIcon.imageTintList = ColorStateList.valueOf(accentColor)
        }

        binding.tvExternalRedirectAppName.text = pending.appLabel
        binding.tvExternalRedirectAppName.setTextColor(primary)
        binding.tvExternalRedirectHostHint.text = pending.hostHint
        binding.tvExternalRedirectHostHint.setTextColor(secondary)
        binding.tvExternalRedirectPrompt.text = "Open this link in ${pending.appLabel}?"
        binding.tvExternalRedirectPrompt.setTextColor(primary)

        val cancelBgColor = if (dark) Color.argb(36, 255, 255, 255) else Color.argb(20, 0, 0, 0)
        val cancelBorderColor = if (dark) Color.argb(46, 255, 255, 255) else Color.argb(26, 0, 0, 0)
        binding.btnExternalRedirectCancel.setTextColor(primary)
        binding.btnExternalRedirectCancel.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 21f * density
            setColor(cancelBgColor)
            setStroke((0.5f * density).toInt().coerceAtLeast(1), cancelBorderColor)
        }

        val openTextColor = if (accentColor == Color.WHITE && dark) Color.BLACK else Color.WHITE
        binding.btnExternalRedirectOpen.setTextColor(openTextColor)
        binding.btnExternalRedirectOpen.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 21f * density
            setColor(accentColor)
        }

        binding.externalRedirectSheetOverlay.alpha = 0f
        binding.externalRedirectSheetOverlay.visibility = View.VISIBLE
        binding.externalRedirectSheetOverlay.bringToFront()
        binding.blurExternalRedirectCard.translationY = 80f * density
        binding.externalRedirectSheetOverlay.animate().alpha(1f).setDuration(160L).start()
        binding.blurExternalRedirectCard.animate()
            .translationY(0f)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        FontManager.applyToViewTree(binding.externalRedirectSheetOverlay, this)
    }

    private fun confirmOpenExternalRedirect() {
        val pending = pendingExternalRedirect ?: return
        val tabWebView = tabs.firstOrNull { it.id == pending.tabId }?.webView ?: activeWebView()
        dismissExternalRedirectSheet(recordDismiss = false)
        launchExternalAppIntentSafely(
            view = tabWebView,
            intent = pending.intent,
            fallbackUrl = pending.fallbackUrl,
            showErrorToast = true
        )
    }

    private fun dismissExternalRedirectSheet(recordDismiss: Boolean) {
        val pending = pendingExternalRedirect
        if (recordDismiss && pending != null) {
            dismissedExternalRedirects["${pending.tabId}|${pending.rawUrl}"] = SystemClock.elapsedRealtime()
        }
        pendingExternalRedirect = null
        if (binding.externalRedirectSheetOverlay.visibility != View.VISIBLE) return
        binding.externalRedirectSheetOverlay.animate().cancel()
        binding.blurExternalRedirectCard.animate().cancel()
        binding.externalRedirectSheetOverlay.animate()
            .alpha(0f)
            .setDuration(140L)
            .withEndAction {
                binding.externalRedirectSheetOverlay.visibility = View.GONE
                binding.externalRedirectSheetOverlay.alpha = 1f
                binding.blurExternalRedirectCard.translationY = 0f
            }
            .start()
    }

    private fun renderDnsQuickSwitcherRows() {
        try {
        val container = binding.dnsSheetProvidersContainer
        container.removeAllViews()
        val isIncognito = activeTab()?.isIncognito == true
        val dark = isDarkUi()
        val glassPalette = if (EvoThemeTokens.isLiquidGlass(prefs)) liquidGlassPalette(dark, isIncognito) else null
        val accent = activeAccentColor()
        val primary = glassPalette?.primaryTextColor ?: if (dark) Color.WHITE else Color.BLACK
        val secondary = glassPalette?.secondaryTextColor ?: if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#6E6E73")
        val density = resources.displayMetrics.density
        val activeProvider = prefs.secureDnsProvider

        PrefsManager.SecureDnsProvider.entries.forEachIndexed { idx, provider ->
            val selected = provider == activeProvider
            val row = LinearLayout(this).apply {
            pressSpring()
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    (12 * density).toInt(),
                    (10 * density).toInt(),
                    (12 * density).toInt(),
                    (10 * density).toInt()
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = (6 * density).toInt()
                }
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 14f * density
                    if (selected) {
                        setColor(Color.argb(38, Color.red(accent), Color.green(accent), Color.blue(accent)))
                        setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(120, Color.red(accent), Color.green(accent), Color.blue(accent)))
                    } else {
                        setColor(if (dark) Color.argb(18, 255, 255, 255) else Color.argb(12, 0, 0, 0))
                    }
                }
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    if (provider == PrefsManager.SecureDnsProvider.CUSTOM) {
                        val existingCustom = prefs.secureDnsCustomUrl
                        if (prefs.isValidCustomDohUrl(existingCustom) && binding.dnsSheetCustomRow.visibility == View.VISIBLE) {
                            prefs.secureDnsProvider = provider
                            SecureDnsEngine.apply(this@BrowserActivity)
                            updateStartPageDnsChipUi()
                            closeDnsQuickSwitcherSheet()
                        } else {
                            prefs.secureDnsProvider = provider
                            binding.dnsSheetCustomRow.visibility = View.VISIBLE
                            if (binding.etDnsSheetCustomUrl.text.isNullOrBlank() && existingCustom.isNotBlank()) {
                                binding.etDnsSheetCustomUrl.setText(existingCustom)
                            }
                            renderDnsQuickSwitcherRows()
                            binding.etDnsSheetCustomUrl.requestFocus()
                            if (prefs.isValidCustomDohUrl(existingCustom)) {
                                SecureDnsEngine.apply(this@BrowserActivity)
                                updateStartPageDnsChipUi()
                            }
                        }
                    } else {
                        prefs.secureDnsProvider = provider
                        SecureDnsEngine.apply(this@BrowserActivity)
                        updateStartPageDnsChipUi()
                        closeDnsQuickSwitcherSheet()
                        EvoToast.show(
                            this@BrowserActivity,(this@BrowserActivity).getString(R.string.dns_provider_shortlabel, provider.shortLabel),
                            Toast.LENGTH_SHORT
                        )
                    }
                }
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(this).apply {
                text = provider.label
                textSize = 14f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 700)
                setTextColor(if (selected) accent else primary)
            })
            textCol.addView(TextView(this).apply {
                text = if (provider == PrefsManager.SecureDnsProvider.CUSTOM && prefs.isValidCustomDohUrl(prefs.secureDnsCustomUrl)) {
                    prefs.secureDnsCustomUrl
                } else {
                    provider.subtitle
                }
                textSize = 11.5f
                setTextColor(secondary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                FontManager.applyTextStyle(this, this@BrowserActivity, weight = 400)
            })
            row.addView(textCol)

            if (selected) {
                row.addView(ImageView(this).apply {
                    val sz = (18 * density).toInt()
                    layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                        marginStart = (8 * density).toInt()
                    }
                    setImageResource(R.drawable.ic_check)
                    imageTintList = ColorStateList.valueOf(accent)
                })
            }
            container.addView(row)
        }

        val showCustom = activeProvider == PrefsManager.SecureDnsProvider.CUSTOM
        binding.dnsSheetCustomRow.visibility = if (showCustom) View.VISIBLE else View.GONE
        if (showCustom && binding.etDnsSheetCustomUrl.text.isNullOrBlank() && prefs.secureDnsCustomUrl.isNotBlank()) {
            binding.etDnsSheetCustomUrl.setText(prefs.secureDnsCustomUrl)
        }
    
        } catch (_: Throwable) {
            // UI refresh must never take the app down.
        }
    }

    private fun handleBackStep(): Boolean {
        if (::webSelectionBubbleController.isInitialized && webSelectionBubbleController.isShowing) {
            webSelectionBubbleController.dismiss(finishMode = true, animated = true)
            return true
        }
        if (isTabChipDragging) {
            finishTabChipDrag(commit = false, rawX = 0f, rawY = 0f)
            return true
        }
        if (isAddressBarDragging) {
            finishAddressBarDragReposition(commit = false, rawY = 0f)
            return true
        }
        if (binding.externalRedirectSheetOverlay.visibility == View.VISIBLE) {
            dismissExternalRedirectSheet(recordDismiss = true)
            return true
        }
        if (binding.dnsSheetOverlay.visibility == View.VISIBLE) {
            closeDnsQuickSwitcherSheet()
            return true
        }
        if (profileSheetBinding?.root?.visibility == View.VISIBLE) {
            closeProfileSheet()
            return true
        }
        // 1. Exit fullscreen video, close open overlays/menus/sheets, find-in-page, or web fullscreen
        if (isFullscreenVideoActive()) {
            exitFullscreenVideo()
            return true
        }
        if (binding.customModalOverlay.visibility == View.VISIBLE) {
            closeCustomModal()
            return true
        }
        if (binding.pageSourceOverlay.visibility == View.VISIBLE) {
            binding.pageSourceOverlay.visibility = View.GONE
            updateBarVisibilityForActiveTab()
            return true
        }
        if (binding.managerOverlay.visibility == View.VISIBLE) {
            closeManagerOverlay()
            return true
        }
        if (binding.blurFindInPageBar.visibility == View.VISIBLE) {
            binding.blurFindInPageBar.visibility = View.GONE
            activeWebView()?.clearMatches()
            updateBarVisibilityForActiveTab()
            return true
        }
        if (binding.shieldsOverlay.visibility == View.VISIBLE) {
            closeShieldsPanel()
            return true
        }
        if (binding.tabSwitcherOverlay.visibility == View.VISIBLE) {
            if (binding.tabSortPopupOverlay.visibility == View.VISIBLE) {
                binding.tabSortPopupOverlay.visibility = View.GONE
            } else if (isTabSelectionMode) {
                exitTabSelectionMode(rerender = true)
            } else {
                closeTabSwitcherAnimated()
                updateBarVisibilityForActiveTab()
            }
            return true
        }
        if (binding.bottomSheetMenuOverlay.visibility == View.VISIBLE) {
            if (isToolsFolderOpen) {
                closeToolsFolderOverlay()
            } else if (isSheetEditMode) {
                setSheetEditMode(false)
            } else {
                closeBottomSheetMenu()
            }
            return true
        }
        if (binding.blurSuggestionsCard.visibility == View.VISIBLE ||
            isOmniboxEditing ||
            binding.etBrowserUrl.hasFocus() ||
            binding.etHomeUrl.hasFocus()
        ) {
            exitOmniboxEditState(clearFocus = true)
            hideKeyboard()
            updateBarVisibilityForActiveTab()
            return true
        }

        val tab = activeTab() ?: return false

        // 2. Step back one entry in the active WebView's history
        if (!tab.isHome && tab.webView?.canGoBack() == true) {
            tab.webView?.goBack()
            return true
        }

        // 3. If tab was opened from another tab, close it and return to parent tab
        if (!tab.isHome && tab.parentTab != null && tabs.contains(tab.parentTab)) {
            closeTabById(tab.id)
            return true
        }

        // 4. On a web page with no history left (and no parent tab): go to Start Page
        if (!tab.isHome) {
            showHomeOnActiveTab()
            return true
        }

        // 5. Already on Start Page with no overlays open: let caller move app to background / exit
        return false
    }

    private fun showCustomRulesDialog() {
        val dark = isDarkUi()
        val secondary = if (dark) Color.parseColor("#8E8E93") else Color.parseColor("#6E6E73")
        val accent = activeAccentColor()
        lateinit var input: EditText
        showStyledModal(
            title = "Custom Content Blocker Domains",
            buildBody = { body ->
                input = makeModalInput("One domain per line (e.g. ads.example.com)", prefs.customAdBlockRules, multiLine = true)
                body.addView(input)
            },
            buildFooter = { footer ->
                footer.addView(makeModalButton("Cancel", secondary, secondary) { closeCustomModal() })
                footer.addView(makeModalButton("Save", accent, accent) {
                    prefs.customAdBlockRules = input.text?.toString().orEmpty()
                    shieldsDirtyReload = true
                    closeCustomModal()
                })
            }
        )
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!handleBackStep()) {
                        if (isTaskRoot) {
                            if (!moveTaskToBack(true)) {
                                finish()
                            }
                        } else {
                            finish()
                        }
                    }
                }
            }
        )
    }

    override fun onDestroy() {
        MediaPlaybackCoordinator.setPlaybackIntentListener(null)
        if (routedToCustomTabOnLaunch) {
            super.onDestroy()
            return
        }
        if (::webSelectionBubbleController.isInitialized) {
            webSelectionBubbleController.dismiss(finishMode = true, animated = false)
        }
        if (isFinishing) {
            MediaPlaybackCoordinator.onActivityFinishing(this)
            ClearBrowsingDataHelper.executeClearOnExit(
                context = this,
                webViews = tabs.mapNotNull { it.webView },
                prefs = prefs,
                profileId = activeProfileId
            )
        }
        exitFullscreenVideo()
        val remainingBlocked = pendingLifetimeBlocked.getAndSet(0)
        if (remainingBlocked > 0) {
            prefs.incrementTotalBlockedLifetimeBy(remainingBlocked)
        }
        batterySaverLitePromptDialog?.dismiss()
        batterySaverLitePromptDialog = null
        FastDownloadEngine.removeListener(downloadsListener)
        prefs.unregisterListener(surfacePrefListener)
        if (isFinishing) {
            DebugPerfMonitor.unregister(this)
        }
        cancelIdleAutoMinimize()
        addressBarMorphController.cancelAnimator()
        toolbarContrastController.cancel()
        finalizePendingClosedTab()
        mainHandler.removeCallbacksAndMessages(null)
        addressBarPosPopup?.dismiss()
        addressBarPosPopup = null
        menuQuickPopup?.dismiss()
        menuQuickPopup = null
        tabCardContextPopup?.dismiss()
        tabCardContextPopup = null
        linkContextPopup?.dismiss()
        linkContextPopup = null
        dismissGroupChipTrashPopup()
        activeFileUploadDialog?.dismiss()
        activeFileUploadDialog = null
        deliverFileUploadResult(null)
        tabs.forEach {
            it.thumbnail?.recycle()
            it.thumbnail = null
            it.webView?.destroy()
            it.webView = null
        }
        tabs.clear()
        wallpaperLoadGeneration++
        binding.ivHomeCustomBg.setImageDrawable(null)
        cachedWallpaperKey = null
        cachedWallpaperBitmap?.let { if (!it.isRecycled) it.recycle() }
        cachedWallpaperBitmap = null
        cachedWallpaperLuminanceKey = null
        cachedWallpaperLuminance = null
        lastAppliedHomeIsDark = null
        cachedAvatarKey = null
        cachedAvatarBitmap?.let { if (!it.isRecycled) it.recycle() }
        cachedAvatarBitmap = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_url"
        const val ACTION_OPEN_SHORTCUT_SITE = "com.evo.evorez.ACTION_OPEN_SHORTCUT_SITE"
        const val ACTION_SHORTCUT_PIN_RESULT = "com.evo.evorez.ACTION_SHORTCUT_PIN_RESULT"
        const val ACTION_INSTALL_DOWNLOADED_APK = "com.evo.evorez.ACTION_INSTALL_DOWNLOADED_APK"
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"
        private val EXTERNAL_HTTP_URL_REGEX =
            Regex("""https?://[^\s<>"'\]]+""", RegexOption.IGNORE_CASE)
        private val DISALLOWED_EXTERNAL_SCHEME_REGEX =
            Regex("""^(javascript|file|content|intent|data|vbscript|about)\s*:""", RegexOption.IGNORE_CASE)
    }
}
