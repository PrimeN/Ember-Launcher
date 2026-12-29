package app.ember.tv.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Small local store for the user's launcher choices. */
class Prefs(context: Context) {
    private val application = context.applicationContext
    private val sp = context.getSharedPreferences("ember", Context.MODE_PRIVATE)
    private val json = sharedJson
    init { CatalogIdentity.migrateOnce(sp) }

    var cacheConfig: CacheConfig
        get() = decodedOnce(PreferenceKeys.CACHE_CONFIG.name, sp.read(PreferenceKeys.CACHE_CONFIG)) { raw -> runCatching { json.decodeFromString<CacheConfig>(raw!!).also { require(it.valid()) } }.getOrDefault(CacheConfig()) }
        set(value) { require(value.valid()); sp.edit { putString(PreferenceKeys.CACHE_CONFIG.name, json.encodeToString(value)) } }

    private fun searchKey(profile: String) = "search:" + HomeTitleVisibility.prefix(profile)
    fun recentSearchesEnabled(profile: String) = sp.getBoolean(searchKey(profile) + "enabled", false)
    fun setRecentSearchesEnabled(profile: String, enabled: Boolean) {
        sp.edit { putBoolean(searchKey(profile) + "enabled", enabled) }
        if (!enabled) clearRecentSearches(profile)
    }
    fun recentSearches(profile: String): List<String> = if (!recentSearchesEnabled(profile)) emptyList() else searchKey(profile).let { key ->
        decodedOnce(key, sp.getString(key, null)) { raw -> runCatching { json.decodeFromString<List<String>>(raw ?: "[]") }.getOrDefault(emptyList()) } }
    fun recordRecentSearch(profile: String, query: String) {
        if (recentSearchesEnabled(profile)) sp.edit { putString(searchKey(profile),
            json.encodeToString(RecentSearches.updated(recentSearches(profile), query))) }
    }
    fun clearRecentSearches(profile: String) { sp.edit { remove(searchKey(profile)) } }

    var discoverSections: Map<String, Boolean>
        get() = decodedOnce(PreferenceKeys.DISCOVER_SECTIONS.name, sp.read(PreferenceKeys.DISCOVER_SECTIONS)) { raw -> runCatching { json.decodeFromString<Map<String, Boolean>>(raw!!) }.getOrDefault(emptyMap()) }
        set(value) = sp.edit { putString(PreferenceKeys.DISCOVER_SECTIONS.name, json.encodeToString(value)) }

    var aiDiscoveryEnabled: Boolean
        get() = runCatching { sp.read(PreferenceKeys.AI_DISCOVERY_ENABLED) }.getOrDefault(false)
        set(value) = sp.edit { putBoolean(PreferenceKeys.AI_DISCOVERY_ENABLED.name, value) }

    var serverSectionsOff:Set<String>
        get()=sp.read(PreferenceKeys.SERVER_SECTIONS_OFF)
        set(value)=sp.edit {putStringSet(PreferenceKeys.SERVER_SECTIONS_OFF.name,value)}
    var serverHeroOn:Boolean
        get()=sp.read(PreferenceKeys.SERVER_HERO_ON)
        set(value)=sp.edit {putBoolean(PreferenceKeys.SERVER_HERO_ON.name,value)}
    var serverHeroSource:String?
        get()=sp.read(PreferenceKeys.SERVER_HERO_SOURCE)
        set(value)=sp.edit {if(value==null)remove(PreferenceKeys.SERVER_HERO_SOURCE.name) else putString(PreferenceKeys.SERVER_HERO_SOURCE.name,value)}

    var heroArtworkMode: String
        get() = runCatching { HeroArtworkMode.normalize(sp.read(PreferenceKeys.HERO_ARTWORK_MODE).orEmpty()) }.getOrDefault(HeroArtworkMode.STANDARD)
        set(value) = sp.edit { putString(PreferenceKeys.HERO_ARTWORK_MODE.name, HeroArtworkMode.normalize(value)) }
    var playButtonRestored: Boolean
        get() = runCatching { sp.read(PreferenceKeys.PLAY_BUTTON_RESTORED) }.getOrDefault(false)
        set(value) = sp.edit { putBoolean(PreferenceKeys.PLAY_BUTTON_RESTORED.name, value) }

    var rowAddonLabels: Boolean
        get() = runCatching { sp.read(PreferenceKeys.ROW_ADDON_LABELS) }.getOrDefault(true)
        set(value) = sp.edit { putBoolean(PreferenceKeys.ROW_ADDON_LABELS.name, value) }

    // #919
    var posterExpand: Boolean
        get() = runCatching { sp.read(PreferenceKeys.POSTER_EXPAND) }.getOrDefault(false)
        set(value) = sp.edit { putBoolean(PreferenceKeys.POSTER_EXPAND.name, value) }
    var posterExpandSeconds: Int
        get() = runCatching { sp.read(PreferenceKeys.POSTER_EXPAND_SECONDS) }.getOrDefault(3).coerceIn(1, 5)
        set(value) = sp.edit { putInt(PreferenceKeys.POSTER_EXPAND_SECONDS.name, value.coerceIn(1, 5)) }
    var cardTrailers: Boolean
        get() = runCatching { sp.read(PreferenceKeys.CARD_TRAILERS) }.getOrDefault(false)
        set(value) = sp.edit { putBoolean(PreferenceKeys.CARD_TRAILERS.name, value) }
    var cardTrailerSound: Boolean
        get() = runCatching { sp.read(PreferenceKeys.CARD_TRAILER_SOUND) }.getOrDefault(false)
        set(value) = sp.edit { putBoolean(PreferenceKeys.CARD_TRAILER_SOUND.name, value) }
    var titleFocusColours: Boolean
        get() = runCatching { sp.read(PreferenceKeys.TITLE_FOCUS_COLOURS) }.getOrDefault(false)
        set(value) = sp.edit { putBoolean(PreferenceKeys.TITLE_FOCUS_COLOURS.name, value) }
    var appFocusGlow: Boolean
        get() = runCatching { sp.read(PreferenceKeys.APP_FOCUS_GLOW) }.getOrDefault(false)
        set(value) = sp.edit { putBoolean(PreferenceKeys.APP_FOCUS_GLOW.name, value) }
    var homeDetailsPanel: Boolean
        get() = runCatching { sp.read(PreferenceKeys.HOME_DETAILS_PANEL) }.getOrDefault(false)
        set(value) = sp.edit { putBoolean(PreferenceKeys.HOME_DETAILS_PANEL.name, value) }
    var accentFromArtwork: Boolean
        get() = runCatching { sp.read(PreferenceKeys.ACCENT_FROM_ARTWORK) }.getOrDefault(false)
        set(value) = sp.edit { putBoolean(PreferenceKeys.ACCENT_FROM_ARTWORK.name, value) }
    var appFocusColors: Boolean
        get() = runCatching { sp.read(PreferenceKeys.APP_FOCUS_COLORS) }.getOrDefault(true)
        set(value) = sp.edit { putBoolean(PreferenceKeys.APP_FOCUS_COLORS.name, value) }
    var posterRibbons:Boolean
        get()=runCatching {sp.read(PreferenceKeys.POSTER_RIBBONS)}.getOrDefault(false)
        set(value)=sp.edit {putBoolean(PreferenceKeys.POSTER_RIBBONS.name,value)}
    var ribbonKinds:String
        get()=runCatching {sp.read(PreferenceKeys.RIBBON_KINDS)}.getOrDefault("new,age,kind")
        set(value)=sp.edit {putString(PreferenceKeys.RIBBON_KINDS.name,value)}
    /** #568 */
    var ribbonSash:String
        get()=runCatching {sp.read(PreferenceKeys.RIBBON_SASH)}.getOrDefault("auto")
        set(value)=sp.edit {putString(PreferenceKeys.RIBBON_SASH.name,value)}
    var episodesLeft:Boolean
        get()=runCatching {sp.read(PreferenceKeys.EPISODES_LEFT)}.getOrDefault(true)
        set(value)=sp.edit {putBoolean(PreferenceKeys.EPISODES_LEFT.name,value)}
    var watchedOnHome:String
        get()=runCatching {sp.read(PreferenceKeys.WATCHED_ON_HOME)}.getOrDefault("show").takeIf { it in setOf("show","dim","hide") } ?: "show"
        set(value)=sp.edit {putString(PreferenceKeys.WATCHED_ON_HOME.name,value)}
    /** #556: leave films still only in cinemas out of Home and browsing. */
    var hideInCinemas:Boolean
        get()=runCatching {sp.read(PreferenceKeys.HIDE_IN_CINEMAS)}.getOrDefault(false)
        set(value)=sp.edit {putBoolean(PreferenceKeys.HIDE_IN_CINEMAS.name,value)}
    /** #475: leave finished films and shows out while browsing. */
    var hideFinished:Boolean
        get()=runCatching {sp.read(PreferenceKeys.HIDE_FINISHED)}.getOrDefault(false)
        set(value)=sp.edit {putBoolean(PreferenceKeys.HIDE_FINISHED.name,value)}
    var showWatchedBadges:Boolean
        get()=runCatching {sp.read(PreferenceKeys.SHOW_WATCHED_BADGES)}.getOrDefault(true)
        set(value)=sp.edit {putBoolean(PreferenceKeys.SHOW_WATCHED_BADGES.name,value)}
    var blurUnwatchedEpisodes:Boolean
        get()=runCatching {sp.read(PreferenceKeys.BLUR_UNWATCHED_EPISODES)}.getOrDefault(false)
        set(value)=sp.edit {putBoolean(PreferenceKeys.BLUR_UNWATCHED_EPISODES.name,value)}
    var tileLabelsOff: Set<String>
        get() = sp.read(PreferenceKeys.TILE_LABELS_OFF).filter { it in TileLabels.kinds }.toSet()
        set(v) = sp.edit { putStringSet(PreferenceKeys.TILE_LABELS_OFF.name, v.filter { it in TileLabels.kinds }.toSet()) }

    var cardFocusStyle:String
        get()=runCatching {CardFocusStyle.normalize(sp.read(PreferenceKeys.CARD_FOCUS_STYLE))}.getOrDefault(CardFocusStyle.SUBTLE)
        set(value)=sp.edit {putString(PreferenceKeys.CARD_FOCUS_STYLE.name,CardFocusStyle.normalize(value))}
    var mediaFocusBackground: String
        get() = runCatching { FocusBackground.normalize(sp.read(PreferenceKeys.MEDIA_FOCUS_BACKGROUND)) }.getOrDefault(FocusBackground.COLORS)
        set(value) = sp.edit { putString(PreferenceKeys.MEDIA_FOCUS_BACKGROUND.name, FocusBackground.normalize(value)) }
    var collectionFocusBackground: String
        get() = runCatching { FocusBackground.normalize(sp.read(PreferenceKeys.COLLECTION_FOCUS_BACKGROUND)) }.getOrDefault(FocusBackground.COLORS)
        set(value) = sp.edit { putString(PreferenceKeys.COLLECTION_FOCUS_BACKGROUND.name, FocusBackground.normalize(value)) }
    var heroCatalog: String?
        get() = runCatching { sp.read(PreferenceKeys.HERO_CATALOG)?.takeIf { it.isNotBlank() } }.getOrNull()
        set(value) = sp.edit { if (value.isNullOrBlank()) remove(PreferenceKeys.HERO_CATALOG.name) else putString(PreferenceKeys.HERO_CATALOG.name, value) }

    fun explorePresets(profile: String): List<app.ember.tv.discover.SavedExplore> = runCatching {
        json.decodeFromString<List<app.ember.tv.discover.SavedExplore>>(sp.getString("explore:" + HomeTitleVisibility.prefix(profile), "[]")!!)
    }.getOrDefault(emptyList())
    /** Home widgets (#161) for a profile, as HomeWidgets.encode wrote them. */
    fun homeWidgets(profile: String): String? = sp.getString("widgets:" + HomeTitleVisibility.prefix(profile), null)
    fun setHomeWidgets(profile: String, value: String) { sp.edit { putString("widgets:" + HomeTitleVisibility.prefix(profile), value) } }
    fun setExplorePresets(profile: String, value: List<app.ember.tv.discover.SavedExplore>) {
        sp.edit { putString("explore:" + HomeTitleVisibility.prefix(profile), json.encodeToString(value)) }
    }

    internal fun removeProfileData(id: String) {
        removeProfileAddons(id)
        val hash = HomeTitleVisibility.prefix(id)
        homeHiddenTitles = homeHiddenTitles.filterNot { it.startsWith(hash) }.toSet()
        val prefixes = listOf("search:$hash", "explore:$hash", "widgets:$hash")
        sp.edit { sp.all.keys.filter { key -> prefixes.any(key::startsWith) }.forEach(::remove) }
        val scope = LocalActivity.prefix("local:$id")
        sp.edit { remove(scope + PreferenceKeys.WL.name) }
        for (store in listOf("positions", "trackMemory", "bookmarks")) {
            val saved = application.getSharedPreferences(store, Context.MODE_PRIVATE)
            saved.edit { saved.all.keys.filter { it.startsWith(scope) }.forEach(::remove) }
        }
        WatchedStore.remove(application, id)
        LocalLibrary.removeProfile(id)
        RecentApps(application).removeProfile(id)
        app.ember.tv.tracker.TokenStore(application).remove("server.home.$id")
        app.ember.tv.tracker.SyncSnapshots(application.filesDir).let { snapshots ->
            for (key in listOf("ember:$id", "+ember:$id", "-ember:$id")) snapshots.forget(key)
        }
        personalHomesJson = runCatching {
            val homes = json.decodeFromString<Map<String, app.ember.tv.home.PersonalHome>>(personalHomesJson)
            json.encodeToString(homes - id)
        }.getOrDefault(personalHomesJson)
    }

    var hidden: Set<String>
        get() = sp.read(PreferenceKeys.HIDDEN)
        set(v) = sp.edit { putStringSet(PreferenceKeys.HIDDEN.name, v) }

    var order: List<String>
        get() = sp.read(PreferenceKeys.ORDER)!!.split("\n").filter { it.isNotBlank() }
        set(v) = sp.edit { putString(PreferenceKeys.ORDER.name, v.joinToString("\n")) }

    private val addonTokens by lazy { app.ember.tv.tracker.TokenStore(context) }
    private val addonConfiguration by lazy { AddonConfiguration(
        read = { addonTokens.get("addons.config") }, writeEncrypted = { addonTokens.putEncrypted("addons.config", it) },
        legacy = { if (sp.contains(PreferenceKeys.ADDONS.name)) sp.read(PreferenceKeys.ADDONS).orEmpty().lines().filter { it.isNotBlank() } else listOf(DEFAULT_ADDON) },
        hasLegacy = { sp.contains(PreferenceKeys.ADDONS.name) }, removeLegacy = { sp.edit { remove(PreferenceKeys.ADDONS.name) } },
        unreadable = { sealedButUnreadable(application, "addons.config", addonTokens.get("addons.config")) }) }
    /**
     * #581: each profile has its own addon list. A profile that has never changed its addons (or was
     * made before #581) uses the shared list; its first change saves a list of its own.
     */
    var addons: List<String>
        get() = profileAddons(currentProfile) ?: addonConfiguration.load()
        set(value) { check(saveAddons(value)) { "Encrypted addon storage is unavailable." } }
    fun saveAddons(value: List<String>): Boolean = saveProfileAddons(currentProfile, value)
    private fun profileAddonsKey(id: String) = "addons.config.$id"
    /**
     * The profile's own list; null when it never saved one. A list saved but unreadable now gives no
     * addons, never the shared list, so a Kids profile cannot fall back to a household's addons.
     */
    fun profileAddons(id: String): List<String>? {
        val key = profileAddonsKey(id)
        val text = runCatching { addonTokens.get(key) }.getOrElse { return emptyList() }
        if (text == null) return if (sealedButUnreadable(application, key, null)) emptyList() else null
        return runCatching { kotlinx.serialization.json.Json.decodeFromString<List<String>>(text) }.getOrDefault(emptyList())
    }
    /** The list [id] uses: its own, else the shared one. */
    fun addonsOf(id: String): List<String> = profileAddons(id) ?: addonConfiguration.load()
    fun saveProfileAddons(id: String, value: List<String>): Boolean = runCatching {
        val text = kotlinx.serialization.json.Json.encodeToString(value)
        addonTokens.putEncrypted(profileAddonsKey(id), text) && addonTokens.get(profileAddonsKey(id)) == text
    }.getOrDefault(false)
    fun removeProfileAddons(id: String) = runCatching { addonTokens.remove(profileAddonsKey(id)) }

    var collectionHeroPreviews: Boolean
        get() = sp.read(PreferenceKeys.COLLECTION_HERO_PREVIEWS)
        set(value) = sp.edit { putBoolean(PreferenceKeys.COLLECTION_HERO_PREVIEWS.name, value) }

    /** #938 */
    var collectionTitleArt: Boolean
        get() = sp.read(PreferenceKeys.COLLECTION_TITLE_ART)
        set(value) = sp.edit { putBoolean(PreferenceKeys.COLLECTION_TITLE_ART.name, value) }
    /** #938: "collection/folder" to up to three poster addresses. */
    var collectionFolderPosters: Map<String, List<String>>
        get() = runCatching { json.decodeFromString<Map<String, List<String>>>(sp.read(PreferenceKeys.COLLECTION_FOLDER_POSTERS)!!) }.getOrDefault(emptyMap())
        set(value) = sp.edit { putString(PreferenceKeys.COLLECTION_FOLDER_POSTERS.name, json.encodeToString(value)) }

    var collectionAutoPage: Boolean
        get() = sp.read(PreferenceKeys.COLLECTION_AUTO_PAGE)
        set(value) = sp.edit { putBoolean(PreferenceKeys.COLLECTION_AUTO_PAGE.name, value) }

    var pausedAddons: Set<String>
        get() = sp.read(PreferenceKeys.PAUSED_ADDON_KEYS)
        set(value) = sp.edit { putStringSet(PreferenceKeys.PAUSED_ADDON_KEYS.name, value) }

    // ---- catalogs (Settings > Catalogs); keys are CatalogDef.key ----
    /** Catalog order for Home rows and Discover. Catalogs not listed follow in addon order. */
    var catalogOrder: List<String>
        get() = sp.read(PreferenceKeys.CATALOG_ORDER)!!.split("\n").filter { it.isNotBlank() }
        set(v) = sp.edit { putString(PreferenceKeys.CATALOG_ORDER.name, v.joinToString("\n")) }

    /** Home on/off chosen by the user; catalogs not listed use the default (first six per addon). */
    var catalogHome: Map<String, Boolean>
        get() = decodedOnce(PreferenceKeys.CATALOG_HOME.name, sp.read(PreferenceKeys.CATALOG_HOME)) { raw -> runCatching { json.decodeFromString<Map<String, Boolean>>(raw!!) }.getOrDefault(emptyMap()) }
        set(v) = sp.edit { putString(PreferenceKeys.CATALOG_HOME.name, json.encodeToString(v)) }

    /** Carries an intentional legacy bulk-Off choice into individual catalog defaults. */
    var catalogHomeDefaultsOff: Boolean
        get() = sp.read(PreferenceKeys.CATALOG_HOME_DEFAULTS_OFF)
        set(v) = sp.edit { putBoolean(PreferenceKeys.CATALOG_HOME_DEFAULTS_OFF.name, v) }

    var catalogNames: Map<String, String>
        get() = decodedOnce(PreferenceKeys.CATALOG_NAMES.name, sp.read(PreferenceKeys.CATALOG_NAMES)) { raw -> runCatching { json.decodeFromString<Map<String, String>>(raw!!) }.getOrDefault(emptyMap()) }
        set(v) = sp.edit { putString(PreferenceKeys.CATALOG_NAMES.name, json.encodeToString(v)) }

    /** Live TV on/off chosen by the user; catalogs not listed use the default (channel and TV catalogs). */
    var catalogLive: Map<String, Boolean>
        get() = decodedOnce(PreferenceKeys.CATALOG_LIVE.name, sp.read(PreferenceKeys.CATALOG_LIVE)) { raw -> runCatching { json.decodeFromString<Map<String, Boolean>>(raw!!) }.getOrDefault(emptyMap()) }
        set(v) = sp.edit { putString(PreferenceKeys.CATALOG_LIVE.name, json.encodeToString(v)) }

    var catalogDiscoverOff: Set<String>
        get() = sp.read(PreferenceKeys.CATALOG_DISCOVER_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.CATALOG_DISCOVER_OFF.name, v) }

    /** #940: catalogs Search leaves out. */
    var catalogSearchOff: Set<String>
        get() = sp.read(PreferenceKeys.CATALOG_SEARCH_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.CATALOG_SEARCH_OFF.name, v) }

    // ---- ratings on title screens (Settings > Ratings) ----
    var ratingsOn: Boolean
        get() = sp.read(PreferenceKeys.RATINGS_ON)
        set(v) = sp.edit { putBoolean(PreferenceKeys.RATINGS_ON.name, v) }

    var ratingsOrder: List<String>
        get() = sp.read(PreferenceKeys.RATINGS_ORDER)!!.split(",").filter { it.isNotBlank() }
        set(v) = sp.edit { putString(PreferenceKeys.RATINGS_ORDER.name, v.joinToString(",")) }

    var ratingsOff: Set<String>
        get() = sp.read(PreferenceKeys.RATINGS_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.RATINGS_OFF.name, v) }

    /** Subtitle providers, languages, matching and look (Settings > Subtitles). */
    var subtitleConfig: SubtitleConfig
        get() = decodedOnce(PreferenceKeys.SUBTITLE_CONFIG.name, sp.read(PreferenceKeys.SUBTITLE_CONFIG)) { raw -> runCatching { json.decodeFromString<SubtitleConfig>(raw!!) }.getOrDefault(SubtitleConfig()) }
        set(v) = sp.edit { putString(PreferenceKeys.SUBTITLE_CONFIG.name, json.encodeToString(v)) }

    var profiles: List<Profile>
        get() = decodedOnce(PreferenceKeys.PROFILES.name, sp.read(PreferenceKeys.PROFILES)) { raw -> runCatching { json.decodeFromString<List<Profile>>(raw!!) }.getOrDefault(emptyList()) }
            .filter { it.id.isNotBlank() }.distinctBy { it.id }
            .ifEmpty { listOf(Profile(Profile.MAIN, "Me")) }
        set(v) = sp.edit { putString(PreferenceKeys.PROFILES.name, json.encodeToString(v)) }

    /** Refresh Home rows and the IPTV guide every few hours in the background. */
    var backgroundRefresh: Boolean
        get() = sp.read(PreferenceKeys.BACKGROUND_REFRESH)
        set(v) = sp.edit { putBoolean(PreferenceKeys.BACKGROUND_REFRESH.name, v) }

    /** Seconds an addon gets for a catalog or its details (sources get twice as long). */
    var addonTimeout: Int
        get() = sp.read(PreferenceKeys.ADDON_TIMEOUT)
        set(v) = sp.edit { putInt(PreferenceKeys.ADDON_TIMEOUT.name, v) }

    /** Show "Who's watching?" when Ember starts. */
    /** Settings > Ember as Home: the Home button service sends Google TV's home screen to Ember. */
    var homeOverride: Boolean
        get() = sp.read(PreferenceKeys.HOME_OVERRIDE)
        set(v) = sp.edit { putBoolean(PreferenceKeys.HOME_OVERRIDE.name, v) }

    /** "screen": when Google TV's home appears (keeps long-press Home); "key": catch the Home press itself. */
    var micButton: String
        get() = runCatching { sp.read(PreferenceKeys.MIC_BUTTON) }.getOrNull()?.takeIf { it in setOf("off", "ember", "always") } ?: "off"
        set(v) = sp.edit { putString(PreferenceKeys.MIC_BUTTON.name, v) }
    var micOverApps: Boolean
        get() = runCatching { sp.read(PreferenceKeys.MIC_OVER_APPS) }.getOrDefault(false)
        set(value) = sp.edit { putBoolean(PreferenceKeys.MIC_OVER_APPS.name, value) }
    var micKeySeen: Boolean
        get() = runCatching { sp.read(PreferenceKeys.MIC_KEY_SEEN) }.getOrDefault(false)
        set(value) = sp.edit { putBoolean(PreferenceKeys.MIC_KEY_SEEN.name, value) }
    var fastSideways: Boolean
        get() = runCatching { sp.read(PreferenceKeys.FAST_SIDEWAYS) }.getOrDefault(false)
        set(value) = sp.edit { putBoolean(PreferenceKeys.FAST_SIDEWAYS.name, value) }
    var glint: String
        get() = runCatching { sp.read(PreferenceKeys.GLINT) }.getOrNull() ?: "off"
        set(value) = sp.edit { putString(PreferenceKeys.GLINT.name, value) }
    var homeOverrideMode: String
        get() = sp.read(PreferenceKeys.HOME_OVERRIDE_MODE)!!
        set(v) = sp.edit { putString(PreferenceKeys.HOME_OVERRIDE_MODE.name, v) }

    /** Open Ember when the TV starts (the service is started by the system at boot). */
    var homeAtBoot: Boolean
        get() = sp.read(PreferenceKeys.HOME_AT_BOOT)
        set(v) = sp.edit { putBoolean(PreferenceKeys.HOME_AT_BOOT.name, v) }

    var askProfile: Boolean
        get() = sp.read(PreferenceKeys.ASK_PROFILE)
        set(v) = sp.edit { putBoolean(PreferenceKeys.ASK_PROFILE.name, v) }

    var currentProfile: String
        get() = sp.read(PreferenceKeys.CURRENT_PROFILE) ?: Profile.MAIN
        set(v) = sp.edit { putString(PreferenceKeys.CURRENT_PROFILE.name, v) }

    /** Salted hash of the profile PIN, or null when none is set. */
    var pinHash: String?
        get() = sp.read(PreferenceKeys.PIN_HASH)
        set(v) = sp.edit { putString(PreferenceKeys.PIN_HASH.name, v) }
    /** #584 */
    var watchlistSort: String
        get() = sp.read(PreferenceKeys.WATCHLIST_SORT) ?: "added"
        set(v) = sp.edit { putString(PreferenceKeys.WATCHLIST_SORT.name, v) }
    var watchlistFilter: String
        get() = sp.read(PreferenceKeys.WATCHLIST_FILTER) ?: "all"
        set(v) = sp.edit { putString(PreferenceKeys.WATCHLIST_FILTER.name, v) }
    /** #582 */
    /** Wrong PIN tries and when their lockout ends (wall clock), kept across restarts and out of backups. */
    internal var pinLockout: Pair<Int, Long>
        get() = application.getSharedPreferences("pinLockout", Context.MODE_PRIVATE).let { it.getInt("fails", 0) to it.getLong("until", 0L) }
        set(v) = application.getSharedPreferences("pinLockout", Context.MODE_PRIVATE).edit { putInt("fails", v.first); putLong("until", v.second) }
    var resumeKeepDays: Int
        get() = sp.read(PreferenceKeys.RESUME_KEEP_DAYS)
        set(v) = sp.edit { putInt(PreferenceKeys.RESUME_KEEP_DAYS.name, v) }

    var pinGrace: Int
        get() = sp.read(PreferenceKeys.PIN_GRACE)
        set(v) = sp.edit { putInt(PreferenceKeys.PIN_GRACE.name, v) }

    val pinSalt: String
        get() = sp.read(PreferenceKeys.PIN_SALT) ?: java.util.UUID.randomUUID().toString().also { sp.edit { putString(PreferenceKeys.PIN_SALT.name, it) } }

    /** Built-in player: passthrough, decoders, display mode, buffer (Settings > Player). */
    var playRules: PlayRules
        get() = decodedOnce(PreferenceKeys.PLAY_RULES.name, sp.read(PreferenceKeys.PLAY_RULES)) { raw -> runCatching { json.decodeFromString<PlayRules>(raw!!) }.getOrDefault(PlayRules()) }
        set(v) = sp.edit { putString(PreferenceKeys.PLAY_RULES.name, json.encodeToString(v)) }

    /** #471: sources to hide (Settings › Choosing a stream › Hide sources). */
    var sourceRules: SourceRules
        get() = decodedOnce(PreferenceKeys.SOURCE_RULES.name, sp.read(PreferenceKeys.SOURCE_RULES)) { raw -> runCatching { json.decodeFromString<SourceRules>(raw!!) }.getOrDefault(SourceRules()) }
        set(v) = sp.edit { putString(PreferenceKeys.SOURCE_RULES.name, json.encodeToString(v)) }
    /** #611: the user's Seekr key, encrypted; null when none. */
    var seekrKey: String?
        get() = runCatching { addonTokens.get("seekr.key") }.getOrNull()?.takeIf { it.isNotBlank() }
        set(v) { saveSeekrKey(v) }
    /** False when encrypted storage could not save (or remove) the key. */
    fun saveSeekrKey(v: String?): Boolean = runCatching {
        if (v.isNullOrBlank()) { addonTokens.remove("seekr.key"); true } else addonTokens.putEncrypted("seekr.key", v.trim())
    }.getOrDefault(false)
    /** #587 */
    var calendarLink: Boolean
        get() = sp.read(PreferenceKeys.CALENDAR_LINK)
        set(v) = sp.edit { putBoolean(PreferenceKeys.CALENDAR_LINK.name, v) }
    /** The link's secret, made the first time it is asked for. */
    val calendarToken: String
        get() = sp.read(PreferenceKeys.CALENDAR_TOKEN)?.takeIf { it.length >= 16 } ?: app.ember.tv.system.CalendarServer.newToken().also { t -> sp.edit { putString(PreferenceKeys.CALENDAR_TOKEN.name, t) } }
    fun newCalendarToken() = sp.edit { putString(PreferenceKeys.CALENDAR_TOKEN.name, app.ember.tv.system.CalendarServer.newToken()) }
    /** #585 */
    var sourcePresets: List<SourcePreset>
        get() = runCatching { json.decodeFromString<List<SourcePreset>>(sp.read(PreferenceKeys.SOURCE_PRESETS) ?: "[]") }.getOrDefault(emptyList())
        set(v) = sp.edit { putString(PreferenceKeys.SOURCE_PRESETS.name, json.encodeToString(v)) }

    var playbackConfig: app.ember.tv.player.PlaybackConfig
        get() = decodedOnce(PreferenceKeys.PLAYBACK_CONFIG.name, sp.read(PreferenceKeys.PLAYBACK_CONFIG)) { raw -> runCatching { json.decodeFromString<app.ember.tv.player.PlaybackConfig>(raw!!) }.getOrDefault(app.ember.tv.player.PlaybackConfig()) }
        set(v) = sp.edit { putString(PreferenceKeys.PLAYBACK_CONFIG.name, json.encodeToString(v)) }

    /** AniList and TVDB metadata (Settings > Metadata). */
    var metaConfig: MetaConfig
        get() = decodedOnce(PreferenceKeys.META_CONFIG.name, sp.read(PreferenceKeys.META_CONFIG)) { raw -> runCatching { json.decodeFromString<MetaConfig>(raw!!) }.getOrDefault(MetaConfig()) }
        set(v) = sp.edit { putString(PreferenceKeys.META_CONFIG.name, json.encodeToString(v)) }

    /** Poster enhancement (Settings > Posters). */
    var posterConfig: PosterConfig
        get() = decodedOnce(PreferenceKeys.POSTER_CONFIG.name, sp.read(PreferenceKeys.POSTER_CONFIG)) { raw -> runCatching { json.decodeFromString<PosterConfig>(raw!!) }.getOrDefault(PosterConfig()) }
        set(v) = sp.edit { putString(PreferenceKeys.POSTER_CONFIG.name, json.encodeToString(v)) }

    /** Features switched off in Settings > Features (see Features). Off features load nothing at start. */
    /**
     * The remote's Settings and Menu buttons: "ember" opens Ember's settings (and the player's info
     * panel), "tv" leaves them to the TV or projector (picture modes, keystone and so on).
     */
    var remoteSounds: Boolean
        get() = sp.read(PreferenceKeys.REMOTE_SOUNDS)
        set(v) = sp.edit { putBoolean(PreferenceKeys.REMOTE_SOUNDS.name, v) }

    var remoteSettingsKey: String
        get() = sp.read(PreferenceKeys.REMOTE_SETTINGS_KEY)!!
        set(v) = sp.edit { putString(PreferenceKeys.REMOTE_SETTINGS_KEY.name, v) }

    /** The tab last used in a collection folder. */
    fun folderSelection(profile: String, collection: String, folder: String): String? = sp.getString(selectionKey(profile, collection, folder), null)
    fun setFolderSelection(profile: String, collection: String, folder: String, source: String) = sp.edit { putString(selectionKey(profile, collection, folder), source) }
    private fun selectionKey(vararg parts: String) = "folderSource:" + AddonAccess.key(parts.joinToString("") { "${it.length}:$it" })

    /** Collections hidden on Home (their ids). */
    var collectionsOff: Set<String>
        get() = sp.read(PreferenceKeys.COLLECTIONS_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.COLLECTIONS_OFF.name, v) }

    /** Collections shown on the Discover page (their ids). */
    var collectionsDiscover: Set<String>
        get() = sp.read(PreferenceKeys.COLLECTIONS_DISCOVER)
        set(v) = sp.edit { putStringSet(PreferenceKeys.COLLECTIONS_DISCOVER.name, v) }

    /** Folders switched off ("collection id/folder id"). */
    var collectionFoldersOff: Set<String>
        get() = sp.read(PreferenceKeys.COLLECTION_FOLDERS_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.COLLECTION_FOLDERS_OFF.name, v) }

    var featuresOff: Set<String>
        get() = sp.read(PreferenceKeys.FEATURES_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.FEATURES_OFF.name, v) }

    /** Live TV page layout: Glass Guide (grid) or On Now Canvas (canvas). */
    var iptvView: String
        get() = app.ember.tv.iptv.LiveViews.normalize(sp.read(PreferenceKeys.IPTV_VIEW))
        set(v) = sp.edit { putString(PreferenceKeys.IPTV_VIEW.name, app.ember.tv.iptv.LiveViews.normalize(v)) }

    /** Names the user gave addons, by manifest link. */
    var addonNames: Map<String, String>
        get() = decodedOnce(PreferenceKeys.ADDON_NAMES.name, sp.read(PreferenceKeys.ADDON_NAMES)) { raw -> runCatching { json.decodeFromString<Map<String, String>>(raw!!) }.getOrDefault(emptyMap()) }
        set(v) = sp.edit { putString(PreferenceKeys.ADDON_NAMES.name, json.encodeToString(v)) }

    /** Test addons already added once, so removing one in Settings is not undone on the next start. */
    var seededTestAddons: Set<String>
        get() = sp.read(PreferenceKeys.SEEDED_TEST_ADDONS)
        set(v) = sp.edit { putStringSet(PreferenceKeys.SEEDED_TEST_ADDONS.name, v) }

    // ---- streaming services (Watchmode) ----
    /** Two-letter region for "Where to watch"; defaults to the TV's country. */
    var watchRegion: String
        get() = sp.read(PreferenceKeys.WATCH_REGION) ?: "US"
        set(v) = sp.edit { putString(PreferenceKeys.WATCH_REGION.name, v.uppercase()) }

    /** Where-to-watch source: "off" (hidden everywhere), "watchmode" or "tmdb" (JustWatch data). */
    var watchProvider: String
        get() = sp.read(PreferenceKeys.WATCH_PROVIDER)!!
        set(v) = sp.edit { putString(PreferenceKeys.WATCH_PROVIDER.name, v) }

    /** Provider and region the saved service list belongs to, e.g. "tmdb:US". */
    var servicesSource: String
        get() = sp.read(PreferenceKeys.SERVICES_SOURCE)!!
        set(v) = sp.edit { putString(PreferenceKeys.SERVICES_SOURCE.name, v) }

    /** Services switched on by hand (installed apps are on unless switched off). */
    var servicesOn: Set<String>
        get() = sp.read(PreferenceKeys.SERVICES_ON)
        set(v) = sp.edit { putStringSet(PreferenceKeys.SERVICES_ON.name, v) }

    var servicesOff: Set<String>
        get() = sp.read(PreferenceKeys.SERVICES_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.SERVICES_OFF.name, v) }

    /** Watchmode's service list, saved so it is fetched at most once a week. */
    var servicesJson: String?
        get() = sp.read(PreferenceKeys.SERVICES_JSON)
        set(v) = sp.edit { putString(PreferenceKeys.SERVICES_JSON.name, v) }

    var servicesFetchedAt: Long
        get() = sp.read(PreferenceKeys.SERVICES_FETCHED_AT)
        set(v) = sp.edit { putLong(PreferenceKeys.SERVICES_FETCHED_AT.name, v) }

    /** Tracker ids the user switched off for Home. */
    var trackersOff: Set<String>
        get() = sp.read(PreferenceKeys.TRACKERS_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.TRACKERS_OFF.name, v) }

    /** Keep connected trackers in sync with each other (#90). */
    var trackerSync: Boolean
        get() = sp.read(PreferenceKeys.TRACKER_SYNC)
        set(v) = sp.edit { putBoolean(PreferenceKeys.TRACKER_SYNC.name, v) }

    /** Tracker ids that are not told what you watch (#80). */
    var trackersQuiet: Set<String>
        get() = sp.read(PreferenceKeys.TRACKERS_QUIET)
        set(v) = sp.edit { putStringSet(PreferenceKeys.TRACKERS_QUIET.name, v) }

    /** "builtin", "ask", or the package name of an installed player. */
    var player: String
        get() = sp.read(PreferenceKeys.PLAYER)!!
        set(v) = sp.edit { putString(PreferenceKeys.PLAYER.name, v) }

    /** Turn on a subtitle in the TV's language when a title starts. */
    var subtitlesOn: Boolean
        get() = sp.read(PreferenceKeys.SUBTITLES_ON)
        set(v) = sp.edit { putBoolean(PreferenceKeys.SUBTITLES_ON.name, v) }

    /** Title screens: server files and addon sources in one list (true) or in two groups. */
    var sourcesCombined: Boolean
        get() = sp.read(PreferenceKeys.SOURCES_COMBINED)
        set(v) = sp.edit { putBoolean(PreferenceKeys.SOURCES_COMBINED.name, v) }

    /** #387: Settings › Playback shows every option, not just the everyday ones. */
    var playerSettingsAdvanced: Boolean
        get() = sp.read(PreferenceKeys.PLAYER_SETTINGS_ADVANCED)
        set(v) = sp.edit { putBoolean(PreferenceKeys.PLAYER_SETTINGS_ADVANCED.name, v) }

    // ---- Stremio stream result format ----
    /** Show addon sources with the name and description templates instead of the built-in layout. */
    /** Source badges: "legacy" = Basic (default), "modern" = bundled Detailed images, or "custom" (data/Badges.kt). */
    var badgeMode: String
        get() = sp.read(PreferenceKeys.BADGE_MODE)!!
        set(v) = sp.edit { putString(PreferenceKeys.BADGE_MODE.name, v) }

    var detailedBadgeCategoriesOff: Set<String>
        get() = sp.read(PreferenceKeys.DETAILED_BADGE_CATEGORIES_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.DETAILED_BADGE_CATEGORIES_OFF.name, v.toSet()) }

    var detailedBadgeOrder: List<String>
        get() = sp.read(PreferenceKeys.DETAILED_BADGE_ORDER)?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        set(v) = sp.edit { if (v.isEmpty()) remove(PreferenceKeys.DETAILED_BADGE_ORDER.name) else putString(PreferenceKeys.DETAILED_BADGE_ORDER.name, v.joinToString(",")) }

    var badgesOff: Set<String>
        get() = sp.read(PreferenceKeys.BADGES_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.BADGES_OFF.name, v.toSet()) }

    var streamFormatOn: Boolean
        get() = sp.read(PreferenceKeys.STREAM_FORMAT_ON)
        set(v) = sp.edit { putBoolean(PreferenceKeys.STREAM_FORMAT_ON.name, v) }

    /** Saved templates; null means the built-in default. */
    var streamNameTemplate: String?
        get() = sp.read(PreferenceKeys.STREAM_NAME_TEMPLATE)
        set(v) = sp.edit { if (v == null) remove(PreferenceKeys.STREAM_NAME_TEMPLATE.name) else putString(PreferenceKeys.STREAM_NAME_TEMPLATE.name, v) }

    var streamDescTemplate: String?
        get() = sp.read(PreferenceKeys.STREAM_DESC_TEMPLATE)
        set(v) = sp.edit { if (v == null) remove(PreferenceKeys.STREAM_DESC_TEMPLATE.name) else putString(PreferenceKeys.STREAM_DESC_TEMPLATE.name, v) }

    var sparkSearch: Boolean
        get() = runCatching { sp.read(PreferenceKeys.SPARK_SEARCH) }.getOrDefault(true)
        set(v) = sp.edit { putBoolean(PreferenceKeys.SPARK_SEARCH.name, v) }
    var sparkSearchAuto: Boolean
        get() = runCatching { sp.read(PreferenceKeys.SPARK_SEARCH_AUTO) }.getOrDefault(false)
        set(v) = sp.edit { putBoolean(PreferenceKeys.SPARK_SEARCH_AUTO.name, v) }
    var sparkKeepEverything: Boolean
        get() = runCatching { sp.read(PreferenceKeys.SPARK_KEEP_EVERYTHING) }.getOrDefault(false)
        set(v) = sp.edit { putBoolean(PreferenceKeys.SPARK_KEEP_EVERYTHING.name, v) }
    var sparkAutoRefresh: String
        get() = runCatching { sp.read(PreferenceKeys.SPARK_AUTO_REFRESH) }.getOrDefault("off").takeIf { it in setOf("off", "daily", "weekly") } ?: "off"
        set(v) = sp.edit { putString(PreferenceKeys.SPARK_AUTO_REFRESH.name, v) }
    var deviceTuned: Boolean
        get() = runCatching { sp.read(PreferenceKeys.DEVICE_TUNED) }.getOrDefault(false)
        set(v) = sp.edit { putBoolean(PreferenceKeys.DEVICE_TUNED.name, v) }
    var lengthCheck: Boolean
        get() = runCatching { sp.read(PreferenceKeys.LENGTH_CHECK) }.getOrDefault(true)
        set(v) = sp.edit { putBoolean(PreferenceKeys.LENGTH_CHECK.name, v) }
    var skipDeadLinks: Boolean
        get() = runCatching { sp.read(PreferenceKeys.SKIP_DEAD_LINKS) }.getOrDefault(true)
        set(v) = sp.edit { putBoolean(PreferenceKeys.SKIP_DEAD_LINKS.name, v) }
    /** #473: close apps waiting in the background when a video starts (needs System access). */
    var freeMemoryOnPlay: Boolean
        get() = runCatching { sp.read(PreferenceKeys.FREE_MEMORY_ON_PLAY) }.getOrDefault(false)
        set(v) = sp.edit { putBoolean(PreferenceKeys.FREE_MEMORY_ON_PLAY.name, v) }
    var earlySources: Boolean
        get() = runCatching { sp.read(PreferenceKeys.EARLY_SOURCES) }.getOrDefault(true)
        set(v) = sp.edit { putBoolean(PreferenceKeys.EARLY_SOURCES.name, v) }

    /** Play the next episode when one ends. */
    var autoplay: Boolean
        get() = sp.read(PreferenceKeys.AUTOPLAY)
        set(v) = sp.edit { putBoolean(PreferenceKeys.AUTOPLAY.name, v) }

    /** Seconds the "Up next" countdown waits before playing. */
    var countdown: Int
        get() = sp.read(PreferenceKeys.COUNTDOWN)
        set(v) = sp.edit { putInt(PreferenceKeys.COUNTDOWN.name, v) }
    /** #583 */
    var upNextLead: Int
        get() = sp.read(PreferenceKeys.UP_NEXT_LEAD)
        set(v) = sp.edit { putInt(PreferenceKeys.UP_NEXT_LEAD.name, v) }
    var upNextManual: Boolean
        get() = sp.read(PreferenceKeys.UP_NEXT_MANUAL)
        set(v) = sp.edit { putBoolean(PreferenceKeys.UP_NEXT_MANUAL.name, v) }

    /** Home rows (SmartRows ids) the user switched off. */
    var smartRowsOff: Set<String>
        get() = sp.read(PreferenceKeys.SMART_ROWS_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.SMART_ROWS_OFF.name, v) }

    /** Saved weather place as "name|lat|lon", or null when weather is off. */
    var weatherProvider:String
        get()=sp.read(PreferenceKeys.WEATHER_PROVIDER) ?: "openmeteo"
        set(value)=sp.edit {putString(PreferenceKeys.WEATHER_PROVIDER.name,value)}
    var weatherFallback:Boolean
        get()=sp.read(PreferenceKeys.WEATHER_FALLBACK)
        set(value)=sp.edit {putBoolean(PreferenceKeys.WEATHER_FALLBACK.name,value)}
    var weatherCache:String?
        get()=sp.read(PreferenceKeys.WEATHER_CACHE)
        set(value)=sp.edit {putString(PreferenceKeys.WEATHER_CACHE.name,value)}

    var weatherPlace: String?
        get() = sp.read(PreferenceKeys.WEATHER_PLACE)
        set(v) = sp.edit { putString(PreferenceKeys.WEATHER_PLACE.name, v) }

    var fahrenheit: Boolean
        get() = sp.read(PreferenceKeys.FAHRENHEIT)
        set(v) = sp.edit { putBoolean(PreferenceKeys.FAHRENHEIT.name, v) }

    /**
     * Top menu: tab ids in order, each with whether it is shown. Tabs added in later versions
     * are appended with their default, and locked tabs are always shown.
     */
    val hasSavedNav: Boolean get() = sp.contains(PreferenceKeys.NAV.name)

    var nav: List<Pair<String, Boolean>>
        get() {
            // New tabs adopt defaults below; an older saved/custom menu must survive migration.
            if (!sp.read(PreferenceKeys.NAV_DEFAULTS2)) sp.edit { putBoolean(PreferenceKeys.NAV_DEFAULTS2.name, true) }
            val saved = sp.read(PreferenceKeys.NAV)?.split(',')?.mapNotNull { entry ->
                val p = entry.split(':')
                if (p.size == 2 && NavTabs.known(p[0])) p[0] to (p[1] == "1" || NavTabs.locked(p[0])) else null
            }?.distinctBy { it.first } ?: emptyList()
            val missing = NavTabs.ALL.filter { t -> saved.none { it.first == t.id } }.map { it.id to it.shownByDefault }
            // Tabs added in an update go just before Settings, which stays last.
            val at = saved.indexOfFirst { it.first == NavTabs.SETTINGS }.takeIf { it >= 0 } ?: saved.size
            return saved.take(at) + missing + saved.drop(at)
        }
        set(v) = sp.edit { putString(PreferenceKeys.NAV.name, v.joinToString(",") { "${it.first}:${if (it.second) 1 else 0}" }); putBoolean(PreferenceKeys.NAV_DEFAULTS2.name,true) }

    /** Home sections in order, with on/off ("hero:1,apps:1,continue:0,..."). Empty: the default (banner and apps). */
    var homeLayout: List<Pair<String, Boolean>>
        get() = sp.read(PreferenceKeys.HOME_LAYOUT)!!.split(',').mapNotNull { e ->
            val i = e.lastIndexOf(':')
            if (i <= 0) null else e.substring(0, i) to (e.substring(i + 1) == "1")
        }
        set(v) = sp.edit { putString(PreferenceKeys.HOME_LAYOUT.name, v.joinToString(",") { "${it.first}:${if (it.second) 1 else 0}" }) }

    /** #933: the Genres widget's tile look. */
    var genreTiles: String
        get() = GenreShelf.look(sp.read(PreferenceKeys.GENRE_TILES))
        set(v) = sp.edit { putString(PreferenceKeys.GENRE_TILES.name, GenreShelf.look(v)) }

    /** #195: built-in rows with a card shape of their own, by section id. Catalog section ids hold ':' so the shape is the last part. */
    var homeRowShapes: Map<String, String>
        get() = sp.read(PreferenceKeys.HOME_ROW_SHAPES)!!.split('\n').mapNotNull { e ->
            val i = e.lastIndexOf(':')
            if (i <= 0) null else e.substring(0, i) to e.substring(i + 1)
        }.toMap()
        set(v) = sp.edit { putString(PreferenceKeys.HOME_ROW_SHAPES.name, v.entries.joinToString("\n") { "${it.key}:${it.value}" }) }

    /** How In progress, Recently watched and the watchlist show on For You: "row" or "button", by section id. */
    var homeListStyle: Map<String, String>
        get() = sp.read(PreferenceKeys.HOME_LIST_STYLE)!!.split(',').mapNotNull { e ->
            val i = e.indexOf(':')
            if (i <= 0) null else e.substring(0, i) to e.substring(i + 1)
        }.toMap()
        set(v) = sp.edit { putString(PreferenceKeys.HOME_LIST_STYLE.name, v.entries.joinToString(",") { "${it.key}:${it.value}" }) }

    var personalListSourcesOff: Set<String>
        get() = sp.read(PreferenceKeys.PERSONAL_LIST_SOURCES_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.PERSONAL_LIST_SOURCES_OFF.name, v) }

    /** One-time switch-on of the addon catalogs section (see HomeSectionsState). */
    /** One-time switch-on of In progress and the watchlist on For You, when they moved there from Library. */
    var listsOnHomeSet: Boolean
        get() = sp.read(PreferenceKeys.LISTS_ON_HOME_SET)
        set(v) = sp.edit { putBoolean(PreferenceKeys.LISTS_ON_HOME_SET.name, v) }

    var catalogsOnHomeFixed: Boolean
        get() = sp.read(PreferenceKeys.CATALOGS_ON_HOME_FIXED)
        set(v) = sp.edit { putBoolean(PreferenceKeys.CATALOGS_ON_HOME_FIXED.name, v) }

    /** Rows of apps on Home: 1 or 2. */
    var homeAppRows: Int
        get() = sp.read(PreferenceKeys.HOME_APP_ROWS)
        set(v) = sp.edit { putInt(PreferenceKeys.HOME_APP_ROWS.name, v) }

    /** Apps hidden from the Apps page (they can be shown again there). */
    var appsPageOff: Set<String>
        get() = sp.read(PreferenceKeys.APPS_PAGE_OFF)
        set(v) = sp.edit { putStringSet(PreferenceKeys.APPS_PAGE_OFF.name, v) }

    var heroOn: Boolean
        get() = sp.read(PreferenceKeys.HERO_ON)
        set(v) = sp.edit { putBoolean(PreferenceKeys.HERO_ON.name, v) }

    /** Modern looks: "night" (default), "day", or "auto" (day from 7 am to 7 pm). */
    var theme: String
        get() = sp.read(PreferenceKeys.THEME) ?: "night"
        set(v) = sp.edit { putString(PreferenceKeys.THEME.name, v) }

    /** True black at night for OLED screens. */
    var oled: Boolean
        get() = sp.read(PreferenceKeys.OLED)
        set(v) = sp.edit { putBoolean(PreferenceKeys.OLED.name, v) }

    /** Stronger colours: focus and primary buttons in the theme's full accent. */
    var strongColours: Boolean
        get() = sp.read(PreferenceKeys.STRONG_COLOURS)
        set(v) = sp.edit { putBoolean(PreferenceKeys.STRONG_COLOURS.name, v) }

    /** Space kept clear at the screen edges, in percent ("0", "2.5" or "5"), for projectors and TVs that crop the picture. */
    var screenMargin: String
        get() {
            val stored=sp.read(PreferenceKeys.SCREEN_MARGIN)
            return ScreenMargins.normalize(stored).also {safe->
                if(stored!=safe)sp.edit { putString(PreferenceKeys.SCREEN_MARGIN.name,safe) }
            }
        }
        set(v) = sp.edit { putString(PreferenceKeys.SCREEN_MARGIN.name, ScreenMargins.normalize(v)) }

    /** Size of everything on screen: "xsmall", "small", "default", "large" or "xlarge" (ui/UiSizes.kt). */
    var uiSize: String
        get() = sp.read(PreferenceKeys.UI_SCALE) ?: app.ember.tv.ui.UiSizes.fromLegacy(sp.read(PreferenceKeys.UI_SIZE))
        set(v) = sp.edit { putString(PreferenceKeys.UI_SCALE.name, v) }

    /** Text size on top of that: "xsmall" to "xlarge", as above. */
    var readablePanelText: Boolean
        get() = sp.read(PreferenceKeys.READABLE_PANEL_TEXT)
        set(value) = sp.edit { putBoolean(PreferenceKeys.READABLE_PANEL_TEXT.name, value) }

    var textSize: String
        get() = sp.read(PreferenceKeys.TEXT_SIZE) ?: "default"
        set(v) = sp.edit { putString(PreferenceKeys.TEXT_SIZE.name, v) }

    /** Updates from public main: "releases" (tagged versions, default) or "builds" (published main builds). */
    var updateChannel: String
        get() = (sp.read(PreferenceKeys.UPDATE_CHANNEL) ?: "releases").let { if (it == "beta") "builds" else it }
        set(v) = sp.edit { putString(PreferenceKeys.UPDATE_CHANNEL.name, v) }

    /** Beta updates on: check the beta branch's "beta build" instead of the stable channel above.
     * A saved "beta" channel (the earlier three-way choice) counts as on. */
    var updateBeta: Boolean
        get() = sp.read(PreferenceKeys.UPDATE_BETA, sp.read(PreferenceKeys.UPDATE_CHANNEL, null) == "beta")
        set(v) = sp.edit { putBoolean(PreferenceKeys.UPDATE_BETA.name, v) }

    /** The beta source survives channel changes, restarts and configuration backups. */
    var updateBetaSource: String
        get() = if (sp.read(PreferenceKeys.UPDATE_BETA_SOURCE) == "actions") "actions" else "releases"
        set(v) = sp.edit { putString(PreferenceKeys.UPDATE_BETA_SOURCE.name, if (v == "actions") "actions" else "releases") }

    /** Look for an update once a day when Ember starts. */
    var updateAutoCheck: Boolean
        get() = sp.read(PreferenceKeys.UPDATE_AUTO_CHECK)
        set(v) = sp.edit { putBoolean(PreferenceKeys.UPDATE_AUTO_CHECK.name, v) }

    var updateCheckedAt: Long
        get() = sp.read(PreferenceKeys.UPDATE_CHECKED_AT)
        set(v) = sp.edit { putLong(PreferenceKeys.UPDATE_CHECKED_AT.name, v) }

    /** Modern look: menu along the "top" (default) or down the "side". */
    var menuPosition: String
        get() = sp.read(PreferenceKeys.MENU_POSITION) ?: "top"
        set(v) = sp.edit { putString(PreferenceKeys.MENU_POSITION.name, v) }

    /** Modern look: Your apps as "banner" (wide TV banners) or "circle" (default). */
    var appIcons: String
        get() = sp.read(PreferenceKeys.APP_ICONS) ?: "circle"
        set(v) = sp.edit { putString(PreferenceKeys.APP_ICONS.name, v) }

    var personalHomesJson: String
        get() = sp.read(PreferenceKeys.PERSONAL_HOMES) ?: "{}"
        set(value) = sp.edit { putString(PreferenceKeys.PERSONAL_HOMES.name, value) }
    var launcherExtrasJson: String
        get() = sp.read(PreferenceKeys.LAUNCHER_EXTRAS) ?: "{}"
        set(value) = sp.edit { putString(PreferenceKeys.LAUNCHER_EXTRAS.name, value) }

    var lightHome: LightHomeOptions
        get() = decodedOnce(PreferenceKeys.LIGHT_HOME.name, sp.read(PreferenceKeys.LIGHT_HOME)) { raw -> runCatching { json.decodeFromString<LightHomeOptions>(raw ?: "{}").normalized() }.getOrDefault(LightHomeOptions()) }
        set(value) = sp.edit { putString(PreferenceKeys.LIGHT_HOME.name, json.encodeToString(value.normalized())) }

    /** Light look's five backgrounds; older art/ember/black preferences retain their meaning. */
    var lightWallpaper: String
        get() = sp.read(PreferenceKeys.LIGHT_WALLPAPER) ?: "art"
        set(v) = sp.edit { putString(PreferenceKeys.LIGHT_WALLPAPER.name, v) }

    /** One-time migration of the old full-interface colour choice, including restored backups. */
    private fun migrateEmberXInterface() {
        if (!sp.read(PreferenceKeys.EMBER_X_INTERFACE_MIGRATED)) sp.edit {
            if (sp.read(PreferenceKeys.ACCENT3) == ColorThemes.CINEMA_RED) putString(PreferenceKeys.UI_STYLE.name, InterfaceStyles.EMBER_X)
            putBoolean(PreferenceKeys.EMBER_X_INTERFACE_MIGRATED.name, true)
        }
    }

    /** Interface selection is independent of colour, menu and playback preferences. */
    var uiStyle: String
        get() {
            migrateEmberXInterface()
            val stored = sp.read(PreferenceKeys.UI_STYLE)
            if(stored==InterfaceStyles.EMBER_X) {
                if(sp.read(PreferenceKeys.MEDIA_PAGE_LAYOUT)==null)mediaPageLayout=MediaPageLayouts.EMBER_X
                val player=playbackConfig
                if(player.playerInterface==null)playbackConfig=player.copy(playerInterface=app.ember.tv.player.PlayerInterfaces.EMBER_X)
            }
            return InterfaceStyles.home(stored).also { normalized ->
                if (stored != normalized) sp.edit { putString(PreferenceKeys.UI_STYLE.name, normalized) }
            }
        }
        set(v) = sp.edit {
            putString(PreferenceKeys.UI_STYLE.name, InterfaceStyles.home(v))
            putBoolean(PreferenceKeys.EMBER_X_INTERFACE_MIGRATED.name, true)
        }

    var navbarStyle: String
        get() = NavbarStyles.normalize(sp.read(PreferenceKeys.NAVBAR_STYLE))
        set(v) = sp.edit { putString(PreferenceKeys.NAVBAR_STYLE.name, NavbarStyles.normalize(v)) }

    /** Freeze the previous effective layout once, so later Home changes cannot change media pages. */
    var mediaPageLayout: String
        get() {
            val stored = sp.read(PreferenceKeys.MEDIA_PAGE_LAYOUT)
            val layout = if (stored == null) MediaPageLayouts.initial(uiStyle) else MediaPageLayouts.normalize(stored)
            if (stored != layout) sp.edit { putString(PreferenceKeys.MEDIA_PAGE_LAYOUT.name, layout) }
            return layout
        }
        set(v) = sp.edit { putString(PreferenceKeys.MEDIA_PAGE_LAYOUT.name, MediaPageLayouts.normalize(v)) }

    /** Modern look: "wide" 16:9 artwork cards (default) or "poster" cards on Home rows. */
    var homeHiddenTitles: Set<String>
        get() = sp.read(PreferenceKeys.HOME_HIDDEN_TITLES)
        set(v) = sp.edit { putStringSet(PreferenceKeys.HOME_HIDDEN_TITLES.name, v) }

    var contentDensity: String
        get() = sp.read(PreferenceKeys.CONTENT_DENSITY) ?: "standard"
        set(v) = sp.edit { putString(PreferenceKeys.CONTENT_DENSITY.name, v) }
    var devicePerformance:String
        get()=DevicePerformance.normalize(sp.read(PreferenceKeys.DEVICE_PERFORMANCE))
        set(v)=sp.edit { putString(PreferenceKeys.DEVICE_PERFORMANCE.name,DevicePerformance.normalize(v)) }
    var customPerformance:CustomPerformance
        get()=decodedOnce(PreferenceKeys.CUSTOM_PERFORMANCE.name, sp.read(PreferenceKeys.CUSTOM_PERFORMANCE)) { raw -> runCatching {json.decodeFromString<CustomPerformance>(raw!!).normalized()}.getOrDefault(CustomPerformance()) }
        set(value)=sp.edit {putString(PreferenceKeys.CUSTOM_PERFORMANCE.name,json.encodeToString(value.normalized()))}
    var setupChecklistHidden: Boolean
        get()=sp.read(PreferenceKeys.SETUP_CHECKLIST_HIDDEN)
        set(value)=sp.edit { putBoolean(PreferenceKeys.SETUP_CHECKLIST_HIDDEN.name,value) }
    var navigationGlassMethod: String
        get()=GlassStyle.normalize(sp.read(PreferenceKeys.NAVIGATION_GLASS_METHOD))
        set(value)=sp.edit { putString(PreferenceKeys.NAVIGATION_GLASS_METHOD.name,GlassStyle.normalize(value)) }
    var navigationGlass: Boolean
        get() = sp.read(PreferenceKeys.NAVIGATION_GLASS)
        set(v) = sp.edit { putBoolean(PreferenceKeys.NAVIGATION_GLASS.name, v) }
    var artworkQuality: String
        get() = sp.read(PreferenceKeys.ARTWORK_QUALITY) ?: "balanced"
        set(v) = sp.edit { putString(PreferenceKeys.ARTWORK_QUALITY.name, v) }

    var modernCards: String
        get() = sp.read(PreferenceKeys.MODERN_CARDS) ?: "wide"
        set(v) = sp.edit { putString(PreferenceKeys.MODERN_CARDS.name, v) }

    var accent: Int
        // Themes are Ember, Charcoal, Blue, Green, Rose, Android TV, Red (renamed in #148). Older choices map to the
        // nearest: Sky -> Blue, Mint -> Green, Rose -> Rose, Amber -> Ember.
        get() {
            migrateEmberXInterface()
            return when {
            sp.contains(PreferenceKeys.ACCENT3.name) -> sp.read(PreferenceKeys.ACCENT3)
            sp.contains(PreferenceKeys.ACCENT2.name) -> when (sp.read(PreferenceKeys.ACCENT2)) { 1 -> 1; 3 -> 3; 4 -> 2; 5 -> 4; else -> 0 }
            else -> when (sp.read(PreferenceKeys.ACCENT)) { 1 -> 3; 2 -> 2; 3 -> 4; else -> 0 }
        }
        }
        set(v) = sp.edit { putInt(PreferenceKeys.ACCENT3.name, ColorThemes.normalize(v)); putBoolean(PreferenceKeys.EMBER_X_INTERFACE_MIGRATED.name, true) }

    /** The household's watchlist, or the profile's own when the profile keeps its own activity. */
    var watchlist: List<Meta>
        get() = watchlistKey().let { key -> decodedOnce(key, sp.getString(key, null)) { raw -> raw?.let { text -> runCatching { json.decodeFromString<List<Meta>>(text) }.getOrElse {
            // Unreadable: kept aside before the next change replaces it.
            sp.edit { putString("$key.bad", text) }
            emptyList()
        } } ?: emptyList() } }
        set(v) = sp.edit { putString(watchlistKey(), json.encodeToString(v)) }
    private fun watchlistKey(): String {
        val scope = profiles.firstOrNull { it.id == currentProfile }?.let(LocalActivity::scope) ?: LocalActivity.SHARED
        return if (scope == LocalActivity.SHARED) PreferenceKeys.WL.name else LocalActivity.prefix(scope) + PreferenceKeys.WL.name
    }

    companion object {
        /**
         * Each JSON preference decoded once per stored text (#47): getters were decoding on every
         * read. Keyed by the raw string, so a write, restore or another writer is seen at once.
         * The decoded values are read-only data; callers copy before changing them.
         */
        private val decoded = java.util.concurrent.ConcurrentHashMap<String, Pair<String?, Any?>>()
        /** One decoder for every Prefs instance; building a Json per instance repeats its setup. */
        private val sharedJson = Json { ignoreUnknownKeys = true }
        @Suppress("UNCHECKED_CAST")
        private fun <T> decodedOnce(slot: String, raw: String?, decode: (String?) -> T): T {
            decoded[slot]?.let { (text, value) -> if (text == raw) return value as T }
            return decode(raw).also { decoded[slot] = raw to it }
        }

        // Public Cinemeta addon, the catalog source Stremio ships with.
        const val DEFAULT_ADDON = "https://v3-cinemeta.strem.io/manifest.json"
        const val PLAYER_BUILTIN = "builtin"
        const val PLAYER_ASK = "ask"
    }
}

/** Whole features that can be switched off so Ember starts faster (Settings > Features). */
object Features {
    const val LIVE = "live"
    const val SERVERS = "servers"
    const val TRACKERS = "trackers"
    const val SMART_ROWS = "smartRows"
    const val CAST = "cast"
    /** #409: the TV's Private DNS set to the NextDNS profile in API keys. */
    const val AD_BLOCK = "adBlock"
    /** #419: Collection and More like this on title pages (TMDB). */
    const val RELATED = "related"
    /** #424: IMDb's parents guide on title pages (imdbapi.dev). */
    const val PARENTS_GUIDE = "parentsGuide"
}

/** A value saved encrypted that cannot be opened now (Keystore reset or unavailable), as opposed to one never saved. */
internal fun sealedButUnreadable(context: Context, key: String, value: String?): Boolean = value == null &&
    context.applicationContext.getSharedPreferences(app.ember.tv.tracker.SecretVault.FILE, Context.MODE_PRIVATE).contains(key)
