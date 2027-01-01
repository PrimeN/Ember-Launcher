package app.ember.tv.system

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * #955: the TV's health on Storage & diagnostics: how warm it is, what the picture is sent as, and which
 * apps use the most memory.
 */
object TvHealth {
    data class Report(val temperature: String?, val picture: String, val memory: List<String>)

    suspend fun read(context: Context): Report = withContext(Dispatchers.IO) {
        Report(temperature(context), picture(context), topMemory(context))
    }

    /** The warmest sensor in °C, with the system's own heat status; reads the files directly or through System access. */
    private suspend fun temperature(context: Context): String? {
        val direct = java.io.File("/sys/class/thermal").listFiles { f -> f.name.startsWith("thermal_zone") }.orEmpty()
            .mapNotNull { runCatching { java.io.File(it, "temp").readText().trim().toLong() }.getOrNull() }
        val readings = direct.ifEmpty {
            SystemAccess.run(context, "cat /sys/class/thermal/thermal_zone*/temp 2>/dev/null", timeoutMs = 8_000).orEmpty()
                .lines().mapNotNull { it.trim().toLongOrNull() }
        }
        val celsius = readings.map { if (it > 1_000) it / 1000.0 else it.toDouble() }.filter { it in 5.0..130.0 }.maxOrNull()
        val status = runCatching {
            val pm = context.getSystemService(android.os.PowerManager::class.java)
            if (android.os.Build.VERSION.SDK_INT >= 29) when (pm.currentThermalStatus) {
                android.os.PowerManager.THERMAL_STATUS_NONE -> "normal"
                android.os.PowerManager.THERMAL_STATUS_LIGHT, android.os.PowerManager.THERMAL_STATUS_MODERATE -> "warm"
                else -> "hot, the TV may slow itself down"
            } else null
        }.getOrNull()
        return when {
            celsius != null -> "%.0f °C".format(celsius) + (status?.let { " · $it" } ?: "")
            status != null -> status.replaceFirstChar { it.uppercase() }
            else -> null
        }
    }

    /** The resolution and refresh rate the TV is sent now, and the HDR kinds it takes. */
    @Suppress("DEPRECATION")
    fun picture(context: Context): String {
        val display = context.getSystemService(android.hardware.display.DisplayManager::class.java)?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
            ?: return "Unknown"
        val mode = display.mode
        val hdr = (display.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)).toList().mapNotNull {
            when (it) {
                android.view.Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
                android.view.Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                android.view.Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                4 -> "HDR10+"
                else -> null
            }
        }.distinct()
        return "${mode.physicalWidth}×${mode.physicalHeight} at ${"%.0f".format(mode.refreshRate)} Hz" +
            if (hdr.isEmpty()) " · no HDR" else " · takes " + hdr.joinToString(", ")
    }

    /** The five apps using the most memory, from the system's memory report (needs System access). */
    private suspend fun topMemory(context: Context): List<String> {
        val out = SystemAccess.run(context, "dumpsys meminfo 2>/dev/null | head -120", timeoutMs = 15_000) ?: return emptyList()
        return parseTop(out).take(5).map { (pkg, kb) -> "${label(context, pkg)} · ${if (kb >= 1024 * 1024) "%.1f GB".format(kb / 1048576.0) else "${kb / 1024} MB"}" }
    }

    /** Processes and their memory in KB, from the "Total PSS/RSS by process" part of `dumpsys meminfo`. */
    fun parseTop(out: String): List<Pair<String, Long>> {
        val line = Regex("""^\s*([\d,]+)K: ([A-Za-z0-9_.:]+) \(pid""")
        val start = out.lineSequence().indexOfFirst { "by process:" in it }
        if (start < 0) return emptyList()
        return out.lineSequence().drop(start + 1).takeWhile { it.isNotBlank() }
            .mapNotNull { l -> line.find(l)?.let { it.groupValues[2].substringBefore(':') to it.groupValues[1].replace(",", "").toLong() } }
            .groupBy({ it.first }, { it.second }).map { (p, v) -> p to v.sum() }
            .sortedByDescending { it.second }
    }

    private fun label(context: Context, pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)
}
