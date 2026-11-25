package com.evo.evorez.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * Root container for the browser toolbar dock and floating action pills.
 */
class ToolbarGlowFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    init {
        clipChildren = false
        clipToPadding = false
    }
}
