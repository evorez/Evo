package com.evo.evorez

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.FingerprintGestureController
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent

class ScrollService : AccessibilityService() {

    companion object {
        var onScroll: ((Int) -> Unit)? = null
    }

    override fun onServiceConnected() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val fp = fingerprintGestureController
        Log.d("FP", "available=${fp.isGestureDetectionAvailable}")
        fp.registerFingerprintGestureCallback(
            object : FingerprintGestureController.FingerprintGestureCallback() {
                override fun onGestureDetected(g: Int) {
                    Log.d("FP", "gesture=$g")
                    when (g) {
                        FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_UP -> onScroll?.invoke(-1)
                        FingerprintGestureController.FINGERPRINT_GESTURE_SWIPE_DOWN -> onScroll?.invoke(1)
                    }
                }
            }, null)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}

    override fun onInterrupt() {}
}
