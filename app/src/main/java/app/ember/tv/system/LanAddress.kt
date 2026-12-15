package app.ember.tv.system

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/** Addresses that belong to the home network (or this device), never the wider internet. */
object LanAddress {
    private val IPV4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    /** Loopback, private IPv4 (10/8, 172.16/12, 192.168/16), link-local, or IPv6 unique-local. */
    fun isPrivate(address: InetAddress?): Boolean {
        val a = address ?: return false
        if (a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress) return true
        if (a is Inet6Address) {
            val b = a.address
            // fc00::/7 unique-local; an IPv4-mapped address is judged by its IPv4 part.
            if ((b[0].toInt() and 0xFE) == 0xFC) return true
            if (b.copyOfRange(0, 10).all { it == 0.toByte() } && b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte()) {
                return isPrivate(InetAddress.getByAddress(b.copyOfRange(12, 16)))
            }
        }
        return false
    }

    /** [host] as an address only when it is a literal IP (never a DNS lookup), else null. */
    fun literal(host: String?): InetAddress? {
        val h = host?.trim()?.removePrefix("[")?.removeSuffix("]")?.takeIf { it.isNotEmpty() } ?: return null
        val looksLiteral = (IPV4.matches(h) && h.split('.').all { it.toInt() <= 255 }) || (h.contains(':') && h.all { it.isLetterOrDigit() || it == ':' || it == '.' || it == '%' })
        if (!looksLiteral) return null
        return runCatching { InetAddress.getByName(h) }.getOrNull()?.takeIf { it is Inet4Address || it is Inet6Address }
    }
}
