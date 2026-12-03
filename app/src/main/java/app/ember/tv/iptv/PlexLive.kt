package app.ember.tv.iptv

import android.content.Context
import app.ember.tv.mediaserver.Accounts
import app.ember.tv.mediaserver.ServerHttp
import app.ember.tv.tracker.arr
import app.ember.tv.tracker.bool
import app.ember.tv.tracker.list
import app.ember.tv.tracker.long
import app.ember.tv.tracker.obj
import app.ember.tv.tracker.str
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonElement
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * #544: Plex's own free live TV, the channels in the Plex app's Live TV, as a Live TV source.
 * Uses the Plex account connected in Settings, or a guest Plex login when there is none. The guide
 * comes from Plex too, so no XMLTV link is needed.
 */
object PlexLive {
    const val KIND = "plex"

    /** #559: shown with the Plex live TV setting. */
    const val NOTICE = "Plex live TV channels and their guide are provided by Plex and its content partners, and are streamed " +
        "straight from Plex to this TV through your Plex account (or a Plex guest session). All rights in the channels, " +
        "programmes, logos and guide belong to Plex and the content owners. Ember isn't affiliated with or endorsed by Plex; " +
        "it doesn't host, record, store, change or redistribute these streams, and only plays them on this TV as the Plex app would. " +
        "Plex's terms of service apply, and which channels are available depends on Plex and your region."
    private const val EPG = "https://epg.provider.plex.tv"
    private val http = ServerHttp()

    private data class Login(val token: String, val client: String, val guest: Boolean = false)
    @Volatile private var guest: Pair<Login, Long>? = null

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun headers(login: Login? , client: String) = buildMap {
        put("Accept", "application/json")
        put("X-Plex-Product", "Ember TV"); put("X-Plex-Client-Identifier", client)
        put("X-Plex-Device", "Android TV"); put("X-Plex-Platform", "Android")
        put("X-Plex-Version", app.ember.tv.BuildConfig.VERSION_NAME)
        put("X-Plex-Provider-Version", "7.2")
        login?.let { put("X-Plex-Token", it.token) }
    }

    /** The connected Plex account, or a guest login (renewed every few hours). */
    private suspend fun login(context: Context): Login {
        val accounts = Accounts(context)
        val client = accounts.deviceId()
        accounts.plexToken?.takeIf { it.isNotBlank() }?.let { return Login(it, client) }
        guest?.takeIf { System.currentTimeMillis() - it.second < 4 * 3600_000L }?.let { return it.first }
        val token = http.post("https://clients.plex.tv/api/v2/users/anonymous", null, headers(null, client)).str("authToken")
            ?: error("Plex didn't start a guest session. Connect your Plex account in Settings and try again.")
        return Login(token, client, guest = true).also { guest = it to System.currentTimeMillis() }
    }

    private const val HOST = "epg.provider.plex.tv"

    /**
     * #547: [upstream] with Plex channel links given the current sign-in when they're opened,
     * so a guest sign-in that ran out since the list loaded doesn't stop the channel.
     */
    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    fun resolving(context: Context, upstream: androidx.media3.datasource.DataSource.Factory): androidx.media3.datasource.DataSource.Factory {
        val app = context.applicationContext
        return androidx.media3.datasource.ResolvingDataSource.Factory(upstream) { spec ->
            val uri = spec.uri
            if (uri.host != HOST || uri.getQueryParameter("X-Plex-Token") == null) spec
            else {
                // The loader thread: waiting here for a new guest sign-in is fine.
                val token = recentToken() ?: runCatching { kotlinx.coroutines.runBlocking { login(app) } }.getOrNull()?.also { remember(it) }?.token
                if (token == null) spec else spec.withUri(withToken(uri, token))
            }
        }
    }

    /**
     * #565, #567: a live channel re-reads its link every few seconds, so the sign-in is remembered:
     * your account's until it changes (disconnecting Plex or switching Plex user forgets it, and it's
     * checked again every 12 hours), a guest one until it runs out.
     */
    private class Kept(val token: String, val until: Long)
    @Volatile private var kept: Kept? = null
    private fun recentToken(): String? = kept?.takeIf { System.currentTimeMillis() < it.until }?.token
    private fun remember(login: Login) {
        val now = System.currentTimeMillis()
        kept = Kept(login.token, if (!login.guest) now + 12 * 3600_000L else (guest?.second ?: now) + 4 * 3600_000L)
    }

    /** #567: the Plex sign-in changed (disconnected, another Plex user): ask again next time. */
    fun forget() { kept = null; guest = null }

    private fun withToken(uri: android.net.Uri, token: String): android.net.Uri {
        val b = uri.buildUpon().clearQuery()
        uri.queryParameterNames.forEach { name ->
            if (name == "X-Plex-Token") b.appendQueryParameter(name, token)
            else uri.getQueryParameters(name).forEach { b.appendQueryParameter(name, it) }
        }
        return b.build()
    }

    /** True when the channels use your own Plex account rather than a guest login. */
    fun account(context: Context) = !Accounts(context).plexToken.isNullOrBlank()

    /** Every channel without DRM, grouped by Plex's genres. */
    suspend fun channels(context: Context, s: IptvSource): List<Channel> = coroutineScope {
        val login = login(context)
        val h = headers(login, login.client)
        val genres = runCatching {
            http.get("$EPG/", h).obj("MediaProvider").arr("Feature").list()
                .flatMap { it.arr("GridChannelFilter").list() }
                .mapNotNull { g -> g.str("identifier")?.let { it to (g.str("title") ?: it) } }
        }.getOrDefault(emptyList()).distinctBy { it.first }
        val gate = Semaphore(4)
        val lists = if (genres.isEmpty()) listOf("" to "Plex") else genres
        val fetched = lists.map { (slug, title) ->
            async {
                gate.withPermit {
                    val url = "$EPG/lineups/plex/channels" + if (slug.isBlank()) "" else "?genre=${enc(slug)}"
                    runCatching { http.get(url, h).obj("MediaContainer").arr("Channel").list() }.getOrDefault(emptyList()).map { it to title }
                }
            }
        }.awaitAll().flatten()
        val seen = HashSet<String>()
        fetched.mapNotNull { (c, group) -> channel(c, group, s, login)?.takeIf { seen.add(it.epgId!!) } }
            .sortedWith(compareBy({ it.group }, { it.name.lowercase() }))
    }

    private fun channel(c: JsonElement, group: String, s: IptvSource, login: Login): Channel? {
        val media = c.arr("Media").list()
        if (media.any { it.bool("drm") == true }) return null
        val part = media.flatMap { it.arr("Part").list() }.firstNotNullOfOrNull { it.str("key") } ?: return null
        val grid = c.str("gridKey") ?: c.str("id") ?: return null
        val name = c.str("title")?.takeIf { it.isNotBlank() } ?: return null
        val url = EPG + part + (if ('?' in part) "&" else "?") +
            "X-Plex-Token=${enc(login.token)}&X-Plex-Client-Identifier=${enc(login.client)}&X-Plex-Product=Ember%20TV"
        return Channel(key = "${s.id}:$grid", sourceId = s.id, name = name, url = url, logo = c.str("thumb"),
            group = group, epgId = grid)
    }

    /** What's on for [channels] between [from] and [to], from Plex's own guide. */
    suspend fun guide(context: Context, channels: List<Channel>, from: Long, to: Long,
        have: Map<String, List<Programme>> = emptyMap()): ParsedEpg = coroutineScope {
        val login = login(context)
        val h = headers(login, login.client)
        val zone = ZoneId.systemDefault()
        fun days(start: Long) = generateSequence(Instant.ofEpochMilli(start).atZone(zone).toLocalDate()) { it.plusDays(1) }
            .takeWhile { !it.isAfter(Instant.ofEpochMilli(to).atZone(zone).toLocalDate()) }.toList()
        val gate = Semaphore(6)
        val ids = channels.mapNotNull { it.epgId }.distinct()
        val results = ids.map { grid ->
            async {
                // #551: what's already loaded is kept; only the days after it are asked for.
                val kept = have[grid].orEmpty().filter { it.stop > from && it.start < to }
                val loadedTo = kept.maxOfOrNull { it.stop } ?: 0L
                val fresh = if (loadedTo >= to - 12 * 3600_000L) emptyList() else days(maxOf(from, loadedTo)).flatMap { day ->
                    gate.withPermit { runCatching { airings(grid, day, h) }.getOrDefault(emptyList()) }
                }
                grid to (kept + fresh).filter { it.stop > from && it.start < to }.distinctBy { it.start }.sortedBy { it.start }
            }
        }.awaitAll()
        ParsedEpg(programmes = results.filter { it.second.isNotEmpty() }.toMap(),
            names = channels.mapNotNull { c -> c.epgId?.let { it to c.name } }.toMap())
    }

    private suspend fun airings(grid: String, day: LocalDate, h: Map<String, String>): List<Programme> {
        val box = http.get("$EPG/grid?channelGridKey=${enc(grid)}&date=$day", h).obj("MediaContainer")
        val items = box.arr("Metadata").list().ifEmpty { box.arr("Video").list() }
        return items.flatMap { v ->
            val episode = v.str("type") == "episode"
            val title = (if (episode) v.str("grandparentTitle") else null) ?: v.str("title") ?: return@flatMap emptyList()
            v.arr("Media").list().mapNotNull { m ->
                val start = m.long("beginsAt") ?: return@mapNotNull null
                val stop = m.long("endsAt") ?: return@mapNotNull null
                Programme(start = start * 1000, stop = stop * 1000, title = title,
                    description = v.str("summary")?.takeIf { it.isNotBlank() },
                    image = v.str("grandparentThumb") ?: v.str("thumb"),
                    subtitle = if (episode) v.str("title") else null,
                    rating = v.str("contentRating"),
                    category = v.arr("Genre").list().firstNotNullOfOrNull { it.str("tag") },
                    season = if (episode) v.str("parentIndex")?.toIntOrNull() ?: (v.long("parentIndex"))?.toInt() else null,
                    episode = if (episode) v.str("index")?.toIntOrNull() ?: (v.long("index"))?.toInt() else null)
            }
        }
    }
}
