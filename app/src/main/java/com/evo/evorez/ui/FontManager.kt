package com.evo.evorez.ui

import android.content.Context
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
import androidx.core.view.LayoutInflaterCompat
import com.evo.evorez.LocalDebugLog
import com.evo.evorez.PrefsManager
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

    private data class CachedFont(
        val font: PrefsManager.AppFont,
        val customPath: String,
        val lastModified: Long,
        val variants: Array<Typeface>
    )

    @Volatile
    private var cached: CachedFont? = null

    private val modernDisplayBase: Typeface by lazy {
        try {
            Typeface.create("sans-serif-condensed", Typeface.NORMAL) ?: Typeface.SANS_SERIF
        } catch (_: Throwable) {
            Typeface.SANS_SERIF
        }
    }

    fun invalidateCache() {
        cached = null
    }

    fun getActiveTypeface(context: Context, style: Int = Typeface.NORMAL): Typeface {
        val prefs = PrefsManager(context)
        val appFont = prefs.appFont
        val customPath = prefs.customFontPath
        val lastModified = if (appFont == PrefsManager.AppFont.CUSTOM && customPath.isNotBlank()) {
            File(customPath).takeIf { it.isFile }?.lastModified() ?: -1L
        } else {
            0L
        }

        val current = cached
        if (current != null &&
            current.font == appFont &&
            current.customPath == customPath &&
            current.lastModified == lastModified
        ) {
            return current.variants[styleIndex(style)]
        }

        val base = resolveBaseTypeface(context, prefs, appFont, customPath)
        val variants = Array(4) { idx ->
            try {
                Typeface.create(base, idx) ?: base
            } catch (_: Throwable) {
                base
            }
        }
        cached = CachedFont(appFont, customPath, lastModified, variants)
        return variants[styleIndex(style)]
    }

    fun getPreviewTypeface(context: Context, font: PrefsManager.AppFont): Typeface {
        return when (font) {
            PrefsManager.AppFont.SYSTEM_DEFAULT -> Typeface.DEFAULT
            PrefsManager.AppFont.NEW_ROMAN -> Typeface.SERIF
            PrefsManager.AppFont.TYPEWRITER -> Typeface.MONOSPACE
            PrefsManager.AppFont.MODERN_DISPLAY -> modernDisplayBase
            PrefsManager.AppFont.CUSTOM -> {
                val path = PrefsManager(context).customFontPath
                loadValidatedCustomTypeface(context, path) ?: Typeface.DEFAULT
            }
        }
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

                if (view is TextView && view !is WebView && view.tag != TAG_KEEP_FONT) {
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
        if (root.tag == TAG_KEEP_FONT) return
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

            // Native Typeface validation: throws RuntimeException on corrupt/truncated fonts
            val validated = Typeface.createFromFile(tempFile)
                ?: throw IllegalStateException("Typeface.createFromFile returned null")
            if (validated == Typeface.DEFAULT) {
                // Ensure the file actually exists and parsed cleanly
                throw IllegalStateException("Font could not be decoded")
            }

            val fontsDir = File(appContext.filesDir, "fonts").apply { mkdirs() }
            val destFile = File(fontsDir, "custom_app_font.ttf")
            if (destFile.exists()) destFile.delete()
            tempFile.copyTo(destFile, overwrite = true)

            // Re-validate final destination file before persisting preference
            Typeface.createFromFile(destFile)
                ?: throw IllegalStateException("Destination font validation failed")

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

    private fun resolveBaseTypeface(
        context: Context,
        prefs: PrefsManager,
        appFont: PrefsManager.AppFont,
        customPath: String
    ): Typeface {
        return when (appFont) {
            PrefsManager.AppFont.SYSTEM_DEFAULT -> Typeface.DEFAULT
            PrefsManager.AppFont.NEW_ROMAN -> Typeface.SERIF
            PrefsManager.AppFont.TYPEWRITER -> Typeface.MONOSPACE
            PrefsManager.AppFont.MODERN_DISPLAY -> modernDisplayBase
            PrefsManager.AppFont.CUSTOM -> {
                val loaded = loadValidatedCustomTypeface(context, customPath)
                if (loaded != null) {
                    loaded
                } else {
                    prefs.appFont = PrefsManager.AppFont.SYSTEM_DEFAULT
                    Typeface.DEFAULT
                }
            }
        }
    }

    private fun loadValidatedCustomTypeface(context: Context, path: String): Typeface? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.isFile || file.length() < 12L) return null
        return try {
            Typeface.createFromFile(file)
        } catch (t: Throwable) {
            LocalDebugLog.record(context.applicationContext, "FontManager.loadCustom", t)
            null
        }
    }

    private fun applyTypefaceToTextView(tv: TextView, context: Context, screenName: String) {
        // TODO: Backstop guard if an OEM/custom TextView subclass throws when applying a typeface; skip only this view.
        try {
            val style = tv.typeface?.style ?: Typeface.NORMAL
            val desired = getActiveTypeface(context, style)
            if (tv.typeface != desired) {
                tv.setTypeface(desired, style)
            }
        } catch (t: Throwable) {
            LocalDebugLog.record(
                context.applicationContext,
                "FontManager.applyTypeface[$screenName:${tv.javaClass.simpleName}]",
                t
            )
        }
    }

    private fun styleIndex(style: Int): Int {
        return when (style and Typeface.BOLD_ITALIC) {
            Typeface.BOLD -> 1
            Typeface.ITALIC -> 2
            Typeface.BOLD_ITALIC -> 3
            else -> 0
        }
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
