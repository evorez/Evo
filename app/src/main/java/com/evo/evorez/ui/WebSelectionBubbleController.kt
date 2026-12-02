package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.ActionMode
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import com.evo.evorez.PrefsManager
import com.evo.evorez.R
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * iOS-style floating callout bubble for WebView text selection and editable fields.
 *
 * Intercepts floating [ActionMode] callbacks from [EvoWebView], hides the system toolbar,
 * and renders a 44dp frosted/opaque capsule with caret arrow, pagination (max 4 items/page),
 * smooth handle-drag tracking, and full system fallback if anything fails.
 */
class WebSelectionBubbleController(
    private val context: Context,
    private val hostContainer: FrameLayout,
    private val backdropSource: BackdropSourceLayout?,
    private val prefs: PrefsManager,
    private val isDarkProvider: () -> Boolean,
    private val opaqueSurfaceColorProvider: () -> Int,
    private val safeVerticalBoundsProvider: () -> Pair<Int, Int>,
    private val lastTouchWindowPointProvider: () -> Pair<Int, Int>,
    private val onSearchSelectedText: (WebView, String) -> Unit,
    private val onTranslateSelectedText: (WebView, String) -> Unit,
    private val onShareSelectedText: (WebView, String, MenuItem?) -> Unit
) : EvoWebView.SelectionActionModeHost {

    companion object {
        private const val MAX_VISIBLE_ITEMS = 4
        private const val CAPSULE_HEIGHT_DP = 44f
        private const val CARET_WIDTH_DP = 14f
        private const val CARET_HEIGHT_DP = 7f
        private const val SELECTION_GAP_DP = 8f
        private const val OPEN_ANIM_MS = 120L

        private val JS_EXTRACT_SELECTED_TEXT = """
            (function() {
                try {
                    var el = document.activeElement;
                    if (el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA') &&
                        typeof el.selectionStart === 'number' && typeof el.selectionEnd === 'number' &&
                        el.selectionEnd > el.selectionStart) {
                        return el.value.slice(el.selectionStart, el.selectionEnd) || '';
                    }
                    var sel = window.getSelection ? window.getSelection() : null;
                    return sel ? sel.toString() : '';
                } catch (e) {
                    return '';
                }
            })();
        """.trimIndent()
    }

    private enum class BubbleActionKind {
        CUT,
        COPY,
        PASTE,
        SELECT_ALL,
        TRANSLATE,
        SEARCH,
        SHARE
    }

    private data class BubbleAction(
        val kind: BubbleActionKind,
        val label: String,
        val menuItem: MenuItem? = null
    )

    private data class CapturedMenuSnapshot(
        val cutItem: MenuItem?,
        val copyItem: MenuItem?,
        val pasteItem: MenuItem?,
        val selectAllItem: MenuItem?,
        val shareItem: MenuItem?,
        val searchItem: MenuItem?
    )

    private var activeMode: EvoSelectionActionMode? = null
    private var activeWebView: WebView? = null
    private var currentActions: List<BubbleAction> = emptyList()
    private var currentPages: List<List<BubbleAction>> = emptyList()
    private var currentPageIndex: Int = 0
    private var bubbleVisible: Boolean = false
    val isShowing: Boolean
        get() = bubbleVisible
    private var lastContentRect = Rect()

    private var bubbleRoot: LinearLayout? = null
    private var pillCard: FrostedBackdropView? = null
    private var pillContent: LinearLayout? = null
    private var caretTopView: CaretView? = null
    private var caretBottomView: CaretView? = null
    private var lastPlacedAbove: Boolean = true
    private var lastMeasuredWidth: Int = 0
    private var lastMeasuredHeight: Int = 0

    private var pendingOutsideTap = false
    private var outsideDownRawX = 0f
    private var outsideDownRawY = 0f
    private var hadContentRectChangeSinceDown = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private val wvLoc = IntArray(2)
    private val hostLoc = IntArray(2)
    private val bubbleLoc = IntArray(2)
    private val tempRect = Rect()
    private var preDrawAttached = false

    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        val mode = activeMode
        val wv = activeWebView
        if (bubbleVisible && mode != null && wv != null && wv.isAttachedToWindow && wv.isShown) {
            tempRect.setEmpty()
            mode.queryContentRect(tempRect)
            if (!tempRect.isEmpty && tempRect != lastContentRect) {
                hadContentRectChangeSinceDown = true
                lastContentRect.set(tempRect)
                repositionBubble(animated = false)
            }
        }
        true
    }

    @RequiresApi(Build.VERSION_CODES.M)
    override fun startCustomSelectionActionMode(
        webView: WebView,
        callback: ActionMode.Callback,
        type: Int
    ): EvoWebView.ActionModeInterceptResult {
        if (type != ActionMode.TYPE_FLOATING) {
            return EvoWebView.ActionModeInterceptResult.Fallback
        }
        return try {
            dismiss(finishMode = true, animated = false)

            val menu = PopupMenu(context, webView).menu
            val mode = EvoSelectionActionMode(webView, callback, menu)
            if (!callback.onCreateActionMode(mode, menu)) {
                return EvoWebView.ActionModeInterceptResult.Declined
            }
            callback.onPrepareActionMode(mode, menu)

            val actions = buildBubbleActions(menu)
            if (actions.isEmpty()) {
                // If Chromium populated custom/OEM actions we don't recognize, fall back to system toolbar.
                return if (menu.size() > 0) {
                    callback.onDestroyActionMode(mode)
                    EvoWebView.ActionModeInterceptResult.Fallback
                } else {
                    callback.onDestroyActionMode(mode)
                    EvoWebView.ActionModeInterceptResult.Declined
                }
            }

            activeMode = mode
            activeWebView = webView
            currentActions = actions
            currentPageIndex = 0

            val rect = Rect()
            mode.queryContentRect(rect)
            lastContentRect.set(rect)

            showOrUpdateBubble(animateOpen = true)
            webView.post {
                if (activeMode === mode && !mode.isFinished) {
                    val refreshed = Rect()
                    mode.queryContentRect(refreshed)
                    if (!refreshed.isEmpty && refreshed != lastContentRect) {
                        lastContentRect.set(refreshed)
                        repositionBubble(animated = false)
                    }
                }
            }
            EvoWebView.ActionModeInterceptResult.Created(mode)
        } catch (_: Throwable) {
            dismiss(finishMode = false, animated = false)
            EvoWebView.ActionModeInterceptResult.Fallback
        }
    }

    fun onScrollStarted() {
        if (bubbleVisible) {
            dismiss(finishMode = false, animated = true)
        }
    }

    fun onTabOrUiContextChanged() {
        if (bubbleVisible || activeMode != null) {
            dismiss(finishMode = true, animated = false)
        }
    }

    fun refreshTheme() {
        if (bubbleVisible && currentActions.isNotEmpty()) {
            showOrUpdateBubble(animateOpen = false)
        }
    }

    fun onHostTouchEvent(ev: MotionEvent) {
        if (!bubbleVisible) {
            pendingOutsideTap = false
            return
        }
        val root = bubbleRoot
        if (root != null && isRawPointInsideView(root, ev.rawX, ev.rawY)) {
            pendingOutsideTap = false
            return
        }
        val wv = activeWebView
        val insideWeb = wv != null && wv.isShown && isRawPointInsideView(wv, ev.rawX, ev.rawY)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!insideWeb) {
                    pendingOutsideTap = false
                    dismiss(finishMode = true, animated = true)
                } else {
                    pendingOutsideTap = true
                    outsideDownRawX = ev.rawX
                    outsideDownRawY = ev.rawY
                    hadContentRectChangeSinceDown = false
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (pendingOutsideTap &&
                    (abs(ev.rawX - outsideDownRawX) > touchSlop || abs(ev.rawY - outsideDownRawY) > touchSlop)
                ) {
                    // Dragging finger inside WebView (either handle drag or scroll/pan).
                    pendingOutsideTap = false
                }
            }
            MotionEvent.ACTION_UP -> {
                if (pendingOutsideTap && !hadContentRectChangeSinceDown) {
                    pendingOutsideTap = false
                    dismiss(finishMode = true, animated = true)
                } else {
                    pendingOutsideTap = false
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                pendingOutsideTap = false
            }
        }
    }

    fun dismiss(finishMode: Boolean = true, animated: Boolean = false) {
        detachPreDrawListener()
        pendingOutsideTap = false
        val modeToFinish = if (finishMode) activeMode else null
        if (finishMode) {
            activeMode = null
            activeWebView = null
        }

        val root = bubbleRoot
        bubbleVisible = false
        if (root != null) {
            root.animate().cancel()
            if (animated && root.visibility == View.VISIBLE) {
                root.animate()
                    .alpha(0f)
                    .scaleX(0.92f)
                    .scaleY(0.92f)
                    .setDuration(90L)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction {
                        if (!bubbleVisible) {
                            root.visibility = View.GONE
                            (root.parent as? ViewGroup)?.removeView(root)
                            if (bubbleRoot === root) {
                                bubbleRoot = null
                                pillCard = null
                                pillContent = null
                                caretTopView = null
                                caretBottomView = null
                            }
                        }
                    }
                    .start()
            } else {
                root.visibility = View.GONE
                (root.parent as? ViewGroup)?.removeView(root)
                bubbleRoot = null
                pillCard = null
                pillContent = null
                caretTopView = null
                caretBottomView = null
            }
        }
        if (modeToFinish != null && !modeToFinish.isFinished) {
            modeToFinish.finish()
        }
    }

    private fun buildBubbleActions(menu: Menu): List<BubbleAction> {
        var cutItem: MenuItem? = null
        var copyItem: MenuItem? = null
        var pasteItem: MenuItem? = null
        var selectAllItem: MenuItem? = null
        var shareItem: MenuItem? = null
        var searchItem: MenuItem? = null

        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            if (!item.isVisible || !item.isEnabled) continue
            val id = item.itemId
            val title = item.title?.toString()?.trim()?.lowercase().orEmpty()
            when {
                id == android.R.id.cut || title == "cut" -> cutItem = item
                id == android.R.id.copy || title == "copy" -> copyItem = item
                id == android.R.id.paste || id == android.R.id.pasteAsPlainText || title == "paste" -> pasteItem = item
                id == android.R.id.selectAll || title == "select all" -> selectAllItem = item
                id == android.R.id.shareText || title == "share" -> shareItem = item
                item.intent?.action == android.content.Intent.ACTION_WEB_SEARCH ||
                    title == "web search" ||
                    title == "search" -> searchItem = item
            }
        }

        val snapshot = CapturedMenuSnapshot(
            cutItem = cutItem,
            copyItem = copyItem,
            pasteItem = pasteItem,
            selectAllItem = selectAllItem,
            shareItem = shareItem,
            searchItem = searchItem
        )

        val isEditable = snapshot.cutItem != null ||
            snapshot.pasteItem != null ||
            (snapshot.copyItem == null && snapshot.selectAllItem != null)

        val out = mutableListOf<BubbleAction>()
        if (isEditable && snapshot.copyItem != null) {
            // Editable field with selected text: Cut, Copy, Paste, Select All
            snapshot.cutItem?.let { out.add(BubbleAction(BubbleActionKind.CUT, context.getString(R.string.selection_action_cut), it)) }
            out.add(BubbleAction(BubbleActionKind.COPY, context.getString(R.string.selection_action_copy), snapshot.copyItem))
            snapshot.pasteItem?.let { out.add(BubbleAction(BubbleActionKind.PASTE, context.getString(R.string.selection_action_paste), it)) }
            snapshot.selectAllItem?.let { out.add(BubbleAction(BubbleActionKind.SELECT_ALL, context.getString(R.string.selection_action_select_all), it)) }
        } else if (isEditable) {
            // Long-press on empty/unselected editable field: Paste, Select All
            snapshot.pasteItem?.let { out.add(BubbleAction(BubbleActionKind.PASTE, context.getString(R.string.selection_action_paste), it)) }
            snapshot.selectAllItem?.let { out.add(BubbleAction(BubbleActionKind.SELECT_ALL, context.getString(R.string.selection_action_select_all), it)) }
        } else if (snapshot.copyItem != null) {
            // Normal webpage text selected: Copy, Select All, Translate, Search, Share
            out.add(BubbleAction(BubbleActionKind.COPY, context.getString(R.string.selection_action_copy), snapshot.copyItem))
            snapshot.selectAllItem?.let { out.add(BubbleAction(BubbleActionKind.SELECT_ALL, context.getString(R.string.selection_action_select_all), it)) }
            out.add(BubbleAction(BubbleActionKind.TRANSLATE, context.getString(R.string.selection_action_translate)))
            out.add(BubbleAction(BubbleActionKind.SEARCH, context.getString(R.string.selection_action_search), snapshot.searchItem))
            out.add(BubbleAction(BubbleActionKind.SHARE, context.getString(R.string.selection_action_share), snapshot.shareItem))
        }
        return out
    }

    private fun showOrUpdateBubble(animateOpen: Boolean) {
        val density = context.resources.displayMetrics.density
        val isDark = isDarkProvider()
        val isBlurMode = !prefs.liteModeEnabled && prefs.globalSurfaceStyle.isBlurLike()
        val canLiveBlur = isBlurMode && EvoGlassHelper.canUseRealBlur(context, prefs)
        val palette = EvoThemeTokens.glassSurface(context, prefs, isDark, isIncognito = false)
        val textColor = palette.primaryTextColor
        val dividerColor = ColorUtils.setAlphaComponent(textColor, 31) // ~12% alpha

        ensureBubbleViews()
        val root = bubbleRoot ?: return
        val card = pillCard ?: return
        val content = pillContent ?: return
        val caretTop = caretTopView ?: return
        val caretBottom = caretBottomView ?: return

        val availableW = computeMaxBubbleWidthPx(density)
        currentPages = paginateActions(currentActions, availableW, density)
        if (currentPages.isEmpty()) return
        currentPageIndex = currentPageIndex.coerceIn(0, currentPages.lastIndex)
        val pageActions = currentPages[currentPageIndex]

        content.removeAllViews()
        val pillHeightPx = (CAPSULE_HEIGHT_DP * density).roundToInt()

        if (currentPageIndex > 0) {
            content.addView(makeChevronButton(isNext = false, textColor = textColor, density = density, heightPx = pillHeightPx))
            content.addView(makeDivider(dividerColor, density))
        }

        pageActions.forEachIndexed { idx, action ->
            if (idx > 0) {
                content.addView(makeDivider(dividerColor, density))
            }
            content.addView(makeActionLabelView(action, textColor, density, pillHeightPx))
        }

        if (currentPageIndex < currentPages.lastIndex) {
            content.addView(makeDivider(dividerColor, density))
            content.addView(makeChevronButton(isNext = true, textColor = textColor, density = density, heightPx = pillHeightPx))
        }

        val solidSurfaceColor = ColorUtils.setAlphaComponent(opaqueSurfaceColorProvider(), 255)
        val glowEnabled = prefs.opaqueRimGlowEnabled
        val borderMode = if (glowEnabled) {
            FrostedBackdropView.BorderMode.ALL
        } else {
            FrostedBackdropView.BorderMode.NONE
        }
        val windowClearColor = when {
            !isBlurMode -> solidSurfaceColor
            isDark -> Color.BLACK
            else -> Color.parseColor("#F2F2F7")
        }
        val opaqueSpec = if (!canLiveBlur && glowEnabled) {
            EvoGlassHelper.opaqueInnerGlowSpec(isDark, isIncognito = false)
        } else {
            null
        }
        val effectiveBorderColor = when {
            opaqueSpec != null -> opaqueSpec.rimMidColor
            isBlurMode -> palette.rimColor
            isDark -> Color.argb(44, 255, 255, 255)
            else -> Color.argb(180, 255, 255, 255)
        }

        card.background = null
        content.background = null

        card.configureSurface(
            source = if (canLiveBlur) backdropSource else null,
            blurMode = canLiveBlur,
            blurRadiusDp = 10f,
            saturationBoost = 1.65f,
            tintOverlayColor = if (canLiveBlur) palette.liveTintColor else Color.TRANSPARENT,
            fallbackFillColor = if (isBlurMode) {
                ColorUtils.setAlphaComponent(palette.scrimColor, EvoThemeTokens.FALLBACK_SCRIM_ALPHA)
            } else {
                solidSurfaceColor
            },
            windowClearColor = windowClearColor,
            borderColor = effectiveBorderColor,
            borderWidthDp = if (opaqueSpec != null) 0.9f else 0.85f,
            borderMode = borderMode,
            topCornerDp = 999f,
            bottomCornerDp = 999f,
            liquidGlassEnabled = canLiveBlur,
            refractionBezelDp = 12f,
            refractionStrengthDp = 11.5f,
            dispersionDp = 1.65f,
            isDarkTheme = isDark,
            isSheetGlass = false,
            specularTopColor = opaqueSpec?.rimTopColor ?: if (glowEnabled && isBlurMode) palette.specularTopColor else Color.TRANSPARENT,
            specularBottomColor = opaqueSpec?.rimBotColor ?: if (glowEnabled && isBlurMode) palette.specularBottomColor else Color.TRANSPARENT,
            innerDepthRimColor = if (glowEnabled && isBlurMode) palette.innerDepthRimColor else Color.TRANSPARENT,
            opaqueInnerGlowEnabled = opaqueSpec != null,
            opaqueInnerGlowRingColor = opaqueSpec?.ringColor ?: Color.TRANSPARENT,
            opaqueInnerGlowTopColor = opaqueSpec?.topGlowColor ?: Color.TRANSPARENT,
            opaqueInnerGlowBottomColor = opaqueSpec?.bottomGlowColor ?: Color.TRANSPARENT
        )
        EvoGlassHelper.applySoftShadow(card, if (isDark) 8f else 6f, isDark = isDark)
        caretTop.elevation = card.elevation
        caretBottom.elevation = card.elevation

        val caretFill = if (canLiveBlur) {
            ColorUtils.setAlphaComponent(
                palette.liveTintColor,
                maxOf(Color.alpha(palette.liveTintColor), 196)
            )
        } else if (isBlurMode) {
            ColorUtils.setAlphaComponent(palette.scrimColor, EvoThemeTokens.FALLBACK_SCRIM_ALPHA)
        } else {
            solidSurfaceColor
        }
        val caretStroke = if (glowEnabled) palette.rimColor else Color.TRANSPARENT
        caretTop.updateStyle(caretFill, caretStroke)
        caretBottom.updateStyle(caretFill, caretStroke)

        root.measure(
            View.MeasureSpec.makeMeasureSpec(availableW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        lastMeasuredWidth = root.measuredWidth
        lastMeasuredHeight = root.measuredHeight

        if (root.parent !== hostContainer) {
            (root.parent as? ViewGroup)?.removeView(root)
            hostContainer.addView(root)
        }
        root.visibility = View.VISIBLE
        bubbleVisible = true
        attachPreDrawListener()

        if (canLiveBlur) {
            backdropSource?.invalidate()
        }
        repositionBubble(animated = false)

        if (animateOpen) {
            root.animate().cancel()
            root.alpha = 0f
            root.scaleX = 0.92f
            root.scaleY = 0.92f
            root.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(OPEN_ANIM_MS)
                .setInterpolator(DecelerateInterpolator())
                .start()
            root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        } else {
            root.alpha = 1f
            root.scaleX = 1f
            root.scaleY = 1f
        }
    }

    private fun ensureBubbleViews() {
        if (bubbleRoot != null) return
        val density = context.resources.displayMetrics.density
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            elevation = 21f * density
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            visibility = View.GONE
        }
        val card = FrostedBackdropView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                (CAPSULE_HEIGHT_DP * density).roundToInt()
            )
            isClickable = true
            isFocusable = true
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        card.addView(content)

        val caretTop = CaretView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                (CARET_WIDTH_DP * density).roundToInt(),
                (CARET_HEIGHT_DP * density).roundToInt()
            )
            elevation = 21f * density
            setPointingDown(false)
            visibility = View.GONE
        }
        val caretBottom = CaretView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                (CARET_WIDTH_DP * density).roundToInt(),
                (CARET_HEIGHT_DP * density).roundToInt()
            )
            elevation = 21f * density
            setPointingDown(true)
            visibility = View.VISIBLE
        }

        root.addView(caretTop)
        root.addView(card)
        root.addView(caretBottom)

        bubbleRoot = root
        pillCard = card
        pillContent = content
        caretTopView = caretTop
        caretBottomView = caretBottom
        lastPlacedAbove = true
    }

    private fun makeActionLabelView(
        action: BubbleAction,
        textColor: Int,
        density: Float,
        heightPx: Int
    ): TextView {
        val hPad = (14f * density).roundToInt()
        val typedBg = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, typedBg, true)
        return TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                heightPx
            )
            gravity = Gravity.CENTER
            text = action.label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(textColor)
            FontManager.applyTextStyle(this, context, weight = 500)
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(hPad, 0, hPad, 0)
            if (typedBg.resourceId != 0) {
                setBackgroundResource(typedBg.resourceId)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                handleBubbleActionClick(action)
            }
        }
    }

    private fun makeChevronButton(
        isNext: Boolean,
        textColor: Int,
        density: Float,
        heightPx: Int
    ): FrameLayout {
        val w = (38f * density).roundToInt()
        val iconSize = (16f * density).roundToInt()
        val typedBg = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, typedBg, true)
        return FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(w, heightPx)
            if (typedBg.resourceId != 0) {
                setBackgroundResource(typedBg.resourceId)
            }
            isClickable = true
            isFocusable = true
            contentDescription = if (isNext) "More actions" else "Previous actions"
            val iv = ImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
                setImageResource(R.drawable.ic_settings_chevron)
                rotation = if (isNext) 0f else 180f
                setColorFilter(textColor)
            }
            addView(iv)
            setOnClickListener {
                val targetPage = if (isNext) currentPageIndex + 1 else currentPageIndex - 1
                if (targetPage in currentPages.indices) {
                    currentPageIndex = targetPage
                    showOrUpdateBubble(animateOpen = false)
                }
            }
        }
    }

    private fun makeDivider(dividerColor: Int, density: Float): View {
        return View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                (1f * density).roundToInt().coerceAtLeast(1),
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(dividerColor)
        }
    }

    private fun paginateActions(
        actions: List<BubbleAction>,
        maxWidthPx: Int,
        density: Float
    ): List<List<BubbleAction>> {
        if (actions.isEmpty()) return emptyList()
        val probe = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            FontManager.applyTextStyle(this, context, weight = 500)
        }
        val hPadPx = (28f * density).roundToInt() // 14dp * 2
        val divPx = (1f * density).roundToInt().coerceAtLeast(1)
        val chevronSlotPx = (38f * density).roundToInt() + divPx
        val widths = actions.map { action ->
            probe.paint.measureText(action.label).roundToInt() + hPadPx
        }

        val pages = mutableListOf<List<BubbleAction>>()
        var start = 0
        while (start < actions.size) {
            val hasPrev = start > 0
            var budget = maxWidthPx - (if (hasPrev) chevronSlotPx else 0)
            var count = 0
            var used = 0
            while (start + count < actions.size && count < MAX_VISIBLE_ITEMS) {
                val nextW = widths[start + count] + (if (count > 0) divPx else 0)
                val remainingAfterThis = actions.size - (start + count + 1)
                val reserveNext = if (remainingAfterThis > 0) chevronSlotPx else 0
                if (count > 0 && used + nextW + reserveNext > budget) {
                    break
                }
                used += nextW
                count++
            }
            if (count == 0) count = 1
            pages.add(actions.subList(start, start + count))
            start += count
        }
        return pages
    }

    private fun computeMaxBubbleWidthPx(density: Float): Int {
        val hostW = hostContainer.width.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels
        return (hostW - (24f * density).roundToInt()).coerceAtLeast((180f * density).roundToInt())
    }

    private fun repositionBubble(animated: Boolean) {
        val root = bubbleRoot ?: return
        val wv = activeWebView ?: return
        val caretTop = caretTopView ?: return
        val caretBottom = caretBottomView ?: return
        if (hostContainer.width <= 0 || hostContainer.height <= 0) return

        val density = context.resources.displayMetrics.density
        wv.getLocationInWindow(wvLoc)
        hostContainer.getLocationInWindow(hostLoc)
        val offsetX = (wvLoc[0] - hostLoc[0]).toFloat()
        val offsetY = (wvLoc[1] - hostLoc[1]).toFloat()

        val selLeft: Float
        val selTop: Float
        val selRight: Float
        val selBottom: Float
        if (!lastContentRect.isEmpty) {
            selLeft = lastContentRect.left + offsetX
            selTop = lastContentRect.top + offsetY
            selRight = lastContentRect.right + offsetX
            selBottom = lastContentRect.bottom + offsetY
        } else {
            val (tx, ty) = lastTouchWindowPointProvider()
            val fallbackX = (tx - hostLoc[0]).toFloat()
            val fallbackY = (ty - hostLoc[1]).toFloat()
            selLeft = fallbackX - 12f * density
            selRight = fallbackX + 12f * density
            selTop = fallbackY - 12f * density
            selBottom = fallbackY + 12f * density
        }

        val bubbleW = if (lastMeasuredWidth > 0) lastMeasuredWidth else root.width
        val bubbleH = if (lastMeasuredHeight > 0) lastMeasuredHeight else root.height
        if (bubbleW <= 0 || bubbleH <= 0) return

        val hostW = hostContainer.width.toFloat()
        val hostH = hostContainer.height.toFloat()
        val sideMargin = 12f * density
        val gap = SELECTION_GAP_DP * density

        val (safeTopInt, safeBottomInt) = safeVerticalBoundsProvider()
        val minTop = safeTopInt.toFloat().coerceAtLeast(sideMargin)
        val maxBottom = safeBottomInt.toFloat().coerceAtMost(hostH - sideMargin)

        val aboveY = selTop - gap - bubbleH
        val belowY = selBottom + gap
        val placeAbove = aboveY >= minTop || (belowY + bubbleH > maxBottom && (selTop - minTop) >= (maxBottom - selBottom))

        if (placeAbove != lastPlacedAbove) {
            lastPlacedAbove = placeAbove
            caretTop.visibility = if (placeAbove) View.GONE else View.VISIBLE
            caretBottom.visibility = if (placeAbove) View.VISIBLE else View.GONE
        }

        val rawY = if (placeAbove) aboveY else belowY
        val clampedY = if (maxBottom - bubbleH >= minTop) {
            rawY.coerceIn(minTop, maxBottom - bubbleH)
        } else {
            minTop
        }

        val selCenterX = (selLeft + selRight) * 0.5f
        val maxX = (hostW - sideMargin - bubbleW).coerceAtLeast(sideMargin)
        val clampedX = (selCenterX - bubbleW * 0.5f).coerceIn(sideMargin, maxX)

        val caretW = (CARET_WIDTH_DP * density)
        val cornerInset = 22f * density
        val maxCaretX = (bubbleW - cornerInset - caretW).coerceAtLeast(0f)
        val minCaretX = cornerInset.coerceAtMost(maxCaretX)
        val caretX = (selCenterX - clampedX - caretW * 0.5f).coerceIn(minCaretX, maxCaretX)
        caretTop.translationX = caretX
        caretBottom.translationX = caretX

        root.pivotX = (caretX + caretW * 0.5f).coerceIn(0f, bubbleW.toFloat())
        root.pivotY = if (placeAbove) bubbleH.toFloat() else 0f

        if (animated) {
            root.animate()
                .translationX(clampedX)
                .translationY(clampedY)
                .setDuration(75L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        } else {
            root.translationX = clampedX
            root.translationY = clampedY
        }
    }

    private fun handleBubbleActionClick(action: BubbleAction) {
        val mode = activeMode
        val wv = activeWebView
        if (mode == null || wv == null) {
            dismiss(finishMode = true, animated = true)
            return
        }
        when (action.kind) {
            BubbleActionKind.CUT,
            BubbleActionKind.COPY,
            BubbleActionKind.PASTE -> {
                val item = action.menuItem
                if (item != null) {
                    mode.dispatchItemClicked(item)
                }
                dismiss(finishMode = true, animated = true)
            }
            BubbleActionKind.SELECT_ALL -> {
                val item = action.menuItem
                if (item != null) {
                    mode.dispatchItemClicked(item)
                }
                // Keep bubble visible and refresh actions/bounds for the expanded selection.
                wv.postDelayed({
                    if (activeMode === mode && !mode.isFinished) {
                        mode.invalidate()
                        mode.invalidateContentRect()
                    }
                }, 40L)
            }
            BubbleActionKind.SEARCH -> {
                extractSelectedText(wv) { selected ->
                    dismiss(finishMode = true, animated = true)
                    if (selected.isNotBlank()) {
                        onSearchSelectedText(wv, selected)
                    } else {
                        action.menuItem?.let { mode.dispatchItemClicked(it) }
                    }
                }
            }
            BubbleActionKind.TRANSLATE -> {
                extractSelectedText(wv) { selected ->
                    dismiss(finishMode = true, animated = true)
                    onTranslateSelectedText(wv, selected)
                }
            }
            BubbleActionKind.SHARE -> {
                extractSelectedText(wv) { selected ->
                    val shareMenuItem = action.menuItem
                    dismiss(finishMode = true, animated = true)
                    onShareSelectedText(wv, selected, shareMenuItem)
                }
            }
        }
    }

    private fun extractSelectedText(wv: WebView, onResult: (String) -> Unit) {
        try {
            wv.evaluateJavascript(JS_EXTRACT_SELECTED_TEXT) { raw ->
                val text = try {
                    if (raw == null || raw == "null") {
                        ""
                    } else {
                        JSONObject("{\"v\":$raw}").optString("v", "").trim()
                    }
                } catch (_: Throwable) {
                    ""
                }
                onResult(text)
            }
        } catch (_: Throwable) {
            onResult("")
        }
    }

    private fun isRawPointInsideView(view: View, rawX: Float, rawY: Float): Boolean {
        if (!view.isShown || view.width <= 0 || view.height <= 0) return false
        view.getLocationOnScreen(bubbleLoc)
        val x = bubbleLoc[0]
        val y = bubbleLoc[1]
        return rawX >= x && rawX <= x + view.width && rawY >= y && rawY <= y + view.height
    }

    private fun attachPreDrawListener() {
        if (!preDrawAttached && hostContainer.isAttachedToWindow) {
            hostContainer.viewTreeObserver.addOnPreDrawListener(preDrawListener)
            preDrawAttached = true
        }
    }

    private fun detachPreDrawListener() {
        if (preDrawAttached && hostContainer.viewTreeObserver.isAlive) {
            hostContainer.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
        }
        preDrawAttached = false
    }

    @RequiresApi(Build.VERSION_CODES.M)
    private inner class EvoSelectionActionMode(
        private val webView: WebView,
        private val delegate: ActionMode.Callback,
        private val actionMenu: Menu
    ) : ActionMode() {

        var isFinished = false
            private set

        private var titleText: CharSequence? = null
        private var subtitleText: CharSequence? = null
        private var customModeView: View? = null

        override fun setTitle(title: CharSequence?) {
            titleText = title
        }

        override fun setTitle(resId: Int) {
            titleText = context.getString(resId)
        }

        override fun setSubtitle(subtitle: CharSequence?) {
            subtitleText = subtitle
        }

        override fun setSubtitle(resId: Int) {
            subtitleText = context.getString(resId)
        }

        override fun setCustomView(view: View?) {
            customModeView = view
        }

        override fun invalidate() {
            if (isFinished) return
            try {
                delegate.onPrepareActionMode(this, actionMenu)
                val updated = buildBubbleActions(actionMenu)
                if (updated.isEmpty()) {
                    dismiss(finishMode = true, animated = false)
                    return
                }
                if (activeMode === this) {
                    currentActions = updated
                    showOrUpdateBubble(animateOpen = false)
                }
            } catch (_: Throwable) {
                dismiss(finishMode = true, animated = false)
            }
        }

        override fun invalidateContentRect() {
            if (isFinished || activeMode !== this) return
            val rect = Rect()
            queryContentRect(rect)
            if (!rect.isEmpty) {
                hadContentRectChangeSinceDown = true
                lastContentRect.set(rect)
                if (bubbleVisible) {
                    repositionBubble(animated = false)
                }
            }
        }

        override fun hide(duration: Long) {
            // Keep tracking selection handles smoothly while dragged; scroll & tap-outside dismiss explicitly.
        }

        fun queryContentRect(outRect: Rect) {
            try {
                (delegate as? ActionMode.Callback2)?.onGetContentRect(this, webView, outRect)
            } catch (_: Throwable) {
                outRect.setEmpty()
            }
        }

        fun dispatchItemClicked(item: MenuItem): Boolean {
            if (isFinished) return false
            return try {
                delegate.onActionItemClicked(this, item)
            } catch (_: Throwable) {
                false
            }
        }

        override fun finish() {
            if (isFinished) return
            isFinished = true
            if (activeMode === this) {
                activeMode = null
                activeWebView = null
                dismiss(finishMode = false, animated = true)
            }
            try {
                delegate.onDestroyActionMode(this)
            } catch (_: Throwable) {
            }
        }

        override fun getMenu(): Menu = actionMenu
        override fun getTitle(): CharSequence? = titleText
        override fun getSubtitle(): CharSequence? = subtitleText
        override fun getCustomView(): View? = customModeView
        override fun getMenuInflater(): MenuInflater = MenuInflater(context)
    }

    private class CaretView(context: Context) : View(context) {
        private var pointingDown = true
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.85f * context.resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fillPath = Path()
        private val strokePath = Path()

        fun setPointingDown(down: Boolean) {
            if (pointingDown != down) {
                pointingDown = down
                invalidate()
            }
        }

        fun updateStyle(fillColor: Int, strokeColor: Int) {
            fillPaint.color = fillColor
            strokePaint.color = strokeColor
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            fillPath.reset()
            strokePath.reset()
            if (pointingDown) {
                fillPath.moveTo(0f, 0f)
                fillPath.lineTo(w, 0f)
                fillPath.lineTo(w * 0.5f, h)
                fillPath.close()

                strokePath.moveTo(0f, 0f)
                strokePath.lineTo(w * 0.5f, h)
                strokePath.lineTo(w, 0f)
            } else {
                fillPath.moveTo(0f, h)
                fillPath.lineTo(w * 0.5f, 0f)
                fillPath.lineTo(w, h)
                fillPath.close()

                strokePath.moveTo(0f, h)
                strokePath.lineTo(w * 0.5f, 0f)
                strokePath.lineTo(w, h)
            }
            canvas.drawPath(fillPath, fillPaint)
            if (strokePaint.color != Color.TRANSPARENT) {
                canvas.drawPath(strokePath, strokePaint)
            }
        }
    }
}
