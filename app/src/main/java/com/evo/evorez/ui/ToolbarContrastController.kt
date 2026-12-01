package com.evo.evorez.ui

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.webkit.WebView
import android.widget.ImageView
import android.widget.TextView
import java.util.concurrent.ConcurrentHashMap

/**
 * Dynamic backdrop contrast engine for translucent glass toolbars.
 * When browsing dark/black websites (e.g., arena.in) in Light Mode, evaluates page luminance
 * via 0.2126*R + 0.7152*G + 0.0722*B and smoothly transitions toolbar text/icon contrast.
 */
class ToolbarContrastController(
    private val primaryTextViews: List<TextView>,
    private val tintableIcons: List<ImageView>,
    private val neutralSearchIcons: List<ImageView>,
    private val domainShadowViews: List<TextView>,
    private val isSearchGlyphActive: () -> Boolean,
    private val accentDomainViews: Set<TextView> = emptySet(),
    private val useAccentForDomain: () -> Boolean = { false }
) {

    companion object {
        const val LUMINANCE_THRESHOLD = 0.45f
        val LIGHT_FOREGROUND_COLOR: Int = Color.parseColor("#F2F2F7")
        val DARK_FOREGROUND_COLOR: Int = Color.parseColor("#1A1A1A")
        private const val ANIM_DURATION_MS = 180L

        fun computeLuminance(r: Int, g: Int, b: Int): Float {
            return 0.2126f * (r / 255f) + 0.7152f * (g / 255f) + 0.0722f * (b / 255f)
        }
    }

    private val luminanceCache = ConcurrentHashMap<String, Float>()
    private var currentForegroundColor: Int = DARK_FOREGROUND_COLOR
    private var isDarkBackdropActive: Boolean = false
    private var activeTabId: String? = null
    private var colorAnimator: ValueAnimator? = null

    private val luminanceEvalJs = """
        (function() {
            function parseColor(raw) {
                if (!raw) return null;
                var m = raw.match(/rgba?\(\s*([\d.]+)\s*,\s*([\d.]+)\s*,\s*([\d.]+)(?:\s*,\s*([\d.]+))?\s*\)/i);
                if (m) {
                    var a = (m[4] !== undefined) ? parseFloat(m[4]) : 1;
                    if (a <= 0.08) return null;
                    return [parseFloat(m[1]), parseFloat(m[2]), parseFloat(m[3])];
                }
                var hex = raw.trim().match(/^#([0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})$/i);
                if (hex) {
                    var h = hex[1];
                    if (h.length === 3) h = h[0]+h[0]+h[1]+h[1]+h[2]+h[2];
                    if (h.length === 8 && parseInt(h.slice(6,8), 16) <= 20) return null;
                    return [parseInt(h.slice(0,2), 16), parseInt(h.slice(2,4), 16), parseInt(h.slice(4,6), 16)];
                }
                return null;
            }
            var rgb = null;
            var body = document.body;
            var html = document.documentElement;
            if (body) rgb = parseColor(getComputedStyle(body).backgroundColor);
            if (!rgb && html) rgb = parseColor(getComputedStyle(html).backgroundColor);
            if (!rgb) {
                var shell = document.querySelector('#__next, #root, #app, main');
                if (shell) rgb = parseColor(getComputedStyle(shell).backgroundColor);
            }
            if (!rgb && document.elementFromPoint) {
                var w = window.innerWidth || 360;
                var h = window.innerHeight || 640;
                var probes = [
                    document.elementFromPoint(w * 0.5, h * 0.88),
                    document.elementFromPoint(w * 0.5, h * 0.12)
                ];
                for (var i = 0; i < probes.length && !rgb; i++) {
                    var el = probes[i];
                    while (el && el !== document) {
                        rgb = parseColor(getComputedStyle(el).backgroundColor);
                        if (rgb) break;
                        el = el.parentElement;
                    }
                }
            }
            if (!rgb) {
                var meta = document.querySelector('meta[name="theme-color"]');
                if (meta) rgb = parseColor(meta.getAttribute('content'));
            }
            if (!rgb) return -1;
            return +(0.2126 * (rgb[0] / 255) + 0.7152 * (rgb[1] / 255) + 0.0722 * (rgb[2] / 255)).toFixed(4);
        })();
    """.trimIndent()

    fun evaluateForWebView(
        tabId: String,
        webView: WebView?,
        isActiveTab: Boolean,
        isHome: Boolean,
        isLightMode: Boolean,
        isGlassSurface: Boolean
    ) {
        if (isActiveTab) {
            activeTabId = tabId
        }
        if (isHome || !isLightMode || !isGlassSurface || webView == null) {
            if (isActiveTab) {
                resetToThemeDefault(
                    defaultFgColor = if (isLightMode) DARK_FOREGROUND_COLOR else Color.WHITE,
                    useShadow = !isLightMode && isGlassSurface,
                    animated = true
                )
            }
            return
        }

        luminanceCache[tabId]?.let { cached ->
            if (isActiveTab) {
                applyForLuminance(cached, animated = true)
            }
        }

        webView.evaluateJavascript(luminanceEvalJs) { raw ->
            val lum = raw?.trim()?.toFloatOrNull() ?: return@evaluateJavascript
            if (lum < 0f || lum > 1f) return@evaluateJavascript
            luminanceCache[tabId] = lum
            if (activeTabId == tabId) {
                applyForLuminance(lum, animated = true)
            }
        }
    }

    fun onTabSwitched(
        tabId: String?,
        webView: WebView?,
        isHome: Boolean,
        isLightMode: Boolean,
        isGlassSurface: Boolean
    ) {
        activeTabId = tabId
        if (tabId == null || isHome || !isLightMode || !isGlassSurface) {
            resetToThemeDefault(
                defaultFgColor = if (isLightMode) DARK_FOREGROUND_COLOR else Color.WHITE,
                useShadow = !isLightMode && isGlassSurface,
                animated = false
            )
            return
        }
        val cached = luminanceCache[tabId]
        if (cached != null) {
            applyForLuminance(cached, animated = true)
        } else {
            resetToThemeDefault(DARK_FOREGROUND_COLOR, useShadow = false, animated = false)
            evaluateForWebView(
                tabId = tabId,
                webView = webView,
                isActiveTab = true,
                isHome = false,
                isLightMode = true,
                isGlassSurface = true
            )
        }
    }

    fun clearTabCache(tabId: String) {
        luminanceCache.remove(tabId)
    }

    fun reapplyNeutralIconTintIfNeeded() {
        if (!isDarkBackdropActive) return
        if (isSearchGlyphActive()) {
            for (iv in neutralSearchIcons) {
                iv.setColorFilter(currentForegroundColor)
            }
        }
    }

    fun cancel() {
        colorAnimator?.cancel()
        colorAnimator = null
    }

    private fun applyForLuminance(luminance: Float, animated: Boolean) {
        val darkBackdrop = luminance < LUMINANCE_THRESHOLD
        val targetColor = if (darkBackdrop) LIGHT_FOREGROUND_COLOR else DARK_FOREGROUND_COLOR
        isDarkBackdropActive = darkBackdrop
        transitionForegroundColor(targetColor, useShadow = darkBackdrop, animated = animated)
    }

    private fun resetToThemeDefault(
        defaultFgColor: Int,
        useShadow: Boolean,
        animated: Boolean
    ) {
        isDarkBackdropActive = false
        transitionForegroundColor(defaultFgColor, useShadow = useShadow, animated = animated)
    }

    private fun transitionForegroundColor(
        targetColor: Int,
        useShadow: Boolean,
        animated: Boolean
    ) {
        val density = primaryTextViews.firstOrNull()?.resources?.displayMetrics?.density ?: 2f
        for (tv in domainShadowViews) {
            if (useShadow) {
                tv.setShadowLayer(2.5f * density, 0f, 0.8f * density, Color.argb(145, 0, 0, 0))
            } else {
                tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            }
        }

        if (!animated || currentForegroundColor == targetColor) {
            colorAnimator?.cancel()
            applyColorImmediate(targetColor)
            return
        }

        colorAnimator?.cancel()
        val startColor = currentForegroundColor
        colorAnimator = ValueAnimator.ofArgb(startColor, targetColor).apply {
            duration = ANIM_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                applyColorImmediate(anim.animatedValue as Int)
            }
            start()
        }
    }

    private fun applyColorImmediate(color: Int) {
        currentForegroundColor = color
        val tint = ColorStateList.valueOf(color)
        val keepDomainAccent = useAccentForDomain()
        for (tv in primaryTextViews) {
            if (keepDomainAccent && tv in accentDomainViews) continue
            tv.setTextColor(color)
        }
        for (iv in tintableIcons) {
            iv.imageTintList = tint
        }
        if (isSearchGlyphActive()) {
            for (iv in neutralSearchIcons) {
                iv.setColorFilter(color)
            }
        }
    }
}
