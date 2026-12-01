package app.ember.tv.player.nuvio

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Nuvio KE's playback HTTP (PlayerPlaybackNetworking, GPL v3): one OkHttp client for stream
 * bytes with IPv4-first DNS, a per-host cookie jar, a wide dispatcher and connection retry.
 * Nuvio KE's trust-all retry for self-signed servers is left out: Ember keeps certificate checks.
 */
internal object PlaybackHttp {
    /** Reorders resolved addresses IPv4 first (no 60 s waits on networks with broken IPv6). */
    private class IPv4FirstDns(private val delegate: Dns = Dns.SYSTEM) : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            delegate.lookup(hostname).sortedBy { if (it is Inet4Address) 0 else 1 }
    }

    /** Cookies a stream host sets go back to it on later requests (redirect cookies). */
    private val cookies: CookieJar = object : CookieJar {
        private val store = ConcurrentHashMap<String, MutableList<Cookie>>()
        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val host = store[url.host] ?: return emptyList()
            synchronized(host) { return host.filter { it.expiresAt > System.currentTimeMillis() && it.matches(url) } }
        }
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val host = store.getOrPut(url.host) { mutableListOf() }
            synchronized(host) { cookies.forEach { c -> host.removeAll { it.name == c.name }; host.add(c) } }
        }
    }

    private val base: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 32 })
            .dns(IPv4FirstDns())
            .cookieJar(cookies)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** The data source factory for stream bytes, with Ember's connect and read limits. */
    @OptIn(UnstableApi::class)
    fun factory(connectSeconds: Int, readSeconds: Int): OkHttpDataSource.Factory =
        OkHttpDataSource.Factory(
            base.newBuilder()
                .connectTimeout(connectSeconds.toLong(), TimeUnit.SECONDS)
                .readTimeout(readSeconds.toLong(), TimeUnit.SECONDS)
                .build()
        )
}
