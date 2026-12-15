package app.ember.tv.system

import app.ember.tv.data.CalendarFeed
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * #587: the calendar link (Settings › Trackers): a tiny web server on the home network that answers
 * only GET /calendar/<secret>.ics with your upcoming episodes. It runs while Ember runs and the
 * setting is on; anything else gets a 404. Calendar apps on the same network (such as iPhone
 * Calendar) can subscribe; services that fetch from the internet (Google Calendar) cannot reach it.
 */
object CalendarServer {
    const val PORT = 8797
    private const val MAX_CLIENTS = 2
    private const val MAX_WAITING = 4
    private const val MAX_LINE = 1024
    @Volatile private var socket: ServerSocket? = null
    @Volatile private var secret: String = ""
    // A small fixed pool with a short queue: extra connections are closed instead of piling up.
    private val pool = ThreadPoolExecutor(
        MAX_CLIENTS, MAX_CLIENTS, 30, TimeUnit.SECONDS, ArrayBlockingQueue(MAX_WAITING),
        { r -> Thread(r, "ember-calendar").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy(),
    ).apply { allowCoreThreadTimeOut(true) }

    /** The subscription link for [address], or null when there is no address. */
    fun link(address: String?, token: String): String? = address?.let { "webcal://$it:$PORT/calendar/$token.ics" }

    @Synchronized fun update(on: Boolean, token: String) {
        secret = token
        if (!on) { stop(); return }
        if (socket?.isClosed == false) return
        val server = runCatching { ServerSocket(PORT, 8, InetAddress.getByName("0.0.0.0")) }.getOrNull() ?: return
        socket = server
        Thread({
            while (!server.isClosed) {
                val c = runCatching { server.accept() }.getOrNull() ?: break
                runCatching { pool.execute { c.use { serve(it) } } }.onFailure { runCatching { c.close() } }
            }
        }, "ember-calendar-accept").apply { isDaemon = true }.start()
    }

    @Synchronized fun stop() { runCatching { socket?.close() }; socket = null }

    private fun serve(c: Socket) {
        c.soTimeout = 5_000
        val input = BufferedInputStream(c.getInputStream())
        val request = readLine(input)?.take(512) ?: return
        // Headers are read and ignored, up to a small limit.
        var n = 0
        while (n++ < 40) { val l = readLine(input) ?: break; if (l.isEmpty()) break }
        val parts = request.split(' ')
        val path = parts.getOrNull(1)?.substringBefore('?').orEmpty()
        val want = "/calendar/$secret.ics"
        val ok = parts.getOrNull(0) == "GET" && secret.length >= 16 && constantTimeEquals(path, want)
        val body = if (ok) kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(20_000) { CalendarFeed.current() } } else null
        val out = c.getOutputStream()
        if (body == null) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
        } else {
            val bytes = body.toByteArray(Charsets.UTF_8)
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/calendar; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
                "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray())
            out.write(bytes)
        }
        out.flush()
    }

    /** One CRLF/LF line of at most [MAX_LINE] bytes; a longer line ends the request (null). */
    internal fun readLine(input: InputStream, max: Int = MAX_LINE): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().removeSuffix("\r")
            if (sb.length >= max) return null
            sb.append(b.toChar())
        }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        java.security.MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    /** A new random secret for the link. */
    fun newToken(): String {
        val bytes = ByteArray(18).also { java.security.SecureRandom().nextBytes(it) }
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
