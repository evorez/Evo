package com.evo.evorez.video

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.evo.evorez.LocalDebugLog
import org.json.JSONObject
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Frame-aware HTML5 video inspection and control bridge.
 *
 * Uses [WebViewCompat.addDocumentStartJavaScript] + [WebViewCompat.addWebMessageListener]
 * when supported by the WebView provider so <video> elements inside same-origin and
 * cross-origin iframes (in addition to the main frame) can report playback state and
 * receive control commands without relying solely on main-frame [WebView.evaluateJavascript].
 *
 * Security tradeoff on [ALLOWED_ORIGIN_RULES]:
 * Chromium's OriginMatcher used by AndroidX WebKit rejects scheme-wildcard host rules such
 * as scheme + "://" + "*" with IllegalArgumentException; valid rules are either exact/subdomain
 * hosts (e.g. "https://" + "*.youtube.com") or "*". Because a general-purpose web browser loads
 * arbitrary user-chosen domains and embeds, [ALLOWED_ORIGIN_RULES] uses setOf("*") paired
 * with three strict mitigations:
 *   1. In-script protocol gate: ignores non-HTTP(S) documents (file://, content://, data:).
 *   2. Early closure capture: the document-start IIFE grabs window.__evoVideoMsg before page
 *      scripts execute and deletes the global reference when configurable.
 *   3. Fixed command allowlist: only play/pause/toggle/seekBy/seekPercent/query are handled
 *      (never eval or arbitrary DOM/JS execution).
 */
object VideoJsBridge {

    private const val TAG = "VideoJsBridge"
    private const val WEB_MESSAGE_OBJECT_NAME = "__evoVideoMsg"
    private const val FEATURE_MISSING_WARNED_LOG =
        "DOCUMENT_START_SCRIPT or WEB_MESSAGE_LISTENER not supported by current WebView provider; falling back to main-frame evaluateJavascript"

    /**
     * Scoped to "*" for arbitrary-domain browsing compatibility (see class KDoc for Chromium
     * OriginMatcher constraints and compensating in-script HTTP(S) + command-allowlist guards).
     */
    private val ALLOWED_ORIGIN_RULES: Set<String> = setOf("*")

    private val mainHandler = Handler(Looper.getMainLooper())
    private var warnedMissingFeature = false

    data class PlaybackState(
        val isPlaying: Boolean = false,
        val currentTimeSec: Float = 0f,
        val durationSec: Float = 0f,
        val hasVideo: Boolean = false,
        val isIframe: Boolean = false,
        val updatedAtMs: Long = 0L
    )

    private data class FrameEntry(
        val origin: String,
        val isMainFrame: Boolean,
        val replyProxy: JavaScriptReplyProxy,
        var lastState: PlaybackState = PlaybackState()
    )

    private class WebViewSession(
        val onStateChanged: ((PlaybackState) -> Unit)? = null
    ) {
        val frames = CopyOnWriteArrayList<FrameEntry>()
        var latestState: PlaybackState = PlaybackState()
        var scriptHandlerAttached: Boolean = false
    }

    private val sessions = Collections.synchronizedMap(WeakHashMap<WebView, WebViewSession>())

    /**
     * Core video selection expression preserved across both main-frame evaluation and
     * per-frame document-start listeners: prioritizes actively playing visible <video>,
     * falling back to the largest visible <video> element in the document.
     */
    const val ACTIVE_VIDEO_JS: String = """
        (function() {
            var vids = Array.prototype.slice.call(document.querySelectorAll('video'));
            if (!vids.length) return null;
            function visibleArea(v) {
                var r = v.getBoundingClientRect();
                if (!r || r.width <= 1 || r.height <= 1) return 0;
                return r.width * r.height;
            }
            var playing = vids.filter(function(v) {
                return !v.paused && !v.ended && v.readyState > 0 && visibleArea(v) > 0;
            });
            if (playing.length) {
                playing.sort(function(a, b) { return visibleArea(b) - visibleArea(a); });
                return playing[0];
            }
            var visible = vids.filter(function(v) { return visibleArea(v) > 0; });
            if (visible.length) {
                visible.sort(function(a, b) { return visibleArea(b) - visibleArea(a); });
                return visible[0];
            }
            return vids[0];
        })()
    """

    private val DOCUMENT_START_VIDEO_SCRIPT: String = """
        (function() {
            if (window.__evoVideoBridgeInitialized) return;
            window.__evoVideoBridgeInitialized = true;

            var proto = (location && location.protocol) ? location.protocol.toLowerCase() : '';
            if (proto !== 'https:' && proto !== 'http:') return;

            var channel = window.$WEB_MESSAGE_OBJECT_NAME;
            if (!channel || typeof channel.postMessage !== 'function') return;
            try { delete window.$WEB_MESSAGE_OBJECT_NAME; } catch (_) {}

            var isIframe = (window.self !== window.top);
            var lastSentAt = 0;
            var lastSentPlaying = null;

            function pickActiveVideo() {
                var vids = Array.prototype.slice.call(document.querySelectorAll('video'));
                if (!vids.length) return null;
                function visibleArea(v) {
                    var r = v.getBoundingClientRect();
                    if (!r || r.width <= 1 || r.height <= 1) return 0;
                    return r.width * r.height;
                }
                var playing = vids.filter(function(v) {
                    return !v.paused && !v.ended && v.readyState > 0 && visibleArea(v) > 0;
                });
                if (playing.length) {
                    playing.sort(function(a, b) { return visibleArea(b) - visibleArea(a); });
                    return playing[0];
                }
                var visible = vids.filter(function(v) { return visibleArea(v) > 0; });
                if (visible.length) {
                    visible.sort(function(a, b) { return visibleArea(b) - visibleArea(a); });
                    return visible[0];
                }
                return vids[0];
            }

            function readState(v) {
                if (!v) {
                    return {
                        type: 'state',
                        hasVideo: false,
                        isPlaying: false,
                        currentTime: 0,
                        duration: 0,
                        isIframe: isIframe
                    };
                }
                var dur = (typeof v.duration === 'number' && isFinite(v.duration) && v.duration > 0) ? v.duration : 0;
                var cur = (typeof v.currentTime === 'number' && isFinite(v.currentTime) && v.currentTime >= 0) ? v.currentTime : 0;
                var playing = (!v.paused && !v.ended && v.readyState > 0);
                return {
                    type: 'state',
                    hasVideo: true,
                    isPlaying: playing,
                    currentTime: cur,
                    duration: dur,
                    isIframe: isIframe
                };
            }

            function postState(force, reqId) {
                var now = Date.now();
                var v = pickActiveVideo();
                var st = readState(v);
                if (!force && !reqId && st.isPlaying === lastSentPlaying && (now - lastSentAt) < 400) {
                    return;
                }
                lastSentAt = now;
                lastSentPlaying = st.isPlaying;
                if (reqId) st.reqId = reqId;
                try {
                    channel.postMessage(JSON.stringify(st));
                } catch (_) {}
            }

            function bindVideo(v) {
                if (!v || v.__evoBound) return;
                v.__evoBound = true;
                ['play', 'playing', 'pause', 'ended', 'loadedmetadata', 'emptied'].forEach(function(evt) {
                    v.addEventListener(evt, function() { postState(true); }, true);
                });
                v.addEventListener('timeupdate', function() { postState(false); }, true);
            }

            function scanVideos() {
                var vids = document.querySelectorAll('video');
                for (var i = 0; i < vids.length; i++) {
                    bindVideo(vids[i]);
                }
            }

            channel.onmessage = function(event) {
                var cmd;
                try {
                    cmd = JSON.parse(event && event.data ? event.data : '{}');
                } catch (_) {
                    return;
                }
                var v = pickActiveVideo();
                var action = cmd.action;
                if (action === 'query') {
                    scanVideos();
                    postState(true, cmd.reqId || null);
                    return;
                }
                if (!v) return;
                bindVideo(v);
                try {
                    if (action === 'play') {
                        var p = v.play();
                        if (p && typeof p.catch === 'function') p.catch(function() {});
                    } else if (action === 'pause') {
                        v.pause();
                    } else if (action === 'pauseAll') {
                        document.querySelectorAll('video').forEach(function(item) {
                            try { item.pause(); } catch (_) {}
                        });
                    } else if (action === 'toggle') {
                        if (v.paused || v.ended) {
                            var pr = v.play();
                            if (pr && typeof pr.catch === 'function') pr.catch(function() {});
                        } else {
                            v.pause();
                        }
                    } else if (action === 'seekBy') {
                        var delta = Number(cmd.delta) || 0;
                        var dur = (isFinite(v.duration) && v.duration > 0) ? v.duration : Infinity;
                        v.currentTime = Math.max(0, Math.min(dur, (v.currentTime || 0) + delta));
                    } else if (action === 'seekPercent') {
                        var pct = Math.max(0, Math.min(1, Number(cmd.percent) || 0));
                        if (isFinite(v.duration) && v.duration > 0) {
                            v.currentTime = v.duration * pct;
                        }
                    }
                    postState(true, cmd.reqId || null);
                } catch (_) {}
            };

            try {
                channel.postMessage(JSON.stringify({ type: 'register', isIframe: isIframe }));
            } catch (_) {}

            document.addEventListener('play', function(e) {
                if (e && e.target && e.target.tagName === 'VIDEO') {
                    bindVideo(e.target);
                    postState(true);
                }
            }, true);

            document.addEventListener('pause', function(e) {
                if (e && e.target && e.target.tagName === 'VIDEO') {
                    bindVideo(e.target);
                    postState(true);
                }
            }, true);

            if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', function() {
                    scanVideos();
                    postState(true);
                }, { once: true });
            } else {
                scanVideos();
                postState(true);
            }

            try {
                var mo = new MutationObserver(function(muts) {
                    var found = false;
                    for (var i = 0; i < muts.length; i++) {
                        var added = muts[i].addedNodes;
                        if (!added) continue;
                        for (var j = 0; j < added.length; j++) {
                            var node = added[j];
                            if (!node || node.nodeType !== 1) continue;
                            if (node.tagName === 'VIDEO' || (node.querySelector && node.querySelector('video'))) {
                                found = true;
                                break;
                            }
                        }
                        if (found) break;
                    }
                    if (found) {
                        scanVideos();
                        postState(true);
                    }
                });
                var root = document.documentElement || document;
                if (root) mo.observe(root, { childList: true, subtree: true });
            } catch (_) {}
        })();
    """.trimIndent()

    fun isIframeBridgeSupported(): Boolean {
        return WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
    }

    fun attachToWebView(
        webView: WebView,
        onStateChanged: ((PlaybackState) -> Unit)? = null
    ) {
        val existing = sessions[webView]
        if (existing != null && existing.scriptHandlerAttached) return

        val session = WebViewSession(onStateChanged)
        sessions[webView] = session

        val docStartSupported = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        val msgListenerSupported = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)

        if (!docStartSupported || !msgListenerSupported) {
            if (!warnedMissingFeature) {
                warnedMissingFeature = true
                Log.w(TAG, FEATURE_MISSING_WARNED_LOG)
                LocalDebugLog.record(webView.context, TAG, UnsupportedOperationException(FEATURE_MISSING_WARNED_LOG))
            }
            return
        }

        try {
            WebViewCompat.addWebMessageListener(
                webView,
                WEB_MESSAGE_OBJECT_NAME,
                ALLOWED_ORIGIN_RULES
            ) { _, message, sourceOrigin, isMainFrame, replyProxy ->
                handleWebMessage(session, message, sourceOrigin, isMainFrame, replyProxy)
            }
            WebViewCompat.addDocumentStartJavaScript(
                webView,
                DOCUMENT_START_VIDEO_SCRIPT,
                ALLOWED_ORIGIN_RULES
            )
            session.scriptHandlerAttached = true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to install iframe document-start video bridge; using main-frame fallback", t)
            LocalDebugLog.record(webView.context, TAG, t)
        }
    }

    fun detachFromWebView(webView: WebView?) {
        if (webView == null) return
        val session = sessions.remove(webView) ?: return
        session.frames.clear()
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            try {
                WebViewCompat.removeWebMessageListener(webView, WEB_MESSAGE_OBJECT_NAME)
            } catch (_: Throwable) {
            }
        }
    }

    fun getCachedPlaybackState(webView: WebView?): PlaybackState {
        if (webView == null) return PlaybackState()
        return sessions[webView]?.latestState ?: PlaybackState()
    }

    /**
     * Queries the best active video playback state across frames (using live iframe/main-frame
     * bridge state when available, plus a main-frame [WebView.evaluateJavascript] fallback).
     * Always invokes [callback] with a safe default `(false, 0f, 0f)` if [webView] is null.
     */
    fun queryPlaybackState(
        webView: WebView?,
        callback: (isPlaying: Boolean, currentTimeSec: Float, durationSec: Float) -> Unit
    ) {
        if (webView == null) {
            mainHandler.post { callback(false, 0f, 0f) }
            return
        }

        val session = sessions[webView]
        val cached = session?.latestState
        if (cached != null && cached.hasVideo && (cached.isPlaying || cached.isIframe)) {
            mainHandler.post {
                callback(cached.isPlaying, cached.currentTimeSec, cached.durationSec)
            }
            // Also refresh active frames asynchronously for subsequent queries.
            dispatchFrameCommand(session, JSONObject().put("action", "query"))
            return
        }

        val js = """
            (function() {
                var v = $ACTIVE_VIDEO_JS;
                if (!v) return JSON.stringify({ hasVideo: false, isPlaying: false, currentTime: 0, duration: 0 });
                var dur = (typeof v.duration === 'number' && isFinite(v.duration) && v.duration > 0) ? v.duration : 0;
                var cur = (typeof v.currentTime === 'number' && isFinite(v.currentTime) && v.currentTime >= 0) ? v.currentTime : 0;
                var playing = (!v.paused && !v.ended && v.readyState > 0);
                return JSON.stringify({ hasVideo: true, isPlaying: playing, currentTime: cur, duration: dur });
            })();
        """.trimIndent()

        mainHandler.post {
            try {
                webView.evaluateJavascript(js) { raw ->
                    val parsed = parsePlaybackJson(raw, cached)
                    if (parsed.hasVideo && session != null) {
                        session.latestState = parsed
                    }
                    callback(parsed.isPlaying, parsed.currentTimeSec, parsed.durationSec)
                }
            } catch (_: Throwable) {
                callback(false, 0f, 0f)
            }
        }
    }

    fun play(webView: WebView?) {
        if (webView == null) return
        val session = sessions[webView]
        val sentToFrames = dispatchFrameCommand(session, JSONObject().put("action", "play"))
        if (!sentToFrames || session?.latestState?.isIframe != true) {
            runMainFrameJs(webView, "var v = $ACTIVE_VIDEO_JS; if (v) { var p = v.play(); if (p && p.catch) p.catch(function(){}); }")
        }
    }

    fun pause(webView: WebView?) {
        if (webView == null) return
        val session = sessions[webView]
        val sentToFrames = dispatchFrameCommand(session, JSONObject().put("action", "pause"))
        if (!sentToFrames || session?.latestState?.isIframe != true) {
            runMainFrameJs(webView, "var v = $ACTIVE_VIDEO_JS; if (v) v.pause();")
        }
    }

    fun pauseAll(webView: WebView?) {
        if (webView == null) return
        val session = sessions[webView]
        dispatchFrameCommand(session, JSONObject().put("action", "pauseAll"))
        runMainFrameJs(webView, "document.querySelectorAll('video').forEach(function(v){ try{ v.pause(); }catch(_){} });")
    }

    fun togglePlayPause(webView: WebView?, onResult: ((isNowPlaying: Boolean) -> Unit)? = null) {
        if (webView == null) {
            mainHandler.post { onResult?.invoke(false) }
            return
        }
        val session = sessions[webView]
        val activeFrame = selectBestFrame(session)
        if (activeFrame != null && activeFrame.lastState.hasVideo) {
            val expectedPlaying = !activeFrame.lastState.isPlaying
            val cmd = JSONObject().put("action", "toggle")
            try {
                activeFrame.replyProxy.postMessage(cmd.toString())
                mainHandler.post { onResult?.invoke(expectedPlaying) }
                return
            } catch (_: Throwable) {
            }
        }

        val js = """
            (function() {
                var v = $ACTIVE_VIDEO_JS;
                if (!v) return false;
                if (v.paused || v.ended) {
                    var p = v.play();
                    if (p && p.catch) p.catch(function(){});
                    return true;
                } else {
                    v.pause();
                    return false;
                }
            })();
        """.trimIndent()
        mainHandler.post {
            try {
                webView.evaluateJavascript(js) { raw ->
                    onResult?.invoke(raw?.trim() == "true")
                }
            } catch (_: Throwable) {
                onResult?.invoke(false)
            }
        }
    }

    fun seekBy(webView: WebView?, deltaSeconds: Float) {
        if (webView == null || !deltaSeconds.isFinite()) return
        val session = sessions[webView]
        val cmd = JSONObject().put("action", "seekBy").put("delta", deltaSeconds.toDouble())
        val sentToFrames = dispatchFrameCommand(session, cmd)
        if (!sentToFrames || session?.latestState?.isIframe != true) {
            runMainFrameJs(
                webView,
                """
                var v = $ACTIVE_VIDEO_JS;
                if (v) {
                    var dur = (isFinite(v.duration) && v.duration > 0) ? v.duration : Infinity;
                    v.currentTime = Math.max(0, Math.min(dur, (v.currentTime || 0) + ($deltaSeconds)));
                }
                """.trimIndent()
            )
        }
    }

    fun seekToAbsolutePercent(webView: WebView?, percent01: Float) {
        if (webView == null || !percent01.isFinite()) return
        val clamped = percent01.coerceIn(0f, 1f)
        val session = sessions[webView]
        val cmd = JSONObject().put("action", "seekPercent").put("percent", clamped.toDouble())
        val sentToFrames = dispatchFrameCommand(session, cmd)
        if (!sentToFrames || session?.latestState?.isIframe != true) {
            runMainFrameJs(
                webView,
                """
                var v = $ACTIVE_VIDEO_JS;
                if (v && isFinite(v.duration) && v.duration > 0) {
                    v.currentTime = v.duration * $clamped;
                }
                """.trimIndent()
            )
        }
    }

    fun requestFullscreen(webView: WebView?, callback: (String) -> Unit) {
        if (webView == null) {
            mainHandler.post { callback("none") }
            return
        }
        val js = """
            (function() {
                var ytBtn = document.querySelector('.ytp-fullscreen-button, button[aria-label*="Full screen" i], button[aria-label*="Fullscreen" i]');
                var target = $ACTIVE_VIDEO_JS;
                if (!target && !ytBtn) return 'none';
                try {
                    if (ytBtn) { ytBtn.click(); return 'clicked'; }
                    if (target.requestFullscreen) { target.requestFullscreen(); return 'fs'; }
                    if (target.webkitRequestFullscreen) { target.webkitRequestFullscreen(); return 'fs'; }
                    if (target.webkitEnterFullscreen) { target.webkitEnterFullscreen(); return 'fs'; }
                } catch(e) {}
                return 'none';
            })();
        """.trimIndent()
        mainHandler.post {
            try {
                webView.evaluateJavascript(js) { res ->
                    callback(res?.trim('"') ?: "none")
                }
            } catch (_: Throwable) {
                callback("none")
            }
        }
    }

    private fun handleWebMessage(
        session: WebViewSession,
        message: WebMessageCompat,
        sourceOrigin: Uri,
        isMainFrame: Boolean,
        replyProxy: JavaScriptReplyProxy
    ) {
        val scheme = sourceOrigin.scheme?.lowercase().orEmpty()
        if (scheme != "https" && scheme != "http") return

        val raw = message.data ?: return
        val json = try {
            JSONObject(raw)
        } catch (_: Throwable) {
            return
        }

        val originStr = sourceOrigin.toString()
        var entry = session.frames.firstOrNull { it.replyProxy === replyProxy }
        if (entry == null) {
            if (isMainFrame) {
                session.frames.removeAll { it.isMainFrame }
            }
            entry = FrameEntry(originStr, isMainFrame, replyProxy)
            session.frames.add(entry)
        }

        if (json.optString("type") == "state") {
            val state = PlaybackState(
                isPlaying = json.optBoolean("isPlaying", false),
                currentTimeSec = json.optDouble("currentTime", 0.0).toFloat().coerceAtLeast(0f),
                durationSec = json.optDouble("duration", 0.0).toFloat().coerceAtLeast(0f),
                hasVideo = json.optBoolean("hasVideo", false),
                isIframe = json.optBoolean("isIframe", !isMainFrame),
                updatedAtMs = System.currentTimeMillis()
            )
            entry.lastState = state
            val best = recomputeBestSessionState(session)
            session.latestState = best
            session.onStateChanged?.let { listener ->
                mainHandler.post { listener(best) }
            }
        }
    }

    private fun recomputeBestSessionState(session: WebViewSession): PlaybackState {
        val frames = session.frames
        val playing = frames.firstOrNull { it.lastState.hasVideo && it.lastState.isPlaying }
        if (playing != null) return playing.lastState
        val anyVideo = frames.firstOrNull { it.lastState.hasVideo }
        if (anyVideo != null) return anyVideo.lastState
        return PlaybackState(updatedAtMs = System.currentTimeMillis())
    }

    private fun selectBestFrame(session: WebViewSession?): FrameEntry? {
        if (session == null) return null
        val frames = session.frames
        return frames.firstOrNull { it.lastState.hasVideo && it.lastState.isPlaying }
            ?: frames.firstOrNull { it.lastState.hasVideo }
            ?: frames.firstOrNull { it.isMainFrame }
            ?: frames.firstOrNull()
    }

    private fun dispatchFrameCommand(session: WebViewSession?, cmd: JSONObject): Boolean {
        if (session == null || session.frames.isEmpty()) return false
        val target = selectBestFrame(session)
        val payload = cmd.toString()
        if (cmd.optString("action") == "pauseAll" || cmd.optString("action") == "query") {
            var anySent = false
            val stale = ArrayList<FrameEntry>()
            for (frame in session.frames) {
                try {
                    frame.replyProxy.postMessage(payload)
                    anySent = true
                } catch (_: Throwable) {
                    stale.add(frame)
                }
            }
            if (stale.isNotEmpty()) session.frames.removeAll(stale.toSet())
            return anySent
        }
        if (target == null) return false
        return try {
            target.replyProxy.postMessage(payload)
            true
        } catch (_: Throwable) {
            session.frames.remove(target)
            false
        }
    }

    private fun runMainFrameJs(webView: WebView, body: String) {
        val wrapped = "try{$body}catch(_){}"
        mainHandler.post {
            try {
                webView.evaluateJavascript(wrapped, null)
            } catch (_: Throwable) {
            }
        }
    }

    private fun parsePlaybackJson(raw: String?, fallback: PlaybackState?): PlaybackState {
        if (raw.isNullOrBlank() || raw == "null") {
            return fallback?.takeIf { it.hasVideo } ?: PlaybackState()
        }
        return try {
            val unquoted = if (raw.startsWith("\"") && raw.endsWith("\"")) {
                JSONObject("{\"v\":$raw}").getString("v")
            } else {
                raw
            }
            val obj = JSONObject(unquoted)
            PlaybackState(
                isPlaying = obj.optBoolean("isPlaying", false),
                currentTimeSec = obj.optDouble("currentTime", 0.0).toFloat().coerceAtLeast(0f),
                durationSec = obj.optDouble("duration", 0.0).toFloat().coerceAtLeast(0f),
                hasVideo = obj.optBoolean("hasVideo", false),
                isIframe = false,
                updatedAtMs = System.currentTimeMillis()
            )
        } catch (_: Throwable) {
            fallback?.takeIf { it.hasVideo } ?: PlaybackState()
        }
    }
}
