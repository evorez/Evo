package com.evo.evorez.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.evo.evorez.PrefsManager

data class SheetTileSpec(
    val id: PrefsManager.SheetTileId,
    val title: String,
    val iconRes: Int,
    val isToggle: Boolean = false,
    val isChecked: Boolean = false,
    val fixedTint: Int? = null
)

/**
 * Static, reliable grid adapter for the bottom-sheet menu and fixed Tools folder.
 * Drag-and-drop reordering and long-press edit mode are intentionally omitted.
 */
class SheetTileGridAdapter(
    private val context: Context,
    private val tileSpecProvider: (PrefsManager.SheetTileId) -> SheetTileSpec,
    private val toolsPreviewProvider: () -> List<PrefsManager.SheetTileId>,
    private val themeProvider: () -> ThemeSnapshot,
    private val onTileClick: (PrefsManager.SheetTileId) -> Unit
) : RecyclerView.Adapter<SheetTileGridAdapter.TileViewHolder>() {

    data class ThemeSnapshot(
        val isDark: Boolean,
        val isIncognito: Boolean,
        val primaryText: Int,
        val secondaryText: Int,
        val accentColor: Int
    )

    val items = mutableListOf<PrefsManager.SheetTileId>()

    inner class TileViewHolder(val root: LinearLayout) : RecyclerView.ViewHolder(root) {
        val iconBox: FrameLayout = FrameLayout(context)
        val label: TextView = TextView(context)
        var boundTileId: PrefsManager.SheetTileId? = null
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

    override fun onBindViewHolder(holder: TileViewHolder, position: Int) {
        val id = items[position]
        holder.boundTileId = id
        val spec = tileSpecProvider(id)
        val theme = themeProvider()
        val density = context.resources.displayMetrics.density

        populateTileVisuals(
            iconBox = holder.iconBox,
            label = holder.label,
            spec = spec,
            theme = theme,
            toolsPreview = if (id == PrefsManager.SheetTileId.TOOLS) toolsPreviewProvider() else emptyList(),
            density = density
        )

        holder.root.isClickable = true
        holder.root.isFocusable = true
        holder.root.setOnClickListener { v ->
            if (!v.isAttachedToWindow) return@setOnClickListener
            val currentId = holder.boundTileId ?: return@setOnClickListener
            onTileClick(currentId)
        }
    }

    private fun populateTileVisuals(
        iconBox: FrameLayout,
        label: TextView,
        spec: SheetTileSpec,
        theme: ThemeSnapshot,
        toolsPreview: List<PrefsManager.SheetTileId>,
        density: Float
    ) {
        iconBox.removeAllViews()
        label.text = spec.title
        label.setTextColor(theme.secondaryText)

        if (spec.id == PrefsManager.SheetTileId.TOOLS) {
            iconBox.background = EvoGlassHelper.makeGlassSurface(
                context = context,
                isDark = theme.isDark,
                cornerDp = 14f,
                accentColor = theme.accentColor,
                borderAlpha = 52,
                isIncognito = theme.isIncognito,
                fillOverride = if (theme.isDark) {
                    Color.argb(46, 255, 255, 255)
                } else {
                    Color.argb(38, 120, 120, 128)
                }
            )
            val previewGrid = LinearLayout(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                val pad = (6 * density).toInt()
                setPadding(pad, pad, pad, pad)
            }
            val topPreview = toolsPreview.take(4)
            for (r in 0 until 2) {
                val row = LinearLayout(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        0,
                        1f
                    )
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                for (c in 0 until 2) {
                    val idx = r * 2 + c
                    val cellId = topPreview.getOrNull(idx)
                    val cellSpec = cellId?.let { tileSpecProvider(it) }
                    val miniIcon = ImageView(context).apply {
                        val sz = (12 * density).toInt()
                        layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                            marginStart = (1.5f * density).toInt()
                            marginEnd = (1.5f * density).toInt()
                        }
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        if (cellSpec != null) {
                            setImageResource(cellSpec.iconRes)
                            imageTintList = ColorStateList.valueOf(cellSpec.fixedTint ?: theme.primaryText)
                        } else {
                            setImageDrawable(null)
                        }
                    }
                    row.addView(miniIcon)
                }
                previewGrid.addView(row)
            }
            iconBox.addView(previewGrid)
            return
        }

        val activeBgAlpha = if (theme.isDark) 58 else 42
        val defaultFill = if (theme.isDark) Color.argb(30, 255, 255, 255) else Color.argb(24, 0, 0, 0)
        val iconColor = when {
            spec.fixedTint != null -> spec.fixedTint
            spec.isToggle && spec.isChecked -> theme.accentColor
            else -> theme.primaryText
        }
        iconBox.background = if (spec.isToggle && spec.isChecked) {
            EvoGlassHelper.makeGlassSurface(
                context = context,
                isDark = theme.isDark,
                cornerDp = 14f,
                accentColor = theme.accentColor,
                borderAlpha = 115,
                isIncognito = theme.isIncognito,
                fillOverride = Color.argb(
                    activeBgAlpha,
                    Color.red(theme.accentColor),
                    Color.green(theme.accentColor),
                    Color.blue(theme.accentColor)
                )
            )
        } else {
            EvoGlassHelper.makeGlassSurface(
                context = context,
                isDark = theme.isDark,
                cornerDp = 14f,
                accentColor = spec.fixedTint ?: theme.accentColor,
                borderAlpha = if (theme.isDark) 36 else 22,
                isIncognito = theme.isIncognito,
                fillOverride = defaultFill
            )
        }
        val iv = ImageView(context).apply {
            val iconSize = (20 * density).toInt()
            layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageResource(spec.iconRes)
            imageTintList = ColorStateList.valueOf(iconColor)
        }
        iconBox.addView(iv)
    }
}
