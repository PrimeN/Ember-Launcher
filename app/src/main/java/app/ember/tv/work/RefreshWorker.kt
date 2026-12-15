package app.ember.tv.work

import android.content.Context
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.ember.tv.data.AddonClient
import app.ember.tv.data.Features
import app.ember.tv.data.HomeSnapshot
import app.ember.tv.data.Prefs
import app.ember.tv.data.DevicePerformance
import app.ember.tv.data.AddonAccess
import app.ember.tv.iptv.IptvController
import app.ember.tv.iptv.refreshActiveController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.TimeUnit

/**
 * Background refresh (Settings > Features > Refresh in the background): every few hours, while
 * the TV is on a network, the saved Home rows are reloaded from your addons and the IPTV channels
 * and guide are updated, so Home and Live TV are current the moment you turn the TV on.
 */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        if (!prefs.backgroundRefresh) return Result.success()
        // #723: a stop from Android is passed on, and a run where every catalog failed is tried again (twice at most).
        // WorkManager stops a run after 10 minutes; the whole run stays inside RUN_BUDGET_MS.
        val deadline = SystemClock.elapsedRealtime() + RUN_BUDGET_MS
        val home = try { withTimeoutOrNull(HOME_BUDGET_MS) { refreshHomeRows(applicationContext, prefs) } ?: HomeOutcome.FAILED } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { HomeOutcome.FAILED }
        if (Features.LIVE !in prefs.featuresOff) try { refreshIptv(applicationContext, deadline) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {}
        return if (home == HomeOutcome.FAILED && runAttemptCount < 2) Result.retry() else Result.success()
    }

    /** Reloads the catalogs behind the saved Home and Live TV rows (instant Home), each with a time limit. */
    private enum class HomeOutcome { NOTHING, REFRESHED, FAILED }

    private suspend fun refreshHomeRows(context: Context, prefs: Prefs): HomeOutcome {
        val snap = HomeSnapshot.load(context) ?: return HomeOutcome.NOTHING
        val urls = prefs.addons.filter { AddonAccess.key(it) !in prefs.pausedAddons }
        if (urls.isEmpty()) return HomeOutcome.NOTHING
        val answered = java.util.concurrent.atomic.AtomicInteger()
        val failed = java.util.concurrent.atomic.AtomicInteger()
        val client = AddonClient()
        val limit = prefs.addonTimeout * 2000L
        val caps = DevicePerformance.capabilities(context)
        val low = DevicePerformance.resolve(prefs.devicePerformance, caps.lowRam, caps.heapMb, caps.totalBytes) == "low"
        val permits = Semaphore(if (low) 2 else 4)
        val infos = coroutineScope {
            urls.map { url -> async { permits.withPermit {
                withTimeoutOrNull(limit) { runCatching { client.manifest(url) }.getOrNull() }
            } } }.awaitAll().filterNotNull()
        }
        val defs = infos.flatMap { client.catalogsOf(it) }.associateBy { it.key }
        suspend fun reload(rows: List<HomeSnapshot.Row>) = coroutineScope {
            rows.map { r ->
                async {
                    val d = r.catalogKey?.let { defs[it] } ?: return@async r
                    permits.withPermit {
                        val items = withTimeoutOrNull(limit) { runCatching { client.browse(d) }.getOrNull() }
                        // #723: a failure keeps the old row; an empty answer also keeps it (a catalog that is briefly
                        // empty shouldn't wipe a Home row) but counts as answered, unlike a failure.
                        if (items == null) failed.incrementAndGet() else answered.incrementAndGet()
                        if (items.isNullOrEmpty()) r else r.copy(items = items)
                    }
                }
            }.awaitAll()
        }
        val rows = reload(snap.rows); val live = reload(snap.live)
        // #723: the snapshot only counts as fresh when a catalog actually answered.
        if (answered.get() == 0) return if (failed.get() > 0) HomeOutcome.FAILED else HomeOutcome.NOTHING
        HomeSnapshot.save(context, snap.copy(rows = rows, live = live, savedAt = System.currentTimeMillis()))
        return HomeOutcome.REFRESHED
    }

    /** Reloads IPTV channels and the guide into their caches. */
    private suspend fun refreshIptv(context: Context, deadline: Long) {
        fun left() = deadline - SystemClock.elapsedRealtime()
        if (left() <= 0) return
        // Ember is open: refresh its own Live TV data (one copy in memory, the page updates too).
        val reused=withTimeoutOrNull(left()) {
            withContext(Dispatchers.Main) {
                refreshActiveController(IptvController.shared,{it.alive}) {owner->
                    if(owner.hasSources)owner.refreshAndWait(force=true)
                }
            }
        }
        // A timeout keeps the existing retry budget; only an absent/closed owner needs fallback.
        if(reused!=false || left()<=0)return
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val iptv = IptvController(context, scope, loadCache = false)
            if (!iptv.hasSources) return
            val remaining = left()
            if (remaining > 0) withTimeoutOrNull(remaining) { iptv.refreshAndWait(force = true) }
        } finally {
            scope.cancel()
        }
    }

    companion object {
        private const val NAME = "ember-refresh"
        private const val RUN_BUDGET_MS = 9 * 60_000L
        private const val HOME_BUDGET_MS = 4 * 60_000L

        /** Schedules (or cancels) the refresh, following the setting. Called when Ember starts and when the setting changes. */
        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            if (!Prefs(context).backgroundRefresh) {
                wm.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<RefreshWorker>(4, TimeUnit.HOURS)
                // Foreground startup already refreshes Home/Live. Avoid a second full refresh
                // immediately after the worker is first registered on a fresh installation.
                .setInitialDelay(4, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
