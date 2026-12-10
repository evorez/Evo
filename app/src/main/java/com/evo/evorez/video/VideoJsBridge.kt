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
import com.evo.evorez.media.MediaDebugLogger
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
 *   3. Fixed command allowlist: only play/pause/pauseAll/toggle/seekBy/seekPercent/setVolume/query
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
        val isIframe: Boolean = false,
        val updatedAtMs: Long = 0L
    ) {
        fun hasAnyMedia(): Boolean = hasVideo || hasAudio
    }

    private data class FrameEntry(
        val origin: String,
        val isMainFrame: Boolean,
        val replyProxy: JavaScriptReplyProxy,
        var lastState: PlaybackState = PlaybackState()
    )

    private class WebViewSession(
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
                try {
                    if (navigator.mediaSession && navigator.mediaSession.metadata && navigator.mediaSession.metadata.title) {
                        mTitle = String(navigator.mediaSession.metadata.title);
                    } else if (!isIframe && document.title) {
                        mTitle = String(document.title);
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
                    isIframe: isIframe
                };
            }

            function postState(force, reqId) {
                var now = Date.now();
                var el = pickActiveMedia();
                var st = readState(el);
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

            function bindMedia(el) {
                if (!el || el.__evoBound) return;
                el.__evoBound = true;
                if (volumeScale < 0.99 && typeof el.__evoBaseVol === 'undefined') {
                    el.__evoBaseVol = el.volume;
                    try { el.volume = Math.max(0, Math.min(1, el.__evoBaseVol * volumeScale)); } catch (_) {}
                }
                ['play', 'playing', 'pause', 'ended', 'loadedmetadata', 'emptied'].forEach(function(evt) {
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

            var pipIsolationActive = false;
            var pipCurrentRole = 'mainVideo';
            var pipCurrentTargetOrigin = '';
            var pipSavedScrollX = 0;
            var pipSavedScrollY = 0;
            var pipStyleObserver = null;
            var pipResizeListener = null;
            var pipApplyingGuard = false;
            var pipTargetEl = null;

            var pipTransitionGuardActive = false;
            var pipGuardPersistent = false;
            var pipGuardExpectPlaying = false;
            var pipUserPaused = false;
            var pipSavedRate = 1.0;
            var pipGuardTimer = null;
            var pipGuardStartedAt = 0;
            var pipVisibilityHookInstalled = false;
            var lastUserGestureAt = 0;

            function markUserGesture() {
                lastUserGestureAt = Date.now();
            }
            ['pointerdown', 'touchstart', 'mousedown', 'keydown'].forEach(function(evName) {
                try {
                    document.addEventListener(evName, markUserGesture, true);
                } catch (_) {}
            });

            function setVisibilitySpoof(enabled) {
                try {
                    if (enabled) {
                        if (!document.__evoVisSpoofed) {
                            Object.defineProperty(document, 'hidden', {
                                configurable: true,
                                get: function() { return false; }
                            });
                            Object.defineProperty(document, 'visibilityState', {
                                configurable: true,
                                get: function() { return 'visible'; }
                            });
                            try {
                                Object.defineProperty(document, 'webkitHidden', {
                                    configurable: true,
                                    get: function() { return false; }
                                });
                                Object.defineProperty(document, 'webkitVisibilityState', {
                                    configurable: true,
                                    get: function() { return 'visible'; }
                                });
                            } catch (_) {}
                            try {
                                if (typeof document.hasFocus === 'function' && !document.__evoOrigHasFocus) {
                                    document.__evoOrigHasFocus = document.hasFocus;
                                    document.hasFocus = function() { return true; };
                                }
                            } catch (_) {}
                            document.__evoVisSpoofed = true;
                        }
                    } else if (document.__evoVisSpoofed) {
                        try { delete document.hidden; } catch (_) {}
                        try { delete document.visibilityState; } catch (_) {}
                        try { delete document.webkitHidden; } catch (_) {}
                        try { delete document.webkitVisibilityState; } catch (_) {}
                        try {
                            if (document.__evoOrigHasFocus) {
                                document.hasFocus = document.__evoOrigHasFocus;
                                delete document.__evoOrigHasFocus;
                            }
                        } catch (_) {}
                        document.__evoVisSpoofed = false;
                    }
                } catch (_) {}
            }

            function installVisibilityHook() {
                if (pipVisibilityHookInstalled) return;
                pipVisibilityHookInstalled = true;
                var swallowIfGuarded = function(e) {
                    if ((pipTransitionGuardActive && pipGuardExpectPlaying && !pipUserPaused) ||
                        (window.__evoFallbackPipGuard && window.__evoFallbackPipExpect && !window.__evoFallbackPipUserPaused)) {
                        try { e.stopImmediatePropagation(); } catch (_) {}
                    }
                };
                ['visibilitychange', 'webkitvisibilitychange', 'blur', 'focusout', 'pagehide'].forEach(function(evtName) {
                    try { window.addEventListener(evtName, swallowIfGuarded, true); } catch (_) {}
                    try { document.addEventListener(evtName, swallowIfGuarded, true); } catch (_) {}
                });
            }
            installVisibilityHook();

            function beginPipTransitionGuard(expectPlaying, durationMs, persistent) {
                installVisibilityHook();
                if (pipGuardTimer) {
                    clearTimeout(pipGuardTimer);
                    pipGuardTimer = null;
                }
                lastUserGestureAt = 0;
                pipGuardStartedAt = Date.now();
                pipGuardPersistent = !!persistent;
                pipGuardExpectPlaying = !!expectPlaying;
                pipUserPaused = !expectPlaying;
                pipTransitionGuardActive = true;
                if (pipGuardExpectPlaying) {
                    var active = pickActiveMedia();
                    if (active && typeof active.playbackRate === 'number' && isFinite(active.playbackRate) && active.playbackRate > 0.05) {
                        pipSavedRate = active.playbackRate;
                    }
                    setVisibilitySpoof(true);
                    if (active && active.paused && !active.ended) {
                        resumeGuardedMediaIfNeeded(active, pipSavedRate);
                    }
                } else {
                    setVisibilitySpoof(false);
                }
                if (!pipGuardPersistent) {
                    var ms = Math.max(400, Math.min(4000, Number(durationMs) || 1600));
                    pipGuardTimer = setTimeout(function() {
                        endPipTransitionGuard();
                    }, ms);
                }
            }

            function endPipTransitionGuard() {
                if (pipGuardTimer) {
                    clearTimeout(pipGuardTimer);
                    pipGuardTimer = null;
                }
                pipGuardPersistent = false;
                pipTransitionGuardActive = false;
                setVisibilitySpoof(false);
            }

            function resumeGuardedMediaIfNeeded(el, expectedRate) {
                var target = el || pickActiveMedia();
                if (!target || target.ended || pipUserPaused) return;
                if (pipTransitionGuardActive && pipGuardExpectPlaying) {
                    setVisibilitySpoof(true);
                }
                var rate = (typeof expectedRate === 'number' && isFinite(expectedRate) && expectedRate > 0.05)
                    ? expectedRate
                    : pipSavedRate;
                if (typeof rate === 'number' && isFinite(rate) && rate > 0.05 && Math.abs((target.playbackRate || 1) - rate) > 0.01) {
                    try { target.playbackRate = rate; } catch (_) {}
                }
                if (target.paused) {
                    try {
                        var pr = target.play();
                        if (pr && typeof pr.catch === 'function') pr.catch(function() {});
                    } catch (_) {}
                }
            }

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

            function pickTargetIframe(targetOrigin) {
                var frames = Array.prototype.slice.call(document.querySelectorAll('iframe'));
                if (!frames.length) return null;
                function visibleArea(f) {
                    var r = f.getBoundingClientRect();
                    if (!r || r.width <= 1 || r.height <= 1) return 0;
                    return r.width * r.height;
                }
                var visible = frames.filter(function(f) { return visibleArea(f) > 0; });
                if (targetOrigin && visible.length) {
                    var originMatches = visible.filter(function(f) {
                        try {
                            if (!f.src) return false;
                            return (new URL(f.src, location.href)).origin === targetOrigin;
                        } catch (_) {
                            return false;
                        }
                    });
                    if (originMatches.length) {
                        originMatches.sort(function(a, b) { return visibleArea(b) - visibleArea(a); });
                        return originMatches[0];
                    }
                }
                if (visible.length) {
                    visible.sort(function(a, b) { return visibleArea(b) - visibleArea(a); });
                    return visible[0];
                }
                return frames[0];
            }

            function enforceTargetPipStyle(target) {
                if (!target || !pipIsolationActive) return;
                try {
                    var cs = target.style;
                    if (cs &&
                        cs.getPropertyValue('position') === 'fixed' &&
                        cs.getPropertyValue('width') === '100vw' &&
                        cs.getPropertyValue('height') === '100vh' &&
                        cs.getPropertyValue('object-fit') === 'contain' &&
                        cs.getPropertyValue('z-index') === '2147483647'
                    ) {
                        return;
                    }
                } catch (_) {}
                pipApplyingGuard = true;
                try {
                    if (typeof target.__evoSavedStyleAttr === 'undefined') {
                        target.__evoSavedStyleAttr = target.getAttribute('style');
                    }
                    var st = target.style;
                    st.setProperty('position', 'fixed', 'important');
                    st.setProperty('inset', '0', 'important');
                    st.setProperty('top', '0', 'important');
                    st.setProperty('left', '0', 'important');
                    st.setProperty('right', '0', 'important');
                    st.setProperty('bottom', '0', 'important');
                    st.setProperty('width', '100vw', 'important');
                    st.setProperty('height', '100vh', 'important');
                    st.setProperty('min-width', '0', 'important');
                    st.setProperty('max-width', '100vw', 'important');
                    st.setProperty('min-height', '0', 'important');
                    st.setProperty('max-height', '100vh', 'important');
                    st.setProperty('margin', '0', 'important');
                    st.setProperty('padding', '0', 'important');
                    st.setProperty('border', '0', 'important');
                    st.setProperty('border-radius', '0', 'important');
                    st.setProperty('transform', 'none', 'important');
                    st.setProperty('translate', 'none', 'important');
                    st.setProperty('scale', 'none', 'important');
                    st.setProperty('object-fit', 'contain', 'important');
                    st.setProperty('background', '#000000', 'important');
                    st.setProperty('opacity', '1', 'important');
                    st.setProperty('visibility', 'visible', 'important');
                    st.setProperty('display', 'block', 'important');
                    st.setProperty('z-index', '2147483647', 'important');
                } catch (_) {}
                pipApplyingGuard = false;
            }

            function ensurePipStyleSheet() {
                var existing = document.getElementById('__evo_pip_style');
                if (existing) return existing;
                var styleEl = document.createElement('style');
                styleEl.id = '__evo_pip_style';
                styleEl.textContent =
                    'html, body {' +
                        'background: #000000 !important;' +
                        'margin: 0 !important;' +
                        'padding: 0 !important;' +
                        'width: 100vw !important;' +
                        'height: 100vh !important;' +
                        'overflow: hidden !important;' +
                        'scrollbar-width: none !important;' +
                    '}' +
                    'html::-webkit-scrollbar, body::-webkit-scrollbar, *::-webkit-scrollbar {' +
                        'display: none !important;' +
                        'width: 0 !important;' +
                        'height: 0 !important;' +
                    '}' +
                    '[data-evo-pip-ancestor="1"] {' +
                        'position: fixed !important;' +
                        'inset: 0 !important;' +
                        'top: 0 !important;' +
                        'left: 0 !important;' +
                        'right: 0 !important;' +
                        'bottom: 0 !important;' +
                        'width: 100vw !important;' +
                        'height: 100vh !important;' +
                        'min-width: 0 !important;' +
                        'max-width: 100vw !important;' +
                        'min-height: 0 !important;' +
                        'max-height: 100vh !important;' +
                        'margin: 0 !important;' +
                        'padding: 0 !important;' +
                        'border: 0 !important;' +
                        'border-radius: 0 !important;' +
                        'transform: none !important;' +
                        'translate: none !important;' +
                        'scale: none !important;' +
                        'filter: none !important;' +
                        'backdrop-filter: none !important;' +
                        'contain: none !important;' +
                        'clip-path: none !important;' +
                        'overflow: hidden !important;' +
                        'background: #000000 !important;' +
                        'opacity: 1 !important;' +
                        'visibility: visible !important;' +
                        'z-index: 2147483646 !important;' +
                    '}' +
                    '[data-evo-pip-ancestor="1"] > :not([data-evo-pip-ancestor="1"]):not([data-evo-pip-target="1"]) {' +
                        'visibility: hidden !important;' +
                        'opacity: 0 !important;' +
                        'pointer-events: none !important;' +
                    '}' +
                    'video[data-evo-pip-target="1"], iframe[data-evo-pip-target="1"] {' +
                        'position: fixed !important;' +
                        'inset: 0 !important;' +
                        'top: 0 !important;' +
                        'left: 0 !important;' +
                        'right: 0 !important;' +
                        'bottom: 0 !important;' +
                        'width: 100vw !important;' +
                        'height: 100vh !important;' +
                        'min-width: 0 !important;' +
                        'max-width: 100vw !important;' +
                        'min-height: 0 !important;' +
                        'max-height: 100vh !important;' +
                        'margin: 0 !important;' +
                        'padding: 0 !important;' +
                        'border: 0 !important;' +
                        'border-radius: 0 !important;' +
                        'transform: none !important;' +
                        'translate: none !important;' +
                        'scale: none !important;' +
                        'object-fit: contain !important;' +
                        'background: #000000 !important;' +
                        'opacity: 1 !important;' +
                        'visibility: visible !important;' +
                        'display: block !important;' +
                        'z-index: 2147483647 !important;' +
                    '}' +
                    'video[data-evo-pip-target="1"]::-webkit-media-controls {' +
                        'display: none !important;' +
                        'opacity: 0 !important;' +
                    '}';
                var host = document.head || document.documentElement;
                if (host) host.appendChild(styleEl);
                return styleEl;
            }

            function clearPipMarkersAndRestoreTargets() {
                document.querySelectorAll('[data-evo-pip-target="1"]').forEach(function(el) {
                    try {
                        if (typeof el.__evoSavedStyleAttr !== 'undefined') {
                            if (el.__evoSavedStyleAttr === null) {
                                el.removeAttribute('style');
                            } else {
                                el.setAttribute('style', el.__evoSavedStyleAttr);
                            }
                            delete el.__evoSavedStyleAttr;
                        }
                    } catch (_) {}
                    el.removeAttribute('data-evo-pip-target');
                });
                document.querySelectorAll('[data-evo-pip-ancestor="1"]').forEach(function(el) {
                    el.removeAttribute('data-evo-pip-ancestor');
                });
            }

            function applyPipIsolation(role, targetOrigin) {
                pipCurrentRole = role || 'mainVideo';
                pipCurrentTargetOrigin = targetOrigin || '';
                var target = null;
                if (pipCurrentRole === 'hostIframe' && !isIframe) {
                    target = pickTargetIframe(pipCurrentTargetOrigin) || pickActiveVideo();
                } else {
                    target = pickActiveVideo();
                }
                if (!target) return;

                if (pipIsolationActive && pipTargetEl === target && document.contains(target)) {
                    enforceTargetPipStyle(target);
                    return;
                }

                if (!pipIsolationActive) {
                    pipSavedScrollX = window.scrollX || 0;
                    pipSavedScrollY = window.scrollY || 0;
                }
                if (pipTargetEl && pipTargetEl !== target) {
                    clearPipMarkersAndRestoreTargets();
                }
                pipIsolationActive = true;
                pipTargetEl = target;

                ensurePipStyleSheet();
                target.setAttribute('data-evo-pip-target', '1');
                var p = target.parentElement;
                while (p) {
                    p.setAttribute('data-evo-pip-ancestor', '1');
                    p = p.parentElement;
                }
                enforceTargetPipStyle(target);

                if (pipStyleObserver) {
                    try { pipStyleObserver.disconnect(); } catch (_) {}
                }
                try {
                    pipStyleObserver = new MutationObserver(function() {
                        if (!pipIsolationActive || pipApplyingGuard) return;
                        if (pipTargetEl && document.contains(pipTargetEl)) {
                            enforceTargetPipStyle(pipTargetEl);
                        }
                    });
                    pipStyleObserver.observe(target, { attributes: true, attributeFilter: ['style'] });
                } catch (_) {}

                if (!pipResizeListener) {
                    pipResizeListener = function() {
                        if (!pipIsolationActive) return;
                        if (pipTargetEl && document.contains(pipTargetEl)) {
                            enforceTargetPipStyle(pipTargetEl);
                        } else {
                            applyPipIsolation(pipCurrentRole, pipCurrentTargetOrigin);
                        }
                    };
                    window.addEventListener('resize', pipResizeListener, true);
                }
            }

            function exitPipIsolation() {
                var wasActive = pipIsolationActive;
                pipIsolationActive = false;
                pipTargetEl = null;
                if (pipStyleObserver) {
                    try { pipStyleObserver.disconnect(); } catch (_) {}
                    pipStyleObserver = null;
                }
                if (pipResizeListener) {
                    try { window.removeEventListener('resize', pipResizeListener, true); } catch (_) {}
                    pipResizeListener = null;
                }
                var styleEl = document.getElementById('__evo_pip_style');
                if (styleEl && styleEl.parentNode) {
                    styleEl.parentNode.removeChild(styleEl);
                }
                clearPipMarkersAndRestoreTargets();
                if (wasActive) {
                    try { window.scrollTo(pipSavedScrollX, pipSavedScrollY); } catch (_) {}
                    try {
                        requestAnimationFrame(function() {
                            try { window.scrollTo(pipSavedScrollX, pipSavedScrollY); } catch (_) {}
                            try { window.dispatchEvent(new Event('resize')); } catch (_) {}
                        });
                    } catch (_) {}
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
                if (action === 'enterPipIsolation') {
                    applyPipIsolation(cmd.role || (isIframe ? 'iframeContent' : 'mainVideo'), cmd.targetOrigin || '');
                    return;
                }
                if (action === 'exitPipIsolation') {
                    exitPipIsolation();
                    return;
                }
                if (action === 'beginPipTransition') {
                    beginPipTransitionGuard(!!cmd.expectPlaying, cmd.durationMs, !!cmd.persistent);
                    return;
                }
                if (action === 'endPipTransition') {
                    endPipTransitionGuard();
                    return;
                }
                if (action === 'ensurePipPlaying') {
                    if (!pipUserPaused) {
                        pipGuardExpectPlaying = true;
                        resumeGuardedMediaIfNeeded(el, Number(cmd.expectedRate));
                    }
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
                        pipUserPaused = false;
                        pipGuardExpectPlaying = true;
                        var p = el.play();
                        if (p && typeof p.catch === 'function') p.catch(function() {});
                    } else if (action === 'pause') {
                        pipUserPaused = true;
                        pipGuardExpectPlaying = false;
                        endPipTransitionGuard();
                        el.pause();
                    } else if (action === 'pauseAll') {
                        pipUserPaused = true;
                        pipGuardExpectPlaying = false;
                        endPipTransitionGuard();
                        document.querySelectorAll('video, audio').forEach(function(item) {
                            try { item.pause(); } catch (_) {}
                        });
                    } else if (action === 'toggle') {
                        if (el.paused || el.ended) {
                            pipUserPaused = false;
                            pipGuardExpectPlaying = true;
                            deferredPost = true;
                            var finishToggle = function() {
                                postState(true, cmd.reqId || null);
                            };
                            var pr = el.play();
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
                            pipUserPaused = true;
                            pipGuardExpectPlaying = false;
                            endPipTransitionGuard();
                            el.pause();
                        }
                    } else if (action === 'seekBy') {
                        var delta = Number(cmd.delta) || 0;
                        var dur = (isFinite(el.duration) && el.duration > 0) ? el.duration : Infinity;
                        el.currentTime = Math.max(0, Math.min(dur, (el.currentTime || 0) + delta));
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
                    pipUserPaused = false;
                    if (typeof e.target.playbackRate === 'number' && isFinite(e.target.playbackRate) && e.target.playbackRate > 0.05) {
                        pipSavedRate = e.target.playbackRate;
                    }
                    if (pipIsolationActive && e.target.tagName === 'VIDEO' && e.target !== pipTargetEl) {
                        applyPipIsolation(pipCurrentRole, pipCurrentTargetOrigin);
                    }
                    postState(true);
                }
            }, true);

            document.addEventListener('pause', function(e) {
                if (e && e.target && (e.target.tagName === 'VIDEO' || e.target.tagName === 'AUDIO')) {
                    bindMedia(e.target);
                    var pausedTarget = e.target;
                    var nowMs = Date.now();
                    var genuineWebUserTap = !pipGuardPersistent &&
                        lastUserGestureAt > (pipGuardStartedAt + 150) &&
                        (nowMs - lastUserGestureAt) < 450;
                    if (pipTransitionGuardActive && pipGuardExpectPlaying && !pipUserPaused && !pausedTarget.ended && !genuineWebUserTap) {
                        setTimeout(function() {
                            if (pipTransitionGuardActive && pipGuardExpectPlaying && !pipUserPaused && !pausedTarget.ended) {
                                resumeGuardedMediaIfNeeded(pausedTarget, pipSavedRate);
                            }
                        }, 40);
                        setTimeout(function() {
                            if (pipTransitionGuardActive && pipGuardExpectPlaying && !pipUserPaused && !pausedTarget.ended) {
                                resumeGuardedMediaIfNeeded(pickActiveMedia() || pausedTarget, pipSavedRate);
                            }
                        }, 180);
                    } else if (!pipTransitionGuardActive && (nowMs - lastUserGestureAt) < 450) {
                        pipUserPaused = true;
                        pipGuardExpectPlaying = false;
                    } else if (genuineWebUserTap) {
                        pipUserPaused = true;
                        pipGuardExpectPlaying = false;
                    }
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
                        if (pipIsolationActive && (!pipTargetEl || !document.contains(pipTargetEl))) {
                            applyPipIsolation(pipCurrentRole, pipCurrentTargetOrigin);
                        }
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
        if (!sentToFrames || session?.latestState?.isIframe != true) {
            runMainFrameJs(webView, "var el = $ACTIVE_MEDIA_JS; if (el) { var p = el.play(); if (p && p.catch) p.catch(function(){}); }")
        }
    }

    fun pause(webView: WebView?) {
        if (webView == null) return
        val session = sessions[webView]
        val sentToFrames = dispatchFrameCommand(session, JSONObject().put("action", "pause"))
        if (!sentToFrames || session?.latestState?.isIframe != true) {
            runMainFrameJs(webView, "var el = $ACTIVE_MEDIA_JS; if (el) el.pause();")
        }
    }

    fun pauseAll(webView: WebView?, caller: String = "unknown") {
        if (webView == null) return
        MediaDebugLogger.logBridgeCall(webView.context, "pauseAll", caller)
        val session = sessions[webView]
        dispatchFrameCommand(session, JSONObject().put("action", "pauseAll"))
        runMainFrameJs(webView, "document.querySelectorAll('video, audio').forEach(function(m){ try{ m.pause(); }catch(_){} });")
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

    fun enterInlinePipPresentation(webView: WebView?) {
        if (webView == null) return
        val session = sessions[webView]
        val frames = session?.frames
        if (!frames.isNullOrEmpty()) {
            val best = selectBestFrame(session)
            if (best != null && !best.isMainFrame && session.latestState.isIframe) {
                try {
                    best.replyProxy.postMessage(
                        JSONObject()
                            .put("action", "enterPipIsolation")
                            .put("role", "iframeContent")
                            .toString()
                    )
                } catch (_: Throwable) {
                }
                val mainFrame = frames.firstOrNull { it.isMainFrame }
                if (mainFrame != null) {
                    try {
                        mainFrame.replyProxy.postMessage(
                            JSONObject()
                                .put("action", "enterPipIsolation")
                                .put("role", "hostIframe")
                                .put("targetOrigin", best.origin)
                                .toString()
                        )
                    } catch (_: Throwable) {
                    }
                    return
                }
            } else {
                val mainFrame = frames.firstOrNull { it.isMainFrame } ?: best
                if (mainFrame != null) {
                    try {
                        mainFrame.replyProxy.postMessage(
                            JSONObject()
                                .put("action", "enterPipIsolation")
                                .put("role", if (mainFrame.isMainFrame) "mainVideo" else "iframeContent")
                                .toString()
                        )
                        return
                    } catch (_: Throwable) {
                    }
                }
            }
        }
        runMainFrameJs(
            webView,
            """
            var target = $ACTIVE_VIDEO_JS;
            if (target) {
                if (!window.__evoFallbackPipSavedScroll) {
                    window.__evoFallbackPipSavedScroll = [window.scrollX || 0, window.scrollY || 0];
                }
                if (typeof target.__evoSavedStyleAttr === 'undefined') {
                    target.__evoSavedStyleAttr = target.getAttribute('style');
                }
                document.querySelectorAll('[data-evo-pip-target="1"]').forEach(function(e){ e.removeAttribute('data-evo-pip-target'); });
                document.querySelectorAll('[data-evo-pip-ancestor="1"]').forEach(function(e){ e.removeAttribute('data-evo-pip-ancestor'); });
                var s = document.getElementById('__evo_pip_style');
                if (!s) {
                    s = document.createElement('style');
                    s.id = '__evo_pip_style';
                    s.textContent = 'html,body{background:#000!important;margin:0!important;padding:0!important;width:100vw!important;height:100vh!important;overflow:hidden!important}[data-evo-pip-ancestor="1"]{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;margin:0!important;padding:0!important;transform:none!important;overflow:hidden!important;background:#000!important;z-index:2147483646!important}[data-evo-pip-ancestor="1"]>:not([data-evo-pip-ancestor="1"]):not([data-evo-pip-target="1"]){visibility:hidden!important;opacity:0!important;pointer-events:none!important}video[data-evo-pip-target="1"]{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;margin:0!important;padding:0!important;transform:none!important;object-fit:contain!important;background:#000!important;display:block!important;visibility:visible!important;opacity:1!important;z-index:2147483647!important}';
                    (document.head || document.documentElement).appendChild(s);
                }
                target.setAttribute('data-evo-pip-target', '1');
                var p = target.parentElement;
                while (p) { p.setAttribute('data-evo-pip-ancestor', '1'); p = p.parentElement; }
            }
            """.trimIndent()
        )
    }

    fun exitInlinePipPresentation(webView: WebView?) {
        if (webView == null) return
        val session = sessions[webView]
        if (session != null && session.frames.isNotEmpty()) {
            dispatchToAllFrames(session, JSONObject().put("action", "exitPipIsolation"))
            return
        }
        runMainFrameJs(
            webView,
            """
            var s = document.getElementById('__evo_pip_style');
            if (s && s.parentNode) s.parentNode.removeChild(s);
            document.querySelectorAll('[data-evo-pip-target="1"]').forEach(function(el) {
                if (typeof el.__evoSavedStyleAttr !== 'undefined') {
                    if (el.__evoSavedStyleAttr === null) el.removeAttribute('style');
                    else el.setAttribute('style', el.__evoSavedStyleAttr);
                    delete el.__evoSavedStyleAttr;
                }
                el.removeAttribute('data-evo-pip-target');
            });
            document.querySelectorAll('[data-evo-pip-ancestor="1"]').forEach(function(el) {
                el.removeAttribute('data-evo-pip-ancestor');
            });
            if (window.__evoFallbackPipSavedScroll) {
                var sc = window.__evoFallbackPipSavedScroll;
                delete window.__evoFallbackPipSavedScroll;
                window.scrollTo(sc[0], sc[1]);
                window.dispatchEvent(new Event('resize'));
            }
            """.trimIndent()
        )
    }

    fun beginPipTransition(
        webView: WebView?,
        expectPlaying: Boolean,
        durationMs: Long = 1600L,
        persistent: Boolean = false
    ) {
        if (webView == null) return
        val session = sessions[webView]
        dispatchToAllFrames(
            session,
            JSONObject()
                .put("action", "beginPipTransition")
                .put("expectPlaying", expectPlaying)
                .put("durationMs", durationMs)
                .put("persistent", persistent)
        )
        runMainFrameJs(
            webView,
            """
            if (!window.__evoFallbackPipHooks) {
                window.__evoFallbackPipHooks = true;
                var swallow = function(e) {
                    if (window.__evoFallbackPipGuard && window.__evoFallbackPipExpect && !window.__evoFallbackPipUserPaused) {
                        try { e.stopImmediatePropagation(); } catch (_) {}
                    }
                };
                ['visibilitychange', 'webkitvisibilitychange', 'blur', 'focusout', 'pagehide'].forEach(function(ev) {
                    try { window.addEventListener(ev, swallow, true); } catch (_) {}
                    try { document.addEventListener(ev, swallow, true); } catch (_) {}
                });
            }
            window.__evoFallbackPipExpect = $expectPlaying;
            window.__evoFallbackPipUserPaused = ${!expectPlaying};
            window.__evoFallbackPipPersistent = $persistent;
            window.__evoFallbackPipGuard = true;
            if (window.__evoFallbackPipTimer) {
                clearTimeout(window.__evoFallbackPipTimer);
                window.__evoFallbackPipTimer = null;
            }
            if ($expectPlaying) {
                try {
                    if (!document.__evoVisSpoofed) {
                        Object.defineProperty(document, 'hidden', { configurable: true, get: function() { return false; } });
                        Object.defineProperty(document, 'visibilityState', { configurable: true, get: function() { return 'visible'; } });
                        document.__evoVisSpoofed = true;
                    }
                } catch (_) {}
                var activeEl = $ACTIVE_MEDIA_JS;
                if (activeEl && activeEl.paused && !activeEl.ended) {
                    var rp = activeEl.play();
                    if (rp && rp.catch) rp.catch(function(){});
                }
            }
            if (!$persistent) {
                window.__evoFallbackPipTimer = setTimeout(function() {
                    window.__evoFallbackPipGuard = false;
                }, $durationMs);
            }
            """.trimIndent()
        )
    }

    fun endPipTransition(webView: WebView?) {
        if (webView == null) return
        val session = sessions[webView]
        dispatchToAllFrames(session, JSONObject().put("action", "endPipTransition"))
        runMainFrameJs(
            webView,
            """
            if (window.__evoFallbackPipTimer) {
                clearTimeout(window.__evoFallbackPipTimer);
                window.__evoFallbackPipTimer = null;
            }
            window.__evoFallbackPipPersistent = false;
            window.__evoFallbackPipGuard = false;
            window.__evoFallbackPipExpect = false;
            try {
                if (document.__evoVisSpoofed) {
                    delete document.hidden;
                    delete document.visibilityState;
                    delete document.webkitHidden;
                    delete document.webkitVisibilityState;
                    if (document.__evoOrigHasFocus) {
                        document.hasFocus = document.__evoOrigHasFocus;
                        delete document.__evoOrigHasFocus;
                    }
                    document.__evoVisSpoofed = false;
                }
            } catch (_) {}
            """.trimIndent()
        )
    }

    fun ensurePipPlayingIfNeeded(webView: WebView?, expectedRate: Float = 1.0f) {
        if (webView == null) return
        val safeRate = if (expectedRate.isFinite() && expectedRate > 0.05f) expectedRate else 1.0f
        val session = sessions[webView]
        val sent = dispatchFrameCommand(
            session,
            JSONObject()
                .put("action", "ensurePipPlaying")
                .put("expectedRate", safeRate.toDouble())
        )
        if (!sent || session?.latestState?.isIframe != true) {
            runMainFrameJs(
                webView,
                """
                var el = $ACTIVE_MEDIA_JS;
                if (el && !el.ended && !window.__evoFallbackPipUserPaused) {
                    if ($safeRate > 0.05 && Math.abs((el.playbackRate || 1) - $safeRate) > 0.01) {
                        el.playbackRate = $safeRate;
                    }
                    if (el.paused) {
                        var p = el.play();
                        if (p && p.catch) p.catch(function(){});
                    }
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

    const val VIDEO_QUALITY_1080P60_SCRIPT: String = """
        (function() {
            if (window.__evoQuality1080p60Init) return;
            window.__evoQuality1080p60Init = true;

            var proto = (location && location.protocol) ? location.protocol.toLowerCase() : '';
            if (proto !== 'https:' && proto !== 'http:') return;

            var host = (location && location.hostname) ? location.hostname.toLowerCase() : '';
            var isYouTube = host === 'youtube.com' ||
                host === 'www.youtube.com' ||
                host === 'm.youtube.com' ||
                host === 'music.youtube.com' ||
                host === 'youtube-nocookie.com' ||
                host === 'www.youtube-nocookie.com' ||
                host.endsWith('.youtube.com');
            var isTwitch = host === 'twitch.tv' || host === 'www.twitch.tv' || host === 'm.twitch.tv' || host.endsWith('.twitch.tv');

            // 1. Seed player quality preferences at document-start before player boot
            if (isYouTube) {
                try {
                    var rawYt = localStorage.getItem('yt-player-quality');
                    var shouldSeedYt = true;
                    if (rawYt) {
                        try {
                            var parsedOuter = JSON.parse(rawYt);
                            var parsedInner = parsedOuter && parsedOuter.data ? JSON.parse(parsedOuter.data) : null;
                            if (parsedInner && Number(parsedInner.quality) >= 1080) {
                                shouldSeedYt = false;
                            }
                        } catch (_) {}
                    }
                    if (shouldSeedYt) {
                        var nowMs = Date.now();
                        var expMs = nowMs + 30 * 24 * 60 * 60 * 1000;
                        localStorage.setItem('yt-player-quality', JSON.stringify({
                            data: JSON.stringify({ quality: 1080, previousQuality: 1080 }),
                            expiration: expMs,
                            creation: nowMs
                        }));
                    }
                } catch (_) {}
            } else if (isTwitch) {
                try {
                    var rawTw = localStorage.getItem('video-quality');
                    if (!rawTw || rawTw.indexOf('1080') === -1) {
                        localStorage.setItem('video-quality', JSON.stringify({ default: '1080p60' }));
                    }
                } catch (_) {}
            }

            if (!isYouTube) return;

            var manualOverrideKey = '';
            var appliedVideoKey = '';
            var retryTimers = [];

            function clearRetryTimers() {
                for (var i = 0; i < retryTimers.length; i++) {
                    clearTimeout(retryTimers[i]);
                }
                retryTimers.length = 0;
            }

            function currentYtVideoKey(player) {
                try {
                    if (player && typeof player.getVideoData === 'function') {
                        var vd = player.getVideoData();
                        if (vd && vd.video_id) return String(vd.video_id);
                    }
                } catch (_) {}
                try {
                    var u = new URL(location.href);
                    var v = u.searchParams.get('v');
                    if (v) return v;
                    if (u.pathname && u.pathname.indexOf('/shorts/') === 0) {
                        return u.pathname;
                    }
                } catch (_) {}
                return location.pathname + location.search;
            }

            function pickTargetYtQuality(player) {
                if (!player) return null;
                var preferredOrder = ['hd1080', 'hd720', 'large', 'medium', 'small'];
                try {
                    if (typeof player.getAvailableQualityData === 'function') {
                        var qData = player.getAvailableQualityData();
                        if (Array.isArray(qData) && qData.length > 0) {
                            var playable = qData.filter(function(item) {
                                return item && item.quality && item.isPlayable !== false;
                            });
                            if (playable.length > 0) {
                                var q1080_60 = playable.find(function(item) {
                                    return item.quality === 'hd1080' &&
                                        String(item.qualityLabel || '').indexOf('60') !== -1;
                                });
                                if (q1080_60) return q1080_60.quality;
                                var q1080 = playable.find(function(item) {
                                    return item.quality === 'hd1080';
                                });
                                if (q1080) return q1080.quality;
                                for (var i = 0; i < preferredOrder.length; i++) {
                                    var match = playable.find(function(item) {
                                        return item.quality === preferredOrder[i];
                                    });
                                    if (match) return match.quality;
                                }
                                return playable[0].quality;
                            }
                        }
                    }
                } catch (_) {}

                try {
                    if (typeof player.getAvailableQualityLevels === 'function') {
                        var levels = player.getAvailableQualityLevels();
                        if (Array.isArray(levels) && levels.length > 0) {
                            for (var j = 0; j < preferredOrder.length; j++) {
                                if (levels.indexOf(preferredOrder[j]) !== -1) {
                                    return preferredOrder[j];
                                }
                            }
                            return levels[0];
                        }
                    }
                } catch (_) {}
                return null;
            }

            function applyYtDefault1080p60(forceRetry) {
                var player = document.getElementById('movie_player') ||
                    document.querySelector('.html5-video-player');
                if (!player) return false;

                var key = currentYtVideoKey(player);
                if (!key) return false;
                if (manualOverrideKey && manualOverrideKey === key) return true;
                if (!forceRetry && appliedVideoKey === key) return true;

                var targetQ = pickTargetYtQuality(player);
                if (!targetQ) return false;

                try {
                    var currentQ = typeof player.getPlaybackQuality === 'function'
                        ? player.getPlaybackQuality()
                        : '';
                    if (currentQ !== targetQ) {
                        if (typeof player.setPlaybackQualityRange === 'function') {
                            player.setPlaybackQualityRange(targetQ, targetQ);
                        }
                        if (typeof player.setPlaybackQuality === 'function') {
                            player.setPlaybackQuality(targetQ);
                        }
                    }
                    appliedVideoKey = key;
                    return true;
                } catch (_) {
                    return false;
                }
            }

            function scheduleYtQualityApply() {
                clearRetryTimers();
                if (applyYtDefault1080p60(true)) {
                    // Re-verify once after stream manifests settle
                    retryTimers.push(setTimeout(function() { applyYtDefault1080p60(true); }, 650));
                    return;
                }
                [150, 450, 1000, 2000].forEach(function(delay) {
                    retryTimers.push(setTimeout(function() {
                        applyYtDefault1080p60(true);
                    }, delay));
                });
            }

            // Respect user's explicit selection from YouTube's quality menu for the current video
            document.addEventListener('click', function(e) {
                var t = e && e.target;
                if (!t || !t.closest) return;
                if (t.closest('.ytp-quality-menu, .ytp-settings-menu, ytm-bottom-sheet-renderer, [role="menuitemradio"]')) {
                    var player = document.getElementById('movie_player') ||
                        document.querySelector('.html5-video-player');
                    manualOverrideKey = currentYtVideoKey(player);
                }
            }, true);

            ['yt-navigate-finish', 'yt-page-data-updated', 'yt-player-updated'].forEach(function(ev) {
                window.addEventListener(ev, function() {
                    appliedVideoKey = '';
                    manualOverrideKey = '';
                    scheduleYtQualityApply();
                }, true);
            });

            document.addEventListener('loadedmetadata', function(e) {
                if (e && e.target && e.target.tagName === 'VIDEO') {
                    scheduleYtQualityApply();
                }
            }, true);

            document.addEventListener('playing', function(e) {
                if (e && e.target && e.target.tagName === 'VIDEO') {
                    var player = document.getElementById('movie_player') ||
                        document.querySelector('.html5-video-player');
                    var key = currentYtVideoKey(player);
                    if (key && appliedVideoKey !== key && manualOverrideKey !== key) {
                        scheduleYtQualityApply();
                    }
                }
            }, true);

            if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', scheduleYtQualityApply, { once: true });
            } else {
                scheduleYtQualityApply();
            }
        })();
    """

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
