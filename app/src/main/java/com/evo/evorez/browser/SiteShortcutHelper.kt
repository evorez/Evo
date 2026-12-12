package com.evo.evorez.browser

import android.app.AppOpsManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Process
import android.webkit.WebView
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.IconCompat
import com.evo.evorez.BrowserActivity
import com.evo.evorez.net.SecureDnsEngine
import com.evo.evorez.profiles.ProfileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import kotlin.coroutines.resume

object SiteShortcutHelper {

    private const val ADAPTIVE_CANVAS_PX = 192
    private const val MAX_ICON_BYTES = 512 * 1024
    private const val MAX_MANIFEST_BYTES = 256 * 1024

    data class IconCandidates(
        val manifestUrl: String? = null,
        val appleTouchIcons: List<String> = emptyList(),
        val favicons: List<String> = emptyList()
    )

    fun sanitizeHttpUrl(raw: String?): String? {
        val candidate = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            val uri = Uri.parse(candidate)
            val scheme = uri.scheme?.lowercase(Locale.US)
            val host = uri.host
            if ((scheme == "http" || scheme == "https") && !host.isNullOrBlank()) {
                candidate
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun defaultLabelForSite(title: String?, url: String): String {
        val cleanedTitle = title?.trim()?.takeIf {
            it.isNotBlank() &&
                !it.equals("about:blank", ignoreCase = true) &&
                !it.startsWith("http://", ignoreCase = true) &&
                !it.startsWith("https://", ignoreCase = true)
        }
        if (cleanedTitle != null) return cleanedTitle.take(40)
        return try {
            Uri.parse(url).host?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: "Website"
        } catch (_: Exception) {
            "Website"
        }
    }

    fun shortcutIdForUrl(safeUrl: String, profileId: String = ProfileManager.DEFAULT_PROFILE_ID): String {
        val cleanProfile = ProfileManager.sanitizeProfileId(profileId)
        val key = if (cleanProfile == ProfileManager.DEFAULT_PROFILE_ID) safeUrl else "$cleanProfile|$safeUrl"
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "site_${hex.take(16)}"
    }

    fun findPinnedShortcut(context: Context, shortcutId: String): ShortcutInfoCompat? {
        return try {
            ShortcutManagerCompat.getShortcuts(
                context,
                ShortcutManagerCompat.FLAG_MATCH_PINNED
            ).firstOrNull { it.id == shortcutId }
        } catch (_: Exception) {
            null
        }
    }

    fun buildExplicitSiteIntent(
        context: Context,
        safeUrl: String,
        profileId: String = ProfileManager.DEFAULT_PROFILE_ID
    ): Intent {
        val cleanProfile = ProfileManager.sanitizeProfileId(profileId)
        return Intent(context, BrowserActivity::class.java).apply {
            action = BrowserActivity.ACTION_OPEN_SHORTCUT_SITE
            putExtra(BrowserActivity.EXTRA_URL, safeUrl)
            if (cleanProfile != ProfileManager.DEFAULT_PROFILE_ID) {
                putExtra(ProfileManager.EXTRA_PROFILE_ID, cleanProfile)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    }

    fun buildShortcutInfo(
        context: Context,
        shortcutId: String,
        label: String,
        safeUrl: String,
        adaptiveBitmap: Bitmap,
        profileId: String = ProfileManager.DEFAULT_PROFILE_ID
    ): ShortcutInfoCompat {
        val shortLabel = label.trim().ifBlank { defaultLabelForSite(null, safeUrl) }.take(28)
        val longLabel = label.trim().ifBlank { defaultLabelForSite(null, safeUrl) }.take(64)
        return ShortcutInfoCompat.Builder(context, shortcutId)
            .setShortLabel(shortLabel)
            .setLongLabel(longLabel)
            .setIcon(IconCompat.createWithAdaptiveBitmap(adaptiveBitmap))
            .setIntent(buildExplicitSiteIntent(context, safeUrl, profileId))
            .build()
    }

    fun createPinCallbackSender(context: Context, requestCode: Int): PendingIntent {
        val callbackIntent = Intent(context, BrowserActivity::class.java).apply {
            action = BrowserActivity.ACTION_SHORTCUT_PIN_RESULT
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getActivity(context, requestCode, callbackIntent, flags)
    }

    fun isXiaomiOrHyperOsDevice(): Boolean {
        val m = Build.MANUFACTURER.lowercase(Locale.US)
        val b = Build.BRAND.lowercase(Locale.US)
        return m.contains("xiaomi") || b.contains("xiaomi") || b.contains("redmi") || b.contains("poco")
    }

    /**
     * Best-effort check for Xiaomi MIUI/HyperOS hidden AppOps op 10017 (OP_INSTALL_SHORTCUT).
     * Returns true = allowed, false = denied, null = unverifiable on this build/ROM.
     */
    fun checkXiaomiShortcutOp(context: Context): Boolean? {
        if (!isXiaomiOrHyperOsDevice()) return null
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return null
            val method = AppOpsManager::class.java.getMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java
            )
            val mode = method.invoke(appOps, 10017, Process.myUid(), context.packageName) as? Int
            when (mode) {
                AppOpsManager.MODE_ALLOWED -> true
                AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED, 4 /* MODE_ASK */ -> false
                else -> null
            }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun extractIconCandidatesFromWebView(webView: WebView): IconCandidates =
        suspendCancellableCoroutine { cont ->
            val js = """
                (function() {
                    try {
                        var manifestEl = document.querySelector('link[rel="manifest"]');
                        var manifestUrl = manifestEl && manifestEl.href ? manifestEl.href : null;
                        function parseSize(el) {
                            var s = el.getAttribute('sizes') || '';
                            var m = s.match(/(\d+)\s*x\s*(\d+)/i);
                            return m ? parseInt(m[1], 10) : 0;
                        }
                        var apple = [];
                        var fav = [];
                        var links = document.querySelectorAll('link[rel]');
                        for (var i = 0; i < links.length; i++) {
                            var el = links[i];
                            var rel = (el.getAttribute('rel') || '').toLowerCase();
                            var href = el.href || '';
                            if (!href) continue;
                            if (rel.indexOf('apple-touch-icon') !== -1) {
                                apple.push({ href: href, sz: parseSize(el) });
                            } else if (rel === 'icon' || rel === 'shortcut icon' || rel.indexOf(' icon') !== -1) {
                                fav.push({ href: href, sz: parseSize(el) });
                            }
                        }
                        apple.sort(function(a, b) { return b.sz - a.sz; });
                        fav.sort(function(a, b) { return b.sz - a.sz; });
                        return JSON.stringify({
                            manifest: manifestUrl,
                            apple: apple.map(function(x) { return x.href; }),
                            fav: fav.map(function(x) { return x.href; })
                        });
                    } catch (e) {
                        return '{}';
                    }
                })();
            """.trimIndent()
            try {
                webView.evaluateJavascript(js) { raw ->
                    if (!cont.isActive) return@evaluateJavascript
                    val parsed = parseJsCandidates(raw)
                    cont.resume(parsed)
                }
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(IconCandidates())
            }
        }

    private fun parseJsCandidates(raw: String?): IconCandidates {
        if (raw.isNullOrBlank() || raw == "null") return IconCandidates()
        return try {
            val unescaped = if (raw.startsWith("\"") && raw.endsWith("\"")) {
                JSONObject("{\"v\":$raw}").getString("v")
            } else {
                raw
            }
            val obj = JSONObject(unescaped)
            val manifest = obj.optString("manifest", "").takeIf { it.isNotBlank() && it != "null" }
            val apple = mutableListOf<String>()
            obj.optJSONArray("apple")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { apple.add(it) }
                }
            }
            val fav = mutableListOf<String>()
            obj.optJSONArray("fav")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { fav.add(it) }
                }
            }
            IconCandidates(manifest, apple, fav)
        } catch (_: Exception) {
            IconCandidates()
        }
    }

    /**
     * Resolves the best shortcut icon following priority:
     * 1. Manifest icon / apple-touch-icon
     * 2. Favicon (DOM link / WebView favicon / cached favicon / /favicon.ico)
     * 3. Generated letter icon on accent color
     * Returned bitmap is adaptive-safe (192x192 with safe inset padding).
     */
    suspend fun resolveAdaptiveSiteBitmap(
        safeUrl: String,
        title: String,
        accentColor: Int,
        candidates: IconCandidates,
        webViewFavicon: Bitmap?,
        cachedFavicon: Bitmap?
    ): Bitmap = withContext(Dispatchers.IO) {
        val manifestIconUrls = candidates.manifestUrl
            ?.let { sanitizeHttpUrl(it) }
            ?.let { fetchManifestIconUrls(it) }
            .orEmpty()

        val tier1Urls = (manifestIconUrls + candidates.appleTouchIcons)
            .mapNotNull { sanitizeHttpUrl(it) }
            .distinct()
        for (iconUrl in tier1Urls) {
            val bmp = fetchDownsampledBitmap(iconUrl)
            if (bmp != null) {
                return@withContext wrapAdaptiveSafeIcon(bmp)
            }
        }

        val hostRootFavicon = try {
            val u = Uri.parse(safeUrl)
            "${u.scheme}://${u.authority}/favicon.ico"
        } catch (_: Exception) {
            null
        }
        val tier2Urls = (candidates.favicons + listOfNotNull(hostRootFavicon))
            .mapNotNull { sanitizeHttpUrl(it) }
            .distinct()
        for (iconUrl in tier2Urls) {
            val bmp = fetchDownsampledBitmap(iconUrl)
            if (bmp != null) {
                return@withContext wrapAdaptiveSafeIcon(bmp)
            }
        }

        val existingFavicon = webViewFavicon?.takeIf { !it.isRecycled }
            ?: cachedFavicon?.takeIf { !it.isRecycled }
        if (existingFavicon != null) {
            return@withContext wrapAdaptiveSafeIcon(existingFavicon)
        }

        generateAdaptiveLetterIcon(title, safeUrl, accentColor)
    }

    private fun fetchManifestIconUrls(manifestUrl: String): List<String> {
        val bytes = fetchBytesBounded(manifestUrl, MAX_MANIFEST_BYTES, 3500) ?: return emptyList()
        return try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            val icons = json.optJSONArray("icons") ?: return emptyList()
            val scored = mutableListOf<Pair<Int, String>>()
            val baseUrl = URL(manifestUrl)
            for (i in 0 until icons.length()) {
                val item = icons.optJSONObject(i) ?: continue
                val src = item.optString("src", "").trim()
                if (src.isBlank()) continue
                val type = item.optString("type", "").lowercase(Locale.US)
                if (type.contains("svg") || src.endsWith(".svg", ignoreCase = true)) continue
                val resolved = URL(baseUrl, src).toString()
                val sizeMatch = Regex("""(\d+)\s*x\s*\d+""").find(item.optString("sizes", ""))
                val sizeScore = sizeMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 64
                scored.add(sizeScore to resolved)
            }
            scored.sortedByDescending { it.first }.map { it.second }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchDownsampledBitmap(iconUrl: String): Bitmap? {
        val bytes = fetchBytesBounded(iconUrl, MAX_ICON_BYTES, 4000) ?: return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while ((bounds.outWidth / sample) > ADAPTIVE_CANVAS_PX * 2 ||
                (bounds.outHeight / sample) > ADAPTIVE_CANVAS_PX * 2
            ) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchBytesBounded(urlStr: String, maxBytes: Int, timeoutMs: Int): ByteArray? {
        return try {
            val conn = SecureDnsEngine.openConnection(urlStr).apply {
                instanceFollowRedirects = true
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", "Evo-Browser")
            }
            try {
                if (conn.responseCode !in 200..299) return null
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                conn.inputStream.use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        total += read
                        if (total > maxBytes) return null
                        out.write(buf, 0, read)
                    }
                }
                out.toByteArray()
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Places the site icon inside the inner safe zone (62% of the adaptive 192x192 canvas, ~22% padding
     * on each side) over a crisp rounded/neutral backdrop so launcher masks never crop edges.
     */
    private fun wrapAdaptiveSafeIcon(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(ADAPTIVE_CANVAS_PX, ADAPTIVE_CANVAS_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bgColor = pickAdaptiveBackdropColor(source)
        canvas.drawColor(bgColor)

        val safeBoxSize = (ADAPTIVE_CANVAS_PX * 0.56f).toInt() // ~108px inside 192px adaptive canvas
        val left = (ADAPTIVE_CANVAS_PX - safeBoxSize) / 2
        val destRect = Rect(left, left, left + safeBoxSize, left + safeBoxSize)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, null, destRect, paint)
        return out
    }

    private fun pickAdaptiveBackdropColor(bmp: Bitmap): Int {
        return try {
            val cx = (bmp.width / 2).coerceIn(0, bmp.width - 1)
            val cy = (bmp.height / 2).coerceIn(0, bmp.height - 1)
            val center = bmp.getPixel(cx, cy)
            val lum = ColorUtils.calculateLuminance(center)
            if (lum > 0.72) Color.parseColor("#1C1C1E") else Color.WHITE
        } catch (_: Exception) {
            Color.WHITE
        }
    }

    fun generateAdaptiveLetterIcon(title: String, safeUrl: String, accentColor: Int): Bitmap {
        val label = defaultLabelForSite(title, safeUrl)
        val ch = label.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "E"
        val bg = if (ColorUtils.calculateLuminance(accentColor) > 0.85) {
            Color.parseColor("#1C1C1E")
        } else {
            accentColor
        }
        val fg = if (ColorUtils.calculateContrast(Color.WHITE, bg) >= 3.0) {
            Color.WHITE
        } else {
            Color.parseColor("#111114")
        }

        val out = Bitmap.createBitmap(ADAPTIVE_CANVAS_PX, ADAPTIVE_CANVAS_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(bg)

        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg
            textSize = ADAPTIVE_CANVAS_PX * 0.38f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        val center = ADAPTIVE_CANVAS_PX / 2f
        canvas.drawText(ch, center, center - (tp.descent() + tp.ascent()) / 2f, tp)
        return out
    }
}
