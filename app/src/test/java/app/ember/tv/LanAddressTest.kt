package app.ember.tv

import app.ember.tv.mediaserver.LanDiscovery
import app.ember.tv.system.CalendarServer
import app.ember.tv.system.LanAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class LanAddressTest {
    private fun ip(text: String) = InetAddress.getByName(text)

    @Test fun onlyHomeNetworkAddressesArePrivate() {
        listOf("127.0.0.1", "10.1.2.3", "172.16.0.9", "192.168.1.20", "169.254.3.4", "::1", "fe80::1", "fd12::5", "::ffff:192.168.1.2")
            .forEach { assertTrue(it, LanAddress.isPrivate(ip(it))) }
        listOf("8.8.8.8", "172.32.0.1", "100.64.0.1", "2001:4860::8888", "::ffff:8.8.8.8")
            .forEach { assertFalse(it, LanAddress.isPrivate(ip(it))) }
        assertFalse(LanAddress.isPrivate(null))
    }

    @Test fun onlyLiteralAddressesAreParsedNeverNames() {
        assertEquals(ip("192.168.1.5"), LanAddress.literal("192.168.1.5"))
        assertNull(LanAddress.literal("evil.example"))
        assertNull(LanAddress.literal("999.1.1.1"))
    }

    @Test fun advertisedServerAddressesMustBeOnTheHomeNetwork() {
        val sender = ip("192.168.1.5")
        assertEquals("http://192.168.1.5:8096", LanDiscovery.lanUrl("http://192.168.1.5:8096/", sender))
        assertEquals("http://192.168.1.5:8096/jellyfin", LanDiscovery.lanUrl("http://192.168.1.5:8096/jellyfin", sender))
        assertEquals("the sender stands in for an outside address", "http://192.168.1.5:8096", LanDiscovery.lanUrl("http://203.0.113.9:8096", sender))
        assertEquals("http://192.168.1.5:8920", LanDiscovery.lanUrl("http://media.example:8920", sender))
        assertNull(LanDiscovery.lanUrl("http://192.168.1.5:8096", ip("203.0.113.9")))
        assertNull(LanDiscovery.lanUrl("file:///etc/passwd", sender))
    }

    @Test fun calendarLinesAreBounded() {
        assertEquals("GET / HTTP/1.1", CalendarServer.readLine("GET / HTTP/1.1\r\nrest".byteInputStream()))
        assertNull(CalendarServer.readLine("x".repeat(5_000).byteInputStream()))
    }
}
