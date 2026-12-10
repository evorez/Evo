package com.evo.evorez.media

import java.util.Locale

/**
 * Narrowly-scoped website compatibility adapter for HTML5 video players in Android WebView.
 *
 * Unlike full Chromium (Brave), Android WebView has no C++ VideoSurfaceLayer overlay API, so:
 * - Fullscreen videos render via WebChromeClient.onShowCustomView (closest to Brave parity).
 * - Inline videos use non-fixed (`position: absolute` with non-null `offsetParent`) viewport isolation
 *   so players such as YouTube mobile/desktop do not see `offsetParent === null` and auto-pause.
 * - On YouTube, clearing `disablePictureInPicture` (matching Brave brave-core#28593) avoids player-side
 *   PiP blocking without spoofing visibility events, running retry loops, or mutating unrelated DOM.
 */
object WebsiteMediaAdapter {

    enum class SiteProfile {
        YOUTUBE_MOBILE,
        YOUTUBE_DESKTOP,
        VIMEO,
        DIRECT_MEDIA,
        GENERIC_HTML5
    }

    fun classifyHost(host: String?, url: String? = null): SiteProfile {
        val h = host?.trim()?.lowercase(Locale.US)?.trimEnd('.').orEmpty()
        if (h == "m.youtube.com") return SiteProfile.YOUTUBE_MOBILE
        if (h == "youtube.com" || h.endsWith(".youtube.com") || h == "youtu.be" || h == "youtube-nocookie.com" || h.endsWith(".youtube-nocookie.com")) {
            return SiteProfile.YOUTUBE_DESKTOP
        }
        if (h == "vimeo.com" || h.endsWith(".vimeo.com") || h == "player.vimeo.com") {
            return SiteProfile.VIMEO
        }
        val path = url?.substringBefore('?')?.substringBefore('#')?.lowercase(Locale.US).orEmpty()
        if (path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".m3u8") ||
            path.endsWith(".mpd") || path.endsWith(".ogg") || path.endsWith(".mov")
        ) {
            return SiteProfile.DIRECT_MEDIA
        }
        return SiteProfile.GENERIC_HTML5
    }

    fun shouldPreferFullscreenPromotionOnManualPip(profile: SiteProfile): Boolean {
        return when (profile) {
            SiteProfile.YOUTUBE_MOBILE,
            SiteProfile.YOUTUBE_DESKTOP,
            SiteProfile.VIMEO -> true
            SiteProfile.DIRECT_MEDIA,
            SiteProfile.GENERIC_HTML5 -> true
        }
    }

    /**
     * One-shot, scoped script applied when PiP is allowed for the site (primarily YouTube),
     * clearing `disablePictureInPicture` on `<video>` elements without altering visibility/focus APIs.
     */
    fun buildClearDisablePipScript(profile: SiteProfile): String? {
        if (profile != SiteProfile.YOUTUBE_MOBILE && profile != SiteProfile.YOUTUBE_DESKTOP) {
            return null
        }
        return """
            (function() {
                try {
                    var vids = document.querySelectorAll('video');
                    for (var i = 0; i < vids.length; i++) {
                        if (vids[i].hasAttribute('disablepictureinpicture')) {
                            vids[i].removeAttribute('disablepictureinpicture');
                        }
                        if (vids[i].disablePictureInPicture) {
                            vids[i].disablePictureInPicture = false;
                        }
                    }
                } catch (_) {}
            })();
        """.trimIndent()
    }

    /**
     * Returns selector hints for triggering native HTML5 fullscreen on user-initiated Manual PiP.
     * Executed strictly once per explicit user button tap — never in polling loops.
     */
    fun buildFullscreenButtonSelectors(profile: SiteProfile): String {
        return when (profile) {
            SiteProfile.YOUTUBE_MOBILE ->
                "button.fullscreen-icon, button[aria-label*=\"full screen\" i], button[aria-label*=\"fullscreen\" i], .ytm-fullscreen-button button"
            SiteProfile.YOUTUBE_DESKTOP ->
                "button.ytp-fullscreen-button, button[aria-label*=\"full screen\" i], button[aria-label*=\"fullscreen\" i]"
            SiteProfile.VIMEO ->
                "button[aria-label*=\"fullscreen\" i], button[data-fullscreen-button], .vp-controls button.fullscreen"
            SiteProfile.DIRECT_MEDIA,
            SiteProfile.GENERIC_HTML5 ->
                "button[aria-label*=\"full screen\" i], button[aria-label*=\"fullscreen\" i]"
        }
    }

    /**
     * Inline PiP isolation CSS: uses `position: absolute` (never `position: fixed`) on the target
     * `<video>` / `<iframe>` with non-static `body` so `video.offsetParent !== null` and the video
     * occupies the full PiP surface without chrome or scrollbars.
     */
    const val INLINE_PIP_ISOLATION_CSS: String =
        "html, body {" +
            "position: relative !important;" +
            "margin: 0 !important;" +
            "padding: 0 !important;" +
            "width: 100vw !important;" +
            "height: 100vh !important;" +
            "background: #000000 !important;" +
            "overflow: hidden !important;" +
            "scrollbar-width: none !important;" +
            "}" +
            "html::-webkit-scrollbar, body::-webkit-scrollbar, *::-webkit-scrollbar {" +
            "display: none !important;" +
            "width: 0 !important;" +
            "height: 0 !important;" +
            "}" +
            "[data-evo-pip-ancestor=\"1\"]:not(html):not(body) {" +
            "position: static !important;" +
            "}" +
            "[data-evo-pip-ancestor=\"1\"] {" +
            "transform: none !important;" +
            "translate: none !important;" +
            "scale: none !important;" +
            "filter: none !important;" +
            "backdrop-filter: none !important;" +
            "perspective: none !important;" +
            "contain: none !important;" +
            "clip-path: none !important;" +
            "mask: none !important;" +
            "-webkit-mask: none !important;" +
            "isolation: auto !important;" +
            "overflow: visible !important;" +
            "opacity: 1 !important;" +
            "visibility: visible !important;" +
            "z-index: 2147483647 !important;" +
            "}" +
            "video[data-evo-pip-target=\"1\"], iframe[data-evo-pip-target=\"1\"] {" +
            "position: absolute !important;" +
            "inset: 0 !important;" +
            "top: 0 !important;" +
            "left: 0 !important;" +
            "right: 0 !important;" +
            "bottom: 0 !important;" +
            "width: 100vw !important;" +
            "height: 100vh !important;" +
            "min-width: 0 !important;" +
            "max-width: 100vw !important;" +
            "min-height: 0 !important;" +
            "max-height: 100vh !important;" +
            "margin: 0 !important;" +
            "padding: 0 !important;" +
            "border: 0 !important;" +
            "border-radius: 0 !important;" +
            "transform: none !important;" +
            "translate: none !important;" +
            "scale: none !important;" +
            "object-fit: contain !important;" +
            "background: #000000 !important;" +
            "opacity: 1 !important;" +
            "visibility: visible !important;" +
            "display: block !important;" +
            "z-index: 2147483647 !important;" +
            "}" +
            "video[data-evo-pip-target=\"1\"]::-webkit-media-controls {" +
            "display: none !important;" +
            "opacity: 0 !important;" +
            "}"
}
