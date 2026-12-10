package com.evo.evorez.ui

import android.content.Context
import android.os.Build
import android.util.AttributeSet
import android.view.ActionMode
import android.view.View
import android.webkit.WebView

/**
 * WebView subclass that lets Evo intercept floating text-selection / edit ActionMode
 * and show an iOS-style callout bubble, with automatic fallback to the system toolbar
 * if custom interception fails or declines.
 */
class EvoWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.webViewStyle
) : WebView(context, attrs, defStyleAttr) {

    sealed interface ActionModeInterceptResult {
        data class Created(val mode: ActionMode) : ActionModeInterceptResult
        data object Declined : ActionModeInterceptResult
        data object Fallback : ActionModeInterceptResult
    }

    interface SelectionActionModeHost {
        fun startCustomSelectionActionMode(
            webView: WebView,
            callback: ActionMode.Callback,
            type: Int
        ): ActionModeInterceptResult
    }

    var selectionActionModeHost: SelectionActionModeHost? = null

    /**
     * When true (during PiP, fullscreen custom video, or background audio playback),
     * keeps Chromium's native WebContents visibility as View.VISIBLE so C++
     * WebMediaPlayerImpl/AwContents does not suspend media in background or PiP.
     */
    @Volatile
    var keepVisibleInBackground: Boolean = false

    @Volatile
    var onVisibilityEventDiagnostic: ((String) -> Unit)? = null

    override fun onWindowVisibilityChanged(visibility: Int) {
        val overridden = keepVisibleInBackground && visibility != View.VISIBLE
        if (visibility != View.VISIBLE) {
            onVisibilityEventDiagnostic?.invoke(
                "onWindowVisibilityChanged(vis=$visibility,keep=$keepVisibleInBackground,overridden=$overridden)"
            )
        }
        super.onWindowVisibilityChanged(if (overridden) View.VISIBLE else visibility)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        val overridden = keepVisibleInBackground && visibility != View.VISIBLE
        if (visibility != View.VISIBLE) {
            onVisibilityEventDiagnostic?.invoke(
                "onVisibilityChanged(self=${changedView === this},vis=$visibility,keep=$keepVisibleInBackground,overridden=$overridden)"
            )
        }
        super.onVisibilityChanged(changedView, if (overridden) View.VISIBLE else visibility)
    }

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? {
        return super.startActionMode(callback)
    }

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            type == ActionMode.TYPE_FLOATING &&
            callback != null
        ) {
            val host = selectionActionModeHost
            if (host != null) {
                try {
                    when (val result = host.startCustomSelectionActionMode(this, callback, type)) {
                        is ActionModeInterceptResult.Created -> return result.mode
                        is ActionModeInterceptResult.Declined -> return null
                        is ActionModeInterceptResult.Fallback -> Unit
                    }
                } catch (_: Throwable) {
                    // Fall back to system floating toolbar so copy/paste always works.
                }
            }
        }
        return super.startActionMode(callback, type)
    }
}
