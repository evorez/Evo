package com.evo.evorez.ui

import android.text.TextPaint

object ProjectEvoGreeting {
    const val RAW_WELCOME_TITLE = "Welcome to \uD835\uDE7F\uD835\uDE9B\uD835\uDE98\uD835\uDE93\uD835\uDE8E\uD835\uDE8C\uD835\uDE9D \uD835\uDE74\uD835\uDE85\uD835\uDE7E"
    const val FALLBACK_WELCOME_TITLE = "Welcome to Project EVO"
    private const val MATH_MONO_WORDMARK = "\uD835\uDE7F\uD835\uDE9B\uD835\uDE98\uD835\uDE93\uD835\uDE8E\uD835\uDE8C\uD835\uDE9D\uD835\uDE74\uD835\uDE85\uD835\uDE7E"

    fun resolveWelcomeTitle(paint: TextPaint?): String {
        if (paint == null) return FALLBACK_WELCOME_TITLE
        var index = 0
        while (index < MATH_MONO_WORDMARK.length) {
            val codePoint = MATH_MONO_WORDMARK.codePointAt(index)
            val charCount = Character.charCount(codePoint)
            val glyph = String(Character.toChars(codePoint))
            if (!paint.hasGlyph(glyph)) {
                return FALLBACK_WELCOME_TITLE
            }
            index += charCount
        }
        return RAW_WELCOME_TITLE
    }
}
