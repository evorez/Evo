package com.evo.evorez

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.Arrays
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Debug-only performance measurement helper for profiling WebView request interception
 * and JS bridge overhead without modifying release builds or blocking behavior.
 */
object DebugPerfMonitor {

    const val TAG = "EvoPerf"
    const val ACTION_RESET = "com.evo.evorez.DEBUG_PERF_RESET"
    const val ACTION_DUMP = "com.evo.evorez.DEBUG_PERF_DUMP"

    private const val BUFFER_CAP = 16384
    private const val AUTO_LOG_INTERVAL_MS = 5000L

    @Volatile
    var isEnabled: Boolean = false
        private set

    private val initialized = AtomicBoolean(false)
    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var debugReceiver: BroadcastReceiver? = null

    @Volatile
    var activeHostHint: String = "-"

    @Volatile
    var barHiddenHint: Boolean = false

    @Volatile
    var blurActiveHint: Boolean = false

    private class SampleWindow {
        private val lock = Any()
        private val samples = LongArray(BUFFER_CAP)
        private var writeIdx = 0
        private var sampleCount = 0
        private var totalCount = 0L
        private var blockedCount = 0L
        private var sumNs = 0L
        private var maxNs = 0L

        fun record(durationNs: Long, blocked: Boolean) {
            synchronized(lock) {
                samples[writeIdx] = durationNs
                writeIdx = (writeIdx + 1) % BUFFER_CAP
                if (sampleCount < BUFFER_CAP) sampleCount++
                totalCount++
                if (blocked) blockedCount++
                sumNs += durationNs
                if (durationNs > maxNs) maxNs = durationNs
            }
        }

        fun reset() {
            synchronized(lock) {
                writeIdx = 0
                sampleCount = 0
                totalCount = 0L
                blockedCount = 0L
                sumNs = 0L
                maxNs = 0L
            }
        }

        fun snapshot(): Stats {
            val copy: LongArray
            val n: Int
            val total: Long
            val blocked: Long
            val sum: Long
            val max: Long
            synchronized(lock) {
                n = sampleCount
                total = totalCount
                blocked = blockedCount
                sum = sumNs
                max = maxNs
                copy = if (n > 0) samples.copyOf(n) else LongArray(0)
            }
            if (total == 0L || n == 0) {
                return Stats(0L, 0L, 0L, 0L, 0L)
            }
            Arrays.sort(copy)
            val p95Index = ((n - 1) * 95) / 100
            val avgUs = (sum / total) / 1000L
            val p95Us = copy[p95Index] / 1000L
            val maxUs = max / 1000L
            return Stats(total, blocked, avgUs, p95Us, maxUs)
        }
    }

    data class Stats(
        val total: Long,
        val blocked: Long,
        val avgUs: Long,
        val p95Us: Long,
        val maxUs: Long
    )

    private val wvWindow = SampleWindow()
    private val swWindow = SampleWindow()
    private val jsBlockWindow = SampleWindow()
    private val jsCosmeticCalls = AtomicLong(0L)
    private val pageAdBlockCalls = AtomicLong(0L)
    private val pageAdBlockNs = AtomicLong(0L)
    private val pageAdBlockMaxNs = AtomicLong(0L)
    private val pageInterceptCalls = AtomicLong(0L)
    private val pageInterceptNs = AtomicLong(0L)
    private val pageInterceptMaxNs = AtomicLong(0L)
    private val pageBlockedCount = AtomicLong(0L)
    private val totalAdBlockCalls = AtomicLong(0L)
    private val totalAdBlockNs = AtomicLong(0L)
    private val windowStartMs = AtomicLong(0L)
    private val lastAutoLogMs = AtomicLong(0L)

    @Volatile private var pageNavStartMs = 0L
    @Volatile private var pageStartedMs = 0L
    @Volatile private var pageFirstSubresourceMs = 0L
    @Volatile private var pageCommitVisibleMs = 0L
    @Volatile private var pageProgress80Ms = 0L
    @Volatile private var pageHostHash = "-"
    @Volatile private var pageHttpsUpgraded = false
    @Volatile private var pageHttpsOnly = false
    @Volatile private var pageDnsMode = "SYSTEM"
    @Volatile private var pageCacheMode = "LOAD_DEFAULT"
    @Volatile private var pageDohStartCount = 0L
    @Volatile private var pageDohStartNs = 0L

    fun hashHost(host: String?): String {
        val clean = host?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: return "-"
        return clean.hashCode().toUInt().toString(16).padStart(8, '0')
    }

    fun init(context: Context) {
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        isEnabled = debuggable
        if (!debuggable) return
        if (!initialized.compareAndSet(false, true)) return

        val app = context.applicationContext
        appContext = app
        val now = SystemClock.elapsedRealtime()
        windowStartMs.set(now)
        lastAutoLogMs.set(now)

        val filter = IntentFilter().apply {
            addAction(ACTION_RESET)
            addAction(ACTION_DUMP)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    ACTION_RESET -> reset()
                    ACTION_DUMP -> dump("manual")
                }
            }
        }
        debugReceiver = receiver
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        Log.i(TAG, "DebugPerfMonitor initialized (debuggable=true)")
    }

    fun unregister(context: Context) {
        val receiver = debugReceiver ?: return
        val app = appContext ?: context.applicationContext
        debugReceiver = null
        initialized.set(false)
        runCatching { app.unregisterReceiver(receiver) }
    }

    fun recordWebViewIntercept(durationNs: Long, blocked: Boolean) {
        if (!isEnabled) return
        wvWindow.record(durationNs, blocked)
        pageInterceptCalls.incrementAndGet()
        pageInterceptNs.addAndGet(durationNs.coerceAtLeast(0L))
        updateAtomicMax(pageInterceptMaxNs, durationNs)
        if (blocked) pageBlockedCount.incrementAndGet()
        maybeAutoLog()
    }

    private fun updateAtomicMax(target: AtomicLong, value: Long) {
        while (true) {
            val prev = target.get()
            if (value <= prev || target.compareAndSet(prev, value)) break
        }
    }

    fun recordSwIntercept(durationNs: Long, blocked: Boolean) {
        if (!isEnabled) return
        swWindow.record(durationNs, blocked)
        maybeAutoLog()
    }

    fun recordJsBridgeBlock(durationNs: Long, blocked: Boolean) {
        if (!isEnabled) return
        jsBlockWindow.record(durationNs, blocked)
    }

    fun recordJsBridgeCosmetic() {
        if (!isEnabled) return
        jsCosmeticCalls.incrementAndGet()
    }

    fun recordAdBlockCheck(durationNs: Long) {
        if (!isEnabled) return
        val clamped = durationNs.coerceAtLeast(0L)
        pageAdBlockCalls.incrementAndGet()
        pageAdBlockNs.addAndGet(clamped)
        updateAtomicMax(pageAdBlockMaxNs, clamped)
        totalAdBlockCalls.incrementAndGet()
        totalAdBlockNs.addAndGet(clamped)
    }

    fun onNavigationStart(
        host: String?,
        httpsUpgraded: Boolean,
        httpsOnly: Boolean,
        dnsMode: String,
        cacheMode: String,
        dohStats: Pair<Long, Long>
    ) {
        if (!isEnabled) return
        val now = SystemClock.elapsedRealtime()
        pageNavStartMs = now
        pageStartedMs = 0L
        pageFirstSubresourceMs = 0L
        pageCommitVisibleMs = 0L
        pageProgress80Ms = 0L
        pageHostHash = hashHost(host)
        activeHostHint = pageHostHash
        pageHttpsUpgraded = httpsUpgraded
        pageHttpsOnly = httpsOnly
        pageDnsMode = dnsMode
        pageCacheMode = cacheMode
        pageDohStartCount = dohStats.first
        pageDohStartNs = dohStats.second
        pageAdBlockCalls.set(0L)
        pageAdBlockNs.set(0L)
        pageAdBlockMaxNs.set(0L)
        pageInterceptCalls.set(0L)
        pageInterceptNs.set(0L)
        pageInterceptMaxNs.set(0L)
        pageBlockedCount.set(0L)
    }

    fun onPageLoadStarted(
        host: String? = null,
        httpsOnly: Boolean = false,
        dnsMode: String = pageDnsMode,
        cacheMode: String = pageCacheMode,
        dohStats: Pair<Long, Long>? = null
    ) {
        if (!isEnabled) return
        val now = SystemClock.elapsedRealtime()
        if (pageNavStartMs == 0L || (now - pageNavStartMs) > 60_000L) {
            pageNavStartMs = now
            pageFirstSubresourceMs = 0L
            pageCommitVisibleMs = 0L
            pageProgress80Ms = 0L
            pageHttpsUpgraded = false
            pageAdBlockCalls.set(0L)
            pageAdBlockNs.set(0L)
            pageAdBlockMaxNs.set(0L)
            pageInterceptCalls.set(0L)
            pageInterceptNs.set(0L)
            pageInterceptMaxNs.set(0L)
            pageBlockedCount.set(0L)
            if (dohStats != null) {
                pageDohStartCount = dohStats.first
                pageDohStartNs = dohStats.second
            }
        }
        pageStartedMs = now
        if (!host.isNullOrBlank()) {
            pageHostHash = hashHost(host)
            activeHostHint = pageHostHash
        }
        pageHttpsOnly = httpsOnly
        pageDnsMode = dnsMode
        pageCacheMode = cacheMode
    }

    fun onFirstSubresource() {
        if (!isEnabled) return
        if (pageFirstSubresourceMs == 0L) {
            pageFirstSubresourceMs = SystemClock.elapsedRealtime()
        }
    }

    fun onPageCommitVisible() {
        if (!isEnabled) return
        if (pageCommitVisibleMs == 0L) {
            pageCommitVisibleMs = SystemClock.elapsedRealtime()
        }
    }

    fun onProgressReached(progress: Int) {
        if (!isEnabled) return
        if (progress >= 80 && pageProgress80Ms == 0L) {
            pageProgress80Ms = SystemClock.elapsedRealtime()
        }
    }

    fun onPageLoadFinished(dohStats: Pair<Long, Long> = 0L to 0L) {
        if (!isEnabled) return
        val finishMs = SystemClock.elapsedRealtime()
        val originMs = if (pageNavStartMs > 0L) pageNavStartMs else pageStartedMs
        fun deltaOrNeg(ts: Long): Long = if (originMs > 0L && ts >= originMs) ts - originMs else -1L

        val calls = pageAdBlockCalls.get()
        val totalMs = pageAdBlockNs.get() / 1_000_000.0
        val adMaxMs = pageAdBlockMaxNs.get() / 1_000_000.0
        val iCalls = pageInterceptCalls.get()
        val iTotalMs = pageInterceptNs.get() / 1_000_000.0
        val iMaxMs = pageInterceptMaxNs.get() / 1_000_000.0
        val blocked = pageBlockedCount.get()
        val dohDeltaCount = (dohStats.first - pageDohStartCount).coerceAtLeast(0L)
        val dohDeltaNs = (dohStats.second - pageDohStartNs).coerceAtLeast(0L)
        val dohAvgMs = if (dohDeltaCount > 0L) (dohDeltaNs / dohDeltaCount) / 1_000_000.0 else 0.0
        val (dlFiles, dlConns) = FastDownloadEngine.getDebugActiveCounts()

        Log.i(
            TAG,
            "[timeline] hostHash=$pageHostHash " +
                "navToStartMs=${deltaOrNeg(pageStartedMs)} " +
                "navToFirstSubMs=${deltaOrNeg(pageFirstSubresourceMs)} " +
                "navToCommitMs=${deltaOrNeg(pageCommitVisibleMs)} " +
                "navToP80Ms=${deltaOrNeg(pageProgress80Ms)} " +
                "navToFinishMs=${deltaOrNeg(finishMs)} " +
                "interceptCalls=$iCalls interceptTotalMs=${"%.2f".format(iTotalMs)} interceptMaxMs=${"%.2f".format(iMaxMs)} " +
                "adblockCalls=$calls adblockTotalMs=${"%.2f".format(totalMs)} adblockMaxMs=${"%.2f".format(adMaxMs)} blocked=$blocked " +
                "dnsMode=$pageDnsMode dohLookups=$dohDeltaCount dohAvgMs=${"%.2f".format(dohAvgMs)} " +
                "httpsUpgradeFired=$pageHttpsUpgraded httpsOnly=$pageHttpsOnly cacheMode=$pageCacheMode " +
                "dlActiveFiles=$dlFiles dlActiveConns=$dlConns"
        )
        pageNavStartMs = 0L
    }

    fun reset() {
        if (!isEnabled) return
        wvWindow.reset()
        swWindow.reset()
        jsBlockWindow.reset()
        jsCosmeticCalls.set(0L)
        pageAdBlockCalls.set(0L)
        pageAdBlockNs.set(0L)
        totalAdBlockCalls.set(0L)
        totalAdBlockNs.set(0L)
        val now = SystemClock.elapsedRealtime()
        windowStartMs.set(now)
        lastAutoLogMs.set(now)
        Log.i(TAG, "RESET window")
    }

    private fun maybeAutoLog() {
        val now = SystemClock.elapsedRealtime()
        val prev = lastAutoLogMs.get()
        if (now - prev >= AUTO_LOG_INTERVAL_MS && lastAutoLogMs.compareAndSet(prev, now)) {
            dump("auto5s")
        }
    }

    fun dump(reason: String) {
        if (!isEnabled) return
        val wv = wvWindow.snapshot()
        val sw = swWindow.snapshot()
        val js = jsBlockWindow.snapshot()
        val cosmeticChecks = jsCosmeticCalls.get()
        val adCalls = pageAdBlockCalls.get()
        val adMs = pageAdBlockNs.get() / 1_000_000.0
        val totalAdCalls = totalAdBlockCalls.get()
        val totalAdMs = totalAdBlockNs.get() / 1_000_000.0
        val (dlFiles, dlConns) = FastDownloadEngine.getDebugActiveCounts()
        val elapsedSec = ((SystemClock.elapsedRealtime() - windowStartMs.get()).coerceAtLeast(1L)) / 1000.0
        val ctx = appContext
        val flags = if (ctx != null) {
            val prefs = PrefsManager(ctx)
            "shields=${prefs.adBlockEnabled} cosmetic=${prefs.adBlockCosmeticEnabled} " +
                "httpsOnly=${prefs.httpsOnlyMode} glass=${prefs.glassBarMode} " +
                "placement=${prefs.barPlacementMode} barHidden=$barHiddenHint blurActive=$blurActiveHint host=$activeHostHint"
        } else {
            "host=$activeHostHint"
        }
        Log.i(
            TAG,
            "[$reason ${"%.1f".format(elapsedSec)}s] " +
                "wv(n=${wv.total} blk=${wv.blocked} avg=${wv.avgUs}us p95=${wv.p95Us}us max=${wv.maxUs}us) " +
                "sw(n=${sw.total} blk=${sw.blocked} avg=${sw.avgUs}us p95=${sw.p95Us}us) " +
                "jsBridge(n=${js.total} blk=${js.blocked} avg=${js.avgUs}us p95=${js.p95Us}us cosmeticChecks=$cosmeticChecks) " +
                "adblock(pageCalls=$adCalls pageMs=${"%.2f".format(adMs)} totalCalls=$totalAdCalls totalMs=${"%.2f".format(totalAdMs)}) " +
                "dl(activeFiles=$dlFiles activeConns=$dlConns) " +
                "| $flags"
        )
    }
}
