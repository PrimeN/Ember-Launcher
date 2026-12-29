package app.ember.tv

import app.ember.tv.data.Collections as CollectionStore
import app.ember.tv.data.CollectionSource
import app.ember.tv.data.HomeWidget
import app.ember.tv.data.HomeWidgets
import app.ember.tv.state.WidgetsState
import app.ember.tv.data.HomeTitleVisibility
import app.ember.tv.data.playbackKey
import app.ember.tv.home.LauncherExtrasState
import app.ember.tv.home.PersonalHomes
import app.ember.tv.data.AppRepository
import app.ember.tv.data.appInventoryChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import app.ember.tv.data.WatchedStore
import app.ember.tv.data.WatchedIndex
import app.ember.tv.tracker.TrackerWatchedFile
import app.ember.tv.tracker.SyncSnapshots
import app.ember.tv.tracker.TrackerSyncEngine
import app.ember.tv.tracker.describe
import app.ember.tv.data.WatchedKeys
import app.ember.tv.data.KidsContentPolicy
import app.ember.tv.data.KidsMetadata
import app.ember.tv.data.mediaKey
import app.ember.tv.data.TitleIndex
import app.ember.tv.data.AppAccess
import app.ember.tv.data.DevicePerformance
import app.ember.tv.state.UiRefreshQueue
import app.ember.tv.state.StartupPresentation
import app.ember.tv.data.mergeTitlesIndexed
import androidx.compose.runtime.derivedStateOf
import app.ember.tv.phone.PhoneSetupController
import app.ember.tv.data.ConfigurationGeneration
import app.ember.tv.discover.ExploreRepository
import app.ember.tv.discover.CollectionExplore
import app.ember.tv.data.AddonAccess
import app.ember.tv.state.ExploreState
import app.ember.tv.state.BackupState
import app.ember.tv.state.CatalogsState
import app.ember.tv.state.TitleState
import app.ember.tv.state.HomeSectionsState
import app.ember.tv.state.LookState
import app.ember.tv.state.DiscoverState
import app.ember.tv.state.SearchProvider
import app.ember.tv.state.SearchState
import app.ember.tv.state.WhereToWatchState
import app.ember.tv.state.PlayerSettingsState
import app.ember.tv.state.MetaSettingsState
import app.ember.tv.state.SourceFormatState
import app.ember.tv.state.ProfilesState
import app.ember.tv.state.IptvSetupState
import app.ember.tv.state.PlayingState
import app.ember.tv.state.CollectionsState
import app.ember.tv.state.SettingsAccess
import app.ember.tv.state.PinState
import app.ember.tv.state.SleepState
import app.ember.tv.state.UpdatesState
import app.ember.tv.state.WeatherState
import app.ember.tv.ui.Ui
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import app.ember.tv.ui.FocusMemory
import app.ember.tv.data.HomeShortcuts
import android.app.Application
import app.ember.tv.state.ServerBrowserState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.ember.tv.data.AddonClient
import app.ember.tv.data.LocalLibrary
import app.ember.tv.data.Features
import app.ember.tv.data.AppEntry
import app.ember.tv.data.CatalogRow
import app.ember.tv.data.HeroBanner
import app.ember.tv.data.Meta
import app.ember.tv.data.LocalActivity
import app.ember.tv.data.Prefs
import app.ember.tv.iptv.IptvController
import app.ember.tv.iptv.IptvSource
import app.ember.tv.tracker.TokenStore
import app.ember.tv.data.MetaConfig
import app.ember.tv.data.MetaEnhance
import app.ember.tv.data.MetaExtra
import app.ember.tv.data.RatingSource
import app.ember.tv.data.Ratings
import app.ember.tv.data.PosterConfig
import app.ember.tv.data.Posters
import app.ember.tv.data.Person
import app.ember.tv.data.Credits
import app.ember.tv.data.ApiKeys
import app.ember.tv.data.Backup
import app.ember.tv.data.StreamFormatDefaults
import app.ember.tv.data.StreamFormatter
import android.net.Uri
import kotlinx.serialization.json.JsonObject
import app.ember.tv.data.AddonInfo
import app.ember.tv.data.CatalogDef
import app.ember.tv.data.NavTabs
import app.ember.tv.streaming.Offer
import app.ember.tv.streaming.ServiceApps
import app.ember.tv.streaming.StreamingService
import app.ember.tv.streaming.Watchmode
import app.ember.tv.streaming.TmdbWatch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import app.ember.tv.data.Episode
import app.ember.tv.data.StreamOption
import app.ember.tv.data.StreamParser
import app.ember.tv.data.SubtitleOption
import app.ember.tv.player.PlayRequest
import app.ember.tv.player.PlayerApp
import app.ember.tv.player.PlayerApps
import app.ember.tv.mediaserver.FoundServer
import app.ember.tv.mediaserver.LanDiscovery
import app.ember.tv.mediaserver.MediaServers
import app.ember.tv.mediaserver.ServerQuery
import app.ember.tv.screensaver.ArtSources
import app.ember.tv.screensaver.Photos
import app.ember.tv.screensaver.ScreensaverFeed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.ember.tv.tracker.Kind
import app.ember.tv.tracker.LinkSession
import app.ember.tv.tracker.LinkTasks
import app.ember.tv.weather.Place
import app.ember.tv.weather.Weather
import app.ember.tv.tracker.SmartRows
import app.ember.tv.tracker.Tmdb
import app.ember.tv.tracker.TitleRef
import app.ember.tv.tracker.TrackedItem
import app.ember.tv.tracker.str
import app.ember.tv.tracker.list
import app.ember.tv.tracker.arr
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import app.ember.tv.tracker.TrackerHub
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive

/** Builds what the player needs for a source on the open title screen. */
internal fun HomeViewModel.playRequest(s: StreamOption): PlayRequest? {
    val d = details ?: return null
    if(!contentAllowed(d.meta))return null
    serverPlaybackDirty = true
    val m = d.meta
    val ep = d.episode
    if (d.loadingEpisodes && ep == null) return null
    // Use the tracker's progress only when it belongs to this exact episode.
    val trackerProgress = m.progress?.takeIf { ep == null || (ep.season == m.season && ep.episode == m.episode) }
    // Kept on the TV for In progress and Recently watched (the player adds how far you get).
    LocalLibrary.started(
        m.playbackKey(ep),
        if (ep == null) m else m.copy(serverRef = ep.serverRef ?: m.serverRef, serverSeriesRef = ep.serverSeriesRef ?: m.serverSeriesRef, season = ep.season, episode = ep.episode, badge = "S${ep.season} · E${ep.episode}" + ep.title.takeIf { it.isNotBlank() }?.let { "  $it" }.orEmpty()),
    )
    return PlayRequest(
        stream = s,
        title = when {
            ep != null -> "${m.name} S${ep.season}E${ep.episode}"
            m.season != null && m.episode != null -> "${m.name} S${m.season}E${m.episode}"
            else -> m.name
        },
        kind = when (m.type) {
            "movie" -> Kind.MOVIE
            "anime" -> Kind.ANIME
            else -> Kind.SHOW
        },
        imdbId = m.imdb,
        tmdbId = m.tmdbId,
        season = ep?.season ?: m.season,
        episode = ep?.episode ?: m.episode,
        resumeKey = m.playbackKey(ep),
        resumeFraction = ep?.progress ?: trackerProgress,
        subtitles = (s.serverPlayback?.parts?.firstOrNull()?.subtitles.orEmpty() + d.subtitles).distinctBy { it.url },
        seriesName = m.name,
        serverRef = s.serverRef,
        nextEpisodes = if (ep == null) emptyList() else {
            val i = d.episodes.indexOfFirst { it.id == ep.id }
            if (i < 0) emptyList() else d.episodes.drop(i + 1).take(30)
        },
        details = app.ember.tv.player.PlayerDetails(
            name = m.name,
            logo = app.ember.tv.data.Posters.logoUrl(m, app.ember.tv.data.PosterConfig()),
            year = m.releaseInfo?.take(4),
            rating = d.ratings["imdb"]?.let { "IMDb $it" } ?: d.ratings.entries.firstOrNull()?.let { "${it.key.uppercase()} ${it.value}" },
            episodeTitle = ep?.title?.takeIf { it.isNotBlank() },
            synopsis = ep?.overview?.takeIf { !it.isNullOrBlank() } ?: m.description,
            cast = d.credits?.people.orEmpty().take(20),
            backdrop = m.background,
        ),
        profileId = profiles.profileId,
        contentMeta = m,
    )
}

internal fun HomeViewModel.seeAll(row: CatalogRow): Boolean {
    row.catalogKey?.takeIf { it.startsWith("explore:") }?.let { key ->
        if (profile.kids) return false
        explore.load(key.removePrefix("explore:"))
        return true
    }
    return catalogs.seeAll(row).also { if (it) explore.addonMode = true }
}

internal fun HomeViewModel.openSetupSettings(page: String) = openSettingsPage(page)

internal fun HomeViewModel.submitSearch(query: String) {
    prefs.recordRecentSearch(profiles.profileId, query); searchPreferencesRevision++
    search.setQuery(query, immediate = true)
}

/** Library is your media servers now; history loads with the trackers (refreshTrackers). */
internal fun HomeViewModel.openLibrary() = Unit

/** Kids settings fail closed without a PIN, including quick settings and restored routes. */
internal fun HomeViewModel.openSettingsGuarded(open: () -> Unit)=settingsAccess.open(open)

internal fun HomeViewModel.openHomeShortcut(value:app.ember.tv.data.HomeShortcut):String? {
    if(profile.kids || !personalOn || homeShortcuts.items.none {it.id==value.id})return null
    when(value.kind) {
        "server" -> {
            if(!featureOn(Features.SERVERS))return null
            val ref=app.ember.tv.mediaserver.ServerRef.parse(value.ref)?:return null
            if(ref.provider=="plex" && !plexConnected || ref.provider!="plex" && serverAccounts.none {it.key==ref.account}) {
                notice="Reconnect this media server in Settings.";return null
            }
            val lib=serverLibraries.firstOrNull {it.ref==value.ref} ?: app.ember.tv.mediaserver.ServerLibrary(value.label,value.label,"",emptyList(),ref=value.ref)
            serverBrowser.open(lib,value.folder,value.label.takeIf {value.folder!=null})
            libraryShortcutPending=true
            return NavTabs.LIBRARY
        }
        "collection" -> {
            val c=collections.all.firstOrNull {it.id==value.ref}
            val f=c?.folders?.firstOrNull {it.id==value.folder}
            if(c!=null && f!=null)collections.openFolder(c,f) else notice="This collection folder is no longer available."
        }
        "network" -> {
            val context=getApplication<Application>()
            val intent=android.content.Intent(context,app.ember.tv.player.MediaFilesActivity::class.java)
                .putExtra("network.profile",profiles.profileId).putExtra("network.account",value.ref).putExtra("network.path",value.folder.orEmpty()).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
    return null
}

/** #428: after a source failed before it played, the next ready source for the same title or episode. */
internal fun HomeViewModel.nextAfterDeadLink(): PlayRequest? {
    val report = app.ember.tv.data.DeadLinks.take() ?: return null
    if (!playing.skipDeadLinks && !report.force) return null
    val d = details ?: return null
    if (d.meta.playbackKey(d.episode) != report.resumeKey || d.streams.none { it.url == report.url }) return null
    val s = app.ember.tv.data.DeadLinks.next(d.streams, report.url, app.ember.tv.data.DeadLinks.deadFor(report.resumeKey), playerSettings.rulesFor(d))
    if (s == null) { showNotice("That source didn't work, and there's no other ready source to try."); return null }
    val req = playRequest(s) ?: return null
    showNotice("That source didn't work. Playing the next one: ${s.addonName} · ${s.qualityLabel}.")
    return req.copy(startOver = report.startOver, resumeDecided = true)
}

/** #429: looks up sources for a Continue watching title before it's opened. */
internal fun HomeViewModel.warmSources(meta: Meta) {
    if (!playing.earlySources || addons.isEmpty() || !contentAllowed(meta) || meta.serverRef != null) return
    val (type, id) = app.ember.tv.data.SourceWarmup.target(meta) ?: return
    viewModelScope.launch {
        val infos = runCatching { loadAddonInfos() }.getOrNull() ?: return@launch
        app.ember.tv.data.SourceWarmup.warm(client, infos, type, id, addonTimeout * 2000L) { addon, r, ms ->
            app.ember.tv.data.AddonHealth.record(addon.url, app.ember.tv.data.AddonHealth.outcome(r), ms)
        }
    }
}

/**
 * #431: sets the buffer and frame-rate matching for this box and TV, and shows what it set.
 * #941: [full] also times this box and its connection, and sets the performance profile and the
 * buffer from them, for running it again after moving Ember to another TV.
 */
internal fun HomeViewModel.tuneForThisTv(full: Boolean = false) {
    if (tuningBusy) return
    tuningBusy = true
    viewModelScope.launch {
        try {
            val context = getApplication<android.app.Application>()
            val facts = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { app.ember.tv.player.DeviceTuning.facts(context) }.getOrNull() } ?: return@launch
            var plan = app.ember.tv.player.DeviceTuning.plan(facts, playerSettings.playbackConfig)
            if (full) {
                val boxMs = app.ember.tv.data.TvCheck.boxMs()
                val mbps = app.ember.tv.data.TvCheck.downloadMbps()
                val caps = app.ember.tv.data.DevicePerformance.capabilities(context)
                val profile = app.ember.tv.data.TvCheck.performance(boxMs, caps)
                look.updateDevicePerformance(profile)
                val buffer = app.ember.tv.data.TvCheck.buffer(plan.config.buffer, mbps, facts.ramMb)
                val bufferName = mapOf("normal" to "Normal", "large" to "Large", "huge" to "Huge")[buffer]
                val rows = plan.rows.map { r -> if (r.name == "Buffer" && buffer != plan.config.buffer) r.copy(value = "$bufferName · set for this connection") else r }
                plan = plan.copy(config = plan.config.copy(buffer = buffer), rows = listOf(
                    app.ember.tv.player.DeviceTuning.Row("Box speed", app.ember.tv.data.TvCheck.boxSpeed(boxMs) + " · test took $boxMs ms", set = false),
                    app.ember.tv.player.DeviceTuning.Row("Connection", app.ember.tv.data.TvCheck.mbpsText(mbps) + if (facts.wired) " · wired" else " · Wi-Fi", set = false),
                    app.ember.tv.player.DeviceTuning.Row("Performance", if (profile == "low") "Low · lighter artwork and effects for this box"
                        else "Auto · " + app.ember.tv.data.DevicePerformance.label(app.ember.tv.data.DevicePerformance.profile("auto", caps.lowRam, caps.heapMb, caps.totalBytes, facts.uhd)) + " for this box"),
                ) + rows)
            }
            playerSettings.updatePlaybackConfig { it.copy(buffer = plan.config.buffer, frameRate = plan.config.frameRate) }
            tuning = plan
        } finally { tuningBusy = false }
    }
}
