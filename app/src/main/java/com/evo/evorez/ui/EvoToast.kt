package com.evo.evorez.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import com.evo.evorez.PrefsManager
import com.evo.evorez.R
import eightbitlab.com.blurview.BlurTarget
import eightbitlab.com.blurview.BlurView
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.hypot

/**
 * In-app Liquid Glass toast (25% optical tint / 75% transparency + live backdrop blur & AGSL
 * refraction on supported hosts), falling back cleanly to system [Toast] when the app is
 * backgrounded or no foreground Activity is available.
 */
object EvoToast {

    interface Host {
        fun toastContainerView(): ViewGroup
        fun toastBackdropSource(): BackdropSourceLayout?
        fun toastIsDark(): Boolean
        fun toastIsIncognito(): Boolean
        fun toastCanLiveBlur(): Boolean
        fun toastBottomMarginPx(): Int
    }

    private const val SHORT_DURATION_MS = 2200L
    private const val LONG_DURATION_MS = 3500L
    private const val TAG_EVO_TOAST_ROOT = "evo_liquid_glass_toast_root"
    private const val TAG_EVO_TOAST_HOST = "evo_liquid_glass_toast_host"
    private const val LIGHT_OUTER_GLOW_DP = 14f

    private class ToastGlowHost(
        context: Context,
        private val density: Float
    ) : FrameLayout(context) {
        var lightOuterGlowEnabled = false
        private val glowRadiusPx = LIGHT_OUTER_GLOW_DP * density

        init {
            tag = TAG_EVO_TOAST_HOST
            clipChildren = false
            clipToPadding = false
            setWillNotDraw(false)
            isClickable = false
            isFocusable = false
        }

        override fun dispatchDraw(canvas: Canvas) {
            if (lightOuterGlowEnabled && childCount > 0) {
                val pill = getChildAt(0)
                if (pill.visibility == View.VISIBLE && pill.width > 0 && pill.height > 0 && pill.alpha > 0.02f) {
                    val cx = pill.left + pill.translationX + pill.width * 0.5f
                    val cy = pill.top + pill.translationY + pill.height * 0.5f
                    val halfW = pill.width * 0.5f * pill.scaleX
                    val halfH = pill.height * 0.5f * pill.scaleY
                    val cornerPx = minOf(halfW, halfH)
                    EvoGlassHelper.drawRoundedWhiteOuterGlow(
                        canvas = canvas,
                        left = cx - halfW,
                        top = cy - halfH,
                        right = cx + halfW,
                        bottom = cy + halfH,
                        topCornerPx = cornerPx,
                        bottomCornerPx = cornerPx,
                        radiusPx = glowRadiusPx,
                        maxAlpha = (155 * pill.alpha).toInt().coerceIn(0, 255)
                    )
                }
            }
            super.dispatchDraw(canvas)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeActivityRef: WeakReference<Activity>? = null
    private var currentDismissRunnable: Runnable? = null
    private var lifecycleRegistered = false

    fun registerLifecycle(app: Application) {
        if (lifecycleRegistered) return
        lifecycleRegistered = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) {
                activeActivityRef = WeakReference(activity)
            }
            override fun onActivityPaused(activity: Activity) {
                if (activeActivityRef?.get() === activity) {
                    dismissImmediate(activity)
                    activeActivityRef = null
                }
            }
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) {
                if (activeActivityRef?.get() === activity) {
                    activeActivityRef = null
                }
                dismissImmediate(activity)
            }
        })
    }

    @JvmStatic
    fun show(context: Context, @StringRes resId: Int, duration: Int = Toast.LENGTH_SHORT) {
        show(context, context.getString(resId), duration)
    }

    @JvmStatic
    fun show(context: Context, message: CharSequence?, duration: Int = Toast.LENGTH_SHORT) {
        val text = message?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            val appCtx = context.applicationContext ?: context
            mainHandler.post { showOnMain(appCtx, text, duration) }
        } else {
            showOnMain(context, text, duration)
        }
    }

    private fun showOnMain(context: Context, text: String, duration: Int) {
        val targetActivity = resolveForegroundActivity(context)
        if (targetActivity == null || targetActivity.isFinishing || targetActivity.isDestroyed) {
            Toast.makeText(context.applicationContext ?: context, text, duration).show()
            return
        }

        val durationMs = if (duration == Toast.LENGTH_LONG) LONG_DURATION_MS else SHORT_DURATION_MS
        if (targetActivity is Host) {
            showOnBrowserHost(targetActivity, text, durationMs)
        } else {
            showOnGenericActivity(targetActivity, text, durationMs)
        }
    }

    private fun resolveForegroundActivity(context: Context): Activity? {
        var cur: Context? = context
        while (cur is ContextWrapper) {
            if (cur is Activity) {
                return if (!cur.isFinishing && !cur.isDestroyed) cur else null
            }
            cur = cur.baseContext
        }
        return activeActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
    }

    private fun showOnBrowserHost(host: Host, text: String, durationMs: Long) {
        val activity = host as Activity
        val container = host.toastContainerView()
        val density = activity.resources.displayMetrics.density
        val prefs = PrefsManager(activity)
        val isDark = host.toastIsDark()
        val isIncognito = host.toastIsIncognito()
        val palette = EvoThemeTokens.glassSurface(activity, prefs, isDark, isIncognito)
        val wantsBlur = EvoThemeTokens.isLiquidGlass(prefs)
        val canLiveBlur = wantsBlur && host.toastCanLiveBlur() && palette.blurAllowed && host.toastBackdropSource() != null
        val useOpaqueGlow = !canLiveBlur && prefs.opaqueRimGlowEnabled

        var hostView = container.findViewWithTag<View>(TAG_EVO_TOAST_HOST) as? ToastGlowHost
        var pill = hostView?.findViewWithTag<View>(TAG_EVO_TOAST_ROOT) as? FrostedBackdropView
        val glowPad = (LIGHT_OUTER_GLOW_DP * density).toInt()
        if (hostView == null || pill == null) {
            container.findViewWithTag<View>(TAG_EVO_TOAST_ROOT)?.let { stale ->
                (stale.parent as? ViewGroup)?.removeView(stale)
            }
            pill = FrostedBackdropView(activity).apply {
                tag = TAG_EVO_TOAST_ROOT
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                visibility = View.GONE

                val tv = TextView(activity).apply {
                    id = R.id.evo_toast_text
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                    textSize = 13f
                    includeFontPadding = false
                    val hPad = (18 * density).toInt()
                    val vPad = (10 * density).toInt()
                    setPadding(hPad, vPad, hPad, vPad)
                    maxWidth = (300 * density).toInt()
                }
                addView(
                    tv,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                )
            }
            hostView = ToastGlowHost(activity, density).apply {
                setPadding(glowPad, glowPad, glowPad, glowPad)
                addView(
                    pill,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                )
            }
            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                marginStart = ((20 * density).toInt() - glowPad).coerceAtLeast(0)
                marginEnd = ((20 * density).toInt() - glowPad).coerceAtLeast(0)
                bottomMargin = (host.toastBottomMarginPx() - glowPad).coerceAtLeast(0)
            }
            container.addView(hostView, lp)
        } else {
            (hostView.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                val desiredBottom = (host.toastBottomMarginPx() - glowPad).coerceAtLeast(0)
                if (lp.bottomMargin != desiredBottom) {
                    lp.bottomMargin = desiredBottom
                    hostView.layoutParams = lp
                }
            }
        }
        hostView.lightOuterGlowEnabled = !isDark && prefs.opaqueRimGlowEnabled
        hostView.elevation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) 28f * density else 0f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            hostView.outlineAmbientShadowColor = Color.TRANSPARENT
            hostView.outlineSpotShadowColor = Color.TRANSPARENT
        }

        val fallbackFill = if (!wantsBlur) {
            when {
                isIncognito && !isDark -> Color.parseColor("#ECEAF6")
                isIncognito -> Color.parseColor("#1C162E")
                isDark -> Color.parseColor("#1C1C1E")
                else -> Color.parseColor("#FFFFFF")
            }
        } else {
            Color.argb(
                EvoThemeTokens.FALLBACK_SCRIM_ALPHA,
                Color.red(palette.scrimColor),
                Color.green(palette.scrimColor),
                Color.blue(palette.scrimColor)
            )
        }
        val opaqueSpec = if (useOpaqueGlow) EvoGlassHelper.opaqueInnerGlowSpec(isDark, isIncognito) else null
        val windowClear = when {
            !wantsBlur -> fallbackFill
            isIncognito && !isDark -> Color.parseColor("#E8E8EE")
            isIncognito -> Color.parseColor("#121118")
            isDark -> Color.BLACK
            else -> Color.parseColor("#F2F2F7")
        }

        // 25% optical tint (LIVE_GLASS_TINT_ALPHA = 64 -> 75% transparency) + live AGSL blur & refraction
        pill.configureSurface(
            source = if (canLiveBlur) host.toastBackdropSource() else null,
            blurMode = canLiveBlur,
            blurRadiusDp = 10f,
            saturationBoost = 1.65f,
            tintOverlayColor = if (canLiveBlur) palette.liveTintColor else Color.TRANSPARENT,
            fallbackFillColor = fallbackFill,
            windowClearColor = windowClear,
            borderColor = opaqueSpec?.rimMidColor ?: palette.rimColor,
            borderWidthDp = if (useOpaqueGlow) 0.9f else 0.85f,
            borderMode = FrostedBackdropView.BorderMode.ALL,
            topCornerDp = 999f,
            bottomCornerDp = 999f,
            liquidGlassEnabled = canLiveBlur,
            refractionBezelDp = 12f,
            refractionStrengthDp = 11.5f,
            dispersionDp = 1.65f,
            isDarkTheme = isDark,
            isSheetGlass = false,
            specularTopColor = opaqueSpec?.rimTopColor ?: palette.specularTopColor,
            specularBottomColor = opaqueSpec?.rimBotColor ?: palette.specularBottomColor,
            innerDepthRimColor = palette.innerDepthRimColor,
            opaqueInnerGlowEnabled = useOpaqueGlow,
            opaqueInnerGlowRingColor = opaqueSpec?.ringColor ?: Color.TRANSPARENT,
            opaqueInnerGlowTopColor = opaqueSpec?.topGlowColor ?: Color.TRANSPARENT,
            opaqueInnerGlowBottomColor = opaqueSpec?.bottomGlowColor ?: Color.TRANSPARENT
        )
        EvoGlassHelper.applySoftShadow(pill, if (isDark) 8f else 0f, isDark = isDark)
        if (isDark) {
            pill.elevation = 28f * density
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            pill.elevation = 0f
        }

        val tv = pill.findViewById<TextView>(R.id.evo_toast_text)
        tv?.let { label ->
            label.text = text
            label.setTextColor(palette.primaryTextColor)
            FontManager.applyTextStyle(label, activity, weight = 500)
            if (isDark) {
                label.setShadowLayer(2f * density, 0f, 0.7f * density, Color.argb(135, 0, 0, 0))
            } else {
                label.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            }
        }

        animateAndScheduleDismiss(pill, density, durationMs)
    }

    private fun showOnGenericActivity(activity: Activity, text: String, durationMs: Long) {
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: run {
            Toast.makeText(activity.applicationContext, text, Toast.LENGTH_SHORT).show()
            return
        }
        val density = activity.resources.displayMetrics.density
        val prefs = PrefsManager(activity)
        val isDark = when (prefs.themeMode) {
            PrefsManager.ThemeMode.DARK -> true
            PrefsManager.ThemeMode.LIGHT -> false
            PrefsManager.ThemeMode.SYSTEM ->
                (activity.resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        val palette = EvoThemeTokens.glassSurface(activity, prefs, isDark, isIncognito = false)
        val wantsBlur = EvoThemeTokens.isLiquidGlass(prefs)
        val blurTarget = findFirstBlurTarget(contentRoot)
        val canLiveBlur = wantsBlur && blurTarget != null && EvoGlassHelper.isBlurAllowed(activity, prefs)

        val glowPad = (LIGHT_OUTER_GLOW_DP * density).toInt()
        var hostView = contentRoot.findViewWithTag<View>(TAG_EVO_TOAST_HOST) as? ToastGlowHost
        var pill = hostView?.findViewWithTag<View>(TAG_EVO_TOAST_ROOT)
        if (hostView == null || pill == null) {
            contentRoot.findViewWithTag<View>(TAG_EVO_TOAST_ROOT)?.let { stale ->
                (stale.parent as? ViewGroup)?.removeView(stale)
            }
            val tv = TextView(activity).apply {
                id = R.id.evo_toast_text
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                textSize = 13f
                includeFontPadding = false
                val hPad = (18 * density).toInt()
                val vPad = (10 * density).toInt()
                setPadding(hPad, vPad, hPad, vPad)
                maxWidth = (300 * density).toInt()
            }

            pill = if (blurTarget != null) {
                BlurView(activity).apply {
                    tag = TAG_EVO_TOAST_ROOT
                    isClickable = false
                    isFocusable = false
                    visibility = View.GONE
                    addView(
                        tv,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER
                        )
                    )
                }
            } else {
                FrameLayout(activity).apply {
                    tag = TAG_EVO_TOAST_ROOT
                    isClickable = false
                    isFocusable = false
                    visibility = View.GONE
                    addView(
                        tv,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER
                        )
                    )
                }
            }

            hostView = ToastGlowHost(activity, density).apply {
                setPadding(glowPad, glowPad, glowPad, glowPad)
                addView(
                    pill,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                )
            }
            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                marginStart = ((20 * density).toInt() - glowPad).coerceAtLeast(0)
                marginEnd = ((20 * density).toInt() - glowPad).coerceAtLeast(0)
                bottomMargin = ((76 * density).toInt() - glowPad).coerceAtLeast(0)
            }
            contentRoot.addView(hostView, lp)
        }
        hostView.lightOuterGlowEnabled = !isDark && prefs.opaqueRimGlowEnabled
        hostView.elevation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) 24f * density else 0f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            hostView.outlineAmbientShadowColor = Color.TRANSPARENT
            hostView.outlineSpotShadowColor = Color.TRANSPARENT
        }

        val pillOutline = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (view.width > 0 && view.height > 0) {
                    val r = minOf(view.width, view.height) * 0.5f
                    outline.setRoundRect(0, 0, view.width, view.height, r)
                }
            }
        }
        if (pill is BlurView && blurTarget != null) {
            if (canLiveBlur) {
                try {
                    val alreadySetup = pill.getTag(R.id.tag_blur_initialized) == true
                    if (!alreadySetup) {
                        val facade = pill.setupWith(blurTarget, 2f, false)
                            .setBlurRadius(25f * EvoThemeTokens.blurFrostScale(PrefsManager(pill.context).evoBlurTransparency))
                            .setBlurAutoUpdate(true)
                        activity.window.decorView.background?.let { facade.setFrameClearDrawable(it) }
                        pill.setTag(R.id.tag_blur_initialized, true)
                    }
                    pill.setBlurEnabled(true)
                    pill.setBlurAutoUpdate(true)
                    pill.setBlurRadius(25f * EvoThemeTokens.blurFrostScale(PrefsManager(pill.context).evoBlurTransparency))
                    pill.setOverlayColor(palette.liveTintColor) // 25% tint / 75% optical transparency
                    pill.background = EvoThemeTokens.makeOpticalRimOverlayDrawable(palette, density, 999f)
                } catch (_: Throwable) {
                    // M27: toast pill blur must never crash — fall back to the static glass pill.
                    try {
                        pill.setBlurEnabled(false)
                    } catch (_: Throwable) {
                        // ignore
                    }
                    pill.setTag(R.id.tag_blur_initialized, false)
                    pill.setOverlayColor(Color.TRANSPARENT)
                    pill.background = EvoThemeTokens.makeGlassDrawable(palette, density, 999f)
                }
            } else {
                if (pill.getTag(R.id.tag_blur_initialized) == true) {
                    pill.setBlurAutoUpdate(false)
                }
                pill.setBlurEnabled(false)
                pill.setOverlayColor(Color.TRANSPARENT)
                pill.background = EvoThemeTokens.makeGlassDrawable(palette, density, 999f)
            }
            pill.outlineProvider = pillOutline
            pill.clipToOutline = true
        } else {
            val translucentFill = ColorUtils.setAlphaComponent(palette.scrimColor, 196)
            pill.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f * density
                setColor(translucentFill)
                setStroke(
                    (1f * density).toInt().coerceAtLeast(1),
                    if (isDark && palette.specularTopColor != Color.TRANSPARENT) {
                        palette.specularTopColor
                    } else {
                        palette.rimColor
                    }
                )
            }
            pill.outlineProvider = pillOutline
            pill.clipToOutline = true
        }

        EvoGlassHelper.applySoftShadow(pill, if (isDark) 8f else 0f, isDark = isDark)
        if (isDark) {
            pill.elevation = 24f * density
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            pill.elevation = 0f
        }

        pill.findViewById<TextView>(R.id.evo_toast_text)?.let { label ->
            label.text = text
            label.setTextColor(palette.primaryTextColor)
            FontManager.applyTextStyle(label, activity, weight = 500)
            if (isDark) {
                label.setShadowLayer(2f * density, 0f, 0.7f * density, Color.argb(135, 0, 0, 0))
            } else {
                label.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            }
        }

        animateAndScheduleDismiss(pill, density, durationMs)
    }

    private fun attachSwipeToDismiss(pill: View, density: Float) {
        if (pill.getTag(R.id.tag_toast_swipe_attached) == true) return
        pill.setTag(R.id.tag_toast_swipe_attached, true)
        val touchSlop = ViewConfiguration.get(pill.context).scaledTouchSlop.toFloat()

        pill.setOnTouchListener(object : View.OnTouchListener {
            private var downRawX = 0f
            private var downRawY = 0f
            private var dragging = false
            private var axis = 0 // 1 = horizontal, 2 = down
            private var velocityTracker: VelocityTracker? = null

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                if (v.visibility != View.VISIBLE) return false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        currentDismissRunnable?.let { mainHandler.removeCallbacks(it) }
                        v.animate().cancel()
                        downRawX = event.rawX
                        downRawY = event.rawY
                        dragging = false
                        axis = 0
                        velocityTracker?.recycle()
                        velocityTracker = VelocityTracker.obtain()?.apply { addMovement(event) }
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        velocityTracker?.addMovement(event)
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (!dragging && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                            if (abs(dx) >= abs(dy)) {
                                axis = 1
                                dragging = true
                                v.parent?.requestDisallowInterceptTouchEvent(true)
                            } else if (dy > 0f) {
                                axis = 2
                                dragging = true
                                v.parent?.requestDisallowInterceptTouchEvent(true)
                            }
                        }
                        if (dragging) {
                            if (axis == 1) {
                                v.translationX = dx
                                val range = (v.width.takeIf { it > 0 }?.toFloat() ?: (200f * density)) * 0.9f
                                v.alpha = (1f - (abs(dx) / range)).coerceIn(0.15f, 1f)
                            } else if (axis == 2) {
                                val clampedY = dy.coerceAtLeast(-12f * density)
                                v.translationY = clampedY
                                v.alpha = (1f - (clampedY.coerceAtLeast(0f) / (96f * density))).coerceIn(0.15f, 1f)
                            }
                            (v.parent as? View)?.invalidate()
                        }
                        return true
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                        val vt = velocityTracker
                        vt?.addMovement(event)
                        vt?.computeCurrentVelocity(1000)
                        val vx = vt?.xVelocity ?: 0f
                        val vy = vt?.yVelocity ?: 0f
                        vt?.recycle()
                        velocityTracker = null

                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        val isCancel = event.actionMasked == MotionEvent.ACTION_CANCEL

                        val dismissHorizontal = !isCancel && axis == 1 && (
                            abs(dx) > maxOf(48f * density, v.width * 0.35f) ||
                                (abs(vx) > 480f * density && abs(dx) > 16f * density)
                            )
                        val dismissDown = !isCancel && axis == 2 && (
                            dy > 32f * density ||
                                (vy > 420f * density && dy > 12f * density)
                            )

                        if (dismissHorizontal || dismissDown) {
                            currentDismissRunnable = null
                            if (v is BlurView && v.getTag(R.id.tag_blur_initialized) == true) {
                                v.setBlurAutoUpdate(false)
                            } else if (v is FrostedBackdropView) {
                                v.setBlurAutoUpdate(false)
                            }
                            val anim = v.animate()
                                .alpha(0f)
                                .setDuration(150L)
                                .setInterpolator(DecelerateInterpolator())
                                .setUpdateListener { (v.parent as? View)?.invalidate() }
                            if (dismissHorizontal) {
                                val sign = if (dx != 0f) (if (dx > 0f) 1f else -1f) else (if (vx >= 0f) 1f else -1f)
                                anim.translationX(sign * (v.width + 80f * density))
                            } else {
                                anim.translationY(84f * density)
                            }
                            anim.withEndAction {
                                anim.setUpdateListener(null)
                                v.visibility = View.GONE
                                v.alpha = 1f
                                v.translationX = 0f
                                v.translationY = 0f
                                v.scaleX = 1f
                                v.scaleY = 1f
                                if (v is BlurView && v.getTag(R.id.tag_blur_initialized) == true) {
                                    v.setBlurEnabled(false)
                                }
                                (v.parent as? View)?.let { host ->
                                    host.visibility = View.GONE
                                    host.invalidate()
                                }
                            }.start()
                        } else {
                            val snapAnim = v.animate()
                                .translationX(0f)
                                .translationY(0f)
                                .alpha(1f)
                                .setDuration(160L)
                                .setInterpolator(DecelerateInterpolator())
                            snapAnim.setUpdateListener { (v.parent as? View)?.invalidate() }
                            snapAnim.withEndAction { snapAnim.setUpdateListener(null) }.start()
                            currentDismissRunnable?.let { mainHandler.postDelayed(it, SHORT_DURATION_MS) }
                        }
                        return true
                    }
                }
                return false
            }
        })
    }

    private fun findFirstBlurTarget(root: View): BlurTarget? {
        if (root is BlurTarget) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findFirstBlurTarget(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun animateAndScheduleDismiss(pill: View, density: Float, durationMs: Long) {
        attachSwipeToDismiss(pill, density)
        currentDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        pill.animate().setUpdateListener(null).cancel()
        (pill.parent as? View)?.let { host ->
            host.visibility = View.VISIBLE
            host.bringToFront()
        }
        val wasVisible = pill.visibility == View.VISIBLE && pill.alpha > 0.1f
        if (!wasVisible) {
            pill.alpha = 0f
            pill.translationX = 0f
            pill.translationY = 14f * density
            pill.scaleX = 0.96f
            pill.scaleY = 0.96f
            pill.visibility = View.VISIBLE
        }
        pill.bringToFront()
        val enterAnim = pill.animate()
            .alpha(1f)
            .translationX(0f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(if (wasVisible) 110L else 190L)
            .setInterpolator(DecelerateInterpolator())
        enterAnim.setUpdateListener { (pill.parent as? View)?.invalidate() }
        enterAnim.withEndAction {
            enterAnim.setUpdateListener(null)
            (pill.parent as? View)?.invalidate()
        }.start()

        val dismissRunnable = Runnable {
            if (!pill.isAttachedToWindow) return@Runnable
            if (pill is BlurView && pill.getTag(R.id.tag_blur_initialized) == true) {
                pill.setBlurAutoUpdate(false)
            } else if (pill is FrostedBackdropView) {
                pill.setBlurAutoUpdate(false)
            }
            val exitAnim = pill.animate()
                .alpha(0f)
                .translationY(10f * density)
                .scaleX(0.97f)
                .scaleY(0.97f)
                .setDuration(170L)
                .setInterpolator(DecelerateInterpolator())
            exitAnim.setUpdateListener { (pill.parent as? View)?.invalidate() }
            exitAnim.withEndAction {
                exitAnim.setUpdateListener(null)
                pill.visibility = View.GONE
                pill.alpha = 1f
                pill.translationX = 0f
                pill.translationY = 0f
                pill.scaleX = 1f
                pill.scaleY = 1f
                if (pill is BlurView && pill.getTag(R.id.tag_blur_initialized) == true) {
                    pill.setBlurEnabled(false)
                }
                (pill.parent as? View)?.let { host ->
                    host.visibility = View.GONE
                    host.invalidate()
                }
            }.start()
        }
        if (pill is FrostedBackdropView) {
            pill.setBlurAutoUpdate(true)
        }
        currentDismissRunnable = dismissRunnable
        mainHandler.postDelayed(dismissRunnable, durationMs)
    }

    private fun dismissImmediate(activity: Activity) {
        currentDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        currentDismissRunnable = null
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val pill = contentRoot.findViewWithTag<View>(TAG_EVO_TOAST_ROOT) ?: return
        pill.animate().setUpdateListener(null).cancel()
        if (pill is BlurView && pill.getTag(R.id.tag_blur_initialized) == true) {
            pill.setBlurAutoUpdate(false)
            pill.setBlurEnabled(false)
        } else if (pill is FrostedBackdropView) {
            pill.setBlurAutoUpdate(false)
        }
        pill.translationX = 0f
        pill.translationY = 0f
        pill.scaleX = 1f
        pill.scaleY = 1f
        pill.alpha = 1f
        pill.visibility = View.GONE
        (pill.parent as? View)?.let { host ->
            if (host.tag == TAG_EVO_TOAST_HOST) {
                host.visibility = View.GONE
            }
            host.invalidate()
        }
    }
}
