package com.evo.evorez.browser

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.WebView
import com.evo.evorez.PrefsManager
import com.evo.evorez.net.SecureDnsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object BrowserExtrasHelper {

    data class SniffedMedia(
        val url: String,
        val fileName: String,
        val mimeType: String
    )

    fun enterReaderMode(webView: WebView, isDark: Boolean, fontSizePercent: Int) {
        val bg = if (isDark) "#000000" else "#FFFFFF"
        val fg = if (isDark) "#EAEAEF" else "#18181B"
        val sub = if (isDark) "#A1A1AA" else "#52525B"
        val fontPx = (17 * fontSizePercent) / 100
        val js = """
            (function() {
                if (window.__evoReaderActive) return;
                window.__evoReaderActive = true;
                var title = document.title || location.hostname;
                var candidate = document.querySelector('article, main, [role="main"], .post-content, .article-body, .entry-content');
                if (!candidate) {
                    var best = document.body;
                    var bestScore = 0;
                    var blocks = document.querySelectorAll('div, section');
                    for (var i = 0; i < blocks.length; i++) {
                        var pCount = blocks[i].querySelectorAll('p').length;
                        if (pCount > bestScore) { bestScore = pCount; best = blocks[i]; }
                    }
                    candidate = best;
                }
                var clone = candidate ? candidate.cloneNode(true) : document.body.cloneNode(true);
                var junk = clone.querySelectorAll('script, style, nav, aside, footer, header, form, iframe, .ad, .ads, [class*="promo"], [class*="share"]');
                for (var j = 0; j < junk.length; j++) junk[j].remove();
                var contentHtml = clone.innerHTML || '<p>No readable article found on this page.</p>';
                document.documentElement.innerHTML =
                    '<head><meta name="viewport" content="width=device-width, initial-scale=1.0">' +
                    '<style>body{background:$bg;color:$fg;font-family:-apple-system,BlinkMacSystemFont,sans-serif;' +
                    'font-size:${fontPx}px;line-height:1.68;max-width:720px;margin:0 auto;padding:24px 20px 80px;}' +
                    'h1,h2,h3{line-height:1.28;margin-top:1.4em;}img{max-width:100%;height:auto;border-radius:12px;}' +
                    'a{color:#4F8EF7;}blockquote{border-left:3px solid $sub;padding-left:14px;color:$sub;margin-left:0;}' +
                    '.evo-reader-meta{color:$sub;font-size:13px;margin-bottom:20px;}</style></head>' +
                    '<body><h1>' + title.replace(/</g,'&lt;') + '</h1>' +
                    '<div class="evo-reader-meta">Reader View • ' + location.hostname + '</div>' +
                    contentHtml + '</body>';
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    fun fetchPageSource(webView: WebView, onReady: (String) -> Unit) {
        webView.evaluateJavascript("document.documentElement.outerHTML") { raw ->
            if (raw == null || raw == "null") {
                onReady("")
                return@evaluateJavascript
            }
            val decoded = try {
                JSONObject("{\"s\":$raw}").getString("s")
            } catch (_: Exception) {
                raw.trim('"')
            }
            onReady(decoded)
        }
    }

    fun scanPageMedia(webView: WebView, onFound: (List<SniffedMedia>) -> Unit) {
        val js = """
            (function() {
                var urls = [];
                function pushUrl(u) {
                    if (!u || typeof u !== 'string') return;
                    if (u.startsWith('http://') || u.startsWith('https://')) {
                        if (urls.indexOf(u) === -1) urls.push(u);
                    }
                }
                var els = document.querySelectorAll('video, audio, source');
                for (var i = 0; i < els.length; i++) {
                    pushUrl(els[i].currentSrc || els[i].src);
                }
                if (performance && performance.getEntriesByType) {
                    var res = performance.getEntriesByType('resource');
                    for (var j = 0; j < res.length; j++) {
                        var n = res[j].name || '';
                        if (/\.(mp4|webm|mov|m3u8|mp3|m4a|wav|ogg)(\?|$)/i.test(n)) {
                            pushUrl(n);
                        }
                    }
                }
                return JSON.stringify(urls.slice(0, 25));
            })();
        """.trimIndent()

        webView.evaluateJavascript(js) { raw ->
            val list = mutableListOf<SniffedMedia>()
            try {
                val decoded = JSONObject("{\"a\":$raw}").getString("a")
                val arr = JSONArray(decoded)
                for (i in 0 until arr.length()) {
                    val u = arr.optString(i)
                    if (u.isBlank()) continue
                    val cleanName = Uri.parse(u).lastPathSegment?.takeIf { it.isNotBlank() }
                        ?: "media_${System.currentTimeMillis()}_$i.mp4"
                    val lower = u.lowercase()
                    val mime = when {
                        lower.contains(".mp3") -> "audio/mpeg"
                        lower.contains(".m4a") -> "audio/mp4"
                        lower.contains(".ogg") -> "audio/ogg"
                        lower.contains(".webm") -> "video/webm"
                        lower.contains(".m3u8") -> "application/x-mpegURL"
                        else -> "video/mp4"
                    }
                    list.add(SniffedMedia(u, cleanName, mime))
                }
            } catch (_: Exception) {
            }
            onFound(list)
        }
    }

    suspend fun captureFullPageScreenshot(context: Context, webView: WebView): Uri? {
        val bitmap: Bitmap = withContext(Dispatchers.Main) {
            val width = webView.width.coerceAtLeast(1)
            @Suppress("DEPRECATION")
            val scale = webView.scale
            val fullHeight = (webView.contentHeight * scale).toInt()
                .coerceIn(webView.height.coerceAtLeast(1), 9_000)
            val bmp = Bitmap.createBitmap(width, fullHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val oldScrollY = webView.scrollY
            webView.scrollTo(0, 0)
            webView.draw(canvas)
            webView.scrollTo(0, oldScrollY)
            bmp
        }

        return withContext(Dispatchers.IO) {
            try {
                val fileName = "EvoPage_${System.currentTimeMillis()}.png"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Evo")
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext null
                    resolver.openOutputStream(uri)?.use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                    }
                    uri
                } else {
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "Evo"
                    )
                    if (!dir.exists()) dir.mkdirs()
                    val file = File(dir, fileName)
                    FileOutputStream(file).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                    }
                    Uri.fromFile(file)
                }
            } catch (_: Exception) {
                null
            } finally {
                bitmap.recycle()
            }
        }
    }

    suspend fun translatePage(webView: WebView, targetLangCode: String): Boolean {
        val textsJson = withContext(Dispatchers.Main) {
            var captured = "[]"
            val latch = kotlinx.coroutines.CompletableDeferred<String>()
            val extractJs = """
                (function() {
                    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null, false);
                    var nodes = [];
                    var texts = [];
                    var node;
                    while ((node = walker.nextNode()) && nodes.length < 120) {
                        var parent = node.parentElement;
                        if (!parent) continue;
                        var tag = parent.tagName;
                        if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'NOSCRIPT') continue;
                        var val = (node.nodeValue || '').trim();
                        if (val.length >= 3 && val.length <= 450) {
                            nodes.push(node);
                            texts.push(val);
                        }
                    }
                    window.__evoTransNodes = nodes;
                    return JSON.stringify(texts);
                })();
            """.trimIndent()
            webView.evaluateJavascript(extractJs) { raw ->
                captured = try {
                    JSONObject("{\"a\":$raw}").getString("a")
                } catch (_: Exception) {
                    "[]"
                }
                latch.complete(captured)
            }
            latch.await()
        }

        val items = try {
            JSONArray(textsJson)
        } catch (_: Exception) {
            return false
        }
        if (items.length() == 0) return false

        val translatedList = withContext(Dispatchers.IO) {
            val out = MutableList(items.length()) { i -> items.optString(i) }
            val batchSize = 12
            var idx = 0
            while (idx < items.length()) {
                val end = (idx + batchSize).coerceAtMost(items.length())
                val joined = (idx until end).joinToString("\n|||EVO|||\n") { items.optString(it) }
                val translated = translateChunk(joined, targetLangCode)
                if (translated != null) {
                    val parts = translated.split(Regex("\\s*\\|\\|\\|EVO\\|\\|\\|\\s*"))
                    for (j in idx until end) {
                        val localIdx = j - idx
                        if (localIdx < parts.size && parts[localIdx].isNotBlank()) {
                            out[j] = parts[localIdx].trim()
                        }
                    }
                }
                idx = end
            }
            out
        }

        return withContext(Dispatchers.Main) {
            val arrJson = JSONArray(translatedList).toString()
            val applyJs = """
                (function() {
                    var nodes = window.__evoTransNodes || [];
                    var vals = $arrJson;
                    for (var i = 0; i < nodes.length && i < vals.length; i++) {
                        nodes[i].nodeValue = vals[i];
                    }
                })();
            """.trimIndent()
            webView.evaluateJavascript(applyJs, null)
            true
        }
    }

    suspend fun translateSnippet(text: String, targetLangCode: String): String? =
        withContext(Dispatchers.IO) {
            val clean = text.trim()
            if (clean.isEmpty()) return@withContext null
            translateChunk(clean, targetLangCode)
        }

    private fun translateChunk(text: String, targetLang: String): String? {
        return try {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val endpoint =
                "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLang&dt=t&q=$encoded"
            val conn = SecureDnsEngine.openConnection(endpoint).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return null
            }
            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val root = JSONArray(body)
            val segs = root.getJSONArray(0)
            val sb = StringBuilder()
            for (i in 0 until segs.length()) {
                sb.append(segs.getJSONArray(i).getString(0))
            }
            sb.toString()
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchWebSuggestions(
        query: String,
        engine: PrefsManager.SearchEngine
    ): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2 || engine.suggestUrl.isBlank()) return@withContext emptyList()
        try {
            val url = engine.suggestUrl + URLEncoder.encode(clean, "UTF-8")
            val conn = SecureDnsEngine.openConnection(url).apply {
                connectTimeout = 1800
                readTimeout = 1800
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return@withContext emptyList()
            }
            val raw = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val arr = JSONArray(raw)
            val sugArr = arr.optJSONArray(1) ?: return@withContext emptyList()
            val out = mutableListOf<String>()
            for (i in 0 until sugArr.length().coerceAtMost(6)) {
                val s = sugArr.optString(i).trim()
                if (s.isNotEmpty()) out.add(s)
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }
}
