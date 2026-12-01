package com.evo.evorez.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.evo.evorez.PrefsManager
import kotlin.math.roundToInt

/**
 * Minimal edge "DockHandle" pill representing a collapsed TabBar group at any screen edge.
 *
 * - Horizontal variant (TOP / BOTTOM): 32dp x 4dp visual pill inside a 48dp x 24dp touch target.
 * - Vertical variant (LEFT / RIGHT): 4dp x 32dp visual pill inside a 24dp x 48dp touch target.
 * - Resting opacity: ~35% (0.35f) neutral monochrome pill with subtle hairline stroke; brightens
 *   briefly to 0.85f on press so it stays non-intrusive yet responsive.
 */
class TabBarDockHandleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val pillView = View(context)
    private var currentEdge: PrefsManager.TabBarPlacement = PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL
    private var lastDark: Boolean = false

    companion object {
        private const val RESTING_ALPHA = 0.90f
        private const val PRESSED_ALPHA = 1.0f
        private const val PILL_LONG_DP = 44f
        private const val PILL_SHORT_DP = 6f
        private const val TOUCH_LONG_DP = 56f
        private const val TOUCH_SHORT_DP = 28f
    }

    init {
        isClickable = true
        isFocusable = true
        clipChildren = false
        clipToPadding = false
        alpha = RESTING_ALPHA
        contentDescription = "Restore group tab bar"
        addView(pillView)
        applyOrientationGeometry(currentEdge)
        applyPillTheme(isDark = false)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animate().alpha(PRESSED_ALPHA).setDuration(90L).start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                animate().alpha(RESTING_ALPHA).setDuration(140L).start()
            }
        }
        return super.onTouchEvent(event)
    }

    fun updateStyle(isDark: Boolean, edge: PrefsManager.TabBarPlacement) {
        val edgeChanged = currentEdge != edge
        val themeChanged = lastDark != isDark
        currentEdge = edge
        lastDark = isDark
        if (edgeChanged) {
            applyOrientationGeometry(edge)
        }
        if (themeChanged || edgeChanged) {
            applyPillTheme(isDark)
        }
    }

    fun updateEdgePosition(
        edge: PrefsManager.TabBarPlacement,
        isDark: Boolean,
        topMarginPx: Int,
        bottomMarginPx: Int,
        leftMarginPx: Int,
        rightMarginPx: Int
    ) {
        updateStyle(isDark = isDark, edge = edge)
        val lp = (layoutParams as? LayoutParams) ?: LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val density = resources.displayMetrics.density
        val touchLong = (TOUCH_LONG_DP * density).roundToInt()
        val touchShort = (TOUCH_SHORT_DP * density).roundToInt()

        val desiredW: Int
        val desiredH: Int
        val desiredGravity: Int
        val mStart: Int
        val mTop: Int
        val mEnd: Int
        val mBottom: Int

        when (edge) {
            PrefsManager.TabBarPlacement.TOP_HORIZONTAL -> {
                desiredW = touchLong
                desiredH = touchShort
                desiredGravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                mStart = 0
                mTop = topMarginPx
                mEnd = 0
                mBottom = 0
            }
            PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL -> {
                desiredW = touchLong
                desiredH = touchShort
                desiredGravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                mStart = 0
                mTop = 0
                mEnd = 0
                mBottom = bottomMarginPx
            }
            PrefsManager.TabBarPlacement.LEFT_VERTICAL -> {
                desiredW = touchShort
                desiredH = touchLong
                desiredGravity = Gravity.START or Gravity.CENTER_VERTICAL
                mStart = leftMarginPx
                mTop = 0
                mEnd = 0
                mBottom = 0
            }
            PrefsManager.TabBarPlacement.RIGHT_VERTICAL -> {
                desiredW = touchShort
                desiredH = touchLong
                desiredGravity = Gravity.END or Gravity.CENTER_VERTICAL
                mStart = 0
                mTop = 0
                mEnd = rightMarginPx
                mBottom = 0
            }
        }

        if (lp.width != desiredW ||
            lp.height != desiredH ||
            lp.gravity != desiredGravity ||
            lp.marginStart != mStart ||
            lp.topMargin != mTop ||
            lp.marginEnd != mEnd ||
            lp.bottomMargin != mBottom
        ) {
            lp.width = desiredW
            lp.height = desiredH
            lp.gravity = desiredGravity
            lp.marginStart = mStart
            lp.topMargin = mTop
            lp.marginEnd = mEnd
            lp.bottomMargin = mBottom
            layoutParams = lp
        }
    }

    fun showAnimated(edge: PrefsManager.TabBarPlacement) {
        animate().cancel()
        val density = resources.displayMetrics.density
        val slidePx = 10f * density
        if (visibility != VISIBLE) {
            visibility = VISIBLE
            alpha = 0f
            scaleX = 0.85f
            scaleY = 0.85f
            when (edge) {
                PrefsManager.TabBarPlacement.TOP_HORIZONTAL -> {
                    translationX = 0f
                    translationY = -slidePx
                }
                PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL -> {
                    translationX = 0f
                    translationY = slidePx
                }
                PrefsManager.TabBarPlacement.LEFT_VERTICAL -> {
                    translationX = -slidePx
                    translationY = 0f
                }
                PrefsManager.TabBarPlacement.RIGHT_VERTICAL -> {
                    translationX = slidePx
                    translationY = 0f
                }
            }
        }
        animate()
            .alpha(RESTING_ALPHA)
            .scaleX(1f)
            .scaleY(1f)
            .translationX(0f)
            .translationY(0f)
            .setDuration(TabBarDockController.DOCK_ANIMATION_DURATION_MS)
            .setInterpolator(TabBarDockController.DOCK_EASING)
            .withEndAction(null)
            .start()
    }

    fun hideAnimated() {
        if (visibility != VISIBLE) return
        animate().cancel()
        animate()
            .alpha(0f)
            .scaleX(0.8f)
            .scaleY(0.8f)
            .setDuration(180L)
            .setInterpolator(TabBarDockController.DOCK_EASING)
            .withEndAction {
                visibility = GONE
                alpha = RESTING_ALPHA
                scaleX = 1f
                scaleY = 1f
            }
            .start()
    }

    private fun applyOrientationGeometry(edge: PrefsManager.TabBarPlacement) {
        val density = resources.displayMetrics.density
        val longPx = (PILL_LONG_DP * density).roundToInt()
        val shortPx = (PILL_SHORT_DP * density).roundToInt()
        val isVertical = edge == PrefsManager.TabBarPlacement.LEFT_VERTICAL ||
            edge == PrefsManager.TabBarPlacement.RIGHT_VERTICAL
        val edgeGravity = when (edge) {
            PrefsManager.TabBarPlacement.TOP_HORIZONTAL -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
            PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            PrefsManager.TabBarPlacement.LEFT_VERTICAL -> Gravity.START or Gravity.CENTER_VERTICAL
            PrefsManager.TabBarPlacement.RIGHT_VERTICAL -> Gravity.END or Gravity.CENTER_VERTICAL
        }
        val edgeInset = (4f * density).roundToInt()
        pillView.layoutParams = LayoutParams(
            if (isVertical) shortPx else longPx,
            if (isVertical) longPx else shortPx,
            edgeGravity
        ).apply {
            when (edge) {
                PrefsManager.TabBarPlacement.TOP_HORIZONTAL -> topMargin = edgeInset
                PrefsManager.TabBarPlacement.BOTTOM_HORIZONTAL -> bottomMargin = edgeInset
                PrefsManager.TabBarPlacement.LEFT_VERTICAL -> marginStart = edgeInset
                PrefsManager.TabBarPlacement.RIGHT_VERTICAL -> marginEnd = edgeInset
            }
        }
    }

    private fun applyPillTheme(isDark: Boolean) {
        val density = resources.displayMetrics.density
        val fill = if (isDark) Color.parseColor("#F2F2F7") else Color.parseColor("#242429")
        val stroke = if (isDark) Color.parseColor("#AA000000") else Color.parseColor("#EEFFFFFF")
        pillView.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(fill)
            setStroke((1.35f * density).roundToInt().coerceAtLeast(1), stroke)
        }
        EvoGlassHelper.applySoftShadow(pillView, if (isDark) 4f else 0f, isDark = isDark)
    }
}
