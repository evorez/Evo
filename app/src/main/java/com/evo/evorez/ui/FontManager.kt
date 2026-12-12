package com.evo.evorez.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.LayoutInflaterCompat
import com.evo.evorez.LocalDebugLog
import com.evo.evorez.PrefsManager
import com.evo.evorez.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object FontManager {

    private const val MAX_FONT_BYTES = 15L * 1024L * 1024L
    private const val TAG_KEEP_FONT = "keep_font"

    sealed interface ImportResult {
        data class Success(val path: String, val displayName: String) : ImportResult
        data class Failure(val message: String) : ImportResult
    }

    // 6 variant slots: weightBucket (0=400, 1=500, 2=700) * 2 + (1 if italic else 0)
    private data class CachedFont(
        val font: PrefsManager.AppFont,
        val customPath: String,
        val lastModified: Long,
        val variants: Array<Typeface>
    )

    @Volatile
    private var cached: CachedFont? = null

    fun invalidateCache() {
        cached = null
    }

    /**
     * Single central typeface resolver shared by Settings previews, LayoutInflater factory,
     * tree traversal, and explicit programmatic text styling.
     *
     * Weight mapping:
     * - API 28+ (Android 9+): preserves real 400 (Regular), 500 (Medium), and 700 (Bold).
     * - API 26-27 (Android 8.0/8.1): maps 500 (Medium) -> 400 (Regular) since Typeface.create(base, 500, false)
     *   is unavailable prior to API 28.
     */
    fun resolveTypeface(
        context: Context,
        font: PrefsManager.AppFont,
        weight: Int = 400,
        italic: Boolean = false
    ): Typeface {
        val normalizedWeight = normalizeWeight(weight)
        val effectiveWeight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            normalizedWeight
        } else {
            if (normalizedWeight >= 600) 700 else 400
        }

        return when (font) {
            PrefsManager.AppFont.SYSTEM_DEFAULT -> {
                when (effectiveWeight) {
                    700 -> Typeface.create(
                        Typeface.SANS_SERIF,
                        if (italic) Typeface.BOLD_ITALIC else Typeface.BOLD
                    ) ?: Typeface.DEFAULT_BOLD
                    500 -> Typeface.create(
                        "sans-serif-medium",
                        if (italic) Typeface.ITALIC else Typeface.NORMAL
                    ) ?: Typeface.DEFAULT
                    else -> if (italic) {
                        Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC) ?: Typeface.DEFAULT
                    } else {
                        Typeface.DEFAULT
                    }
                }
            }

            PrefsManager.AppFont.NEW_ROMAN -> {
                when (effectiveWeight) {
                    700 -> Typeface.create(
                        Typeface.SERIF,
                        if (italic) Typeface.BOLD_ITALIC else Typeface.BOLD
                    ) ?: Typeface.SERIF
                    500 -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        Typeface.create(Typeface.SERIF, 500, italic)
                    } else {
                        Typeface.SERIF
                    }
                    else -> if (italic) {
                        Typeface.create(Typeface.SERIF, Typeface.ITALIC) ?: Typeface.SERIF
                    } else {
                        Typeface.SERIF
                    }
                }
            }

            PrefsManager.AppFont.TYPEWRITER -> {
                // Courier Prime ships unmodified static Regular (400) and Bold (700) TTFs; map 500 -> 400.
                val resId = if (effectiveWeight >= 600) {
                    R.font.courier_prime_bold
                } else {
                    R.font.courier_prime_regular
                }
                val base = loadBundledFont(context, resId) ?: Typeface.MONOSPACE
                if (!italic) {
                    base
                } else {
                    val style = if (effectiveWeight >= 600) Typeface.BOLD_ITALIC else Typeface.ITALIC
                    Typeface.create(base, style) ?: base
                }
            }

            PrefsManager.AppFont.MODERN_DISPLAY -> {
                // Space Grotesk ships unmodified static Regular (400), Medium (500), and Bold (700) TTFs.
                val resId = when (effectiveWeight) {
                    700 -> R.font.space_grotesk_bold
                    500 -> R.font.space_grotesk_medium
                    else -> R.font.space_grotesk_regular
                }
                val base = loadBundledFont(context, resId) ?: Typeface.SANS_SERIF
                if (!italic) {
                    base
                } else {
                    val style = if (effectiveWeight >= 600) Typeface.BOLD_ITALIC else Typeface.ITALIC
                    Typeface.create(base, style) ?: base
                }
            }

            PrefsManager.AppFont.CUSTOM -> {
                val customPath = PrefsManager(context).customFontPath
                val custom = loadValidatedCustomTypeface(context, customPath)
                if (custom == null) {
                    // Missing/unreadable custom font: fall back in-memory without mutating SharedPreferences.
                    resolveTypeface(context, PrefsManager.AppFont.SYSTEM_DEFAULT, weight, italic)
                } else if (effectiveWeight == 400 && !italic) {
                    custom
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    Typeface.create(custom, effectiveWeight, italic)
                } else {
                    val style = (if (effectiveWeight >= 600) Typeface.BOLD else 0) or
                        (if (italic) Typeface.ITALIC else 0)
                    Typeface.create(custom, style) ?: custom
                }
            }
        }
    }

    fun getActiveTypeface(
        context: Context,
        style: Int = Typeface.NORMAL,
        weight: Int? = null
    ): Typeface {
        val prefs = PrefsManager(context)
        val appFont = prefs.appFont
        val customPath = prefs.customFontPath
        val lastModified = if (appFont == PrefsManager.AppFont.CUSTOM && customPath.isNotBlank()) {
            File(customPath).takeIf { it.isFile }?.lastModified() ?: -1L
        } else {
            0L
        }

        val resolvedWeight = normalizeWeight(weight ?: if ((style and Typeface.BOLD) != 0) 700 else 400)
        val italic = (style and Typeface.ITALIC) != 0
        val slot = variantSlot(resolvedWeight, italic)

        val current = cached
        if (current != null &&
            current.font == appFont &&
            current.customPath == customPath &&
            current.lastModified == lastModified
        ) {
            return current.variants[slot]
        }

        val variants = Array(6) { idx ->
            val w = when (idx / 2) {
                2 -> 700
                1 -> 500
                else -> 400
            }
            val isItalicVariant = (idx % 2) == 1
            resolveTypeface(context, appFont, w, isItalicVariant)
        }
        cached = CachedFont(appFont, customPath, lastModified, variants)
        return variants[slot]
    }

    fun getPreviewTypeface(
        context: Context,
        font: PrefsManager.AppFont,
        weight: Int = 400,
        italic: Boolean = false
    ): Typeface {
        return resolveTypeface(context, font, weight, italic)
    }

    fun applyTextStyle(
        tv: TextView,
        context: Context,
        weight: Int = 400,
        italic: Boolean = false
    ) {
        if (isFontLocked(tv)) return
        val normalizedWeight = normalizeWeight(weight)
        val baseline = resolveTypeface(context, PrefsManager.AppFont.SYSTEM_DEFAULT, normalizedWeight, italic)
        tv.setTag(R.id.tag_font_orig_typeface, baseline)
        applyTypefaceWithOriginal(tv, context, baseline, normalizedWeight, italic, context.javaClass.simpleName)
    }

    fun installFactory(activity: AppCompatActivity) {
        val inflater = LayoutInflater.from(activity)
        if (inflater.factory2 != null) return
        val screenName = activity.javaClass.simpleName
        LayoutInflaterCompat.setFactory2(inflater, object : LayoutInflater.Factory2 {
            override fun onCreateView(
                parent: View?,
                name: String,
                context: Context,
                attrs: AttributeSet
            ): View? {
                if (name == "WebView" || name == "android.webkit.WebView") {
                    return null
                }
                val view = try {
                    activity.delegate.createView(parent, name, context, attrs)
                } catch (t: Throwable) {
                    LocalDebugLog.record(
                        context.applicationContext,
                        "FontManager.delegateCreateView[$screenName:$name]",
                        t
                    )
                    null
                } ?: createFallbackView(context, name, attrs, screenName)

                if (view is TextView && view !is WebView && !isFontLocked(view)) {
                    applyTypefaceToTextView(view, context, screenName)
                }
                return view
            }

            override fun onCreateView(
                name: String,
                context: Context,
                attrs: AttributeSet
            ): View? = onCreateView(null, name, context, attrs)
        })
    }

    fun applyToViewTree(root: View?, context: Context, screenName: String = context.javaClass.simpleName) {
        if (root == null || root is WebView) return
        if (isFontLocked(root)) return
        if (root is TextView) {
            applyTypefaceToTextView(root, context, screenName)
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyToViewTree(root.getChildAt(i), context, screenName)
            }
        }
    }

    fun applyToDialog(dialog: AlertDialog, context: Context, screenName: String) {
        val decor = dialog.window?.decorView ?: return
        applyToViewTree(decor, context, screenName)
    }

    fun showStyled(
        builder: AlertDialog.Builder,
        context: Context,
        screenName: String = context.javaClass.simpleName
    ): AlertDialog {
        val dialog = builder.create()
        return showStyled(dialog, context, screenName)
    }

    fun showStyled(
        dialog: AlertDialog,
        context: Context,
        screenName: String = context.javaClass.simpleName
    ): AlertDialog {
        dialog.setOnShowListener {
            applyToDialog(dialog, context, screenName)
        }
        dialog.show()
        applyToDialog(dialog, context, screenName)
        return dialog
    }

    suspend fun importCustomFont(context: Context, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val displayName = resolveDisplayName(appContext, uri)
        val tempFile = File(appContext.cacheDir, "font_import_${System.currentTimeMillis()}.tmp")
        try {
            val resolver = appContext.contentResolver
            val input = resolver.openInputStream(uri)
                ?: return@withContext ImportResult.Failure("Invalid or unsupported font file")

            var totalBytes = 0L
            input.use { src ->
                FileOutputStream(tempFile).use { dst ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = src.read(buf)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > MAX_FONT_BYTES) {
                            throw IllegalArgumentException("Font file exceeds 15 MB limit")
                        }
                        dst.write(buf, 0, read)
                    }
                    dst.flush()
                }
            }

            if (totalBytes < 12L || !hasValidFontHeader(tempFile)) {
                throw IllegalArgumentException("File does not have a valid TTF/OTF header")
            }

            validateFontFile(tempFile)

            val fontsDir = File(appContext.filesDir, "fonts").apply { mkdirs() }
            val destFile = File(fontsDir, "custom_app_font.ttf")
            if (destFile.exists()) destFile.delete()
            tempFile.copyTo(destFile, overwrite = true)

            validateFontFile(destFile)

            val prefs = PrefsManager(appContext)
            prefs.customFontPath = destFile.absolutePath
            prefs.customFontName = displayName
            prefs.appFont = PrefsManager.AppFont.CUSTOM
            invalidateCache()

            ImportResult.Success(destFile.absolutePath, displayName)
        } catch (t: Throwable) {
            LocalDebugLog.record(appContext, "FontManager.import", t)
            val prefs = PrefsManager(appContext)
            val existing = prefs.customFontPath
            if (existing.isBlank() || !File(existing).isFile) {
                prefs.appFont = PrefsManager.AppFont.SYSTEM_DEFAULT
            }
            invalidateCache()
            ImportResult.Failure("Invalid or unsupported font file")
        } finally {
            try {
                if (tempFile.exists()) tempFile.delete()
            } catch (_: Throwable) {
            }
        }
    }

    private fun validateFontFile(file: File): Typeface {
        val validated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.Builder(file).build()
        } else {
            Typeface.createFromFile(file)
        } ?: throw IllegalStateException("Font decoder returned null")

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P && validated === Typeface.DEFAULT) {
            throw IllegalStateException("Font fell back to system default")
        }

        val probe = Paint().apply { typeface = validated }
        val hasUsableGlyphs = probe.hasGlyph("A") || probe.hasGlyph("a") || probe.hasGlyph("0")
        if (!hasUsableGlyphs && probe.measureText("M") <= 0f) {
            throw IllegalStateException("Font has no usable glyphs")
        }
        return validated
    }

    private fun loadBundledFont(context: Context, resId: Int): Typeface? {
        return try {
            ResourcesCompat.getFont(context, resId)
        } catch (t: Throwable) {
            LocalDebugLog.record(context.applicationContext, "FontManager.loadBundledFont", t)
            null
        }
    }

    private fun loadValidatedCustomTypeface(context: Context, path: String): Typeface? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.isFile || file.length() < 12L) return null
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Typeface.Builder(file).build()
            } else {
                Typeface.createFromFile(file)?.takeIf { it !== Typeface.DEFAULT }
            }
        } catch (t: Throwable) {
            LocalDebugLog.record(context.applicationContext, "FontManager.loadCustom", t)
            null
        }
    }

    private fun isFontLocked(view: View): Boolean {
        if (view.id == R.id.tvUnifiedEvoLabel) return true
        if (view.getTag(R.id.tag_keep_font) == true) return true
        return view.tag == TAG_KEEP_FONT
    }

    private fun applyTypefaceToTextView(tv: TextView, context: Context, screenName: String) {
        try {
            val orig = (tv.getTag(R.id.tag_font_orig_typeface) as? Typeface)
                ?: (tv.typeface ?: Typeface.DEFAULT).also { tv.setTag(R.id.tag_font_orig_typeface, it) }
            val origItalic = orig.isItalic
            val origWeight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                normalizeWeight(orig.weight)
            } else {
                if (orig.isBold) 700 else 400
            }
            applyTypefaceWithOriginal(tv, context, orig, origWeight, origItalic, screenName)
        } catch (t: Throwable) {
            LocalDebugLog.record(
                context.applicationContext,
                "FontManager.applyTypeface[$screenName:${tv.javaClass.simpleName}]",
                t
            )
        }
    }

    private fun applyTypefaceWithOriginal(
        tv: TextView,
        context: Context,
        orig: Typeface,
        origWeight: Int,
        origItalic: Boolean,
        screenName: String
    ) {
        try {
            val appFont = PrefsManager(context).appFont
            if (appFont == PrefsManager.AppFont.SYSTEM_DEFAULT) {
                val hadFlags = tv.paint.isFakeBoldText || tv.paint.textSkewX != 0f
                tv.paint.setFakeBoldText(false)
                tv.paint.setTextSkewX(0f)
                if (tv.typeface != orig) {
                    tv.typeface = orig
                } else if (hadFlags) {
                    tv.invalidate()
                }
                return
            }

            val desired = getActiveTypeface(
                context = context,
                style = if (origItalic) Typeface.ITALIC else Typeface.NORMAL,
                weight = origWeight
            )
            // Avoid double Typeface.create via 2-arg setTypeface(tf, style); never enable fakeBold when real bold is present.
            val needsFakeBold = origWeight >= 600 && !desired.isBold
            val needsSkew = origItalic && !desired.isItalic
            val expectedSkew = if (needsSkew) -0.25f else 0f
            val flagsChanged = tv.paint.isFakeBoldText != needsFakeBold || tv.paint.textSkewX != expectedSkew
            tv.paint.setFakeBoldText(needsFakeBold)
            tv.paint.setTextSkewX(expectedSkew)
            if (tv.typeface != desired) {
                tv.typeface = desired
            } else if (flagsChanged) {
                tv.invalidate()
            }
        } catch (t: Throwable) {
            LocalDebugLog.record(
                context.applicationContext,
                "FontManager.applyTypeface[$screenName:${tv.javaClass.simpleName}]",
                t
            )
        }
    }

    private fun normalizeWeight(weight: Int): Int {
        return when {
            weight >= 600 -> 700
            weight >= 450 -> 500
            else -> 400
        }
    }

    private fun variantSlot(normalizedWeight: Int, italic: Boolean): Int {
        val wIdx = when (normalizedWeight) {
            700 -> 2
            500 -> 1
            else -> 0
        }
        return wIdx * 2 + (if (italic) 1 else 0)
    }

    private fun createFallbackView(
        context: Context,
        name: String,
        attrs: AttributeSet,
        screenName: String
    ): View? {
        if (name == "view" || name == "fragment") return null
        val fullName = if ('.' !in name) {
            val prefix = when (name) {
                "View", "ViewStub", "SurfaceView", "TextureView" -> "android.view."
                else -> "android.widget."
            }
            prefix + name
        } else {
            name
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Pass the inflation context directly so dialog ContextThemeWrapper never collides with Activity inflater constructor args.
                LayoutInflater.from(context).createView(context, fullName, null, attrs)
            } else if ('.' in name) {
                val clazz = context.classLoader.loadClass(fullName)
                if (!View::class.java.isAssignableFrom(clazz)) return null
                val ctor = clazz.getConstructor(Context::class.java, AttributeSet::class.java)
                ctor.newInstance(context, attrs) as? View
            } else {
                // Let the active LayoutInflater construct bare framework tags with its own mConstructorArgs[0].
                null
            }
        } catch (t: Throwable) {
            LocalDebugLog.record(
                context.applicationContext,
                "FontManager.createFallbackView[$screenName:$fullName]",
                t
            )
            null
        }
    }

    private fun hasValidFontHeader(file: File): Boolean {
        return try {
            file.inputStream().use { ins ->
                val header = ByteArray(4)
                if (ins.read(header) < 4) return false
                val b0 = header[0].toInt() and 0xFF
                val b1 = header[1].toInt() and 0xFF
                val b2 = header[2].toInt() and 0xFF
                val b3 = header[3].toInt() and 0xFF
                val isTrueType = b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00
                val tag = String(header, Charsets.US_ASCII)
                isTrueType || tag == "OTTO" || tag == "true" || tag == "typ1" || tag == "ttcf"
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = c.getString(idx)?.trim().orEmpty()
                        if (name.isNotBlank()) return name
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Custom Font"
    }
}
