package com.evo.evorez

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import android.webkit.WebView
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

object AdBlockEngine {

    private data class DomainScopedRule(
        val pattern: String,
        val isHostPattern: Boolean,
        val includeDomains: List<String>,
        val excludeDomains: List<String>
    )

    private val viaHosts = ConcurrentHashMap.newKeySet<String>()
    private val viaPathRules = ConcurrentHashMap.newKeySet<String>()
    private val viaDomainRules = CopyOnWriteArrayList<DomainScopedRule>()
    private val dynamicHosts = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var viaRulesLoaded = false

    fun init(context: Context) {
        if (viaRulesLoaded) return
        synchronized(this) {
            if (viaRulesLoaded) return
            try {
                context.assets.open("via_simple_filters.txt").bufferedReader().useLines { lines ->
                    lines.forEach { raw ->
                        parseRuleIntoTargets(
                            rawLine = raw,
                            allowBareHost = false,
                            hostsOut = viaHosts,
                            pathsOut = viaPathRules,
                            domainRulesOut = viaDomainRules
                        )
                    }
                }
            } catch (_: Exception) {
                // Safe fallback if asset missing.
            }
            loadDynamicHostsLocked(context)
            viaRulesLoaded = true
        }
    }

    fun reloadDynamicHosts(context: Context) {
        synchronized(this) {
            dynamicHosts.clear()
            loadDynamicHostsLocked(context)
        }
    }

    private fun loadDynamicHostsLocked(context: Context) {
        try {
            val file = java.io.File(context.filesDir, "adblock_dynamic_hosts.txt")
            if (!file.exists()) return
            file.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val host = line.trim().lowercase(Locale.US)
                    if (host.isNotEmpty() && !host.startsWith("#") && host.contains('.')) {
                        dynamicHosts.add(host)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    fun getTotalRuleCount(): Int {
        return adAndTrackerHosts.size + adPathMarkers.size + viaHosts.size + viaPathRules.size + viaDomainRules.size + dynamicHosts.size
    }

    fun getDynamicHostCount(): Int = dynamicHosts.size

    private class BlockedInputStream : InputStream() {
        override fun read(): Int {
            throw IOException("Blocked by Evo AdBlock")
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            throw IOException("Blocked by Evo AdBlock")
        }
    }

    private val adAndTrackerHosts: Set<String> = hashSetOf(
        // Major Google & programmatic ad networks
        "doubleclick.net",
        "doubleclick.com",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "adservice.google.co.in",
        "ads.google.com",
        "adwords.google.com",
        "fundingchoicesmessages.google.com",
        "imasdk.googleapis.com",
        // Amazon / Microsoft / Meta / Yahoo / Twitter
        "amazon-adsystem.com",
        "adsystem.amazon.com",
        "advertising.amazon.com",
        "assoc-amazon.com",
        "adtago.s3.amazonaws.com",
        "analyticsengine.s3.amazonaws.com",
        "analytics.s3.amazonaws.com",
        "advice-ads.s3.amazonaws.com",
        "ads.linkedin.com",
        "px.ads.linkedin.com",
        "snap.licdn.com",
        "analytics.pointdrive.linkedin.com",
        "ads-api.twitter.com",
        "ads.twitter.com",
        "analytics.twitter.com",
        "static.ads-twitter.com",
        "ads-twitter.com",
        "bat.bing.com",
        "ads.yahoo.com",
        "analytics.yahoo.com",
        "gemini.yahoo.com",
        "adtech.yahooinc.com",
        "udc.yahoo.com",
        "udcm.yahoo.com",
        "log.fc.yahoo.com",
        "geo.yahoo.com",
        "analytics.query.yahoo.com",
        "partnerads.ysm.yahoo.com",
        "beap.gemini.yahoo.com",
        "ups.analytics.yahoo.com",
        // Native / Retargeting / DSP / SSP networks
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "criteo.net",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "adnxs.com",
        "casalemedia.com",
        "indexww.com",
        "smartadserver.com",
        "revcontent.com",
        "mgid.com",
        "sharethrough.com",
        "triplelift.com",
        "33across.com",
        "sovrn.com",
        "lijit.com",
        "media.net",
        "bidswitch.net",
        "yieldmo.com",
        "teads.tv",
        "spotxchange.com",
        "lkqd.net",
        // Popunder / Aggressive / Malware ad networks
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "adsterra.com",
        "highperformanceformat.com",
        "exoclick.com",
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
        "googleanalytics.com",
        "click.googleanalytics.com",
        "analytics.google.com",
        "googletagmanager.com",
        "scorecardresearch.com",
        "quantserve.com",
        "hotjar.com",
        "hotjar.io",
        "mouseflow.com",
        "luckyorange.com",
        "luckyorange.net",
        "freshworks.com",
        "freshmarketer.com",
        "fw-cdn.com",
        "freshchat.com",
        "stats.wp.com",
        "pixel.wp.com",
        "mixpanel.com",
        "amplitude.com",
        "segment.io",
        "cdn.segment.com",
        "branch.io",
        "app.link",
        "appsflyer.com",
        "adjust.com",
        "fullstory.com",
        "crazyegg.com",
        "clarity.ms",
        // Error & crash reporting trackers
        "bugsnag.com",
        "sentry.io",
        "sentry-cdn.com",
        "getsentry.com",
        // Social trackers
        "connect.facebook.net",
        "pixel.facebook.com",
        "an.facebook.com",
        "ads.facebook.com",
        "analytics.facebook.com",
        "events.reddit.com",
        "events.redditmedia.com",
        "alb.reddit.com",
        "pixel.redditmedia.com",
        "analytics.tiktok.com",
        "analytics-sg.tiktok.com",
        "business-api.tiktok.com",
        "ads.tiktok.com",
        "ads-api.tiktok.com",
        "ads-sg.tiktok.com",
        "log.byteoversea.com",
        "ads.pinterest.com",
        "ct.pinterest.com",
        "log.pinterest.com",
        "analytics.pinterest.com",
        "trk.pinterest.com",
        "ads.youtube.com",
        "sc-static.net",
        "tr.snapchat.com",
        // Yandex & Unity & Ad Networks used in adblock-tester
        "mc.yandex.ru",
        "metrika.yandex.ru",
        "an.yandex.ru",
        "yabs.yandex.ru",
        "bs.yandex.ru",
        "direct.yandex.ru",
        "adfox.yandex.ru",
        "ads.adfox.ru",
        "banners.adfox.ru",
        "ads.yandex.ru",
        "adfstat.yandex.ru",
        "appmetrica.yandex.ru",
        "extmaps-api.yandex.net",
        "offerwall.yandex.net",
        "mc.yandex.com",
        "yandexadexchange.net",
        "top-fwz1.mail.ru",
        "ad.mail.ru",
        "rs.mail.ru",
        "r.mail.ru",
        "target.my.com",
        "counter.yadro.ru",
        "tns-counter.ru",
        "ad.adriver.ru",
        "content.adriver.ru",
        "marketgid.com",
        "smi2.ru",
        "lentainform.com",
        "teasernet.com",
        "recreativ.ru",
        "begun.ru",
        "unityads.unity3d.com",
        "cdp.cloud.unity3d.com",
        "uca.cloud.unity3d.com",
        // Data brokers / verification / APM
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
        // In-app / mobile ad SDK endpoints
        "applovin.com",
        "vungle.com",
        "inmobi.com",
        "chartboost.com",
        "mopub.com",
        "adcolony.com",
        "ironsrc.com",
        "startappservice.com",
        // Device maker telemetry (Realme, Oppo, OnePlus, Apple, Xiaomi, Huawei, Samsung)
        "iot-eu-logser.realme.com",
        "iot-logser.realme.com",
        "bdapi-ads.realmemobile.com",
        "bdapi-in-ads.realmemobile.com",
        "adsfs.oppomobile.com",
        "adx.ads.oppomobile.com",
        "ck.ads.oppomobile.com",
        "data.ads.oppomobile.com",
        "httpdns.push.oppomobile.com",
        "log.umsns.com",
        "analytics.oneplus.cn",
        "click.oneplus.cn",
        "click.oneplus.com",
        "open.oneplus.net",
        "iadsdk.apple.com",
        "metrics.icloud.com",
        "metrics.mzstatic.com",
        "api-adservices.apple.com",
        "books-analytics-events.apple.com",
        "notes-analytics-events.apple.com",
        "stocks-analytics-events.apple.com",
        "weather-analytics-events.apple.com",
        "iadcontent.apple.com",
        "iadctest.qwapi.com",
        "advertising.apple.com",
        "api.ad.xiaomi.com",
        "data.mistat.xiaomi.com",
        "data.mistat.india.xiaomi.com",
        "data.mistat.rus.xiaomi.com",
        "sdkconfig.ad.xiaomi.com",
        "sdkconfig.ad.intl.xiaomi.com",
        "tracking.miui.com",
        "tracking.intl.miui.com",
        "tracking.india.miui.com",
        "tracking.rus.miui.com",
        "sa.api.intl.miui.com",
        "adv.sec.miui.com",
        "metrics.data.hicloud.com",
        "metrics1.data.hicloud.com",
        "metrics2.data.hicloud.com",
        "metrics-dra.dt.hicloud.com",
        "logservice.hicloud.com",
        "logservice1.hicloud.com",
        "logbak.hicloud.com",
        "grs.hicloud.com",
        "samsungads.com",
        "smetrics.samsung.com",
        "nmetrics.samsung.com",
        "samsung-com.112.2o7.net",
        "analytics-api.samsunghealthcn.com",
        "iads.samsung.com",
        "ads.samsung.com",
        "gpm.samsungqbe.com",
        "log-ingestion.samsungacr.com",
        "acr0.samsungcloudsolution.com"
    )

    private val adScriptFilenames: Set<String> = hashSetOf(
        "ads.js",
        "pagead.js",
        "ad.js",
        "adv.js",
        "show_ads.js",
        "adsbygoogle.js",
        "adframe.js",
        "adscript.js",
        "ad_banner.js",
        "ad-banner.js",
        "banners.js",
        "popunder.js",
        "popads.js",
        "prebid.js",
        "gpt.js",
        "adsense.js",
        "adserver.js",
        "advert.js",
        "advertisement.js",
        "adview.js",
        "banner.js",
        "adbanner.js",
        "check_ads.js",
        "ads_check.js",
        "adcheck.js",
        "adfox.js",
        "ad.gif",
        "ads.gif",
        "banner.gif",
        "banner.png",
        "banner.jpg",
        "ad.png",
        "ad.jpg"
    )

    private val adPathMarkers: List<String> = listOf(
        "/pagead/",
        "/pagead2/",
        "/pagead.js",
        "/widget/ads.",
        "/ads.js",
        "/ad.js",
        "/show_ads.js",
        "/ads/system/",
        "/pcode/adfox/",
        "/ads/",
        "/adv/",
        "/advert/",
        "/advertising/",
        "/advertisement",
        "/banners/",
        "/banner/",
        "/banner_",
        "/banner-",
        "/reklama/",
        "/teaser/",
        "/ad_300",
        "/ad_728",
        "/ad_468",
        "/ad_240",
        "/ad_160",
        "300x250",
        "728x90",
        "468x60",
        "240x400",
        "160x600",
        "336x280",
        "300x600",
        "970x90",
        "970x250",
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

    private val cosmeticCss: String = """
        .adsbox,
        .ad-box,
        .adbox,
        .ad_box,
        #ad-box,
        #ad_box,
        #adsbox,
        .textad,
        .textads,
        .text-ad,
        .text-ads,
        .text_ad,
        .text_ads,
        .banner-ads,
        .banner_ads,
        .banner-ad,
        .banner_ad,
        .ad-banner,
        .ad_banner,
        .ad-unit,
        .ad_unit,
        .ad-zone,
        .ad_zone,
        .ad-space,
        .ad_space,
        .ad-slot,
        .ad_slot,
        .ad-block,
        .ad_block,
        .adblock,
        .pub_300x250,
        .pub_300x250m,
        .pub_728x90,
        .ad-300x250,
        .ad_300x250,
        .ad-728x90,
        .ad-160x600,
        .ad-placement,
        .sponsor-box,
        .static-ad,
        .dynamic-ad,
        #static-ad,
        #dynamic-ad,
        #ad_1,
        #ad_2,
        #AdHeader,
        #AdContainer,
        #AdContent,
        #ad-test,
        .ad-test,
        .blockAds,
        .block-ads,
        .block_ads,
        #blockAds,
        #block-ads,
        .empty-ad,
        .b-banner,
        .banner-box,
        .banner_box,
        .banner-wrap,
        .banner-wrapper,
        .banner-container,
        .ad-holder,
        .ad-place,
        .ad_place,
        .ad-item,
        .ad_item,
        .ads-item,
        .ads_item,
        .ads-block,
        .ads_block,
        .ad-frame,
        .ad_frame,
        .ads-frame,
        .reklama,
        .teaser-block,
        .advert-block,
        [id^="yandex_rtb"],
        [id^="yandex_ad"],
        [class*="yandex_ad"],
        [class*="adfox"],
        img[src*="/ads/"],
        img[src*="/adv/"],
        img[src*="/banners/"],
        img[src*="/banner/"],
        img[src*="300x250"],
        img[src*="728x90"],
        img[src*="468x60"],
        img[src*="240x400"],
        img[src*="160x600"],
        img[src*="doubleclick.net"],
        img[src*="googlesyndication.com"],
        img[src*="an.yandex.ru"],
        img[src*="yabs.yandex.ru"],
        img[alt*="Empty blockAds" i],
        img[alt*="Advertisement" i],
        iframe[src*="/ads/"],
        iframe[src*="/adv/"],
        iframe[src*="/banners/"],
        iframe[src*="300x250"],
        iframe[src*="728x90"],
        [id^="ad-test"],
        [class*="ad-test"],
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
            width: 0 !important;
            height: 0 !important;
            min-height: 0 !important;
            max-height: 0 !important;
            margin: 0 !important;
            padding: 0 !important;
            overflow: hidden !important;
            pointer-events: none !important;
        }
    """.trimIndent().replace("\n", " ")

    private data class ParsedCustomRules(
        val raw: String,
        val hosts: Set<String>,
        val paths: List<String>,
        val domainRules: List<DomainScopedRule>
    )

    @Volatile
    private var cachedCustomRules: ParsedCustomRules = ParsedCustomRules("", emptySet(), emptyList(), emptyList())

    private fun parseRuleIntoTargets(
        rawLine: String,
        allowBareHost: Boolean,
        hostsOut: MutableSet<String>,
        pathsOut: MutableCollection<String>,
        domainRulesOut: MutableList<DomainScopedRule>
    ) {
        val line = rawLine.trim().lowercase(Locale.US)
        if (line.isEmpty() ||
            line.startsWith("!") ||
            line.startsWith("#") ||
            line.startsWith("@@") ||
            line.contains("##") ||
            line.contains("#@#")
        ) {
            return
        }

        val dollarIdx = line.indexOf('$')
        if (dollarIdx >= 0) {
            val patternPart = line.substring(0, dollarIdx).trim()
            val optionsPart = line.substring(dollarIdx + 1).trim()
            if (patternPart.isEmpty()) return

            val includeDomains = ArrayList<String>()
            val excludeDomains = ArrayList<String>()
            for (opt in optionsPart.split(',')) {
                val trimmedOpt = opt.trim()
                if (trimmedOpt.startsWith("domain=")) {
                    val domainList = trimmedOpt.removePrefix("domain=")
                    for (entry in domainList.split('|')) {
                        val d = entry.trim()
                        if (d.startsWith("~")) {
                            val clean = d.removePrefix("~").trim('.').substringBefore('/')
                            if (clean.isNotEmpty()) excludeDomains.add(clean)
                        } else {
                            val clean = d.trim('.').substringBefore('/')
                            if (clean.isNotEmpty()) includeDomains.add(clean)
                        }
                    }
                }
            }

            if (includeDomains.isNotEmpty() || excludeDomains.isNotEmpty()) {
                val isHost = patternPart.startsWith("||") && !patternPart.removePrefix("||").substringBefore("^").contains("/")
                val cleanPattern = if (patternPart.startsWith("||")) {
                    patternPart.removePrefix("||").substringBefore("^").trim('.')
                } else {
                    patternPart.removeSuffix("^").trim('*')
                }
                if (cleanPattern.isNotEmpty()) {
                    domainRulesOut.add(
                        DomainScopedRule(
                            pattern = cleanPattern,
                            isHostPattern = isHost,
                            includeDomains = includeDomains,
                            excludeDomains = excludeDomains
                        )
                    )
                }
                return
            }

            // No $domain= option: strip $modifiers and fall through with patternPart
            if (patternPart.startsWith("||") && patternPart.endsWith("^")) {
                val host = patternPart.removePrefix("||").removeSuffix("^")
                if (host.isNotEmpty() && !host.contains("/")) hostsOut.add(host)
            } else if (patternPart.startsWith("||")) {
                val pathRule = patternPart.removePrefix("||").substringBefore("^")
                if (pathRule.contains("/")) pathsOut.add(pathRule) else if (pathRule.isNotEmpty()) hostsOut.add(pathRule)
            } else if (patternPart.startsWith("/")) {
                pathsOut.add(patternPart.removeSuffix("^"))
            }
            return
        }

        when {
            line.startsWith("||") && line.endsWith("^") -> {
                val host = line.removePrefix("||").removeSuffix("^")
                if (host.isNotEmpty() && !host.contains("/")) {
                    hostsOut.add(host)
                }
            }
            line.startsWith("||") -> {
                val pathRule = line.removePrefix("||").substringBefore("^")
                if (pathRule.contains("/")) {
                    pathsOut.add(pathRule)
                } else if (pathRule.isNotEmpty()) {
                    hostsOut.add(pathRule)
                }
            }
            line.startsWith("/") -> {
                pathsOut.add(line)
            }
            allowBareHost -> {
                val clean = line.removePrefix("||").substringBefore("^").substringBefore("/")
                if (clean.isNotEmpty()) {
                    hostsOut.add(clean)
                }
            }
        }
    }

    private fun hostMatchesDomainOption(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }

    private fun matchesDomainScopedRule(
        rule: DomainScopedRule,
        lowerHost: String,
        lowerUrl: String,
        docHostLower: String?
    ): Boolean {
        if (docHostLower.isNullOrEmpty()) {
            if (rule.includeDomains.isNotEmpty()) return false
        } else {
            for (ex in rule.excludeDomains) {
                if (hostMatchesDomainOption(docHostLower, ex)) return false
            }
            if (rule.includeDomains.isNotEmpty()) {
                var matched = false
                for (inc in rule.includeDomains) {
                    if (hostMatchesDomainOption(docHostLower, inc)) {
                        matched = true
                        break
                    }
                }
                if (!matched) return false
            }
        }
        return if (rule.isHostPattern) {
            hostMatchesDomainOption(lowerHost, rule.pattern)
        } else {
            lowerUrl.contains(rule.pattern)
        }
    }

    private fun getParsedCustomRules(raw: String): ParsedCustomRules {
        if (raw.isBlank()) return ParsedCustomRules("", emptySet(), emptyList(), emptyList())
        val cached = cachedCustomRules
        if (cached.raw == raw) return cached
        val hosts = HashSet<String>()
        val paths = ArrayList<String>()
        val domainRules = ArrayList<DomainScopedRule>()
        for (line in raw.lines()) {
            parseRuleIntoTargets(
                rawLine = line,
                allowBareHost = true,
                hostsOut = hosts,
                pathsOut = paths,
                domainRulesOut = domainRules
            )
        }
        val parsed = ParsedCustomRules(raw, hosts, paths, domainRules)
        cachedCustomRules = parsed
        return parsed
    }

    private val fastPathMediaCdnSuffixes: List<String> = listOf(
        "googlevideo.com",
        "ytimg.com",
        "ggpht.com",
        "cdninstagram.com",
        "fbcdn.net",
        "tiktokcdn.com",
        "tiktokv.com",
        "v.redd.it",
        "video.twimg.com",
        "scdn.co"
    )

    private val fastPathMediaExtensions: Set<String> = hashSetOf(
        "mp4", "m4s", "m4v", "webm", "ts", "m4a", "aac", "mp3",
        "mpd", "m3u8", "vtt", "woff", "woff2", "ttf", "otf"
    )

    private fun isVideoCdnOrSegment(lowerHost: String, pathEndLower: String): Boolean {
        for (suffix in fastPathMediaCdnSuffixes) {
            if (lowerHost == suffix || lowerHost.endsWith(".$suffix")) {
                return true
            }
        }
        val dotIdx = pathEndLower.lastIndexOf('.')
        if (dotIdx >= 0 && dotIdx + 1 < pathEndLower.length) {
            val ext = pathEndLower.substring(dotIdx + 1)
            if (fastPathMediaExtensions.contains(ext)) {
                return true
            }
        }
        return false
    }

    fun isHostBlocked(host: String?, customRulesRaw: String = ""): Boolean {
        if (host.isNullOrBlank()) return false
        val lower = host.lowercase(Locale.US).trimEnd('.')

        val customHosts = if (customRulesRaw.isNotBlank()) {
            getParsedCustomRules(customRulesRaw).hosts
        } else {
            emptySet()
        }

        var candidate = lower
        while (candidate.contains('.')) {
            if (adAndTrackerHosts.contains(candidate) ||
                viaHosts.contains(candidate) ||
                dynamicHosts.contains(candidate) ||
                customHosts.contains(candidate)
            ) {
                return true
            }
            val dot = candidate.indexOf('.')
            if (dot < 0 || dot + 1 >= candidate.length) break
            candidate = candidate.substring(dot + 1)
        }
        if (customHosts.contains(lower)) return true
        return false
    }

    /**
     * Hosts where adblock stays fully out of the way BY DEFAULT: login/app-heavy surfaces
     * with no ad inventory whose XHR/SPA flows break when requests or DOM nodes are
     * filtered (GitHub settings rendered GitHub's error page for normal users who had no
     * idea a shield existed). Explicit user custom rules are checked first and still win.
     */
    /**
     * Ad-network / analytics CONSOLE hosts where adblock disables ITSELF while the user is
     * ON the page (example: AdMob's app list dashboard) — these dashboards break under
     * request + DOM filtering (blank panels, dead charts). Page-context only: every other
     * site keeps full adblock, and ad requests FROM other sites TO these hosts still block.
     */
    private val SENSITIVE_SITE_HOSTS = setOf(
        "admob.google.com",
        "adsense.google.com",
        "ads.google.com",
        "analytics.google.com",
        "tagmanager.google.com",
        "business.facebook.com",
        "adsmanager.facebook.com",
        "ads.tiktok.com",
        "app.bingads.microsoft.com",
        "ads.linkedin.com",
    )

    fun isSensitiveSiteHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val h = host.lowercase(Locale.US).trimEnd('.')
        return SENSITIVE_SITE_HOSTS.any { h == it || h.endsWith(".$it") }
    }

    fun isAdblockExemptHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val h = host.lowercase(Locale.US).trimEnd('.')
        return h == "github.com" || h.endsWith(".github.com") ||
            h == "githubassets.com" || h.endsWith(".githubassets.com") ||
            h.endsWith(".githubusercontent.com")
    }

    fun shouldBlockRequest(
        requestUrl: String?,
        isMainFrame: Boolean,
        prefs: PrefsManager,
        documentHost: String? = null
    ): Boolean {
        val t0 = if (DebugPerfMonitor.isEnabled) System.nanoTime() else 0L
        val result = shouldBlockRequestInternal(requestUrl, isMainFrame, prefs, documentHost)
        if (DebugPerfMonitor.isEnabled) {
            DebugPerfMonitor.recordAdBlockCheck(System.nanoTime() - t0)
        }
        return result
    }

    private fun shouldBlockRequestInternal(
        requestUrl: String?,
        isMainFrame: Boolean,
        prefs: PrefsManager,
        documentHost: String? = null
    ): Boolean {
        if (!prefs.adBlockEnabled || requestUrl.isNullOrBlank()) return false
        if (!documentHost.isNullOrBlank() && !prefs.isSiteShieldsEnabled(documentHost)) return false
        // Sensitive consoles (AdMob etc.): adblock stands down entirely on this page.
        if (isSensitiveSiteHost(documentHost)) return false

        val schemeLen = when {
            requestUrl.startsWith("https://", ignoreCase = true) -> 8
            requestUrl.startsWith("http://", ignoreCase = true) -> 7
            else -> return false
        }

        val urlLen = requestUrl.length
        var authEnd = schemeLen
        while (authEnd < urlLen) {
            val c = requestUrl[authEnd]
            if (c == '/' || c == '?' || c == '#') break
            authEnd++
        }
        if (authEnd <= schemeLen) return false
        val authority = requestUrl.substring(schemeLen, authEnd)
        val atIdx = authority.lastIndexOf('@')
        val hostPort = if (atIdx >= 0) authority.substring(atIdx + 1) else authority
        val colonIdx = hostPort.indexOf(':')
        val rawHost = if (colonIdx >= 0) hostPort.substring(0, colonIdx) else hostPort
        if (rawHost.isEmpty()) return false
        val lowerHost = rawHost.lowercase(Locale.US).trimEnd('.')

        val customRaw = prefs.customAdBlockRules
        if (isHostBlocked(lowerHost, customRaw)) {
            return true
        }
        if (isAdblockExemptHost(lowerHost)) return false

        if (!isMainFrame) {
            var pathEnd = authEnd
            while (pathEnd < urlLen) {
                val c = requestUrl[pathEnd]
                if (c == '?' || c == '#') break
                pathEnd++
            }
            val lastSlash = requestUrl.lastIndexOf('/', (pathEnd - 1).coerceAtLeast(authEnd))
            val lastSegLower = if (lastSlash in authEnd until pathEnd) {
                requestUrl.substring(lastSlash + 1, pathEnd).lowercase(Locale.US)
            } else {
                ""
            }
            if (lastSegLower.isNotEmpty() && adScriptFilenames.contains(lastSegLower)) {
                return true
            }
            if (isVideoCdnOrSegment(lowerHost, lastSegLower)) {
                return false
            }

            val lowerUrl = requestUrl.lowercase(Locale.US)
            val docHostLower = documentHost?.lowercase(Locale.US)?.trimEnd('.')
            for (dRule in viaDomainRules) {
                if (matchesDomainScopedRule(dRule, lowerHost, lowerUrl, docHostLower)) return true
            }
            for (marker in adPathMarkers) {
                if (lowerUrl.contains(marker)) return true
            }
            for (vRule in viaPathRules) {
                if (lowerUrl.contains(vRule)) return true
            }
            if (customRaw.isNotBlank()) {
                val customParsed = getParsedCustomRules(customRaw)
                for (dRule in customParsed.domainRules) {
                    if (matchesDomainScopedRule(dRule, lowerHost, lowerUrl, docHostLower)) return true
                }
                for (rule in customParsed.paths) {
                    if (lowerUrl.contains(rule)) return true
                }
            }
        }
        return false
    }

    /**
     * Returns HTTP 403 backed by a stream that throws IOException on read() so
     * WebView aborts sub-resources (script/img/iframe/XHR) with net::ERR_FAILED.
     */
    fun emptyBlockedResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            403,
            "Blocked",
            mapOf("Cache-Control" to "no-store"),
            BlockedInputStream()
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

    /**
     * Document-start script that hooks fetch / XHR / sendBeacon via the native
     * AdBlockBridge (so even mode:'no-cors' fetch requests reject immediately like
     * Brave's ERR_BLOCKED_BY_CLIENT) and installs cosmetic hiding before first paint.
     */
    fun buildDocumentStartScript(): String {
        val quotedCss = JSONObject.quote(cosmeticCss)
        return """
            (function() {
                if (window.__evoAdBlockInit) return;
                window.__evoAdBlockInit = true;

                // EVO: exempt hosts (github.com family) — no ad inventory, and their SPA
                // breaks when fetch/DOM is filtered. Stay fully out of the way here.
                try {
                    var evoEh = location.hostname.toLowerCase();
                    var evoEx = ['github.com', 'githubassets.com', 'githubusercontent.com',
                        'admob.google.com', 'adsense.google.com', 'ads.google.com',
                        'analytics.google.com', 'tagmanager.google.com',
                        'business.facebook.com', 'adsmanager.facebook.com',
                        'ads.tiktok.com', 'app.bingads.microsoft.com', 'ads.linkedin.com'];
                    for (var evoEi = 0; evoEi < evoEx.length; evoEi++) {
                        if (evoEh === evoEx[evoEi] || evoEh.endsWith('.' + evoEx[evoEi])) return;
                    }
                } catch (evoEe) {}

                function resolveUrl(raw) {
                    try {
                        var str = (typeof raw === 'string') ? raw : (raw && raw.url ? raw.url : String(raw));
                        return new URL(str, location.href).href;
                    } catch (e) {
                        return '';
                    }
                }

                function isBlocked(url) {
                    try {
                        if (!url || url.indexOf('http') !== 0) return false;
                        if (url.indexOf('googlevideo.com/') !== -1 ||
                            url.indexOf('cdninstagram.com/') !== -1 ||
                            url.indexOf('fbcdn.net/') !== -1 ||
                            url.indexOf('ytimg.com/') !== -1 ||
                            url.indexOf('tiktokcdn.com/') !== -1) {
                            return false;
                        }
                        return Boolean(window.__evoAdBlock && window.__evoAdBlock.shouldBlock(url));
                    } catch (e) {
                        return false;
                    }
                }

                if (typeof window.fetch === 'function') {
                    var origFetch = window.fetch;
                    window.fetch = function(input, init) {
                        var target = resolveUrl(input);
                        if (isBlocked(target)) {
                            return Promise.reject(new TypeError('Failed to fetch'));
                        }
                        return origFetch.apply(this, arguments);
                    };
                }

                if (typeof XMLHttpRequest !== 'undefined') {
                    var origOpen = XMLHttpRequest.prototype.open;
                    var origSend = XMLHttpRequest.prototype.send;
                    XMLHttpRequest.prototype.open = function(method, url) {
                        this.__evoUrl = resolveUrl(url);
                        return origOpen.apply(this, arguments);
                    };
                    XMLHttpRequest.prototype.send = function() {
                        if (isBlocked(this.__evoUrl)) {
                            var self = this;
                            setTimeout(function() {
                                try {
                                    Object.defineProperty(self, 'readyState', { value: 4, configurable: true });
                                    Object.defineProperty(self, 'status', { value: 0, configurable: true });
                                } catch (e) {}
                                if (typeof self.onerror === 'function') {
                                    self.onerror(new ProgressEvent('error'));
                                }
                                self.dispatchEvent(new ProgressEvent('error'));
                                if (typeof self.onloadend === 'function') {
                                    self.onloadend(new ProgressEvent('loadend'));
                                }
                                self.dispatchEvent(new ProgressEvent('loadend'));
                            }, 0);
                            return;
                        }
                        return origSend.apply(this, arguments);
                    };
                }

                if (navigator && typeof navigator.sendBeacon === 'function') {
                    var origBeacon = navigator.sendBeacon.bind(navigator);
                    navigator.sendBeacon = function(url, data) {
                        if (isBlocked(resolveUrl(url))) {
                            return false;
                        }
                        return origBeacon(url, data);
                    };
                }

                var cssText = $quotedCss;
                var cosmeticAllowed = true;
                try {
                    if (window.__evoAdBlock) cosmeticAllowed = Boolean(window.__evoAdBlock.cosmeticEnabled());
                } catch (e) {}

                function applyCosmetic() {
                    if (!cosmeticAllowed) return false;
                    var target = document.head || document.documentElement;
                    if (!target) return false;
                    var el = document.getElementById('evo-adblock-cosmetic');
                    if (!el) {
                        el = document.createElement('style');
                        el.id = 'evo-adblock-cosmetic';
                        el.textContent = cssText;
                        target.appendChild(el);
                    }
                    return true;
                }

                if (!applyCosmetic() && cosmeticAllowed) {
                    document.addEventListener('DOMContentLoaded', applyCosmetic, { once: true });
                }

                document.addEventListener('error', function(e) {
                    var t = e && e.target;
                    if (t && (t.tagName === 'IMG' || t.tagName === 'IFRAME' || t.tagName === 'OBJECT' || t.tagName === 'EMBED')) {
                        var src = t.currentSrc || t.src || t.data || '';
                        if (src && isBlocked(resolveUrl(src))) {
                            t.style.setProperty('display', 'none', 'important');
                            t.style.setProperty('width', '0', 'important');
                            t.style.setProperty('height', '0', 'important');
                        }
                    }
                }, true);
            })();
        """.trimIndent()
    }

    fun injectCosmeticRules(webView: WebView?, url: String?, prefs: PrefsManager) {
        if (webView == null || !prefs.adBlockEnabled || !prefs.adBlockCosmeticEnabled) return
        val pageHost = try {
            Uri.parse(url ?: "").host
        } catch (_: Exception) {
            null
        }
        if (isAdblockExemptHost(pageHost)) return
        if (isSensitiveSiteHost(pageHost)) return
        val quotedCss = JSONObject.quote(cosmeticCss)

        val script = """
            (function() {
                if (!document.getElementById('evo-adblock-cosmetic')) {
                    var cssText = $quotedCss;
                    var target = document.head || document.documentElement;
                    if (target) {
                        var el = document.createElement('style');
                        el.id = 'evo-adblock-cosmetic';
                        el.textContent = cssText;
                        target.appendChild(el);
                    }
                }
            })();
        """.trimIndent()

        webView.evaluateJavascript(script, null)
    }
}
