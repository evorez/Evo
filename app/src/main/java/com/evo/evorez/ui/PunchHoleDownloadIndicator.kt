package com.evo.evorez.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.DisplayCutoutCompat
import com.evo.evorez.FastDownloadEngine
import com.evo.evorez.R
import java.util.Locale
import kotlin.math.abs

/**
 * Dynamic Island / punch-hole expanding full-capsule indicator for active & completed downloads.
 * Supports tap to open Downloads, swipe up/horizontally to dismiss HUD while continuing download,
 * and long-press for Pause/Resume & Cancel quick actions anchored right below the capsule.
 */
@SuppressLint("ClickableViewAccessibility")
class PunchHoleDownloadIndicator @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var onCapsuleClick: (() -> Unit)? = null
    var onPauseResumeClick: ((downloadId: String, currentlyPaused: Boolean) -> Unit)? = null
    var onCancelClick: ((downloadId: String?) -> Unit)? = null

    private val density = context.resources.displayMetrics.density
    private val mainHandler = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressTimeoutMs = ViewConfiguration.getLongPressTimeout().toLong()

    private val pillBg: GradientDrawable
    private val iconHolder: FrameLayout
    private val iconView: ImageView
    private val titleView: TextView
    private val subtitleView: TextView
    private val progressBar: ProgressBar

    private var activeDownloadId: String? = null
    private var activeFallbackFileName: String? = null
    private var dismissedDownloadId: String? = null
    private var isPausedState = false
    private var isVisibleState = false
    private var isShowingTerminalState = false
    private var accentColor: Int = Color.parseColor("#0A84FF")
    private var anchorTopMarginPx: Int = (12 * density).toInt()

    private var actionPopup: PopupWindow? = null

    private var downRawX = 0f
    private var downRawY = 0f
    private var isSwiping = false
    private var longPressFired = false

    private val collapseRunnable = Runnable { collapseCapsule(scaleTarget = 0.2f) }
    private val longPressRunnable = Runnable {
        if (!isSwiping && isVisibleState && activeDownloadId != null && !isShowingTerminalState) {
            longPressFired = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            showQuickActionsCard()
        }
    }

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

        pillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * density
            setColor(Color.parseColor("#F2121216"))
            setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(52, 255, 255, 255))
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
                (7.5f * density).toInt(),
                (13 * density).toInt(),
                (7.5f * density).toInt()
            )
        }

        val iconSize = (28 * density).toInt()
        iconHolder = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(iconSize, iconSize)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(42, 10, 132, 255))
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
                marginStart = (9 * density).toInt()
                gravity = Gravity.CENTER_VERTICAL
            }
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        titleView = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT
            )
            maxWidth = (178 * density).toInt()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
            textSize = 12f
            setTextColor(Color.WHITE)
            FontManager.applyTextStyle(this, context, weight = 700)
        }

        subtitleView = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (1 * density).toInt()
            }
            maxWidth = (178 * density).toInt()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            textSize = 10f
            setTextColor(Color.parseColor("#AEAEB2"))
            FontManager.applyTextStyle(this, context, weight = 400)
        }

        progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            layoutParams = LinearLayout.LayoutParams(
                (148 * density).toInt(),
                (2.5f * density).toInt().coerceAtLeast(2)
            ).apply {
                topMargin = (4 * density).toInt()
            }
            max = 100
            progress = 0
            isIndeterminate = true
            progressBackgroundTintList = ColorStateList.valueOf(Color.argb(48, 255, 255, 255))
            progressTintList = ColorStateList.valueOf(accentColor)
            indeterminateTintList = ColorStateList.valueOf(accentColor)
        }

        textCol.addView(titleView)
        textCol.addView(subtitleView)
        textCol.addView(progressBar)

        contentRow.addView(iconHolder)
        contentRow.addView(textCol)
        addView(contentRow)

        setOnTouchListener { _, event -> handleCapsuleTouch(event) }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h > 0) {
            pillBg.cornerRadius = h / 2f
            invalidateOutline()
        }
    }

    private fun handleCapsuleTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                isSwiping = false
                longPressFired = false
                mainHandler.removeCallbacks(longPressRunnable)
                mainHandler.postDelayed(longPressRunnable, longPressTimeoutMs)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!isSwiping && (abs(dx) > touchSlop || dy < -touchSlop)) {
                    isSwiping = true
                    mainHandler.removeCallbacks(longPressRunnable)
                    dismissQuickActionsCard()
                }
                if (isSwiping) {
                    translationX = dx * 0.6f
                    translationY = minOf(0f, dy) * 0.5f
                    val dist = maxOf(abs(dx), maxOf(0f, -dy))
                    val fadeRatio = (1f - dist / (110f * density)).coerceIn(0.35f, 1f)
                    alpha = fadeRatio
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                mainHandler.removeCallbacks(longPressRunnable)
                if (isSwiping) {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    val horizThreshold = 34f * density
                    val upThreshold = 24f * density
                    if (dy < -upThreshold || abs(dx) > horizThreshold) {
                        dismissHudToPunchHole()
                    } else {
                        snapBackCapsule()
                    }
                    isSwiping = false
                    return true
                }
                if (!longPressFired) {
                    if (actionPopup?.isShowing == true) {
                        dismissQuickActionsCard()
                    } else {
                        onCapsuleClick?.invoke()
                    }
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                mainHandler.removeCallbacks(longPressRunnable)
                if (isSwiping) {
                    snapBackCapsule()
                    isSwiping = false
                }
                return true
            }
        }
        return false
    }

    private fun snapBackCapsule() {
        animate().cancel()
        animate()
            .translationX(0f)
            .translationY(0f)
            .alpha(1f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .setListener(null)
            .start()
    }

    private fun dismissHudToPunchHole() {
        dismissQuickActionsCard()
        dismissedDownloadId = activeDownloadId
        collapseCapsule(scaleTarget = 0.1f, keepEngineDownload = true)
    }

    private fun showQuickActionsCard() {
        val dlId = activeDownloadId ?: return
        dismissQuickActionsCard()
        mainHandler.removeCallbacks(collapseRunnable)

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                (10 * density).toInt(),
                (8 * density).toInt(),
                (10 * density).toInt(),
                (8 * density).toInt()
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 20f * density
                setColor(Color.parseColor("#F518181D"))
                setStroke((1f * density).toInt().coerceAtLeast(1), Color.argb(60, 255, 255, 255))
            }
            elevation = 16f * density
        }

        val pauseBtn = makeActionChip(
            label = if (isPausedState) "Resume" else "Pause",
            iconRes = if (isPausedState) R.drawable.ic_play_arrow else R.drawable.ic_pause,
            textColor = Color.WHITE,
            fillColor = Color.argb(46, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
            strokeColor = Color.argb(135, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        ) {
            val wasPaused = isPausedState
            dismissQuickActionsCard()
            onPauseResumeClick?.invoke(dlId, wasPaused)
        }

        val cancelColor = Color.parseColor("#FF453A")
        val cancelBtn = makeActionChip(
            label = "Cancel",
            iconRes = R.drawable.ic_close,
            textColor = cancelColor,
            fillColor = Color.argb(38, 255, 69, 58),
            strokeColor = Color.argb(120, 255, 69, 58)
        ) {
            dismissQuickActionsCard()
            dismissedDownloadId = dlId
            onCancelClick?.invoke(dlId)
            collapseCapsule(scaleTarget = 0.1f, keepEngineDownload = false)
        }.apply {
            (layoutParams as? LinearLayout.LayoutParams)?.marginStart = (8 * density).toInt()
        }

        card.addView(pauseBtn)
        card.addView(cancelBtn)

        card.measure(
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        val popupW = card.measuredWidth.coerceAtLeast((180 * density).toInt())
        val popupH = card.measuredHeight.coerceAtLeast((48 * density).toInt())

        val popup = PopupWindow(card, popupW, popupH, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = 18f * density
            setOnDismissListener {
                if (actionPopup === this) {
                    actionPopup = null
                }
                if (isShowingTerminalState && isVisibleState) {
                    mainHandler.postDelayed(collapseRunnable, 1500L)
                }
            }
        }
        actionPopup = popup

        val xOff = ((width - popupW) / 2)
        val yOff = (6 * density).toInt()
        popup.showAsDropDown(this, xOff, yOff, Gravity.START or Gravity.TOP)
    }

    private fun makeActionChip(
        label: String,
        iconRes: Int,
        textColor: Int,
        fillColor: Int,
        strokeColor: Int,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                (34 * density).toInt()
            )
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                (12 * density).toInt(),
                0,
                (14 * density).toInt(),
                0
            )
            isClickable = true
            isFocusable = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f * density
                setColor(fillColor)
                setStroke((1f * density).toInt().coerceAtLeast(1), strokeColor)
            }

            addView(ImageView(context).apply {
                val sz = (14 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                setImageResource(iconRes)
                imageTintList = ColorStateList.valueOf(textColor)
            })
            addView(TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = (6 * density).toInt() }
                text = label
                textSize = 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(textColor)
                FontManager.applyTextStyle(this, context, weight = 700)
            })
            setOnClickListener { onClick() }
        }
    }

    private fun dismissQuickActionsCard() {
        actionPopup?.let { popup ->
            actionPopup = null
            if (popup.isShowing) {
                try {
                    popup.dismiss()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun setAccentColor(color: Int) {
        accentColor = color
        if (!isShowingTerminalState) {
            progressBar.progressTintList = ColorStateList.valueOf(accentColor)
            progressBar.indeterminateTintList = ColorStateList.valueOf(accentColor)
            iconView.imageTintList = ColorStateList.valueOf(accentColor)
            (iconHolder.background as? GradientDrawable)?.setColor(
                Color.argb(42, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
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
        dismissQuickActionsCard()
        dismissedDownloadId = null
        isPausedState = false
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
            mainHandler.postDelayed({
                if (activeDownloadId == null && activeFallbackFileName == fileName) {
                    showCompletedState(fileName)
                }
            }, 950L)
        }
    }

    fun syncFromEngine(items: List<FastDownloadEngine.DownloadItem>) {
        val currentId = activeDownloadId ?: return
        if (dismissedDownloadId == currentId) {
            val doneOrAborted = items.firstOrNull { it.id == currentId }?.status in setOf(
                FastDownloadEngine.Status.COMPLETED,
                FastDownloadEngine.Status.FAILED,
                FastDownloadEngine.Status.CANCELED
            )
            if (doneOrAborted) {
                activeDownloadId = null
                dismissedDownloadId = null
            }
            return
        }
        val item = items.firstOrNull { it.id == currentId } ?: return
        when (item.status) {
            FastDownloadEngine.Status.QUEUED -> {
                isPausedState = false
                isShowingTerminalState = false
                mainHandler.removeCallbacks(collapseRunnable)
                applyProgressVisuals(
                    title = item.fileName,
                    subtitle = "Queued…",
                    progressPercent = -1
                )
                expandCapsule()
            }
            FastDownloadEngine.Status.PROBING -> {
                isPausedState = false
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
                isPausedState = false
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
                isPausedState = false
                dismissQuickActionsCard()
                if (!isShowingTerminalState) {
                    showCompletedState(item.fileName)
                }
            }
            FastDownloadEngine.Status.FAILED,
            FastDownloadEngine.Status.CANCELED -> {
                isPausedState = false
                dismissQuickActionsCard()
                if (!isShowingTerminalState) {
                    if (item.status == FastDownloadEngine.Status.CANCELED) {
                        collapseCapsule(scaleTarget = 0.1f)
                    } else {
                        showFailedState("Download Failed", item.fileName)
                    }
                }
            }
            FastDownloadEngine.Status.PAUSED -> {
                isPausedState = true
                isShowingTerminalState = false
                mainHandler.removeCallbacks(collapseRunnable)
                val pct = if (item.totalBytes > 0L) {
                    ((item.downloadedBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
                } else 0
                applyProgressVisuals(
                    title = item.fileName,
                    subtitle = "Paused · $pct%",
                    progressPercent = pct
                )
                expandCapsule()
            }
        }
    }

    private fun applyProgressVisuals(title: String, subtitle: String, progressPercent: Int) {
        iconView.setImageResource(R.drawable.ic_download)
        iconView.imageTintList = ColorStateList.valueOf(accentColor)
        (iconHolder.background as? GradientDrawable)?.setColor(
            Color.argb(42, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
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
        if (isVisibleState && visibility == View.VISIBLE && alpha >= 0.99f && translationX == 0f && translationY == 0f) {
            return
        }
        isVisibleState = true
        animate().cancel()
        translationX = 0f
        translationY = 0f
        if (visibility != View.VISIBLE) {
            alpha = 0f
            scaleX = 0.2f
            scaleY = 0.2f
            visibility = View.VISIBLE
        }
        bringToFront()
        post {
            if (!isVisibleState) return@post
            pivotX = width / 2f
            pivotY = 0f
            animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .translationX(0f)
                .translationY(0f)
                .setDuration(260L)
                .setInterpolator(OvershootInterpolator(1.08f))
                .setListener(null)
                .start()
        }
    }

    private fun collapseCapsule(scaleTarget: Float = 0.2f, keepEngineDownload: Boolean = false) {
        dismissQuickActionsCard()
        if (!isVisibleState && visibility != View.VISIBLE) return
        isVisibleState = false
        isShowingTerminalState = false
        if (!keepEngineDownload) {
            activeDownloadId = null
            activeFallbackFileName = null
        }
        animate().cancel()
        pivotX = width / 2f
        pivotY = 0f
        animate()
            .scaleX(scaleTarget)
            .scaleY(scaleTarget)
            .translationX(0f)
            .translationY(0f)
            .alpha(0f)
            .setDuration(200L)
            .setInterpolator(AccelerateInterpolator())
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (!isVisibleState) {
                        visibility = View.GONE
                        translationX = 0f
                        translationY = 0f
                    }
                }
            })
            .start()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mainHandler.removeCallbacks(collapseRunnable)
        mainHandler.removeCallbacks(longPressRunnable)
        dismissQuickActionsCard()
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
