package app.ember.tv.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * #473 Settings › System › System access › Make it lighter: memory, background apps, Google TV
 * extras, animations and background scanning. Every change has its way back.
 */
object Lighter {
    /**
     * An app of the TV's own that Ember can switch off, with what you'd lose. [also] are its companions, turned off
     * and on with it. [recommended] ones are ticked in the guide.
     */
    data class Extra(val pkg: String, val name: String, val loses: String, val group: String = APPS,
        val recommended: Boolean = true, val warn: Boolean = false, val also: List<String> = emptyList()) {
        val all: List<String> get() = listOf(pkg) + also
    }

    const val TRACKING = "Tracking and ads"
    const val APPS = "Apps and services you may not use"
    const val SCREENSAVER = "Screensaver"

    // #958: what each one does is from public research on these TVs.
    val EXTRAS = listOf(
        Extra("com.google.android.feedback", "Feedback and crash reports", "Nothing you use.", TRACKING, also = listOf("com.android.tv.feedbackconsent")),
        Extra("com.google.android.tv.remotecontrol.logging", "Remote usage logging", "Nothing you use.", TRACKING),
        Extra("com.google.android.apps.tv.netoscope", "Network reporting", "Nothing you use.", TRACKING),
        Extra("com.google.android.adservices.api", "Ad services", "Nothing you use.", TRACKING, also = listOf("com.google.android.ext.adservices.api")),
        Extra("com.google.android.ondevicepersonalization.services", "Ad personalisation", "Nothing you use.", TRACKING,
            also = listOf("com.android.ondevicepersonalization.services", "com.google.android.federatedcompute", "com.android.federatedcompute.services")),
        Extra("com.google.android.tv.bugreportsender", "Bug report uploader", "Nothing you use.", TRACKING),
        Extra("com.google.android.partnersetup", "Partner app tracking", "Nothing you use.", TRACKING),
        Extra("com.google.android.tvrecommendations", "Home recommendations", "Only the TV's own home uses it."),
        Extra("com.google.android.videos", "Google TV app", "The film and show store. Turn it back on to watch what you bought there."),
        Extra("com.google.android.play.games", "Play Games", "The games hub."),
        Extra("com.google.android.youtube.tvmusic", "YouTube Music", "That app."),
        Extra("com.google.android.syncadapters.calendar", "Calendar sync", "Nothing: the TV has no calendar."),
        Extra("com.google.android.onetimeinitializer", "First-setup helper", "Nothing: it only runs at first setup."),
        Extra("com.google.android.tvtutorials", "Tutorials", "The first-start tips."),
        Extra("com.android.printspooler", "Printing", "Nothing: TVs don't print."),
        Extra("com.google.android.marvin.talkback", "Screen reader", "The spoken screen reader. Leave it on if you use it.", recommended = false),
        Extra("com.google.android.katniss", "Google Assistant", "The remote's mic button and voice search stop working.", recommended = false, warn = true),
        Extra("com.google.android.apps.tv.dreamx", "Ambient mode", "The photo screensaver. Ember's screensaver takes over.", SCREENSAVER,
            also = listOf("com.google.android.backdrop")),
    )

    /** The extras on this TV that are still on. */
    fun extrasOn(context: Context): List<Extra> =
        EXTRAS.filter { app.ember.tv.home.DefaultHome.isInstalled(context, it.pkg) && app.ember.tv.home.DefaultHome.isEnabled(context, it.pkg) }

    /** Turns an extra and its companions off or on; the screensaver one hands the screensaver to Ember first. */
    suspend fun setExtra(context: Context, extra: Extra, on: Boolean): String? {
        val pkgs = extra.all.filter { app.ember.tv.home.DefaultHome.isInstalled(context, it) }
        if (!on && extra.group == SCREENSAVER) useEmberScreensaver(context)
        val cmd = pkgs.joinToString("; ") { if (on) "pm enable $it" else "pm disable-user --user 0 $it" }
        SystemAccess.run(context, cmd) ?: return "Connect first."
        if (on && extra.group == SCREENSAVER) restoreScreensaver(context)
        return if (app.ember.tv.home.DefaultHome.isEnabled(context, extra.pkg) == on) null else "The TV didn't accept the change."
    }

    private const val SCREENSAVER_SETTING = "screensaver_components"

    /** The TV's screensaver becomes Ember's, so turning the ambient one off doesn't leave it pointing at nothing. */
    suspend fun useEmberScreensaver(context: Context) {
        val mine = android.content.ComponentName(context, app.ember.tv.screensaver.EmberDream::class.java).flattenToString()
        val now = runCatching { Settings.Secure.getString(context.contentResolver, SCREENSAVER_SETTING) }.getOrNull().orEmpty()
        if (now == mine) return
        TuneUpStore.screensaverBefore(context, now)
        SystemAccess.run(context, "settings put secure $SCREENSAVER_SETTING $mine")
    }

    private suspend fun restoreScreensaver(context: Context) {
        val before = TuneUpStore.screensaverBefore(context) ?: return
        if (before.isNotBlank() && Regex("[A-Za-z0-9_.$/,]+").matches(before)) SystemAccess.run(context, "settings put secure $SCREENSAVER_SETTING $before")
        TuneUpStore.screensaverBefore(context, null)
    }

    /** Fire TV: Amazon's own build of Android. */
    fun isFireTv(context: Context): Boolean =
        context.packageManager.hasSystemFeature("amazon.hardware.fire_tv") ||
            android.os.Build.MANUFACTURER.equals("Amazon", ignoreCase = true)

    data class Memory(val freeMb: Long, val totalMb: Long)

    fun memory(context: Context): Memory {
        val info = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        return Memory(info.availMem / 1_048_576, info.totalMem / 1_048_576)
    }

    fun memoryLine(m: Memory): String = "${gb(m.freeMb)} free of ${gb(m.totalMb)}"
    private fun gb(mb: Long) = if (mb >= 1024) "%.1f GB".format(mb / 1024.0) else "$mb MB"

    /** Closes apps waiting in the background; returns a line saying how much it freed. */
    suspend fun freeMemory(context: Context): String? {
        val before = memory(context).freeMb
        // #954: first asks the apps you installed that are running in the background to let go of what
        // they can (as Android does when memory runs low), then closes the ones waiting idle.
        val trim = "for p in \$(pm list packages -3 | cut -d: -f2); do [ \"\$p\" = \"${context.packageName}\" ] && continue; " +
            "pidof \"\$p\" >/dev/null 2>&1 && am send-trim-memory \"\$p\" COMPLETE >/dev/null 2>&1; done; am kill-all"
        SystemAccess.run(context, trim, timeoutMs = 20_000) ?: return "Connect first."
        delay(1_200)
        val gained = (memory(context).freeMb - before).coerceAtLeast(0)
        return if (gained >= 20) "Freed ${gb(gained)}. ${memoryLine(memory(context))}." else "Nothing much was waiting in the background."
    }

    // ---- #951: storage kept by updates of apps that are turned off ----
    /** The apps Ember can turn off (the extras and the TV's own homes) that are off but keep a Play Store update. */
    fun reclaimable(context: Context): List<Pair<String, Long>> {
        val pm = context.packageManager
        return (EXTRAS.flatMap { it.all } + app.ember.tv.home.DefaultHome.STOCK_HOMES).distinct().mapNotNull { pkg ->
            val info = runCatching { pm.getApplicationInfo(pkg, android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS) }.getOrNull() ?: return@mapNotNull null
            if (app.ember.tv.home.DefaultHome.isEnabled(context, pkg)) return@mapNotNull null
            if (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0) return@mapNotNull null
            pkg to runCatching { java.io.File(info.sourceDir).length() }.getOrDefault(0L)
        }
    }

    /** Only Android 10 and later remove one app's update; Android 9 removes every system app's. */
    val canReclaim: Boolean get() = android.os.Build.VERSION.SDK_INT >= 29

    fun sizeLine(bytes: Long) = gb(bytes / (1024 * 1024))

    suspend fun reclaim(context: Context): String? = withContext(Dispatchers.IO) {
        if (!canReclaim) return@withContext "This TV's Android is too old to do this safely."
        val targets = reclaimable(context).map { it.first }.filter { Regex("[A-Za-z0-9_.]+").matches(it) }
        if (targets.isEmpty()) return@withContext "Nothing to reclaim."
        val before = freeStorage()
        SystemAccess.run(context, targets.joinToString("; ") { "pm uninstall-system-updates $it" }, timeoutMs = 60_000) ?: return@withContext "Connect first."
        val gained = ((freeStorage() - before) / (1024 * 1024)).coerceAtLeast(0)
        if (gained >= 5) "Reclaimed ${gb(gained)}." else "Done. The TV may take a moment to show the space."
    }

    private fun freeStorage(): Long = runCatching { android.os.StatFs(android.os.Environment.getDataDirectory().path).availableBytes }.getOrDefault(0L)

    // ---- #953: everything Ember changed, put back ----
    suspend fun undoAll(context: Context): String? = withContext(Dispatchers.IO) {
        if (!SystemAccess.canWriteSettings(context)) SystemAccess.connect(context)
        val off = EXTRAS.flatMap { it.all }.filter { app.ember.tv.home.DefaultHome.isInstalled(context, it) && !app.ember.tv.home.DefaultHome.isEnabled(context, it) }
        if (off.isNotEmpty()) SystemAccess.run(context, off.joinToString("; ") { "pm enable $it" }) ?: return@withContext "Connect first."
        restoreScreensaver(context)
        val stock = app.ember.tv.home.DefaultHome.stockPackages(context)
        if (stock.any { !app.ember.tv.home.DefaultHome.isEnabled(context, it) }) app.ember.tv.ui.SystemTweaks.giveHomeBack(context, stock)
        setAnimations(context, 1f)
        setScanning(context, true)
        backgroundApps(context)?.filter { !it.allowed }?.forEach { setBackground(context, it.pkg, true) }
        "Everything Ember changed on the TV is back as it was."
    }

    // Animations: 1 normal, 0.5 fast, 0 off.
    private val SCALES = listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")

    fun animationScale(context: Context): Float =
        runCatching { Settings.Global.getFloat(context.contentResolver, "window_animation_scale", 1f) }.getOrDefault(1f)

    suspend fun setAnimations(context: Context, scale: Float): String? = withContext(Dispatchers.IO) {
        if (!SystemAccess.canWriteSettings(context)) SystemAccess.connect(context)
        if (!SystemAccess.canWriteSettings(context)) return@withContext "Connect first."
        val ok = runCatching { SCALES.all { Settings.Global.putFloat(context.contentResolver, it, scale) } }.getOrDefault(false)
        if (ok) null else "The TV didn't accept the change."
    }

    // Wi-Fi and Bluetooth scanning while they're "off".
    private val SCANS = listOf("wifi_scan_always_enabled", "ble_scan_always_enabled")

    fun scanningOn(context: Context): Boolean =
        SCANS.any { runCatching { Settings.Global.getInt(context.contentResolver, it, 0) == 1 }.getOrDefault(false) }

    suspend fun setScanning(context: Context, on: Boolean): String? = withContext(Dispatchers.IO) {
        if (!SystemAccess.canWriteSettings(context)) SystemAccess.connect(context)
        if (!SystemAccess.canWriteSettings(context)) return@withContext "Connect first."
        val ok = runCatching { SCANS.all { Settings.Global.putInt(context.contentResolver, it, if (on) 1 else 0) } }.getOrDefault(false)
        if (ok) null else "The TV didn't accept the change."
    }

    /** An app you installed, and whether it may keep running after you leave it. */
    data class BackgroundApp(val pkg: String, val name: String, val allowed: Boolean)

    /** Apps you installed that open from Home; not Ember. */
    fun installedApps(context: Context): List<Pair<String, String>> {
        val pm = context.packageManager
        val launch = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0) +
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        return launch.mapNotNull { it.activityInfo?.applicationInfo }
            .filter { it.packageName != context.packageName && it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
            .distinctBy { it.packageName }
            .map { it.packageName to pm.getApplicationLabel(it).toString() }
            .sortedBy { it.second.lowercase() }
    }

    /** Reads every app's background setting in one go. */
    suspend fun backgroundApps(context: Context): List<BackgroundApp>? {
        val apps = installedApps(context)
        if (apps.isEmpty()) return emptyList()
        val script = apps.joinToString("; ") { (p, _) -> "echo \"@$p\"; cmd appops get $p RUN_ANY_IN_BACKGROUND" }
        val out = SystemAccess.run(context, script) ?: return null
        val denied = parseDenied(out)
        return apps.map { (p, n) -> BackgroundApp(p, n, p !in denied) }
    }

    /** Packages whose RUN_ANY_IN_BACKGROUND is ignore or deny, from the output of [backgroundApps]'s script. */
    fun parseDenied(out: String): Set<String> {
        val denied = mutableSetOf<String>()
        var current: String? = null
        out.lineSequence().forEach { line ->
            val t = line.trim()
            when {
                t.startsWith("@") -> current = t.removePrefix("@")
                t.startsWith("RUN_ANY_IN_BACKGROUND") && (": ignore" in t || ": deny" in t) -> current?.let { denied += it }
            }
        }
        return denied
    }

    suspend fun setBackground(context: Context, pkg: String, allowed: Boolean): String? {
        require(Regex("[A-Za-z0-9_.]+").matches(pkg))
        // Stopping it as well frees what it holds now; it opens normally next time.
        val cmd = "cmd appops set $pkg RUN_ANY_IN_BACKGROUND ${if (allowed) "allow" else "ignore"}" + if (allowed) "" else "; am force-stop $pkg"
        val out = SystemAccess.run(context, cmd) ?: return "Connect first."
        return out.lineSequence().firstOrNull { "Error" in it || "Exception" in it }
    }
}
