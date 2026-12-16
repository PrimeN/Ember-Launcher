package app.ember.tv.data

import app.ember.tv.system.LanAddress
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Plain HTTP is allowed (IPTV and home servers need it); a link that crosses the internet unencrypted is called out. */
object PlainHttp {
    /** A warning for an http:// link outside the home network, or null. */
    fun warning(url: String): String? {
        val parsed = url.trim().toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "http" || isHomeHost(parsed.host)) return null
        return "It uses plain HTTP outside your home network, so its link, including any key in it, travels unencrypted."
    }

    /** A literal home-network address, this device, or a local name (no dots, or .local / .lan / .home.arpa). */
    internal fun isHomeHost(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        LanAddress.literal(h)?.let { return LanAddress.isPrivate(it) }
        return h == "localhost" || '.' !in h || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home.arpa")
    }
}
