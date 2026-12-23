package app.ember.tv.ui

import kotlinx.coroutines.flow.first
import app.ember.tv.submitSearch

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusRequester
import app.ember.tv.HomeViewModel
import app.ember.tv.data.AppEntry
import app.ember.tv.data.Meta
import app.ember.tv.isSaved

/** Search delivery stays independent of the grid, including cancellable network and voice work. */
@Composable
fun SearchScreen(vm: HomeViewModel, onOpen: (Meta) -> Unit, onLaunch: (AppEntry) -> Unit,
    onAppOptions: (AppEntry) -> Unit, autoFocus: Boolean = true, navigationUp: FocusRequester? = null,
    localApps: List<AppEntry> = emptyList(), localShortcuts: List<SearchShortcut> = emptyList()) {
    var voiceProfile by remember { mutableStateOf<String?>(null) }
    // #920: the person whose page is open from Search.
    var person by remember { mutableStateOf<app.ember.tv.discover.ExploreRef?>(null) }
    // #921: Back from a title opened on a person's page opens that page here again.
    LaunchedEffect(vm.reopenPerson, vm.details == null) {
        val again = vm.reopenPerson
        if (again != null && vm.details == null) { person = app.ember.tv.discover.ExploreRef(again.tmdbId ?: 0L, again.name, again.photo); vm.reopenPerson = null }
    }
    var spoken by remember { mutableStateOf<VoiceMatch.Request?>(null) }
    val latestOpen by rememberUpdatedState(onOpen)
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        app.ember.tv.MainActivity.ownVoiceUntil = 0L
        if (result.resultCode == Activity.RESULT_OK && voiceProfile == vm.profiles.profileId) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                ?.takeIf { it.isNotBlank() }?.let { said ->
                    vm.submitSearch(VoiceMatch.query(said))
                    spoken = VoiceMatch.Request(said, vm.search.generation, vm.profiles.profileId)
                }
        }
    }
    LaunchedEffect(spoken) {
        val request = spoken ?: return@LaunchedEffect
        val match = VoiceMatch.awaitMatch(request, vm.search) { vm.profiles.profileId }
        if (match != null && request.isCurrent(vm.search, vm.profiles.profileId) && vm.details == null) latestOpen(match)
        spoken = null
    }
    val startVoice = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Search movies, shows and apps")
        try {
            voiceProfile = vm.profiles.profileId
            app.ember.tv.MainActivity.ownVoiceUntil = android.os.SystemClock.elapsedRealtime() + 30_000 // #738
            voice.launch(intent)
        } catch (_: ActivityNotFoundException) {
            vm.showNotice("Voice search is not available on this TV. Type instead.")
        }
    }
    LaunchedEffect(vm.search.voicePending) {
        if (vm.search.voicePending) {
            vm.search.voiceHandled()
            startVoice()
        }
    }
    // #439 "Ask automatically": a description asks Spark once typing pauses.
    val autoQuery = vm.search.searchQuery.trim()
    LaunchedEffect(autoQuery, vm.spark.searchAuto) {
        if (!vm.spark.searchAuto || aiRow(vm) == null || autoQuery.length < 3) return@LaunchedEffect
        kotlinx.coroutines.delay(1_500)
        val matches = vm.search.searchRows.sumOf { it.items.size }
        if (app.ember.tv.spark.SparkAsk.describes(autoQuery, matches)) vm.spark.askForSearch(autoQuery)
    }
    // Actions and the app list are kept between recompositions, so the canvas is not handed new ones each time.
    val currentVoice by rememberUpdatedState(startVoice)
    val currentOpen by rememberUpdatedState(onOpen)
    val currentLaunch by rememberUpdatedState(onLaunch)
    val currentAppOptions by rememberUpdatedState(onAppOptions)
    val actions = remember(vm) {
        SearchCanvasActions(
            query = vm.search::setQuery, submit = vm::submitSearch, voice = { currentVoice() },
            clearRecent = vm::clearRecentSearches, open = { currentOpen(it) }, launch = { currentLaunch(it) },
            appOptions = { currentAppOptions(it) }, sources = vm::openSourceSettings,
            retry = { vm.search.setQuery(vm.search.searchQuery, immediate = true) },
            isSaved = vm::isSaved,
            askAi = { vm.spark.askForSearch(it) }, saveAi = { vm.spark.saveSearchAnswer() },
            openPerson = { person = it },
        )
    }
    val apps = remember(localApps, vm.search.searchApps) { (localApps + vm.search.searchApps).distinctBy { it.pkg } }
    // #920: people on TMDB matching what's typed, looked up once typing pauses.
    val context = androidx.compose.ui.platform.LocalContext.current
    val people = remember { app.ember.tv.discover.ExploreRepository(java.io.File(context.cacheDir, "person-credits")) }
    val peopleQuery = vm.search.searchQuery.trim()
    val found by produceState(emptyList<app.ember.tv.discover.ExploreRef>(), peopleQuery, vm.profiles.profileId) {
        value = emptyList()
        if (peopleQuery.length < 2 || !app.ember.tv.tracker.Tmdb.available || !people.configured) return@produceState
        kotlinx.coroutines.delay(350)
        value = runCatching { people.search(peopleQuery, company = false) }.getOrDefault(emptyList())
    }
    person?.let { chosen ->
        app.ember.tv.ui.PersonDialog(app.ember.tv.data.Person(chosen.name, null, chosen.image, tmdbId = chosen.id), Meta(),
            close = { person = null }, filterTitles = vm::filterPersonTitles) { title ->
                person = null; vm.openFromPerson(title, app.ember.tv.data.Person(chosen.name, null, chosen.image, tmdbId = chosen.id))
            }
    }
    SearchCanvas(
        state = SearchCanvasState(
            profileId = vm.profiles.profileId, query = vm.search.searchQuery,
            rows = vm.search.searchRows, saved = vm.search.searchSaved,
            apps = apps,
            shortcuts = localShortcuts, searching = vm.search.searching,
            note = vm.search.searchNote, unavailable = vm.search.sourceUnavailable,
            recent = vm.recentSearches,
            ai = aiRow(vm),
            people = found,
        ),
        actions = actions,
        autoFocus = autoFocus, navigationUp = navigationUp,
    )
}

/** #439: Ask Spark in Search, when it's on, an AI service is ready, a TMDB key is set and the profile is personal. */
private fun aiRow(vm: HomeViewModel): SearchAi? {
    val spark = vm.spark
    if (!spark.searchOn || !vm.profiles.personalOn || !app.ember.tv.tracker.Tmdb.available || !app.ember.tv.data.AiSettings.ready()) return null
    return SearchAi(app.ember.tv.data.AiSettings.provider.label, spark.searchQuestion, spark.searchAnswer?.items.orEmpty(), spark.searchAsking, spark.searchError)
}

/** #724: turning what was said into a search, and finding the one title it clearly names. */
internal object VoiceMatch {
    data class Request(val spoken: String, val generation: Long, val profile: String) {
        fun isCurrent(search: app.ember.tv.state.SearchState, profile: String): Boolean =
            this.profile == profile && generation == search.generation
    }

    /**
     * Give late catalogs a short window to identify conflicting matches. When slow addons are still
     * answering and nothing clear has come yet, keep waiting (up to [SLOW_MS]) for the first clear match.
     */
    suspend fun awaitMatch(request: Request, search: app.ember.tv.state.SearchState, profile: () -> String): Meta? {
        fun current() = request.isCurrent(search, profile())
        fun clear() = pick(request.spoken, search.searchRows.flatMap { it.items })
        kotlinx.coroutines.withTimeoutOrNull(3_000) {
            androidx.compose.runtime.snapshotFlow { !current() || !search.searching }.first { it }
        }
        if (current() && search.searching && clear() == null) kotlinx.coroutines.withTimeoutOrNull(SLOW_MS) {
            androidx.compose.runtime.snapshotFlow { !current() || !search.searching || clear() != null }.first { it }
        }
        return if (current()) clear() else null
    }
    private const val SLOW_MS = 17_000L

    private val lead = Regex("^(?:play|watch|open|find|search for|search|show me|put on)\\s+", RegexOption.IGNORE_CASE)
    private val nonWord = Regex("[^\\p{L}\\p{N}]+")

    /** "Play Dune" searches for "Dune". */
    fun query(said: String): String = said.trim().replace(lead, "").trim().ifBlank { said.trim() }

    fun norm(s: String): String = s.lowercase().replace("&", " and ").replace(nonWord, " ").trim().removePrefix("the ").trim()

    /** The one result whose name (or name and year) is exactly what was said; null when none or several are. */
    fun pick(said: String, items: List<app.ember.tv.data.Meta>): app.ember.tv.data.Meta? {
        val q = norm(query(said)).takeIf { it.isNotEmpty() } ?: return null
        return items.filter { m ->
            val n = norm(m.name)
            n == q || m.releaseInfo?.take(4)?.let { y -> "$n $y" == q } == true
        }.distinctBy { it.imdbId ?: it.id }.singleOrNull()
    }
}
