package com.evo.evorez.ui

import android.app.Activity
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.WindowManager

/**
 * Selects the highest available display refresh rate mode (120Hz / 144Hz+ when supported)
 * at the display's active physical resolution so scrolling, animations, and WebView frames
 * run smoothly by default across the entire browser.
 */
object DisplayRefreshHelper {

    fun enableMaxRefreshRate(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val window = activity.window ?: return
        try {
            val display: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display ?: @Suppress("DEPRECATION") activity.windowManager.defaultDisplay
            } else {
                @Suppress("DEPRECATION")
                activity.windowManager.defaultDisplay
            }
            if (display == null) return

            val currentMode = display.mode ?: return
            val supportedModes = display.supportedModes ?: return
            val sameResolutionModes = supportedModes.filter { mode ->
                mode.physicalWidth == currentMode.physicalWidth &&
                    mode.physicalHeight == currentMode.physicalHeight
            }
            val bestMode = (if (sameResolutionModes.isNotEmpty()) sameResolutionModes else supportedModes.toList())
                .maxByOrNull { it.refreshRate }
                ?: return

            val lp = window.attributes ?: return
            val needsModeUpdate = lp.preferredDisplayModeId != bestMode.modeId
            val needsRateUpdate = lp.preferredRefreshRate != bestMode.refreshRate
            if (needsModeUpdate || needsRateUpdate) {
                lp.preferredDisplayModeId = bestMode.modeId
                lp.preferredRefreshRate = bestMode.refreshRate
                window.attributes = lp
            }
        } catch (_: Throwable) {
        }
    }

    fun registerDisplayListener(
        context: Context,
        onDisplayChanged: () -> Unit
    ): DisplayManager.DisplayListener? {
        return try {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return null
            val listener = object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) = onDisplayChanged()
                override fun onDisplayRemoved(displayId: Int) = Unit
                override fun onDisplayChanged(displayId: Int) = onDisplayChanged()
            }
            dm.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
            listener
        } catch (_: Throwable) {
            null
        }
    }

    fun unregisterDisplayListener(context: Context, listener: DisplayManager.DisplayListener?) {
        if (listener == null) return
        try {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
            dm.unregisterDisplayListener(listener)
        } catch (_: Throwable) {
        }
    }
}
