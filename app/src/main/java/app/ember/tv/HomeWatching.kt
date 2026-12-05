package app.ember.tv

import app.ember.tv.data.playbackKey

import kotlinx.coroutines.sync.withLock
import app.ember.tv.data.WatchedKeys
import android.app.Application
import androidx.lifecycle.viewModelScope
import app.ember.tv.data.LocalLibrary
import app.ember.tv.data.Meta
import app.ember.tv.data.LocalActivity
import app.ember.tv.player.PlayRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.ember.tv.tracker.Kind
import app.ember.tv.tracker.TrackedItem
import app.ember.tv.tracker.describe
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

// HomeViewModel: watchlist, Continue Watching, resume labels and marking titles watched.
internal fun HomeViewModel.isSaved(meta: Meta) = meta in savedTitles

/** Saves or removes on this device and on every connected tracker that has a watchlist. */
internal fun HomeViewModel.toggleWatchlist(meta: Meta) {
    val owner = profiles.profileId
    if (isSaved(meta)) {
        val remote = serverWatchlistItems.filter { it.sameTitle(meta) }
        val serverIdentity = servers.accountFingerprint()
        LocalLibrary.hideList("watchlist", meta)
        watchlist = watchlist.filterNot { it.sameTitle(meta) }
        trackerWatchlist = trackerWatchlist.filterNot { it.sameTitle(meta) }
        prefs.watchlist = watchlist
        viewModelScope.launch {
            remote.forEach { item -> runCatching {
                if (servers.accountFingerprint() != serverIdentity) return@forEach
                if (item.id.startsWith("plexwatchlist:")) servers.plex.removeFromWatchlist(item.id.removePrefix("plexwatchlist:"))
                else item.serverRef?.let { servers.favorite(it, false) }
            }.onFailure { ensureActive() } }
            watchlistRefusal = null
            val names = syncWatchlistChange(add = false, meta = meta)
            if (profiles.profileId == owner) notice = "Removed from watchlist" + names.syncedSuffix(meta) + watchlistRefusal?.let { " $it" }.orEmpty()
            LocalLibrary.saveTrackerWatchlist(trackerWatchlist)
        }
    } else {
        LocalLibrary.revealList("watchlist", meta)
        watchlist = watchlist + meta.withoutServerSecrets()
        prefs.watchlist = watchlist
        viewModelScope.launch {
            watchlistRefusal = null
            val names = syncWatchlistChange(add = true, meta = meta)
            if (profiles.profileId == owner) notice = "Added to watchlist" + names.syncedSuffix(meta) + watchlistRefusal?.let { " $it" }.orEmpty()
        }
    }
}

/** True for items that came from a tracker's Continue watching. */
internal fun HomeViewModel.isContinueItem(meta: Meta) = !LocalLibrary.isListHidden("continue", meta) && (
    LocalLibrary.inProgress.any { it.sameTitle(meta) } || continueItems.any { it.sameTitle(meta) } ||
        serverRows.any { row -> row.inProgress && row.items.any { it.sameTitle(meta) } })

internal fun HomeViewModel.removeFromContinue(meta: Meta) {
    val trackerKeys = continueItems.filter { it.sameTitle(meta) }.map { it.id }
    val serverRef = meta.serverRef ?: serverRows.filter { it.inProgress }.flatMap { it.items }.firstOrNull { it.sameTitle(meta) }?.serverRef
    val owner = profiles.profileId
    val serverIdentity = servers.accountFingerprint()
    LocalLibrary.hideList("continue", meta)
    continueItems = continueItems.filterNot { it.sameTitle(meta) }
    LocalLibrary.saveTrackerProgress(continueItems)
    notice = "Removed from Continue watching."
    viewModelScope.launch {
        trackerKeys.forEach { runCatching { hub.removePlayback(it) }.onFailure { ensureActive() } }
        if (serverRef != null && servers.accountFingerprint() == serverIdentity)
            runCatching { servers.hideResume(serverRef) }.onFailure { ensureActive() }
        if (profiles.profileId == owner) notice = "Removed from Continue watching on Ember."
    }
}

/** "Resume from 42:10" (or "Resume at 37%") when [req] has a resume point, else null. */
internal fun HomeViewModel.resumeLabel(req: app.ember.tv.player.PlayRequest): String? {
    val saved = app.ember.tv.player.PositionStore(getApplication<Application>(),LocalActivity.scope(profiles.profile)).get(req.resumeKey)
    return app.ember.tv.data.ResumeAction.label(saved,req.resumeFraction)
}

/**
 * Marks the open movie, or the chosen episode, as watched: on your trackers (Trakt, Simkl,
 * WeTrakr), on your media server when it has the title, and on this TV.
 */
internal fun HomeViewModel.markWatched() {
    val d = details ?: return
    val m = d.meta
    val ep = d.episode
    if(detailsWatched){setTitleWatched(if(ep!=null)WatchedKeys.episode(m,ep) else m,false);return}
    if(m.type!="movie" && ep==null && m.season==null){setTitleWatched(m,true);return}
    markWatchedItem(m, ep?.season ?: m.season, ep?.episode ?: m.episode, m.playbackKey(ep), ep?.serverRef ?: d.serverStreams.firstOrNull()?.serverRef ?: m.serverRef)
}

/**
 * #579: from one episode, marks it and every earlier one watched, or it and every later one unwatched:
 * on this TV, on your trackers, and on your media server for episodes that came from it.
 */
internal fun HomeViewModel.markEpisodes(ep: app.ember.tv.data.Episode, earlierWatched: Boolean) {
    val d = details ?: return
    val m = d.meta
    fun order(e: app.ember.tv.data.Episode) = e.season * 100_000L + e.episode
    val profile = profiles.profileId
    val serverIdentity = servers.accountFingerprint()
    val activityScope = LocalActivity.scope(profiles.profile)
    viewModelScope.launch {
        // #598: a media-server show loads one season at a time; the other seasons are fetched here.
        val known = d.episodes + (kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { serverEpisodes(m, ep, earlierWatched) }.getOrNull()
        } ?: emptyList())
        // Specials (season 0) stay out unless the episode is a special itself.
        val pick = known.distinctBy { it.season to it.episode }
            .filter { (it.season == 0) == (ep.season == 0) }
            .filter { if (earlierWatched) order(it) <= order(ep) else order(it) >= order(ep) }
            .sortedBy(::order)
        if (pick.isEmpty() || profiles.profileId != profile) return@launch
        if (earlierWatched) {
            val positions = app.ember.tv.player.PositionStore(getApplication<Application>(), activityScope)
            pick.forEach { positions.clear(m.playbackKey(it)) }
        }
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            watchedStore.markAll(profile, pick.map { app.ember.tv.data.WatchedKeys.episode(m, it) }, earlierWatched)
        }
        if (profiles.profileId != profile) return@launch
        watchedIndex = loaded
        watchedProfile = profile
        val done = "${pick.size} episode${if (pick.size == 1) "" else "s"} marked as ${if (earlierWatched) "watched" else "unwatched"} on this TV."
        notice = done
        val refs = pick.mapNotNull { it.serverRef }
        if (refs.isNotEmpty()) watchedServerMutex.withLock {
            refs.forEach { ref -> if (profiles.profileId == profile && servers.accountFingerprint() == serverIdentity) servers.markWatched(ref, earlierWatched) }
        }
        if (personalOn && featureOn(app.ember.tv.data.Features.TRACKERS)) {
            val sent = hub.markEpisodes(m.toRef(), pick.map { it.season to it.episode }, earlierWatched)
            if (profiles.profileId == profile) notice = done + sent.describe()
        }
    }
}

/** #598: every episode of the other seasons of a media-server show that [markEpisodes] covers; null for other shows. */
private suspend fun HomeViewModel.serverEpisodes(m: Meta, ep: app.ember.tv.data.Episode, earlier: Boolean): List<app.ember.tv.data.Episode>? {
    val ref = app.ember.tv.mediaserver.ServerRef.of(m)?.value ?: return null
    val seasons = servers.seasons(ref).map { it.number }
        .filter { (it == 0) == (ep.season == 0) && if (earlier) it <= ep.season else it >= ep.season }
    val out = ArrayList<app.ember.tv.data.Episode>()
    for (season in seasons) {
        var offset = 0
        var pages = 0
        while (pages++ < 50) {
            val page = servers.episodes(ref, season, offset)
            out += page.items.map(app.ember.tv.mediaserver.ServerMetadata::episode)
            if (page.end || page.items.isEmpty() || page.next <= offset) break
            offset = page.next
        }
    }
    return out
}

internal fun HomeViewModel.markTitleWatched(meta: Meta) {
    if(isWatched(meta)){setTitleWatched(meta,false);return}
    if (meta.type != "movie" && (meta.season == null || meta.episode == null)) {setTitleWatched(meta,true);return}
    markWatchedItem(meta, meta.season, meta.episode,
        if (meta.type == "movie" || app.ember.tv.mediaserver.ServerRef.of(meta) != null) meta.playbackKey()
        else "${meta.imdb ?: meta.id}:${meta.season}:${meta.episode}", meta.serverRef)
}

internal fun HomeViewModel.markWatchedItem(m: Meta, season: Int?, episode: Int?, key: String, serverRef: String?) {
    val activityScope=LocalActivity.scope(profiles.profile)
    val serverIdentity=servers.accountFingerprint()
    app.ember.tv.player.PositionStore(getApplication<Application>(),activityScope).clear(key)
    val activeProfile = profiles.profileId
    viewModelScope.launch {
        val marked=m.copy(season=season,episode=episode)
        val loaded=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){watchedStore.mark(activeProfile,marked,true)}
        if(profiles.profileId!=activeProfile)return@launch
        watchedIndex=loaded
        watchedProfile=activeProfile
        // Sent as history (#79): a 100% scrobble is ignored by Trakt when it was scrobbled recently.
        val reported = if (personalOn) hub.markWatched(m.toRef(), season, episode, true).sent else emptyList()
        val onServer = serverRef?.let {ref->watchedServerMutex.withLock {profiles.profileId==activeProfile && isWatched(marked) && servers.accountFingerprint()==serverIdentity && servers.markWatched(ref)}} == true
        ensureActive()
        if (profiles.profileId != activeProfile || !isWatched(marked)) return@launch
        notice = "Marked as watched on this TV." +
            if (reported.isNotEmpty()) " Reported to ${reported.joinToString()}${if (onServer) " and your server" else ""}."
            else if (onServer) " Updated on your server." else ""
        if (season == null) continueItems = continueItems.filterNot { it.id == m.id }
        LocalLibrary.started(key, m.copy(season = season, episode = episode),activityScope)
        LocalLibrary.finished(key,activityScope)
        refreshTrackers()
    }
}
