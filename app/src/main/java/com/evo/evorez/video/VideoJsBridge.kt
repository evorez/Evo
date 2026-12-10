package com.evo.evorez.video

import android.content.Context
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
import com.evo.evorez.media.MediaDebugLogger
import com.evo.evorez.media.WebsiteMediaAdapter
import org.json.JSONObject
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Frame-aware HTML5 video & audio inspection and control bridge.
 *
 * Uses [WebViewCompat.addDocumentStartJavaScript] + [WebViewCompat.addWebMessageListener]
 * when supported by the WebView provider so <video> and <audio> elements inside same-origin
 * and cross-origin iframes (in addition to the main frame) can report playback state and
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
 *   3. Fixed command allowlist: only play/pause/pauseAll/toggle/seekBy/seekTo/seekPercent/setVolume/query
 *      are handled (never eval or arbitrary DOM/JS execution).
 */
object VideoJsBridge {

    private const val TAG = "VideoJsBridge"
    private const val WEB_MESSAGE_OBJECT_NAME = "__evoVideoMsg"
    private const val FEATURE_MISSING_WARNED_LOG =
        "DOCUMENT_START_SCRIPT or WEB_MESSAGE_LISTENER not supported by current WebView provider; falling back to main-frame evaluateJavascript"

    private val ALLOWED_ORIGIN_RULES: Set<String> = setOf("*")

    private val mainHandler = Handler(Looper.getMainLooper())
    private var warnedMissingFeature = false

    data class PlaybackState(
        val isPlaying: Boolean = false,
        val currentTimeSec: Float = 0f,
        val durationSec: Float = 0f,
        val playbackRate: Float = 1.0f,
        val hasVideo: Boolean = false,
        val hasAudio: Boolean = false,
        val isVideoActive: Boolean = false,
        val videoWidth: Int = 0,
        val videoHeight: Int = 0,
        val rectLeftNorm: Float = 0f,
        val rectTopNorm: Float = 0f,
        val rectRightNorm: Float = 0f,
        val rectBottomNorm: Float = 0f,
        val mediaTitle: String = "",
        val mediaArtist: String = "",
        val artworkUrl: String = "",
        val isIframe: Boolean = false,
        val updatedAtMs: Long = 0L
    ) {
        fun hasAnyMedia(): Boolean = hasVideo || hasAudio
        fun isSeekable(): Boolean = durationSec > 0f && durationSec.isFinite()
    }

    private data class FrameEntry(
        val origin: String,
        val isMainFrame: Boolean,
        val replyProxy: JavaScriptReplyProxy,
        var lastState: PlaybackState = PlaybackState()
    )

    private class WebViewSession(
        val appContext: Context,
        @Volatile var onStateChanged: ((PlaybackState) -> Unit)? = null
    ) {
        val frames = CopyOnWriteArrayList<FrameEntry>()
        var latestState: PlaybackState = PlaybackState()
        var scriptHandlerAttached: Boolean = false
    }

    private val sessions = Collections.synchronizedMap(WeakHashMap<WebView, WebViewSession>())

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

    const val ACTIVE_MEDIA_JS: String = """
        (function() {
            var all = Array.prototype.slice.call(document.querySelectorAll('video, audio'));
            if (!all.length) return null;
            function visibleArea(el) {
                if (el.tagName !== 'VIDEO') return 0;
                var r = el.getBoundingClientRect();
                if (!r || r.width <= 1 || r.height <= 1) return 0;
                return r.width * r.height;
            }
            function isPlaying(el) {
                return !el.paused && !el.ended && el.readyState > 0;
            }
            var playingVids = all.filter(function(el) {
                return el.tagName === 'VIDEO' && isPlaying(el) && visibleArea(el) > 0;
            });
            if (playingVids.length) {
                playingVids.sort(function(a, b) { return visibleArea(b) - visibleArea(a); });
                return playingVids[0];
            }
            var playingAny = all.filter(isPlaying);
            if (playingAny.length) return playingAny[0];
            var visibleVids = all.filter(function(el) { return visibleArea(el) > 0; });
            if (visibleVids.length) {
                visibleVids.sort(function(a, b) { return visibleArea(b) - visibleArea(a); });
                return visibleVids[0];
            }
            return all[0];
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
            var volumeScale = 1.0;

            function pickActiveMedia() {
                var all = Array.prototype.slice.call(document.querySelectorAll('video, audio'));
                if (!all.length) return null;
                function visibleArea(el) {
                    if (el.tagName !== 'VIDEO') return 0;
                    var r = el.getBoundingClientRect();
                    if (!r || r.width <= 1 || r.height <= 1) return 0;
                    return r.width * r.height;
                }
                function isPlaying(el) {
                    return !el.paused && !el.ended && el.readyState > 0;
                }
                var playingVids = all.filter(function(el) {
                    return el.tagName === 'VIDEO' && isPlaying(el) && visibleArea(el) > 0;
                });
                if (playingVids.length) {
                    playingVids.sort(function(a, b) { return visibleArea(b) - visibleArea(a); });
                    return playingVids[0];
                }
                var playingAny = all.filter(isPlaying);
                if (playingAny.length) return playingAny[0];
                var visibleVids = all.filter(function(el) { return visibleArea(el) > 0; });
                if (visibleVids.length) {
                    visibleVids.sort(function(a, b) { return visibleArea(b) - visibleArea(a); });
                    return visibleVids[0];
                }
                return all[0];
            }

            function readState(el) {
                if (!el) {
                    return {
                        type: 'state',
                        hasVideo: false,
                        hasAudio: false,
                        isVideoActive: false,
                        isPlaying: false,
                        currentTime: 0,
                        duration: 0,
                        playbackRate: 1.0,
                        videoWidth: 0,
                        videoHeight: 0,
                        rectLeftNorm: 0,
                        rectTopNorm: 0,
                        rectRightNorm: 0,
                        rectBottomNorm: 0,
                        mediaTitle: '',
                        isIframe: isIframe
                    };
                }
                var isVid = (el.tagName === 'VIDEO');
                var dur = (typeof el.duration === 'number' && isFinite(el.duration) && el.duration > 0) ? el.duration : 0;
                var cur = (typeof el.currentTime === 'number' && isFinite(el.currentTime) && el.currentTime >= 0) ? el.currentTime : 0;
                var rate = (typeof el.playbackRate === 'number' && isFinite(el.playbackRate) && el.playbackRate > 0.05) ? el.playbackRate : 1.0;
                var playing = (!el.paused && !el.ended && el.readyState > 0);
                var vw = 0, vh = 0;
                var lN = 0, tN = 0, rN = 0, bN = 0;
                var visibleVid = false;
                if (isVid) {
                    var rect = el.getBoundingClientRect();
                    visibleVid = !!(rect && rect.width > 1 && rect.height > 1);
                    vw = Math.round(el.videoWidth || (rect ? rect.width : 0) || 0);
                    vh = Math.round(el.videoHeight || (rect ? rect.height : 0) || 0);
                    if (!isIframe && rect && window.innerWidth > 0 && window.innerHeight > 0 && visibleVid) {
                        lN = Math.max(0, Math.min(1, rect.left / window.innerWidth));
                        tN = Math.max(0, Math.min(1, rect.top / window.innerHeight));
                        rN = Math.max(0, Math.min(1, rect.right / window.innerWidth));
                        bN = Math.max(0, Math.min(1, rect.bottom / window.innerHeight));
                    }
                }
                var mTitle = '';
                var mArtist = '';
                var mArtwork = '';
                try {
                    if (navigator.mediaSession && navigator.mediaSession.metadata) {
                        var md = navigator.mediaSession.metadata;
                        if (md.title) mTitle = String(md.title);
                        if (md.artist) mArtist = String(md.artist);
                        if (md.artwork && md.artwork.length) {
                            var bestArt = md.artwork[md.artwork.length - 1];
                            if (bestArt && bestArt.src) mArtwork = String(bestArt.src);
                        }
                    }
                    if (!mTitle && !isIframe && document.title) {
                        mTitle = String(document.title);
                    }
                    if (!mArtwork && isVid && el.poster) {
                        mArtwork = String(el.poster);
                    }
                    if (!mArtwork && !isIframe) {
                        var ogImg = document.querySelector('meta[property="og:image"]');
                        if (ogImg && ogImg.content) mArtwork = String(ogImg.content);
                    }
                } catch (_) {}
                return {
                    type: 'state',
                    hasVideo: isVid,
                    hasAudio: !isVid,
                    isVideoActive: isVid && visibleVid,
                    isPlaying: playing,
                    currentTime: cur,
                    duration: dur,
                    playbackRate: rate,
                    videoWidth: vw,
                    videoHeight: vh,
                    rectLeftNorm: lN,
                    rectTopNorm: tN,
                    rectRightNorm: rN,
                    rectBottomNorm: bN,
                    mediaTitle: mTitle,
                    mediaArtist: mArtist,
                    artworkUrl: mArtwork,
                    isIframe: isIframe
                };
            }

            function postState(force, reqId) {
                var now = Date.now();
                var el = pickActiveMedia();
                var st = readState(el);
                if (!force && !reqId && st.isPlaying === lastSentPlaying && (now - lastSentAt) < 2000) {
                    return;
                }
                lastSentAt = now;
                lastSentPlaying = st.isPlaying;
                if (reqId) st.reqId = reqId;
                try {
                    channel.postMessage(JSON.stringify(st));
                } catch (_) {}
            }

            function bindMedia(el) {
                if (!el || el.__evoBound) return;
                el.__evoBound = true;
                if (volumeScale < 0.99 && typeof el.__evoBaseVol === 'undefined') {
                    el.__evoBaseVol = el.volume;
                    try { el.volume = Math.max(0, Math.min(1, el.__evoBaseVol * volumeScale)); } catch (_) {}
                }
                ['play', 'playing', 'pause', 'ended', 'loadedmetadata', 'seeked', 'emptied'].forEach(function(evt) {
                    el.addEventListener(evt, function() { postState(true); }, true);
                });
                el.addEventListener('timeupdate', function() { postState(false); }, true);
            }

            function scanMedia() {
                var all = document.querySelectorAll('video, audio');
                for (var i = 0; i < all.length; i++) {
                    bindMedia(all[i]);
                }
            }

            function playTargetClean(el) {
                if (!el) return null;
                if (el.paused || el.ended) {
                    try { return el.play(); } catch (_) {}
                }
                return null;
            }

            function pauseTargetClean(el) {
                if (!el) return;
                if (!el.paused) {
                    try { el.pause(); } catch (_) {}
                }
            }

            channel.onmessage = function(event) {
                var cmd;
                try {
                    cmd = JSON.parse(event && event.data ? event.data : '{}');
                } catch (_) {
                    return;
                }
                var el = pickActiveMedia();
                var action = cmd.action;
                if (action === 'query') {
                    scanMedia();
                    postState(true, cmd.reqId || null);
                    return;
                }
                if (action === 'setVolume') {
                    var mul = Math.max(0, Math.min(1, Number(cmd.multiplier)));
                    if (!isFinite(mul)) mul = 1.0;
                    volumeScale = mul;
                    document.querySelectorAll('video, audio').forEach(function(item) {
                        try {
                            if (mul < 0.99) {
                                if (typeof item.__evoBaseVol === 'undefined') item.__evoBaseVol = item.volume;
                                item.volume = Math.max(0, Math.min(1, item.__evoBaseVol * mul));
                            } else if (typeof item.__evoBaseVol === 'number') {
                                item.volume = item.__evoBaseVol;
                                delete item.__evoBaseVol;
                            }
                        } catch (_) {}
                    });
                    return;
                }
                if (!el) return;
                bindMedia(el);
                try {
                    var deferredPost = false;
                    if (action === 'play') {
                        var p = playTargetClean(el);
                        if (p && typeof p.catch === 'function') p.catch(function() {});
                    } else if (action === 'pause') {
                        pauseTargetClean(el);
                    } else if (action === 'pauseAll') {
                        document.querySelectorAll('video, audio').forEach(function(item) {
                            try { pauseTargetClean(item); } catch (_) {}
                        });
                    } else if (action === 'toggle') {
                        if (el.paused || el.ended) {
                            deferredPost = true;
                            var finishToggle = function() {
                                postState(true, cmd.reqId || null);
                            };
                            var pr = playTargetClean(el);
                            if (pr && typeof pr.then === 'function') {
                                pr.then(function() {
                                    if (el.readyState > 0) {
                                        finishToggle();
                                    } else {
                                        var settled = false;
                                        var onReady = function() {
                                            if (settled) return;
                                            settled = true;
                                            el.removeEventListener('loadedmetadata', onReady);
                                            el.removeEventListener('canplay', onReady);
                                            finishToggle();
                                        };
                                        el.addEventListener('loadedmetadata', onReady);
                                        el.addEventListener('canplay', onReady);
                                        setTimeout(onReady, 800);
                                    }
                                }, function() {
                                    finishToggle();
                                });
                            } else {
                                finishToggle();
                            }
                        } else {
                            pauseTargetClean(el);
                        }
                    } else if (action === 'seekBy') {
                        var delta = Number(cmd.delta) || 0;
                        var dur = (isFinite(el.duration) && el.duration > 0) ? el.duration : Infinity;
                        el.currentTime = Math.max(0, Math.min(dur, (el.currentTime || 0) + delta));
                    } else if (action === 'seekTo') {
                        var targetSec = Number(cmd.positionSec);
                        if (isFinite(targetSec) && targetSec >= 0) {
                            var durTo = (isFinite(el.duration) && el.duration > 0) ? el.duration : Infinity;
                            el.currentTime = Math.max(0, Math.min(durTo, targetSec));
                        }
                    } else if (action === 'seekPercent') {
                        var pct = Math.max(0, Math.min(1, Number(cmd.percent) || 0));
                        if (isFinite(el.duration) && el.duration > 0) {
                            el.currentTime = el.duration * pct;
                        }
                    }
                    if (!deferredPost) {
                        postState(true, cmd.reqId || null);
                    }
                } catch (_) {}
            };

            try {
                channel.postMessage(JSON.stringify({ type: 'register', isIframe: isIframe }));
            } catch (_) {}

            document.addEventListener('play', function(e) {
                if (e && e.target && (e.target.tagName === 'VIDEO' || e.target.tagName === 'AUDIO')) {
                    bindMedia(e.target);
                    postState(true);
                }
            }, true);

            document.addEventListener('pause', function(e) {
                if (e && e.target && (e.target.tagName === 'VIDEO' || e.target.tagName === 'AUDIO')) {
                    bindMedia(e.target);
                    postState(true);
                }
            }, true);

            if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', function() {
                    scanMedia();
                    postState(true);
                }, { once: true });
            } else {
                scanMedia();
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
                            if (node.tagName === 'VIDEO' || node.tagName === 'AUDIO' ||
                                (node.querySelector && node.querySelector('video, audio'))) {
                                found = true;
                                break;
                            }
                        }
                        if (found) break;
                    }
                    if (found) {
                        scanMedia();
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
        if (existing != null && existing.scriptHandlerAttached) {
            if (onStateChanged != null) existing.onStateChanged = onStateChanged
            return
        }

        val session = WebViewSession(webView.context.applicationContext, onStateChanged)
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
        if (cached != null && cached.hasAnyMedia() && (cached.isPlaying || cached.isIframe)) {
            mainHandler.post {
                callback(cached.isPlaying, cached.currentTimeSec, cached.durationSec)
            }
            dispatchFrameCommand(session, JSONObject().put("action", "query"))
            return
        }

        val js = """
            (function() {
                var el = $ACTIVE_MEDIA_JS;
                if (!el) return JSON.stringify({ hasVideo: false, hasAudio: false, isPlaying: false, currentTime: 0, duration: 0 });
                var isVid = (el.tagName === 'VIDEO');
                var dur = (typeof el.duration === 'number' && isFinite(el.duration) && el.duration > 0) ? el.duration : 0;
                var cur = (typeof el.currentTime === 'number' && isFinite(el.currentTime) && el.currentTime >= 0) ? el.currentTime : 0;
                var playing = (!el.paused && !el.ended && el.readyState > 0);
                return JSON.stringify({ hasVideo: isVid, hasAudio: !isVid, isPlaying: playing, currentTime: cur, duration: dur });
            })();
        """.trimIndent()

        mainHandler.post {
            try {
                webView.evaluateJavascript(js) { raw ->
                    val parsed = parsePlaybackJson(raw, cached)
                    if (parsed.hasAnyMedia() && session != null) {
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
        if (!sentToFrames) {
            runMainFrameJs(
                webView,
                """
                var el = $ACTIVE_MEDIA_JS;
                if (el && (el.paused || el.ended)) { var p = el.play(); if (p && p.catch) p.catch(function(){}); }
                """.trimIndent()
            )
        }
    }

    fun pause(webView: WebView?) {
        if (webView == null) return
        val session = sessions[webView]
        val sentToFrames = dispatchFrameCommand(session, JSONObject().put("action", "pause"))
        if (!sentToFrames) {
            runMainFrameJs(
                webView,
                """
                var el = $ACTIVE_MEDIA_JS;
                if (el && !el.paused) el.pause();
                """.trimIndent()
            )
        }
    }

    fun pauseAll(webView: WebView?, caller: String = "unknown") {
        if (webView == null) return
        MediaDebugLogger.logBridgeCall(webView.context, "pauseAll", caller)
        val session = sessions[webView]
        val sentToFrames = dispatchFrameCommand(session, JSONObject().put("action", "pauseAll"))
        if (!sentToFrames) {
            runMainFrameJs(
                webView,
                """
                document.querySelectorAll('video, audio').forEach(function(m){ try{ m.pause(); }catch(_){} });
                """.trimIndent()
            )
        }
    }

    fun setVolumeMultiplier(webView: WebView?, multiplier01: Float) {
        if (webView == null || !multiplier01.isFinite()) return
        val clamped = multiplier01.coerceIn(0f, 1f)
        val session = sessions[webView]
        dispatchToAllFrames(session, JSONObject().put("action", "setVolume").put("multiplier", clamped.toDouble()))
        runMainFrameJs(
            webView,
            """
            document.querySelectorAll('video, audio').forEach(function(item) {
                try {
                    if ($clamped < 0.99) {
                        if (typeof item.__evoBaseVol === 'undefined') item.__evoBaseVol = item.volume;
                        item.volume = Math.max(0, Math.min(1, item.__evoBaseVol * $clamped));
                    } else if (typeof item.__evoBaseVol === 'number') {
                        item.volume = item.__evoBaseVol;
                        delete item.__evoBaseVol;
                    }
                } catch(_) {}
            });
            """.trimIndent()
        )
    }

    fun togglePlayPause(
        webView: WebView?,
        caller: String = "unknown",
        onResult: ((Boolean) -> Unit)? = null
    ) {
        if (webView == null) return
        MediaDebugLogger.logBridgeCall(webView.context, "togglePlayPause", caller)
        val session = sessions[webView]
        val activeFrame = selectBestFrame(session)
        if (activeFrame != null && activeFrame.lastState.hasAnyMedia()) {
            val cmd = JSONObject().put("action", "toggle")
            try {
                activeFrame.replyProxy.postMessage(cmd.toString())
                return
            } catch (_: Throwable) {
            }
        }

        val js = """
            (function() {
                var el = $ACTIVE_MEDIA_JS;
                if (!el) return;
                if (el.paused || el.ended) {
                    var p = el.play();
                    if (p && typeof p.then === 'function') {
                        p.then(function() {
                            if (el.readyState > 0) {
                                try { window.dispatchEvent(new Event('evoMediaSync')); } catch (_) {}
                            }
                        }, function() {});
                    }
                } else {
                    el.pause();
                }
            })();
        """.trimIndent()
        mainHandler.post {
            try {
                webView.evaluateJavascript(js) {
                    if (onResult != null) {
                        queryPlaybackState(webView) { playing, _, _ -> onResult(playing) }
                    }
                }
            } catch (_: Throwable) {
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
                var el = $ACTIVE_MEDIA_JS;
                if (el) {
                    var dur = (isFinite(el.duration) && el.duration > 0) ? el.duration : Infinity;
                    el.currentTime = Math.max(0, Math.min(dur, (el.currentTime || 0) + ($deltaSeconds)));
                }
                """.trimIndent()
            )
        }
    }

    fun seekToSeconds(webView: WebView?, positionSeconds: Float) {
        if (webView == null || !positionSeconds.isFinite() || positionSeconds < 0f) return
        val session = sessions[webView]
        val cmd = JSONObject().put("action", "seekTo").put("positionSec", positionSeconds.toDouble())
        val sentToFrames = dispatchFrameCommand(session, cmd)
        if (!sentToFrames || session?.latestState?.isIframe != true) {
            runMainFrameJs(
                webView,
                """
                var el = $ACTIVE_MEDIA_JS;
                if (el) {
                    var dur = (isFinite(el.duration) && el.duration > 0) ? el.duration : Infinity;
                    el.currentTime = Math.max(0, Math.min(dur, $positionSeconds));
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
                var el = $ACTIVE_MEDIA_JS;
                if (el && isFinite(el.duration) && el.duration > 0) {
                    el.currentTime = el.duration * $clamped;
                }
                """.trimIndent()
            )
        }
    }

    fun requestFullscreenForPip(
        webView: WebView?,
        siteProfile: WebsiteMediaAdapter.SiteProfile,
        callback: (String) -> Unit
    ) {
        if (webView == null) {
            mainHandler.post { callback("none") }
            return
        }
        val selectorsJson = JSONObject.quote(WebsiteMediaAdapter.buildFullscreenButtonSelectors(siteProfile))
        val js = """
            (function() {
                try {
                    var target = $ACTIVE_VIDEO_JS;
                    var fsBtn = document.querySelector($selectorsJson);
                    if (!target && !fsBtn) return 'none';
                    if (target) {
                        if (target.hasAttribute('disablepictureinpicture')) target.removeAttribute('disablepictureinpicture');
                        if (target.disablePictureInPicture) target.disablePictureInPicture = false;
                    }
                    if (fsBtn && typeof fsBtn.click === 'function') {
                        fsBtn.click();
                        return 'clicked';
                    }
                    if (target) {
                        if (target.requestFullscreen) { target.requestFullscreen(); return 'fs'; }
                        if (target.webkitRequestFullscreen) { target.webkitRequestFullscreen(); return 'fs'; }
                        if (target.webkitEnterFullscreen) { target.webkitEnterFullscreen(); return 'fs'; }
                    }
                } catch (_) {}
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

    fun clearDisablePipIfNeeded(webView: WebView?, siteProfile: WebsiteMediaAdapter.SiteProfile) {
        if (webView == null) return
        val script = WebsiteMediaAdapter.buildClearDisablePipScript(siteProfile) ?: return
        mainHandler.post {
            try {
                webView.evaluateJavascript(script, null)
            } catch (_: Throwable) {
            }
        }
    }

    fun enterInlinePipIsolation(webView: WebView?, callback: ((Boolean) -> Unit)? = null) {
        if (webView == null) {
            callback?.invoke(false)
            return
        }
        val cssQuoted = JSONObject.quote(WebsiteMediaAdapter.INLINE_PIP_ISOLATION_CSS)
        val js = """
            (function() {
                try {
                    var target = $ACTIVE_VIDEO_JS;
                    if (!target) {
                        var iframes = Array.prototype.slice.call(document.querySelectorAll('iframe'));
                        var best = null, bestArea = 0;
                        for (var i = 0; i < iframes.length; i++) {
                            var r = iframes[i].getBoundingClientRect();
                            var a = (r && r.width > 80 && r.height > 60) ? (r.width * r.height) : 0;
                            if (a > bestArea) { bestArea = a; best = iframes[i]; }
                        }
                        target = best;
                    }
                    if (!target) return false;
                    if (typeof window.__evoPipSavedScrollX !== 'number') {
                        window.__evoPipSavedScrollX = window.scrollX || 0;
                        window.__evoPipSavedScrollY = window.scrollY || 0;
                    }
                    document.querySelectorAll('[data-evo-pip-target]').forEach(function(n) { n.removeAttribute('data-evo-pip-target'); });
                    document.querySelectorAll('[data-evo-pip-ancestor]').forEach(function(n) { n.removeAttribute('data-evo-pip-ancestor'); });
                    target.setAttribute('data-evo-pip-target', '1');
                    if (target.tagName === 'VIDEO') {
                        if (target.hasAttribute('disablepictureinpicture')) target.removeAttribute('disablepictureinpicture');
                        target.disablePictureInPicture = false;
                    }
                    var p = target.parentElement;
                    while (p && p !== document.documentElement) {
                        p.setAttribute('data-evo-pip-ancestor', '1');
                        p = p.parentElement;
                    }
                    var st = document.getElementById('evo-pip2-inline-style');
                    if (!st) {
                        st = document.createElement('style');
                        st.id = 'evo-pip2-inline-style';
                        (document.head || document.documentElement).appendChild(st);
                    }
                    st.textContent = $cssQuoted;
                    window.scrollTo(0, 0);
                    return true;
                } catch (_) {
                    return false;
                }
            })();
        """.trimIndent()
        mainHandler.post {
            try {
                webView.evaluateJavascript(js) { res ->
                    callback?.invoke(res == "true")
                }
            } catch (_: Throwable) {
                callback?.invoke(false)
            }
        }
    }

    fun exitInlinePipIsolation(webView: WebView?) {
        if (webView == null) return
        val js = """
            (function() {
                try {
                    var st = document.getElementById('evo-pip2-inline-style');
                    if (st && st.parentNode) st.parentNode.removeChild(st);
                    document.querySelectorAll('[data-evo-pip-target]').forEach(function(n) { n.removeAttribute('data-evo-pip-target'); });
                    document.querySelectorAll('[data-evo-pip-ancestor]').forEach(function(n) { n.removeAttribute('data-evo-pip-ancestor'); });
                    if (typeof window.__evoPipSavedScrollX === 'number' || typeof window.__evoPipSavedScrollY === 'number') {
                        var sx = window.__evoPipSavedScrollX || 0;
                        var sy = window.__evoPipSavedScrollY || 0;
                        delete window.__evoPipSavedScrollX;
                        delete window.__evoPipSavedScrollY;
                        window.scrollTo(sx, sy);
                    }
                } catch (_) {}
            })();
        """.trimIndent()
        mainHandler.post {
            try {
                webView.evaluateJavascript(js, null)
            } catch (_: Throwable) {
            }
        }
    }

    fun requestFullscreen(webView: WebView?, callback: (String) -> Unit) {
        if (webView == null) {
            mainHandler.post { callback("none") }
            return
        }
        val js = """
            (function() {
                var fsBtn = document.querySelector('button[aria-label*="Full screen" i], button[aria-label*="Fullscreen" i]');
                var target = $ACTIVE_VIDEO_JS;
                if (!target && !fsBtn) return 'none';
                try {
                    if (fsBtn) { fsBtn.click(); return 'clicked'; }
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

        val msgType = json.optString("type")
        if (msgType == "state") {
            val state = PlaybackState(
                isPlaying = json.optBoolean("isPlaying", false),
                currentTimeSec = json.optDouble("currentTime", 0.0).toFloat().coerceAtLeast(0f),
                durationSec = json.optDouble("duration", 0.0).toFloat().coerceAtLeast(0f),
                playbackRate = json.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.1f, 8.0f),
                hasVideo = json.optBoolean("hasVideo", false),
                hasAudio = json.optBoolean("hasAudio", false),
                isVideoActive = json.optBoolean("isVideoActive", false),
                videoWidth = json.optInt("videoWidth", 0).coerceAtLeast(0),
                videoHeight = json.optInt("videoHeight", 0).coerceAtLeast(0),
                rectLeftNorm = json.optDouble("rectLeftNorm", 0.0).toFloat().coerceIn(0f, 1f),
                rectTopNorm = json.optDouble("rectTopNorm", 0.0).toFloat().coerceIn(0f, 1f),
                rectRightNorm = json.optDouble("rectRightNorm", 0.0).toFloat().coerceIn(0f, 1f),
                rectBottomNorm = json.optDouble("rectBottomNorm", 0.0).toFloat().coerceIn(0f, 1f),
                mediaTitle = json.optString("mediaTitle", ""),
                mediaArtist = json.optString("mediaArtist", ""),
                artworkUrl = json.optString("artworkUrl", ""),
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
        val playing = frames.firstOrNull { it.lastState.hasAnyMedia() && it.lastState.isPlaying }
        if (playing != null) return playing.lastState
        val anyMedia = frames.firstOrNull { it.lastState.hasAnyMedia() }
        if (anyMedia != null) return anyMedia.lastState
        return PlaybackState(updatedAtMs = System.currentTimeMillis())
    }

    private fun selectBestFrame(session: WebViewSession?): FrameEntry? {
        if (session == null) return null
        val frames = session.frames
        return frames.firstOrNull { it.lastState.hasAnyMedia() && it.lastState.isPlaying }
            ?: frames.firstOrNull { it.lastState.hasAnyMedia() }
            ?: frames.firstOrNull { it.isMainFrame }
            ?: frames.firstOrNull()
    }

    private fun dispatchToAllFrames(session: WebViewSession?, cmd: JSONObject) {
        if (session == null || session.frames.isEmpty()) return
        val payload = cmd.toString()
        val stale = ArrayList<FrameEntry>()
        for (frame in session.frames) {
            try {
                frame.replyProxy.postMessage(payload)
            } catch (_: Throwable) {
                stale.add(frame)
            }
        }
        if (stale.isNotEmpty()) session.frames.removeAll(stale.toSet())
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
            return fallback?.takeIf { it.hasAnyMedia() } ?: PlaybackState()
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
                playbackRate = obj.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.1f, 8.0f),
                hasVideo = obj.optBoolean("hasVideo", false),
                hasAudio = obj.optBoolean("hasAudio", false),
                isIframe = false,
                updatedAtMs = System.currentTimeMillis()
            )
        } catch (_: Throwable) {
            fallback?.takeIf { it.hasAnyMedia() } ?: PlaybackState()
        }
    }
}
