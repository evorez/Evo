package com.evo.evorez.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import com.evo.evorez.R
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin

/**
 * Compact analog-gauge arc instrument for the Start Page Privacy Report card.
 * Renders a 220-degree precision dial with radial tick marks, active sweep arc,
 * center-pivoted analog needle, and status micro-label.
 */
class PrivacyAnalogArcView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var isDarkTheme: Boolean = false
    private var sweepRatio: Float = 0.16f
    private var shieldsEnabled: Boolean = true

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val activeArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val pivotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pivotCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val microLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val shieldLabel: String = run {
        val candidate = context.getString(R.string.privacy_card_shield_label)
        var ok = candidate.isNotEmpty()
        var idx = 0
        while (idx < candidate.length) {
            val cp = candidate.codePointAt(idx)
            val charCount = Character.charCount(cp)
            if (cp != ' '.code && !microLabelPaint.hasGlyph(candidate.substring(idx, idx + charCount))) {
                ok = false
                break
            }
            idx += charCount
        }
        if (ok) candidate else "EVO SHIELD"
    }

    private val arcRect = RectF()

    companion object {
        private const val START_ANGLE_DEG = 160f
        private const val TOTAL_SWEEP_DEG = 220f
        private const val TICK_COUNT = 12
    }

    fun setStyle(isDark: Boolean) {
        if (isDarkTheme != isDark) {
            isDarkTheme = isDark
            invalidate()
        }
    }

    fun setTelemetry(blockedCount: Long, shieldsActive: Boolean) {
        shieldsEnabled = shieldsActive
        sweepRatio = if (!shieldsActive) {
            0f
        } else {
            val normalized = (ln((blockedCount.coerceAtLeast(0L) + 1).toDouble()) / ln(4000.0))
                .toFloat()
                .coerceIn(0f, 1f)
            (0.14f + 0.86f * normalized).coerceIn(0.14f, 1f)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val density = resources.displayMetrics.density
        val strokePx = 5.2f * density
        val radius = (min(w * 0.45f, h * 0.62f) - strokePx).coerceAtLeast(12f * density)
        val cx = w * 0.5f
        val cy = h * 0.58f

        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)

        val inkColor = if (isDarkTheme) Color.WHITE else Color.BLACK
        val emeraldColor = if (shieldsEnabled) Color.parseColor("#28CD41") else Color.parseColor("#8E8E93")

        // 1. Track arc
        trackPaint.strokeWidth = strokePx
        trackPaint.color = if (isDarkTheme) Color.argb(48, 255, 255, 255) else Color.argb(34, 0, 0, 0)
        canvas.drawArc(arcRect, START_ANGLE_DEG, TOTAL_SWEEP_DEG, false, trackPaint)

        // 2. Active emerald arc
        val activeSweep = TOTAL_SWEEP_DEG * sweepRatio
        if (activeSweep > 0.5f) {
            activeArcPaint.strokeWidth = strokePx
            activeArcPaint.color = emeraldColor
            canvas.drawArc(arcRect, START_ANGLE_DEG, activeSweep, false, activeArcPaint)
        }

        // 3. Precision radial analog ticks inside the dial
        val outerTickR = radius - strokePx * 0.95f
        for (i in 0..TICK_COUNT) {
            val frac = i.toFloat() / TICK_COUNT.toFloat()
            val angleRad = Math.toRadians((START_ANGLE_DEG + TOTAL_SWEEP_DEG * frac).toDouble())
            val isMajor = i % 3 == 0
            val innerTickR = outerTickR - (if (isMajor) 5.5f else 3.2f) * density
            tickPaint.strokeWidth = (if (isMajor) 1.5f else 1.0f) * density
            tickPaint.color = Color.argb(
                if (isMajor) 165 else 85,
                Color.red(inkColor),
                Color.green(inkColor),
                Color.blue(inkColor)
            )
            val cosA = cos(angleRad).toFloat()
            val sinA = sin(angleRad).toFloat()
            canvas.drawLine(
                cx + innerTickR * cosA,
                cy + innerTickR * sinA,
                cx + outerTickR * cosA,
                cy + outerTickR * sinA,
                tickPaint
            )
        }

        // 4. Analog needle pointing at current sweep angle
        val needleAngleDeg = START_ANGLE_DEG + activeSweep
        val needleRad = Math.toRadians(needleAngleDeg.toDouble())
        val needleLen = (radius - strokePx * 1.45f).coerceAtLeast(8f * density)
        val tailLen = 4.5f * density
        val nCos = cos(needleRad).toFloat()
        val nSin = sin(needleRad).toFloat()
        needlePaint.strokeWidth = 2.2f * density
        needlePaint.color = inkColor
        canvas.drawLine(
            cx - tailLen * nCos,
            cy - tailLen * nSin,
            cx + needleLen * nCos,
            cy + needleLen * nSin,
            needlePaint
        )

        // 5. Center pivot cap
        pivotPaint.color = inkColor
        canvas.drawCircle(cx, cy, 3.8f * density, pivotPaint)
        pivotCorePaint.color = emeraldColor
        canvas.drawCircle(cx, cy, 1.8f * density, pivotCorePaint)

        // 6. Micro dial status label beneath hub
        val label = if (shieldsEnabled) shieldLabel else "OFF"
        val baseTextSize = 7.5f * density
        microLabelPaint.textSize = baseTextSize
        val maxLabelWidth = (w - 6f * density).coerceAtLeast(32f * density)
        val measuredWidth = microLabelPaint.measureText(label)
        if (measuredWidth > maxLabelWidth && measuredWidth > 0f) {
            microLabelPaint.textSize = (baseTextSize * (maxLabelWidth / measuredWidth)).coerceAtLeast(5.2f * density)
        }
        microLabelPaint.color = Color.argb(
            200,
            Color.red(inkColor),
            Color.green(inkColor),
            Color.blue(inkColor)
        )
        canvas.drawText(
            label,
            cx,
            cy + 14.5f * density,
            microLabelPaint
        )
    }
}
