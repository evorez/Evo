package com.evo.evorez.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.DisplayCutoutCompat
import com.evo.evorez.FastDownloadEngine
import com.evo.evorez.R
import java.util.Locale
import kotlin.math.abs

/**
 * Dynamic Island / punch-hole expanding capsule indicator for active & completed downloads.
 * Anchors around the top camera cutout (falling back to statusBarHeight + 4dp) and opens
 * the Downloads manager overlay on tap.
 */
class PunchHoleDownloadIndicator @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var onCapsuleClick: (() -> Unit)? = null

    private val density = context.resources.displayMetrics.density
    private val mainHandler = Handler(Looper.getMainLooper())

    private val iconHolder: FrameLayout
    private val iconView: ImageView
    private val titleView: TextView
    private val subtitleView: TextView
    private val progressBar: ProgressBar

    private var activeDownloadId: String? = null
    private var activeFallbackFileName: String? = null
    private var isVisibleState = false
    private var isShowingTerminalState = false
    private var accentColor: Int = Color.parseColor("#0A84FF")
    private var anchorTopMarginPx: Int = (12 * density).toInt()

    private val collapseRunnable = Runnable { collapseCapsule() }

    init {
        visibility = View.GONE
        alpha = 0f
        scaleX = 0.2f
        scaleY = 0.2f
        clipToOutline = true
        outlineProvider = ViewOutlineProvider.BACKGROUND
        elevation = 14f * density
        isClickable = true
        isFocusable = true

        val pillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f * density
            setColor(Color.parseColor("#F0121216"))
            setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(48, 255, 255, 255))
        }
        background = pillBg

        val contentRow = LinearLayout(context).apply {
            layoutParams = LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumWidth = (196 * density).toInt()
            setPadding(
                (12 * density).toInt(),
                (8 * density).toInt(),
                (14 * density).toInt(),
                (8 * density).toInt()
            )
        }

        val iconSize = (28 * density).toInt()
        iconHolder = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(iconSize, iconSize)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(40, 10, 132, 255))
            }
        }
        iconView = ImageView(context).apply {
            val pad = (6 * density).toInt()
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            setPadding(pad, pad, pad, pad)
            setImageResource(R.drawable.ic_download)
            imageTintList = ColorStateList.valueOf(accentColor)
        }
        iconHolder.addView(iconView)

        val textCol = LinearLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = (10 * density).toInt()
            }
            orientation = LinearLayout.VERTICAL
        }

        titleView = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT
            )
            maxWidth = (188 * density).toInt()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
            textSize = 12.5f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

        subtitleView = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (1 * density).toInt()
            }
            maxWidth = (188 * density).toInt()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            textSize = 10.5f
            setTextColor(Color.parseColor("#AEAEB2"))
        }

        progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            layoutParams = LinearLayout.LayoutParams(
                (156 * density).toInt(),
                (3 * density).toInt()
            ).apply {
                topMargin = (5 * density).toInt()
            }
            max = 100
            progress = 0
            isIndeterminate = true
            progressBackgroundTintList = ColorStateList.valueOf(Color.argb(46, 255, 255, 255))
            progressTintList = ColorStateList.valueOf(accentColor)
            indeterminateTintList = ColorStateList.valueOf(accentColor)
        }

        textCol.addView(titleView)
        textCol.addView(subtitleView)
        textCol.addView(progressBar)

        contentRow.addView(iconHolder)
        contentRow.addView(textCol)
        addView(contentRow)

        setOnClickListener {
            onCapsuleClick?.invoke()
        }
    }

    fun setAccentColor(color: Int) {
        accentColor = color
        if (!isShowingTerminalState) {
            progressBar.progressTintList = ColorStateList.valueOf(accentColor)
            progressBar.indeterminateTintList = ColorStateList.valueOf(accentColor)
            iconView.imageTintList = ColorStateList.valueOf(accentColor)
            (iconHolder.background as? GradientDrawable)?.setColor(
                Color.argb(40, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            )
        }
    }

    fun updateCutoutInsets(topInsetPx: Int, cutout: DisplayCutoutCompat?) {
        val screenWidth = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val topCutout = cutout?.boundingRects?.firstOrNull { rect ->
            rect.top <= maxOf(topInsetPx, (48 * density).toInt()) &&
                abs(rect.centerX() - screenWidth / 2f) < screenWidth * 0.28f
        }
        anchorTopMarginPx = if (topCutout != null && topCutout.bottom > 0) {
            // Anchor directly below/around the punch-hole camera cutout so text stays unobstructed.
            topCutout.bottom + (4 * density).toInt()
        } else {
            topInsetPx + (4 * density).toInt()
        }
        (layoutParams as? LayoutParams)?.let { lp ->
            if (lp.topMargin != anchorTopMarginPx) {
                lp.topMargin = anchorTopMarginPx
                layoutParams = lp
            }
        }
    }

    fun onDownloadStarted(downloadId: String?, fileName: String) {
        mainHandler.removeCallbacks(collapseRunnable)
        isShowingTerminalState = false
        activeDownloadId = downloadId
        activeFallbackFileName = fileName

        applyProgressVisuals(
            title = fileName,
            subtitle = "Starting download…",
            progressPercent = -1
        )
        expandCapsule()

        if (downloadId == null) {
            // Non-HTTP DownloadManager fallback: pulse briefly then show complete.
            mainHandler.postDelayed({
                if (activeDownloadId == null && activeFallbackFileName == fileName) {
                    showCompletedState(fileName)
                }
            }, 950L)
        }
    }

    fun syncFromEngine(items: List<FastDownloadEngine.DownloadItem>) {
        val currentId = activeDownloadId ?: return
        val item = items.firstOrNull { it.id == currentId } ?: return
        when (item.status) {
            FastDownloadEngine.Status.PROBING -> {
                isShowingTerminalState = false
                mainHandler.removeCallbacks(collapseRunnable)
                applyProgressVisuals(
                    title = item.fileName,
                    subtitle = "Connecting…",
                    progressPercent = -1
                )
                expandCapsule()
            }
            FastDownloadEngine.Status.DOWNLOADING -> {
                isShowingTerminalState = false
                mainHandler.removeCallbacks(collapseRunnable)
                val pct = if (item.totalBytes > 0L) {
                    ((item.downloadedBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
                } else {
                    -1
                }
                val sub = buildString {
                    if (pct >= 0) append("$pct% · ")
                    append(formatCompactBytes(item.downloadedBytes))
                    if (item.totalBytes > 0L) {
                        append(" / ").append(formatCompactBytes(item.totalBytes))
                    }
                }
                applyProgressVisuals(
                    title = item.fileName,
                    subtitle = sub,
                    progressPercent = pct
                )
                expandCapsule()
            }
            FastDownloadEngine.Status.COMPLETED -> {
                if (!isShowingTerminalState) {
                    showCompletedState(item.fileName)
                }
            }
            FastDownloadEngine.Status.FAILED,
            FastDownloadEngine.Status.CANCELED -> {
                if (!isShowingTerminalState) {
                    showFailedState(
                        if (item.status == FastDownloadEngine.Status.CANCELED) "Download Canceled" else "Download Failed",
                        item.fileName
                    )
                }
            }
            FastDownloadEngine.Status.PAUSED -> {
                applyProgressVisuals(
                    title = item.fileName,
                    subtitle = "Paused",
                    progressPercent = if (item.totalBytes > 0L) {
                        ((item.downloadedBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
                    } else 0
                )
            }
        }
    }

    private fun applyProgressVisuals(title: String, subtitle: String, progressPercent: Int) {
        iconView.setImageResource(R.drawable.ic_download)
        iconView.imageTintList = ColorStateList.valueOf(accentColor)
        (iconHolder.background as? GradientDrawable)?.setColor(
            Color.argb(40, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        )
        titleView.text = title
        subtitleView.text = subtitle
        progressBar.visibility = View.VISIBLE
        progressBar.progressTintList = ColorStateList.valueOf(accentColor)
        progressBar.indeterminateTintList = ColorStateList.valueOf(accentColor)
        if (progressPercent < 0) {
            progressBar.isIndeterminate = true
        } else {
            progressBar.isIndeterminate = false
            progressBar.progress = progressPercent
        }
    }

    private fun showCompletedState(fileName: String) {
        isShowingTerminalState = true
        mainHandler.removeCallbacks(collapseRunnable)
        val green = Color.parseColor("#34C759")
        iconView.setImageResource(R.drawable.ic_check)
        iconView.imageTintList = ColorStateList.valueOf(Color.WHITE)
        (iconHolder.background as? GradientDrawable)?.setColor(green)
        titleView.text = context.getString(R.string.download_complete_capsule)
        subtitleView.text = fileName
        progressBar.visibility = View.GONE
        expandCapsule()
        mainHandler.postDelayed(collapseRunnable, 2500L)
    }

    private fun showFailedState(label: String, fileName: String) {
        isShowingTerminalState = true
        mainHandler.removeCallbacks(collapseRunnable)
        val red = Color.parseColor("#FF453A")
        iconView.setImageResource(R.drawable.ic_close)
        iconView.imageTintList = ColorStateList.valueOf(Color.WHITE)
        (iconHolder.background as? GradientDrawable)?.setColor(red)
        titleView.text = label
        subtitleView.text = fileName
        progressBar.visibility = View.GONE
        expandCapsule()
        mainHandler.postDelayed(collapseRunnable, 2000L)
    }

    private fun expandCapsule() {
        (layoutParams as? LayoutParams)?.let { lp ->
            if (lp.topMargin != anchorTopMarginPx) {
                lp.topMargin = anchorTopMarginPx
                layoutParams = lp
            }
        }
        if (isVisibleState && visibility == View.VISIBLE && alpha >= 0.99f) {
            return
        }
        isVisibleState = true
        animate().cancel()
        if (visibility != View.VISIBLE) {
            alpha = 0f
            scaleX = 0.2f
            scaleY = 0.2f
            visibility = View.VISIBLE
        }
        bringToFront()
        post {
            pivotX = width / 2f
            pivotY = 0f
            animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(260L)
                .setInterpolator(OvershootInterpolator(1.08f))
                .setListener(null)
                .start()
        }
    }

    private fun collapseCapsule() {
        if (!isVisibleState && visibility != View.VISIBLE) return
        isVisibleState = false
        isShowingTerminalState = false
        activeDownloadId = null
        activeFallbackFileName = null
        animate().cancel()
        pivotX = width / 2f
        pivotY = 0f
        animate()
            .scaleX(0.2f)
            .scaleY(0.2f)
            .alpha(0f)
            .setDuration(210L)
            .setInterpolator(AccelerateInterpolator())
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (!isVisibleState) {
                        visibility = View.GONE
                    }
                }
            })
            .start()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mainHandler.removeCallbacks(collapseRunnable)
        animate().cancel()
    }

    private fun formatCompactBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }
}
