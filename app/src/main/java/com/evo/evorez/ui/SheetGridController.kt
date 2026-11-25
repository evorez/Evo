package com.evo.evorez.ui

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.evo.evorez.LocalDebugLog
import com.evo.evorez.PrefsManager
import com.evo.evorez.R
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.hypot

data class SheetTileSpec(
    val id: PrefsManager.SheetTileId,
    val title: String,
    val iconRes: Int,
    val isToggle: Boolean = false,
    val isChecked: Boolean = false,
    val fixedTint: Int? = null
)

class SheetTileGridAdapter(
    private val context: Context,
    private val isToolsFolderAdapter: Boolean,
    private val tileSpecProvider: (PrefsManager.SheetTileId) -> SheetTileSpec,
    private val toolsPreviewProvider: () -> List<PrefsManager.SheetTileId>,
    private val themeProvider: () -> ThemeSnapshot,
    private val onTileClick: (PrefsManager.SheetTileId) -> Unit,
    private val onRequestStartDrag: (PrefsManager.SheetTileId, View, Float, Float, Boolean) -> Unit
) : RecyclerView.Adapter<SheetTileGridAdapter.TileViewHolder>() {

    data class ThemeSnapshot(
        val isDark: Boolean,
        val isIncognito: Boolean,
        val primaryText: Int,
        val secondaryText: Int,
        val accentColor: Int
    )

    val items = mutableListOf<PrefsManager.SheetTileId>()
    var isEditMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }
    var draggedTileId: PrefsManager.SheetTileId? = null
    var toolsHoverHighlighted: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                val idx = items.indexOf(PrefsManager.SheetTileId.TOOLS)
                if (idx >= 0) notifyItemChanged(idx)
            }
        }

    var onActiveDragTouchForward: ((MotionEvent) -> Boolean)? = null
    var isDragCurrentlyActive: () -> Boolean = { false }

    private val wobbleAnimators = WeakHashMap<View, ObjectAnimator>()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    inner class TileViewHolder(val root: LinearLayout) : RecyclerView.ViewHolder(root) {
        val iconBox: FrameLayout = FrameLayout(context)
        val label: TextView = TextView(context)
        var boundTileId: PrefsManager.SheetTileId? = null
        var downRawX = 0f
        var downRawY = 0f
        var movedPastSlop = false
        var dragStarted = false
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TileViewHolder {
        val density = context.resources.displayMetrics.density
        val tile = LinearLayout(context).apply {
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
            clipChildren = false
            clipToPadding = false
            setPadding(
                (2 * density).toInt(),
                (4 * density).toInt(),
                (2 * density).toInt(),
                (6 * density).toInt()
            )
        }
        val holder = TileViewHolder(tile)
        val iconBoxSize = (44 * density).toInt()
        holder.iconBox.apply {
            layoutParams = LinearLayout.LayoutParams(iconBoxSize, iconBoxSize)
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
        }
        holder.label.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (4 * density).toInt()
            }
            textSize = 10f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_HORIZONTAL
            setLineSpacing(0f, 1.05f)
        }
        tile.addView(holder.iconBox)
        tile.addView(holder.label)
        return holder
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: TileViewHolder, position: Int) {
        val id = items[position]
        holder.boundTileId = id
        val spec = tileSpecProvider(id)
        val theme = themeProvider()
        val density = context.resources.displayMetrics.density

        val isDragged = id == draggedTileId
        holder.root.alpha = if (isDragged) 0f else 1f

        val isToolsHover = !isToolsFolderAdapter &&
            id == PrefsManager.SheetTileId.TOOLS &&
            toolsHoverHighlighted
        holder.iconBox.animate().cancel()
        holder.iconBox.scaleX = if (isToolsHover) 1.14f else 1f
        holder.iconBox.scaleY = if (isToolsHover) 1.14f else 1f

        populateTileVisuals(
            iconBox = holder.iconBox,
            label = holder.label,
            spec = spec,
            theme = theme,
            toolsPreview = if (id == PrefsManager.SheetTileId.TOOLS) toolsPreviewProvider() else emptyList(),
            isToolsHover = isToolsHover,
            density = density
        )

        if (isEditMode && !isDragged) {
            startWobble(holder.root, position)
        } else {
            stopWobble(holder.root)
        }

        if (!isEditMode) {
            holder.root.setOnTouchListener(null)
            holder.root.isClickable = true
            holder.root.setOnClickListener { v ->
                if (!v.isAttachedToWindow) return@setOnClickListener
                val currentId = holder.boundTileId ?: return@setOnClickListener
                onTileClick(currentId)
            }
            // TODO: Long-press gesture on bottom-sheet menu tiles is disabled to prevent crashes caused by synchronous RecyclerView rebind/detach during edit-mode drag initiation; will be re-implemented safely in a future milestone.
            holder.root.isLongClickable = true
            holder.root.setOnLongClickListener { v ->
                try {
                    if (!v.isAttachedToWindow) return@setOnLongClickListener true
                    // Long-press disabled for now; consume event safely to prevent parent view clash.
                } catch (e: Exception) {
                    LocalDebugLog.record(v.context, "ToolLongPress", e)
                }
                true
            }
            return
        }

        holder.root.setOnClickListener(null)
        holder.root.setOnLongClickListener(null)
        holder.root.isLongClickable = false
        holder.root.setOnTouchListener { v, event ->
            if (isDragCurrentlyActive()) {
                return@setOnTouchListener onActiveDragTouchForward?.invoke(event) ?: false
            }

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    holder.downRawX = event.rawX
                    holder.downRawY = event.rawY
                    holder.movedPastSlop = false
                    holder.dragStarted = false
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dist = hypot(
                        (event.rawX - holder.downRawX).toDouble(),
                        (event.rawY - holder.downRawY).toDouble()
                    )
                    if (dist > touchSlop && !holder.movedPastSlop) {
                        holder.movedPastSlop = true
                        if (!isDragCurrentlyActive() && v.isAttachedToWindow) {
                            val currentId = holder.boundTileId
                            if (currentId != null) {
                                holder.dragStarted = true
                                try {
                                    onRequestStartDrag(
                                        currentId,
                                        holder.root,
                                        event.rawX,
                                        event.rawY,
                                        false
                                    )
                                } catch (e: Exception) {
                                    LocalDebugLog.record(v.context, "ToolLongPress", e)
                                }
                                return@setOnTouchListener true
                            }
                        }
                    }
                    false
                }

                MotionEvent.ACTION_UP -> {
                    if (!holder.movedPastSlop && !holder.dragStarted && v.isAttachedToWindow) {
                        val currentId = holder.boundTileId
                        if (currentId == PrefsManager.SheetTileId.TOOLS) {
                            onTileClick(currentId)
                        }
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> false

                else -> false
            }
        }
    }

    override fun onViewRecycled(holder: TileViewHolder) {
        super.onViewRecycled(holder)
        stopWobble(holder.root)
    }

    override fun onViewDetachedFromWindow(holder: TileViewHolder) {
        super.onViewDetachedFromWindow(holder)
        stopWobble(holder.root)
    }

    fun buildFloatingGhostView(
        id: PrefsManager.SheetTileId,
        widthPx: Int,
        heightPx: Int
    ): View {
        val density = context.resources.displayMetrics.density
        val spec = tileSpecProvider(id)
        val theme = themeProvider()
        val ghost = LinearLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(widthPx, heightPx)
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
            clipChildren = false
            clipToPadding = false
            setPadding(
                (2 * density).toInt(),
                (4 * density).toInt(),
                (2 * density).toInt(),
                (6 * density).toInt()
            )
            scaleX = 1.10f
            scaleY = 1.10f
            elevation = 10f * density
        }
        val iconBoxSize = (44 * density).toInt()
        val iconBox = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(iconBoxSize, iconBoxSize)
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
        }
        val label = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (4 * density).toInt()
            }
            textSize = 10f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_HORIZONTAL
            setLineSpacing(0f, 1.05f)
        }
        populateTileVisuals(
            iconBox = iconBox,
            label = label,
            spec = spec,
            theme = theme,
            toolsPreview = if (id == PrefsManager.SheetTileId.TOOLS) toolsPreviewProvider() else emptyList(),
            isToolsHover = false,
            density = density
        )
        ghost.addView(iconBox)
        ghost.addView(label)
        return ghost
    }

    private fun populateTileVisuals(
        iconBox: FrameLayout,
        label: TextView,
        spec: SheetTileSpec,
        theme: ThemeSnapshot,
        toolsPreview: List<PrefsManager.SheetTileId>,
        isToolsHover: Boolean,
        density: Float
    ) {
        iconBox.removeAllViews()
        val activeOn = spec.isToggle && spec.isChecked
        val tileTint = when {
            activeOn -> theme.accentColor
            spec.fixedTint != null -> spec.fixedTint
            else -> theme.primaryText
        }
        val labelColor = if (activeOn) theme.accentColor else theme.primaryText

        iconBox.background = when {
            isToolsHover -> EvoGlassHelper.makeGlassSurface(
                context = context,
                isDark = theme.isDark,
                cornerDp = 14f,
                accentColor = theme.accentColor,
                borderAlpha = 220,
                isIncognito = theme.isIncognito,
                fillOverride = Color.argb(
                    68,
                    Color.red(theme.accentColor),
                    Color.green(theme.accentColor),
                    Color.blue(theme.accentColor)
                )
            )
            activeOn -> EvoGlassHelper.makeGlassSurface(
                context = context,
                isDark = theme.isDark,
                cornerDp = 14f,
                accentColor = theme.accentColor,
                borderAlpha = 180,
                isIncognito = theme.isIncognito,
                fillOverride = Color.argb(
                    42,
                    Color.red(theme.accentColor),
                    Color.green(theme.accentColor),
                    Color.blue(theme.accentColor)
                )
            )
            else -> EvoGlassHelper.makeMenuGroupCard(
                context = context,
                isDark = theme.isDark,
                cornerDp = 14f,
                isIncognito = theme.isIncognito
            )
        }

        if (spec.id == PrefsManager.SheetTileId.TOOLS && toolsPreview.isNotEmpty()) {
            val miniGrid = LinearLayout(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                val pad = (6 * density).toInt()
                setPadding(pad, pad, pad, pad)
            }
            val preview = toolsPreview.take(4)
            val miniCellSize = (13 * density).toInt()
            val miniIconSize = (11 * density).toInt()
            val rowGap = (3 * density).toInt()
            for (r in 0 until 2) {
                val row = LinearLayout(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        0,
                        1f
                    ).apply {
                        if (r > 0) topMargin = rowGap
                    }
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                for (c in 0 until 2) {
                    val idx = r * 2 + c
                    val cell = FrameLayout(context).apply {
                        layoutParams = LinearLayout.LayoutParams(miniCellSize, miniCellSize).apply {
                            if (c > 0) marginStart = rowGap
                        }
                    }
                    preview.getOrNull(idx)?.let { childId ->
                        val childSpec = tileSpecProvider(childId)
                        val childTint = when {
                            childSpec.isToggle && childSpec.isChecked -> theme.accentColor
                            childSpec.fixedTint != null -> childSpec.fixedTint
                            else -> theme.primaryText
                        }
                        cell.addView(ImageView(context).apply {
                            layoutParams = FrameLayout.LayoutParams(miniIconSize, miniIconSize, Gravity.CENTER)
                            setImageResource(childSpec.iconRes)
                            imageTintList = ColorStateList.valueOf(childTint)
                        })
                    }
                    row.addView(cell)
                }
                miniGrid.addView(row)
            }
            iconBox.addView(miniGrid)
        } else {
            val iv = ImageView(context).apply {
                val iconSz = (20 * density).toInt()
                layoutParams = FrameLayout.LayoutParams(iconSz, iconSz, Gravity.CENTER)
                setImageResource(spec.iconRes)
                imageTintList = ColorStateList.valueOf(tileTint)
            }
            iconBox.addView(iv)
        }

        label.text = spec.title
        label.setTextColor(labelColor)
    }

    private fun startWobble(view: View, position: Int) {
        val existing = wobbleAnimators[view]
        if (existing != null && existing.isRunning) return
        val dir = if (position % 2 == 0) 1f else -1f
        val anim = ObjectAnimator.ofFloat(view, View.ROTATION, -1.5f * dir, 1.5f * dir).apply {
            duration = 135L
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            interpolator = LinearInterpolator()
            currentPlayTime = ((position * 29L) % 135L)
            start()
        }
        wobbleAnimators[view] = anim
    }

    private fun stopWobble(view: View) {
        wobbleAnimators.remove(view)?.cancel()
        view.rotation = 0f
    }

    fun clearAllAnimations() {
        wobbleAnimators.keys.toList().forEach { v ->
            wobbleAnimators.remove(v)?.cancel()
            v.rotation = 0f
        }
    }
}

class SheetTileDragController(
    private val context: Context,
    private val dragHost: SheetDragHostFrameLayout,
    private val dragLayer: FrameLayout,
    private val mainRecycler: RecyclerView,
    private val toolsRecycler: RecyclerView,
    private val toolsCard: View,
    private val mainAdapter: SheetTileGridAdapter,
    private val toolsAdapter: SheetTileGridAdapter,
    private val isToolsFolderOpen: () -> Boolean,
    private val onCloseToolsFolderMidDrag: () -> Unit,
    private val onMoveIntoTools: (PrefsManager.SheetTileId) -> Unit,
    private val onDragOutFromToolsToMain: (PrefsManager.SheetTileId, Int) -> Unit,
    private val onLayoutChangedPersist: () -> Unit
) {
    private enum class DragContainer {
        NONE,
        MAIN_GRID,
        TOOLS_FOLDER
    }

    var isDragging: Boolean = false
        private set

    private var activeContainer = DragContainer.NONE
    private var draggedTileId: PrefsManager.SheetTileId? = null
    private var ghostView: View? = null
    private var grabOffsetX = 0f
    private var grabOffsetY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var lastEventTime = -1L
    private var lastEventAction = -1
    private var hoveringToolsTile = false
    private val handler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density

    private val autoScrollRunnable = object : Runnable {
        override fun run() {
            if (!isDragging || activeContainer != DragContainer.MAIN_GRID) return
            val rvLoc = IntArray(2)
            mainRecycler.getLocationOnScreen(rvLoc)
            val topEdge = rvLoc[1]
            val bottomEdge = topEdge + mainRecycler.height
            val zonePx = 40f * density
            val stepPx = (10f * density).toInt().coerceAtLeast(1)

            var scrolled = false
            if (lastRawY < topEdge + zonePx && mainRecycler.canScrollVertically(-1)) {
                mainRecycler.scrollBy(0, -stepPx)
                scrolled = true
            } else if (lastRawY > bottomEdge - zonePx && mainRecycler.canScrollVertically(1)) {
                mainRecycler.scrollBy(0, stepPx)
                scrolled = true
            }
            if (scrolled) {
                evaluateMoveAt(lastRawX, lastRawY)
                handler.postDelayed(this, 16L)
            }
        }
    }

    init {
        dragHost.onDragMove = { rawX, rawY ->
            if (isDragging) {
                lastRawX = rawX
                lastRawY = rawY
                updateGhostPosition(rawX, rawY)
                evaluateMoveAt(rawX, rawY)
            }
        }
        dragHost.onDragEnd = { _, _, cancelled ->
            if (isDragging) {
                finishDrag(cancelled = cancelled)
            }
        }
        mainAdapter.isDragCurrentlyActive = { isDragging }
        toolsAdapter.isDragCurrentlyActive = { isDragging }
        mainAdapter.onActiveDragTouchForward = { ev -> handleTouchEvent(ev) }
        toolsAdapter.onActiveDragTouchForward = { ev -> handleTouchEvent(ev) }
    }

    fun startDrag(
        tileId: PrefsManager.SheetTileId,
        sourceTileView: View,
        rawX: Float,
        rawY: Float,
        fromToolsFolder: Boolean
    ) {
        if (isDragging || !sourceTileView.isAttachedToWindow || !dragLayer.isAttachedToWindow) return
        try {
            isDragging = true
            dragHost.isTileDragActive = true
            activeContainer = if (fromToolsFolder) DragContainer.TOOLS_FOLDER else DragContainer.MAIN_GRID
            draggedTileId = tileId
            hoveringToolsTile = false
            lastRawX = rawX
            lastRawY = rawY

            sourceTileView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)

            val tileLoc = IntArray(2)
            sourceTileView.getLocationOnScreen(tileLoc)
            grabOffsetX = rawX - tileLoc[0]
            grabOffsetY = rawY - tileLoc[1]

            val activeAdapter = if (fromToolsFolder) toolsAdapter else mainAdapter
            activeAdapter.draggedTileId = tileId
            val idx = activeAdapter.items.indexOf(tileId)
            if (idx >= 0) activeAdapter.notifyItemChanged(idx)

            val ghost = activeAdapter.buildFloatingGhostView(
                tileId,
                sourceTileView.width.coerceAtLeast((56 * density).toInt()),
                sourceTileView.height.coerceAtLeast((64 * density).toInt())
            )
            dragLayer.removeAllViews()
            dragLayer.addView(ghost)
            ghostView = ghost
            updateGhostPosition(rawX, rawY)

            if (activeContainer == DragContainer.MAIN_GRID) {
                handler.postDelayed(autoScrollRunnable, 16L)
            }
        } catch (e: Exception) {
            isDragging = false
            dragHost.isTileDragActive = false
            draggedTileId = null
            ghostView = null
            dragLayer.removeAllViews()
            LocalDebugLog.record(context, "ToolLongPress", e)
        }
    }

    fun handleTouchEvent(event: MotionEvent): Boolean {
        if (!isDragging) return false
        if (event.eventTime == lastEventTime && event.actionMasked == lastEventAction) {
            return true
        }
        lastEventTime = event.eventTime
        lastEventAction = event.actionMasked

        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                lastRawX = event.rawX
                lastRawY = event.rawY
                updateGhostPosition(event.rawX, event.rawY)
                evaluateMoveAt(event.rawX, event.rawY)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                finishDrag(cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL)
                return true
            }
        }
        return true
    }

    private fun updateGhostPosition(rawX: Float, rawY: Float) {
        val ghost = ghostView ?: return
        val layerLoc = IntArray(2)
        dragLayer.getLocationOnScreen(layerLoc)
        ghost.translationX = (rawX - grabOffsetX) - layerLoc[0]
        ghost.translationY = (rawY - grabOffsetY) - layerLoc[1]
    }

    private fun evaluateMoveAt(rawX: Float, rawY: Float) {
        val tileId = draggedTileId ?: return

        if (activeContainer == DragContainer.TOOLS_FOLDER) {
            val cardRect = screenRect(toolsCard)
            val pad = (10 * density).toInt()
            val outsideCard = rawX < cardRect.left - pad ||
                rawX > cardRect.right + pad ||
                rawY < cardRect.top - pad ||
                rawY > cardRect.bottom + pad
            if (outsideCard && isToolsFolderOpen()) {
                val targetIndex = findInsertIndexInMain(rawX, rawY)
                toolsAdapter.draggedTileId = null
                onDragOutFromToolsToMain(tileId, targetIndex)
                onCloseToolsFolderMidDrag()
                activeContainer = DragContainer.MAIN_GRID
                mainAdapter.draggedTileId = tileId
                val mIdx = mainAdapter.items.indexOf(tileId)
                if (mIdx >= 0) mainAdapter.notifyItemChanged(mIdx)
                handler.postDelayed(autoScrollRunnable, 16L)
                dragHost.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                return
            }
            reorderInsideRecycler(toolsRecycler, toolsAdapter, tileId, rawX, rawY, allowToolsDrop = false)
            return
        }

        if (activeContainer == DragContainer.MAIN_GRID) {
            reorderInsideRecycler(
                recycler = mainRecycler,
                adapter = mainAdapter,
                tileId = tileId,
                rawX = rawX,
                rawY = rawY,
                allowToolsDrop = tileId != PrefsManager.SheetTileId.TOOLS
            )
            handler.removeCallbacks(autoScrollRunnable)
            handler.postDelayed(autoScrollRunnable, 16L)
        }
    }

    private fun reorderInsideRecycler(
        recycler: RecyclerView,
        adapter: SheetTileGridAdapter,
        tileId: PrefsManager.SheetTileId,
        rawX: Float,
        rawY: Float,
        allowToolsDrop: Boolean
    ) {
        val rvLoc = IntArray(2)
        recycler.getLocationOnScreen(rvLoc)
        val localX = rawX - rvLoc[0]
        val localY = rawY - rvLoc[1]
        val child = recycler.findChildViewUnder(localX, localY)
        if (child == null) {
            if (hoveringToolsTile) {
                hoveringToolsTile = false
                mainAdapter.toolsHoverHighlighted = false
            }
            return
        }
        val targetPos = recycler.getChildAdapterPosition(child)
        val fromPos = adapter.items.indexOf(tileId)
        if (targetPos == RecyclerView.NO_POSITION || fromPos < 0 || targetPos !in adapter.items.indices) {
            return
        }

        val targetId = adapter.items[targetPos]
        if (allowToolsDrop && targetId == PrefsManager.SheetTileId.TOOLS) {
            val childRect = screenRect(child)
            val centerMarginX = childRect.width() * 0.16f
            val centerMarginY = childRect.height() * 0.16f
            val insideCore = rawX >= childRect.left + centerMarginX &&
                rawX <= childRect.right - centerMarginX &&
                rawY >= childRect.top + centerMarginY &&
                rawY <= childRect.bottom - centerMarginY
            if (insideCore) {
                if (!hoveringToolsTile) {
                    hoveringToolsTile = true
                    mainAdapter.toolsHoverHighlighted = true
                    recycler.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                return
            }
        }

        if (hoveringToolsTile) {
            hoveringToolsTile = false
            mainAdapter.toolsHoverHighlighted = false
        }

        if (targetPos != fromPos) {
            if (fromPos < targetPos) {
                for (i in fromPos until targetPos) {
                    Collections.swap(adapter.items, i, i + 1)
                }
            } else {
                for (i in fromPos downTo targetPos + 1) {
                    Collections.swap(adapter.items, i, i - 1)
                }
            }
            adapter.notifyItemMoved(fromPos, targetPos)
            recycler.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun findInsertIndexInMain(rawX: Float, rawY: Float): Int {
        val rvLoc = IntArray(2)
        mainRecycler.getLocationOnScreen(rvLoc)
        val child = mainRecycler.findChildViewUnder(rawX - rvLoc[0], rawY - rvLoc[1])
        if (child != null) {
            val pos = mainRecycler.getChildAdapterPosition(child)
            if (pos != RecyclerView.NO_POSITION) return pos
        }
        return mainAdapter.items.size
    }

    private fun finishDrag(cancelled: Boolean) {
        handler.removeCallbacks(autoScrollRunnable)
        val tileId = draggedTileId
        val droppedIntoTools = !cancelled &&
            activeContainer == DragContainer.MAIN_GRID &&
            hoveringToolsTile &&
            tileId != null &&
            tileId != PrefsManager.SheetTileId.TOOLS

        hoveringToolsTile = false
        mainAdapter.toolsHoverHighlighted = false
        mainAdapter.draggedTileId = null
        toolsAdapter.draggedTileId = null

        dragLayer.removeAllViews()
        ghostView = null
        isDragging = false
        dragHost.isTileDragActive = false
        activeContainer = DragContainer.NONE
        draggedTileId = null

        if (droppedIntoTools && tileId != null) {
            onMoveIntoTools(tileId)
        }

        mainAdapter.notifyDataSetChanged()
        toolsAdapter.notifyDataSetChanged()
        onLayoutChangedPersist()

        val dropHaptic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        dragHost.performHapticFeedback(dropHaptic)
    }

    fun cancelIfDragging() {
        if (isDragging) {
            finishDrag(cancelled = true)
        }
    }

    private fun screenRect(v: View): Rect {
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        return Rect(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height)
    }
}
