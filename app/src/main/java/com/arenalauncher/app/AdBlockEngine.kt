package com.arenalauncher.app

import android.net.Uri
import android.webkit.WebResourceResponse
import android.webkit.WebView
import java.io.ByteArrayInputStream
import java.util.Locale

object AdBlockEngine {

    private val adAndTrackerHosts: Set<String> = hashSetOf(
        // Major Google & programmatic ad networks
        "doubleclick.net",
        "g.doubleclick.net",
        "googleads.g.doubleclick.net",
        "pubads.g.doubleclick.net",
        "securepubads.g.doubleclick.net",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "googlesyndication.com",
        "googleadservices.com",
        "www.googleadservices.com",
        "adservice.google.com",
        "adservice.google.co.in",
        "fundingchoicesmessages.google.com",
        // Amazon / Microsoft / Meta / Yahoo / Twitter
        "amazon-adsystem.com",
        "aax.amazon-adsystem.com",
        "ads.linkedin.com",
        "ads-api.twitter.com",
        "ads.twitter.com",
        "analytics.twitter.com",
        "bat.bing.com",
        "ads.yahoo.com",
        "analytics.yahoo.com",
        "gemini.yahoo.com",
        // Native / Retargeting / DSP / SSP networks
        "taboola.com",
        "cdn.taboola.com",
        "trc.taboola.com",
        "outbrain.com",
        "widgets.outbrain.com",
        "criteo.com",
        "static.criteo.net",
        "bidder.criteo.com",
        "pubmatic.com",
        "ads.pubmatic.com",
        "rubiconproject.com",
        "fastlane.rubiconproject.com",
        "openx.net",
        "adnxs.com",
        "ib.adnxs.com",
        "casalemedia.com",
        "indexww.com",
        "smartadserver.com",
        "revcontent.com",
        "mgid.com",
        "jsc.mgid.com",
        "sharethrough.com",
        "triplelift.com",
        "33across.com",
        "sovrn.com",
        "lijit.com",
        "media.net",
        "contextual.media.net",
        "bidswitch.net",
        "yieldmo.com",
        "teads.tv",
        "a.teads.tv",
        "spotxchange.com",
        "lkqd.net",
        "imasdk.googleapis.com",
        // Popunder / Aggressive / Malware ad networks
        "popads.net",
        "c1.popads.net",
        "popcash.net",
        "propellerads.com",
        "adsterra.com",
        "highperformanceformat.com",
        "exoclick.com",
        "syndication.exoclick.com",
        "juicyads.com",
        "trafficjunky.net",
        "admaven.com",
        "hilltopads.net",
        "clickadu.com",
        "pushame.com",
        "monetag.com",
        "coin-hive.com",
        "coinhive.com",
        "cryptoloot.pro",
        // Analytics, session replay & attribution trackers
        "google-analytics.com",
        "www.google-analytics.com",
        "ssl.google-analytics.com",
        "googletagmanager.com",
        "www.googletagmanager.com",
        "scorecardresearch.com",
        "sb.scorecardresearch.com",
        "quantserve.com",
        "pixel.quantserve.com",
        "hotjar.com",
        "static.hotjar.com",
        "script.hotjar.com",
        "mixpanel.com",
        "api.mixpanel.com",
        "amplitude.com",
        "api.amplitude.com",
        "segment.io",
        "api.segment.io",
        "cdn.segment.com",
        "branch.io",
        "app.link",
        "appsflyer.com",
        "adjust.com",
        "app.adjust.com",
        "fullstory.com",
        "mouseflow.com",
        "crazyegg.com",
        "clarity.ms",
        "mc.yandex.ru",
        "metrika.yandex.ru",
        "an.yandex.ru",
        "connect.facebook.net",
        "pixel.facebook.com",
        "analytics.tiktok.com",
        "business-api.tiktok.com",
        "ads.pinterest.com",
        "ct.pinterest.com",
        "sc-static.net",
        "tr.snapchat.com",
        "omtrdc.net",
        "demdex.net",
        "krxd.net",
        "bluekai.com",
        "rlcdn.com",
        "crwdcntrl.net",
        "moatads.com",
        "doubleverify.com",
        "adsafeprotected.com",
        "chartbeat.com",
        "newrelic.com",
        "bam.nr-data.net",
        "sentry.io",
        "bugsnag.com",
        // In-app / mobile ad SDK endpoints
        "unityads.unity3d.com",
        "applovin.com",
        "vungle.com",
        "inmobi.com",
        "chartboost.com",
        "mopub.com",
        "adcolony.com",
        "ironsrc.com",
        "startappservice.com"
    )

    private val adPathMarkers: List<String> = listOf(
        "/pagead/",
        "/pagead2/",
        "/ptracking",
        "/api/stats/ads",
        "/get_midroll_info",
        "/adserver",
        "/adservice",
        "/adsystem",
        "/banner_ad",
        "/bannerads",
        "/popunder",
        "/popads",
        "/prebid",
        "/vast.xml",
        "/vpaid",
        "adsense",
        "adsbygoogle",
        "ad_slot=",
        "adunit=",
        "/doubleclick/"
    )

    private val trackingParams: Set<String> = hashSetOf(
        "utm_source",
        "utm_medium",
        "utm_campaign",
        "utm_term",
        "utm_content",
        "utm_id",
        "fbclid",
        "gclid",
        "dclid",
        "gbraid",
        "wbraid",
        "msclkid",
        "yclid",
        "mc_cid",
        "mc_eid",
        "igshid",
        "ref_src",
        "ref_url",
        "_hsenc",
        "_hsmi",
        "mkt_tok",
        "vero_id",
        "wickedid"
    )

    fun isHostBlocked(host: String?, customRulesRaw: String = ""): Boolean {
        if (host.isNullOrBlank()) return false
        val lower = host.lowercase(Locale.US).trimEnd('.')

        var candidate = lower
        while (candidate.contains('.')) {
            if (adAndTrackerHosts.contains(candidate)) return true
            val dot = candidate.indexOf('.')
            if (dot < 0 || dot + 1 >= candidate.length) break
            candidate = candidate.substring(dot + 1)
        }

        if (customRulesRaw.isNotBlank()) {
            for (line in customRulesRaw.lines()) {
                val rule = line.trim().lowercase(Locale.US)
                if (rule.isEmpty() || rule.startsWith("#") || rule.startsWith("!")) continue
                val clean = rule.removePrefix("||").substringBefore("^").substringBefore("/")
                if (clean.isNotEmpty() && (lower == clean || lower.endsWith(".$clean"))) {
                    return true
                }
            }
        }
        return false
    }

    fun shouldBlockRequest(
        requestUrl: String?,
        isMainFrame: Boolean,
        prefs: PrefsManager
    ): Boolean {
        if (!prefs.adBlockEnabled || requestUrl.isNullOrBlank()) return false
        val uri = try {
            Uri.parse(requestUrl)
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme != "http" && scheme != "https") return false

        val host = uri.host
        if (isHostBlocked(host, prefs.customAdBlockRules)) {
            return true
        }

        if (!isMainFrame) {
            val lowerUrl = requestUrl.lowercase(Locale.US)
            for (marker in adPathMarkers) {
                if (lowerUrl.contains(marker)) return true
            }
            if (prefs.customAdBlockRules.isNotBlank()) {
                for (line in prefs.customAdBlockRules.lines()) {
                    val rule = line.trim().lowercase(Locale.US)
                    if (rule.startsWith("/") && lowerUrl.contains(rule)) return true
                }
            }
        }
        return false
    }

    fun emptyBlockedResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            ByteArrayInputStream(ByteArray(0))
        )
    }

    fun stripTrackingParams(url: String, prefs: PrefsManager): String {
        if (!prefs.adBlockTrackerStripEnabled) return url
        return try {
            val uri = Uri.parse(url)
            if (!uri.isHierarchical || uri.queryParameterNames.isEmpty()) return url
            val hasTracker = uri.queryParameterNames.any {
                trackingParams.contains(it.lowercase(Locale.US))
            }
            if (!hasTracker) return url

            val builder = uri.buildUpon().clearQuery()
            for (name in uri.queryParameterNames) {
                if (!trackingParams.contains(name.lowercase(Locale.US))) {
                    for (value in uri.getQueryParameters(name)) {
                        builder.appendQueryParameter(name, value)
                    }
                }
            }
            builder.build().toString()
        } catch (_: Exception) {
            url
        }
    }

    fun injectCosmeticRules(webView: WebView?, url: String?, prefs: PrefsManager) {
        if (webView == null || !prefs.adBlockEnabled || !prefs.adBlockCosmeticEnabled) return
        val isYouTube = url?.lowercase(Locale.US)?.contains("youtube.com") == true

        val cosmeticCss = """
            ins.adsbygoogle,
            .adsbygoogle,
            [id*="google_ads"],
            [id^="div-gpt-ad"],
            [class*="google-auto-placed"],
            [data-ad-slot],
            [data-ad-client],
            [data-testid="ad"],
            [aria-label="Sponsored" i],
            [aria-label="Advertisement" i],
            .taboola-widget,
            [id*="taboola"],
            [class*="taboola"],
            .OUTBRAIN,
            [id*="outbrain"],
            [class*="outbrain"],
            [class*="ad-banner"],
            [class*="ad-container"],
            [class*="ad_container"],
            [class*="ad-wrapper"],
            [class*="sponsored-card"],
            iframe[src*="doubleclick.net"],
            iframe[src*="googlesyndication.com"],
            iframe[src*="adnxs.com"],
            ytd-ad-slot-renderer,
            ytd-banner-promo-renderer,
            ytd-promoted-sparkles-web-renderer,
            ytm-promoted-sparkles-web-renderer,
            .ytp-ad-module,
            .ytp-ad-overlay-container,
            #player-ads,
            #masthead-ad {
                display: none !important;
                visibility: hidden !important;
                height: 0 !important;
                min-height: 0 !important;
                max-height: 0 !important;
                margin: 0 !important;
                padding: 0 !important;
                overflow: hidden !important;
                pointer-events: none !important;
            }
        """.trimIndent().replace("\n", " ")

        val ytSkipScript = if (isYouTube) {
            """
            if (!window.__arenaYtAdSkipper) {
                window.__arenaYtAdSkipper = true;
                setInterval(function() {
                    var skipBtn = document.querySelector('.ytp-ad-skip-button, .ytp-skip-ad-button, .ytp-ad-skip-button-modern');
                    if (skipBtn) skipBtn.click();
                    var video = document.querySelector('video');
                    var adShowing = document.querySelector('.ad-showing');
                    if (video && adShowing && isFinite(video.duration) && video.duration > 0) {
                        video.currentTime = video.duration;
                    }
                }, 600);
            }
            """.trimIndent()
        } else {
            ""
        }

        val script = """
            (function() {
                var id = 'arena-adblock-cosmetic';
                var el = document.getElementById(id);
                if (!el) {
                    el = document.createElement('style');
                    el.id = id;
                    el.textContent = "$cosmeticCss";
                    (document.head || document.documentElement).appendChild(el);
                }
                $ytSkipScript
            })();
        """.trimIndent()

        webView.evaluateJavascript(script, null)
    }
}
