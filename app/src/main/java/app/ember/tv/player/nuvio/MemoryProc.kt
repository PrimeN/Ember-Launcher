package app.ember.tv.player.nuvio

import java.io.File

/** Nuvio Arc's /proc readers (from its MemoryGovernor), used by [BufferSizing]. */
internal object MemoryProc {
    internal class Meminfo(val availableMb: Long, val swapTotalMb: Long, val swapFreeMb: Long)

    internal fun parseMeminfo(text: String): Meminfo? {
        var avail = -1L
        var swapTotal = 0L
        var swapFree = 0L
        for (line in text.lineSequence()) {
            val kb = line.substringAfter(':', "").trim().substringBefore(' ').toLongOrNull() ?: continue
            when {
                line.startsWith("MemAvailable:") -> avail = kb / 1024
                line.startsWith("SwapTotal:") -> swapTotal = kb / 1024
                line.startsWith("SwapFree:") -> swapFree = kb / 1024
            }
        }
        return if (avail >= 0) Meminfo(avail, swapTotal, swapFree) else null
    }

    internal fun readMeminfo(): Meminfo? = runCatching { parseMeminfo(File("/proc/meminfo").readText()) }.getOrNull()

    internal fun parseVmSizeMb(status: String): Long? =
        status.lineSequence().firstOrNull { it.startsWith("VmSize:") }
            ?.substringAfter(':')?.trim()?.substringBefore(' ')?.toLongOrNull()?.let { it / 1024 }
}
