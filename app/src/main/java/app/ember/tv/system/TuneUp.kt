package app.ember.tv.system

import android.content.Context
import android.content.Intent
import app.ember.tv.home.DefaultHome
import kotlinx.coroutines.delay

/** What the tune-up keeps for itself: the remote's YouTube button, the screensaver it replaced, the first-start offer. */
object TuneUpStore {
    private fun sp(context: Context) = context.applicationContext.getSharedPreferences("tune-up", Context.MODE_PRIVATE)

    fun youtubeButton(context: Context): Boolean = sp(context).getBoolean("youtubeButton", false)
    fun youtubeButton(context: Context, on: Boolean) = sp(context).edit().putBoolean("youtubeButton", on).apply()

    fun screensaverBefore(context: Context): String? = sp(context).getString("screensaverBefore", null)
    fun screensaverBefore(context: Context, value: String?) =
        sp(context).edit().apply { if (value == null) remove("screensaverBefore") else putString("screensaverBefore", value) }.apply()

    fun offered(context: Context): Boolean = sp(context).getBoolean("offered", false)
    fun offered(context: Context, done: Boolean) = sp(context).edit().putBoolean("offered", done).apply()
}

/**
 * #956 Tune up this TV: one guided pass over the TV tools. Check, memory, extras, Home, storage, then everything is
 * applied together, in small batches.
 */
object TuneUp {
    const val CHECK = "check"
    const val MEMORY = "memory"
    const val EXTRAS = "extras"
    const val HOME = "home"
    const val STORAGE = "storage"
    const val APPLY = "apply"
    val steps = listOf(CHECK to "Check", MEMORY to "Memory", EXTRAS to "Extras", HOME to "Home", STORAGE to "Storage", APPLY to "Apply")

    fun next(step: String): String = steps.getOrNull(steps.indexOfFirst { it.first == step } + 1)?.first ?: APPLY
    fun previous(step: String): String? = steps.getOrNull(steps.indexOfFirst { it.first == step } - 1)?.first

    /** What happens to the TV's own home. */
    enum class Home { LEAVE, KEEP_CAST, BOTH_OFF }

    data class Plan(
        val freeMemory: Boolean = true,
        /** Apps you installed that are kept from running once you leave them. */
        val noBackground: Set<String> = emptySet(),
        /** Extras to turn off, by [Lighter.Extra.pkg]. */
        val extrasOff: Set<String> = emptySet(),
        val home: Home = Home.LEAVE,
        val youtubeButton: Boolean = false,
        val reclaim: Boolean = true,
        /** "1", "0.5" or "0"; null leaves animations as they are. */
        val animations: String? = null,
        val scanningOff: Boolean = false,
    )

    fun recommended(extras: List<Lighter.Extra>): Set<String> = extras.filter { it.recommended && !it.warn }.map { it.pkg }.toSet()

    const val YOUTUBE = "com.google.android.youtube.tv"

    /** The saved Wi-Fi owners, one per line (cname=…). */
    const val WIFI_OWNERS = "dumpsys wifi | grep -o 'cname=[^ ]*' | sort -u"

    /**
     * #957: a network joined during the TV's first setup belongs to its setup app, and turning that app off deletes
     * the network. True when it owns one, false when it doesn't, null when the TV didn't say.
     */
    fun setupOwnsWifi(owners: String?): Boolean? {
        if (owners == null || owners.isBlank()) return null
        return owners.lineSequence().any { it.trim() == "cname=${DefaultHome.SETUP_WRAITH}" }
    }

    suspend fun checkWifi(context: Context): Boolean? = setupOwnsWifi(SystemAccess.run(context, WIFI_OWNERS, timeoutMs = 15_000))

    /** The TV's own homes that are turned off for [home]: the setup app stays on to keep casting. */
    fun homesOff(stock: List<String>, home: Home): List<String> = when (home) {
        Home.LEAVE -> emptyList()
        Home.KEEP_CAST -> stock.filter { it != DefaultHome.SETUP_WRAITH }
        Home.BOTH_OFF -> stock
    }

    /** Packages are turned off a few at a time with a pause between, so the TV keeps up. */
    fun batches(pkgs: List<String>, size: Int = 4): List<List<String>> = pkgs.chunked(size)

    /** The plan, line by line, for the Apply step. */
    fun summary(plan: Plan, extras: List<Lighter.Extra>, reclaimable: Boolean): List<String> = buildList {
        if (plan.freeMemory) add("Free memory now")
        if (plan.noBackground.isNotEmpty()) add("Keep ${plan.noBackground.size} app${plural(plan.noBackground.size)} from running in the background")
        val off = extras.filter { it.pkg in plan.extrasOff }
        if (off.isNotEmpty()) add("Turn off ${off.size} extra${plural(off.size)}: " + off.joinToString(", ") { it.name })
        when (plan.home) {
            Home.KEEP_CAST -> add("Make Ember Home; keep casting")
            Home.BOTH_OFF -> add("Make Ember Home; turn off the setup app too (no casting)")
            Home.LEAVE -> {}
        }
        if (plan.youtubeButton) add("The remote's YouTube button opens YouTube")
        if (plan.reclaim && reclaimable) add("Reclaim storage from the apps turned off")
        plan.animations?.let { add("Animations: " + when (it) { "0" -> "off"; "0.5" -> "fast"; else -> "normal" }) }
        if (plan.scanningOff) add("No scanning while Wi-Fi and Bluetooth are off")
    }

    private fun plural(n: Int) = if (n == 1) "" else "s"

    /** Opens YouTube, for the remote's YouTube button once the TV's own home is off. */
    fun openYoutube(context: Context): Boolean {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(YOUTUBE) ?: pm.getLaunchIntentForPackage(YOUTUBE) ?: return false
        return runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
    }

    /** Applies [plan]; [progress] gets the share done and what's happening. Returns what happened, line by line. */
    suspend fun apply(context: Context, plan: Plan, extras: List<Lighter.Extra>, progress: (Float, String) -> Unit): List<String> {
        val result = mutableListOf<String>()
        val parts = 6f
        progress(0f, "Freeing memory…")
        if (plan.freeMemory) Lighter.freeMemory(context)?.let { result += it }

        progress(1 / parts, "Background apps…")
        var denied = 0
        plan.noBackground.forEach { if (Lighter.setBackground(context, it, false) == null) denied++ }
        if (denied > 0) result += "$denied app${plural(denied)} kept from running in the background."

        val off = extras.filter { it.pkg in plan.extrasOff }
        if (off.any { it.group == Lighter.SCREENSAVER }) Lighter.useEmberScreensaver(context)
        val pkgs = off.flatMap { it.all }.filter { DefaultHome.isInstalled(context, it) && Regex("[A-Za-z0-9_.]+").matches(it) }
        val groups = batches(pkgs)
        groups.forEachIndexed { i, batch ->
            progress((2 + i.toFloat() / groups.size.coerceAtLeast(1)) / parts, "Turning off extras (${i + 1} of ${groups.size})…")
            SystemAccess.run(context, batch.joinToString("; ") { "pm disable-user --user 0 $it" }, timeoutMs = 30_000)
            delay(1_500)
        }
        if (off.isNotEmpty()) {
            val stillOn = off.filter { DefaultHome.isEnabled(context, it.pkg) }
            result += "Turned off ${off.size - stillOn.size} extra${plural(off.size - stillOn.size)}." +
                if (stillOn.isEmpty()) "" else " The TV kept on: " + stillOn.joinToString(", ") { it.name } + "."
        }

        progress(3 / parts, "Making Ember Home…")
        var home = plan.home
        if (home == Home.BOTH_OFF && checkWifi(context) != false) {
            home = Home.KEEP_CAST
            result += "Your Wi-Fi is tied to the setup app, so it was left on."
        }
        val stock = DefaultHome.stockPackages(context)
        if (home != Home.LEAVE) app.ember.tv.ui.SystemTweaks.makeEmberHome(context, homesOff(stock, home))?.let { result += it }
        if (plan.youtubeButton) {
            TuneUpStore.youtubeButton(context, true)
            app.ember.tv.ui.SystemTweaks.homeButtonService(context)
            app.ember.tv.home.HomeButtonService.instance?.applyConfig()
            result += "The remote's YouTube button opens YouTube."
        }

        progress(4 / parts, "Storage…")
        if (plan.reclaim && Lighter.canReclaim && Lighter.reclaimable(context).isNotEmpty()) Lighter.reclaim(context)?.let { result += it }

        progress(5 / parts, "Animations and scanning…")
        plan.animations?.let { Lighter.setAnimations(context, it.toFloat()) }
        if (plan.scanningOff) Lighter.setScanning(context, false)
        progress(1f, "Done.")
        return result
    }
}
