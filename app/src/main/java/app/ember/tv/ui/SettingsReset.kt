package app.ember.tv.ui

import androidx.compose.ui.res.stringResource
import app.ember.tv.R
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import app.ember.tv.data.PreferenceKey
import app.ember.tv.home.LauncherExtras
import app.ember.tv.data.PreferenceKeys as K
import app.ember.tv.player.PlaybackConfig
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** #273: put one settings page back to its defaults. Accounts, addons, lists and keys are never touched. */
internal object SettingsReset {
    fun keys(tab: SettingsTab): List<PreferenceKey<*>> = when (tab) {
        SettingsTab.APPEARANCE -> listOf(K.ACCENT, K.ACCENT2, K.ACCENT3, K.THEME, K.OLED, K.STRONG_COLOURS,
            K.NAVBAR_STYLE, K.MODERN_CARDS, K.MENU_POSITION, K.HERO_ARTWORK_MODE)
        SettingsTab.SIZE -> listOf(K.UI_SIZE, K.UI_SCALE, K.TEXT_SIZE, K.READABLE_PANEL_TEXT, K.SCREEN_MARGIN, K.CONTENT_DENSITY)
        SettingsTab.PERFORMANCE -> listOf(K.GLINT, K.DEVICE_PERFORMANCE, K.CUSTOM_PERFORMANCE, K.ARTWORK_QUALITY, K.NAVIGATION_GLASS,
            K.NAVIGATION_GLASS_METHOD, K.CARD_FOCUS_STYLE, K.MEDIA_FOCUS_BACKGROUND, K.COLLECTION_FOCUS_BACKGROUND, K.APP_FOCUS_COLORS, K.ACCENT_FROM_ARTWORK, K.HOME_DETAILS_PANEL, K.APP_FOCUS_GLOW)
        SettingsTab.LIGHT_HOME -> listOf(K.LIGHT_HOME, K.LIGHT_WALLPAPER)
        SettingsTab.DEFAULT_HOME -> listOf(K.HOME_AT_BOOT, K.HOME_OVERRIDE, K.HOME_OVERRIDE_MODE)
        // #320: launcher extras also hold app PIN locks and chosen media, so their pages reset only their own fields.
        SettingsTab.HOME_EXTRAS -> listOf(K.FAHRENHEIT, K.WEATHER_PROVIDER, K.WEATHER_FALLBACK, K.WEATHER_PLACE)
        SettingsTab.PLAYER -> listOf(K.PLAYER, K.AUTOPLAY, K.COUNTDOWN, K.UP_NEXT_LEAD, K.UP_NEXT_MANUAL)
        SettingsTab.SUBTITLES -> listOf(K.SUBTITLE_CONFIG, K.SUBTITLES_ON)
        SettingsTab.PLAY_BUTTON -> listOf(K.PLAY_RULES)
        SettingsTab.HIDE_SOURCES -> listOf(K.SOURCE_RULES)
        SettingsTab.STREMIO -> listOf(K.BADGE_MODE, K.STREAM_FORMAT_ON, K.STREAM_NAME_TEMPLATE, K.STREAM_DESC_TEMPLATE,
            K.DETAILED_BADGE_CATEGORIES_OFF, K.DETAILED_BADGE_ORDER, K.BADGES_OFF)
        SettingsTab.WATCH_STATUS -> listOf(K.SHOW_WATCHED_BADGES, K.BLUR_UNWATCHED_EPISODES, K.HIDE_FINISHED, K.WATCHED_ON_HOME)
        SettingsTab.STREAMING -> listOf(K.WATCH_PROVIDER, K.WATCH_REGION, K.SERVICES_ON, K.SERVICES_OFF, K.SERVICES_SOURCE)
        // #463: Posters & cards holds the details layout and tile labels; Metadata its own page.
        SettingsTab.POSTERS -> listOf(K.POSTER_CONFIG, K.RATINGS_ON, K.RATINGS_OFF, K.RATINGS_ORDER, K.ROW_ADDON_LABELS, K.TILE_LABELS_OFF, K.MEDIA_PAGE_LAYOUT,
            K.POSTER_EXPAND, K.POSTER_EXPAND_SECONDS, K.CARD_TRAILERS, K.CARD_TRAILER_SOUND)
        SettingsTab.METADATA -> listOf(K.META_CONFIG)
        SettingsTab.DISCOVER -> listOf(K.DISCOVER_SECTIONS, K.AI_DISCOVERY_ENABLED)
        SettingsTab.REMOTE -> listOf(K.REMOTE_SETTINGS_KEY, K.REMOTE_SOUNDS, K.MIC_BUTTON, K.MIC_OVER_APPS, K.FAST_SIDEWAYS)
        SettingsTab.UPDATES -> listOf(K.UPDATE_AUTO_CHECK, K.UPDATE_BETA, K.UPDATE_BETA_SOURCE, K.UPDATE_CHANNEL)
        SettingsTab.DEBUG -> listOf(K.CACHE_CONFIG)
        else -> emptyList()
    }

    /** Player options share one stored config; each page resets only its own fields. */
    fun playback(tab: SettingsTab, c: PlaybackConfig): PlaybackConfig? {
        val d = PlaybackConfig()
        return when (tab) {
            SettingsTab.PLAYER -> c.copy(playerLook = d.playerLook, playerInterface = d.playerInterface, resume = d.resume,
                confirmExit = d.confirmExit, pip = d.pip, quickReturn = d.quickReturn, returnKey = d.returnKey, skipIntro = d.skipIntro,
                introDb = d.introDb, theIntroDb = d.theIntroDb, rememberTracks = d.rememberTracks, trailersInApp = d.trailersInApp, infoOnStart = d.infoOnStart,
                seekMode = d.seekMode, seekStepSec = d.seekStepSec, seekLongStepSec = d.seekLongStepSec)
            SettingsTab.AUDIO_VIDEO -> c.copy(passthrough = d.passthrough, passthroughMode = d.passthroughMode, formats = d.formats, keepSurround = d.keepSurround,
                audioDelayMs = d.audioDelayMs, engine = d.engine, deinterlacing = d.deinterlacing, ffmpeg = d.ffmpeg,
                ffmpegVideo = d.ffmpegVideo, tunneling = d.tunneling, dolbyVision = d.dolbyVision, frameRate = d.frameRate,
                matchResolution = d.matchResolution, buffer = d.buffer, bluetoothDelayMs = d.bluetoothDelayMs,
                decoderRules = d.decoderRules, rememberDecoderChoices = d.rememberDecoderChoices, audioEffects = d.audioEffects,
                stream = d.stream, compatibilityDecoder = d.compatibilityDecoder, compatibilityRenderer = d.compatibilityRenderer, hi10pFallback = d.hi10pFallback)
            SettingsTab.SUBTITLES -> c.copy(audioPick = d.audioPick, audioLanguages = d.audioLanguages)
            else -> null
        }
    }

    /** Startup and Extras share one stored record with app locks and slideshow media, which are never reset. */
    fun extras(tab: SettingsTab, e: LauncherExtras): LauncherExtras? {
        val d = LauncherExtras()
        return when (tab) {
            SettingsTab.DEFAULT_HOME -> e.copy(destination = d.destination, target = d.target, atBoot = d.atBoot, onWake = d.onWake, homeBack = d.homeBack)
            SettingsTab.HOME_EXTRAS -> e.copy(nowPlaying = d.nowPlaying, notifications = d.notifications, slideSeconds = d.slideSeconds, keepAwake = d.keepAwake)
            else -> null
        }
    }

    /** #463: a page and the pages that joined it reset together. */
    fun parts(tab: SettingsTab): List<SettingsTab> = SettingsTab.entries.filter { it.host == tab.host }

    private fun own(tab: SettingsTab) = keys(tab).isNotEmpty() || playback(tab, PlaybackConfig()) != null || extras(tab, LauncherExtras()) != null
    fun available(tab: SettingsTab) = parts(tab).any(::own)

    /** Written synchronously: Ember restarts straight after. */
    fun apply(context: Context, tab: SettingsTab) {
        val sp = context.getSharedPreferences("ember", Context.MODE_PRIVATE)
        val pages = parts(tab)
        val stored = app.ember.tv.data.Prefs(context).playbackConfig
        val config = pages.fold(stored) { c, page -> playback(page, c) ?: c }.takeIf { it != stored }
        val json = Json { ignoreUnknownKeys = true }
        val saved = runCatching { json.decodeFromString<LauncherExtras>(sp.getString(K.LAUNCHER_EXTRAS.name, null) ?: "{}") }.getOrDefault(LauncherExtras())
        val extrasReset = pages.fold(saved) { e, page -> extras(page, e) ?: e }.takeIf { pages.any { extras(it, LauncherExtras()) != null } }
        sp.edit(commit = true) {
            pages.flatMap(::keys).forEach { remove(it.name) }
            if (config != null) putString(K.PLAYBACK_CONFIG.name, json.encodeToString(config))
            extrasReset?.let { putString(K.LAUNCHER_EXTRAS.name, json.encodeToString(it.normalized())) }
        }
    }
}

@Composable
internal fun ResetPageButton(tab: SettingsTab) {
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    val name = tab.title()
    Section(stringResource(R.string.st_reset_this_page), stringResource(R.string.st_puts_the_settings_on_back_to, name), id = "reset-page") {
        Chip(stringResource(R.string.st_reset, name)) { asking = true }
    }
    if (asking) ConfirmDestructive(stringResource(R.string.st_reset_page_ask, name), stringResource(R.string.st_reset_page_message), { asking = false }, stringResource(R.string.st_reset_action)) {
        SettingsReset.apply(context, tab)
        restartApp(context)
    }
}
