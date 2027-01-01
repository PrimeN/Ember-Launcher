package app.ember.tv.ui

import app.ember.tv.tuneForThisTv

import kotlinx.coroutines.launch

import app.ember.tv.toggleBackgroundRefresh
import app.ember.tv.toggleFeature

import app.ember.tv.toggleHidden
import app.ember.tv.updateHomeAppRows

import androidx.compose.ui.res.stringResource
import app.ember.tv.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyRow
import app.ember.tv.screensaver.Photos
import app.ember.tv.screensaver.ScreensaverFeed
import app.ember.tv.HomeViewModel
import app.ember.tv.data.NavTabs
import app.ember.tv.data.Prefs
import app.ember.tv.tracker.SmartRows
import app.ember.tv.tracker.LinkMode
import app.ember.tv.tracker.Tracker
import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import app.ember.tv.MainActivity
import app.ember.tv.data.ApiKeys
import app.ember.tv.data.Legal
import app.ember.tv.data.About
import app.ember.tv.data.MetaEnhance
import androidx.compose.ui.draw.clip
import app.ember.tv.data.Meta
import app.ember.tv.data.Posters
import app.ember.tv.data.PosterConfig
import app.ember.tv.data.Backup
import app.ember.tv.data.Profile
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Settings pages, split out of SettingsScreen.kt. General: menu, Home layout, look, posters, ratings, metadata, features.

// ---------------------------------------------------------------- General

/** Screen margins as slider steps (#215), in tenths of a percent of the screen. */
internal object MarginSteps {
    val values = listOf(0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50)
    fun of(saved: String): Int = (app.ember.tv.data.ScreenMargins.normalize(saved).toFloat() * 10).let { kotlin.math.round(it).toInt() }
    fun text(tenths: Int): String = app.ember.tv.data.ScreenMargins.normalize((tenths / 10f).toString())
    fun label(tenths: Int): String = text(tenths) + "%"
}

/** One setting per line: name (and a note) on the left, On/Off on the right. */
@Composable
internal fun ToggleRow(label: String, note: String?, on: Boolean, unavailable: String? = null, onToggle: () -> Unit) {
    SettingToggle(label, note, on, unavailable, onToggle)
}


/** The sections of one Look & feel page (or the Home pages that reuse these controls) for an interface. */
internal fun lookKeys(tab: SettingsTab, style: String): List<String> {
    val active = app.ember.tv.data.InterfaceStyles.home(style)
    return when (tab) {
        SettingsTab.APPEARANCE -> buildList {
            // #317: the interface, then its colours, then navigation, then pages and labels.
            add("interface"); add("theme"); add("accent_colour")
            if (active != "light") add("navbar-style")
            // #245: the tabs sit with the navbar they belong to.
            add("navbar-tabs")
        }
        // #463: how titles and their cards look, on Posters & cards.
        SettingsTab.POSTERS -> listOf("media-page-layout", "focus-expand", "tile-labels", "row-addon-labels")
        SettingsTab.SIZE -> listOf("interface-size", "text-size", "panel-text-size", "density", "screen_margins")
        SettingsTab.PERFORMANCE -> listOf("device-performance", "artwork", "focus-backgrounds", "card-focus", "glint")
        SettingsTab.REMOTE -> listOf("remote_s_settings_button", "mic-button", "fast-sideways", "remote-sounds", "auto-load")
        // #190: how app tiles look sits with the other app settings.
        SettingsTab.HOME_TOOLS -> buildList { if (active == "modern" || active == app.ember.tv.data.InterfaceStyles.EMBER_X) add("app_icons") }
        SettingsTab.LIGHT_HOME -> listOf("wallpaper")
        else -> emptyList()
    }
}

/** Every Look & feel section for an interface (Appearance, Size & spacing, Performance & effects, Remote). */
internal fun appearanceKeys(style: String): List<String> =
    listOf(SettingsTab.APPEARANCE, SettingsTab.POSTERS, SettingsTab.SIZE, SettingsTab.PERFORMANCE, SettingsTab.REMOTE).flatMap { lookKeys(it, style) }

internal fun androidx.compose.foundation.lazy.LazyListScope.appearancePage(vm: HomeViewModel, tab: SettingsTab = SettingsTab.APPEARANCE) {
    lookKeys(tab, vm.look.uiStyle).forEach { key -> item(key = "look:$key") { AppearancePart(vm, key) } }
}

/**
 * #570: every settings page ends with its Advanced options fold, holding what's rarely changed.
 * [advanced] lists, by page, the item keys that go under it.
 */
internal object SettingsFolds {
    const val KEY = "advanced-fold"
    val advanced: Map<SettingsTab, Set<String>> = mapOf(
        SettingsTab.SIZE to setOf("look:density", "look:screen_margins", "look:artwork", "look:focus-backgrounds"),
        SettingsTab.REMOTE to setOf("look:auto-load"),
        SettingsTab.POSTERS to setOf("look:row-addon-labels"),
        SettingsTab.PLAY_BUTTON to setOf("stremio"),
        SettingsTab.TRACKERS to setOf("trackersources", "trackercalendar"),
        SettingsTab.SERVERS to setOf("server-presentation"),
        SettingsTab.DEVICE_TOOLS to setOf("engineering"),
    )
    /** The page's items in order: the everyday ones, the fold, then the advanced ones while it's open. */
    fun order(keys: List<String>, advanced: Set<String>, open: Boolean): List<String> {
        val rest = keys.filter { it in advanced }
        if (rest.isEmpty()) return keys
        return keys.filter { it !in advanced } + KEY + if (open) rest else emptyList()
    }
}

@Composable
internal fun AppearancePart(vm: HomeViewModel, key: String) {
    when (key) {
        // #151: on Appearance, beside the other labels, instead of at the bottom of Home layout.
        "navbar-tabs" -> TopMenuSection(vm)
        "row-addon-labels" -> Section(SettingDefinitions.rowAddonLabels.title, stringResource(R.string.st_the_addon_s_name_after_each), id = "row-addon-labels") {
            ToggleRow(stringResource(R.string.st_show_addon_names), if (vm.look.rowAddonLabels) stringResource(R.string.st_shown_after_each_row_s_title) else stringResource(R.string.st_hidden_rows_show_only_the_catalog), vm.look.rowAddonLabels) {
                vm.look.updateRowAddonLabels(!vm.look.rowAddonLabels)
            }
        }
        "tile-labels" -> Section(stringResource(R.string.st_labels_under_tiles), stringResource(R.string.st_turn_off_a_kind_to_remove), id = "tile-labels") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                app.ember.tv.data.TileLabels.choices.forEach { (kind, label) ->
                    ToggleRow(label, when (kind) {
                        app.ember.tv.data.TileLabels.APPS -> stringResource(R.string.st_app_names_under_app_icons_and)
                        app.ember.tv.data.TileLabels.MEDIA -> stringResource(R.string.st_titles_and_progress_under_movie_and)
                        else -> stringResource(R.string.st_folder_names_under_collection_tiles)
                    }, kind !in vm.look.tileLabelsOff) { vm.look.toggleTileLabel(kind) }
                }
            }
        }
        // #759
        "glint" -> Section("Glint", "A moment of light on what you move to, entering from the side you came from. Off with reduced motion or on low-power boxes.", id = "glint") {
            var glint by remember { mutableStateOf(Glint.normalize(vm.prefs.glint)) }
            Choice(Glint.choices, glint, "Glint") { glint = it; vm.prefs.glint = it; Glint.style = it }
        }
        // #919
        "focus-expand" -> Section("Widen on focus", "On Home and Discover, a poster that keeps focus turns into a wide card with its backdrop and details.", id = "focus-expand") {
            ToggleRow("Widen a focused poster", null, vm.look.posterExpand) { vm.look.updatePosterExpand(!vm.look.posterExpand) }
            if (vm.look.posterExpand) {
                Text("After", fontSize = 15.sp)
                ButtonRow(spacing = 10.dp) { (1..5).forEach { s -> Chip("$s s", selected = vm.look.posterExpandSeconds == s) { vm.look.updatePosterExpandSeconds(s) } } }
            }
            ToggleRow("Play trailers in cards", "A wide card plays the title's trailer once it has opened out, and wide Home cards do too. Uses the experimental trailer player and a TMDB key.",
                vm.look.cardTrailers, unavailable = if (app.ember.tv.tracker.Tmdb.available) null else "Needs a TMDB key in ${SettingsTab.KEYS.path}.") { vm.look.updateCardTrailers(!vm.look.cardTrailers) }
            if (vm.look.cardTrailers) ToggleRow("Trailer sound", if (vm.look.cardTrailerSound) "Trailers in cards play with sound." else "Off: trailers in cards play muted.",
                vm.look.cardTrailerSound) { vm.look.updateCardTrailerSound(!vm.look.cardTrailerSound) }
        }
        "card-focus" -> Section(stringResource(R.string.st_card_focus_effects),stringResource(R.string.st_for_apps_and_media_cards_low),id="card-focus") {
            PictureChoice("cardfocus",app.ember.tv.data.CardFocusStyle.choices,app.ember.tv.data.CardFocusStyle.normalize(vm.look.cardFocusStyle),vm.look::updateCardFocusStyle)
            // #417: works with every style above, Off included (it tints the outline then).
            ToggleRow("Title colours", if (vm.look.titleFocusColours) "The focus ring takes each poster's own colour, with any effect above."
                else "Off: the focus ring uses your accent colour.", vm.look.titleFocusColours) { vm.look.updateTitleFocusColours(!vm.look.titleFocusColours) }
            ToggleRow("Tile glow", if (vm.look.appFocusGlow) "A focused tile glows in its app's or artwork's colour."
                else "Off: tiles use the plain focus ring.", vm.look.appFocusGlow) { vm.look.updateAppFocusGlow(!vm.look.appFocusGlow) }
        }
        "focus-backgrounds" -> Section(stringResource(R.string.st_focused_backgrounds), stringResource(R.string.st_tile_colors_use_already_loaded_images), id = "focus-backgrounds") { FocusBackgroundSettings(vm) }
        "interface" -> Section(
        stringResource(R.string.ui_interface),
        stringResource(R.string.st_ember_is_the_default_media_focused), id = "interface",
    ) {
        // #203: each choice as a small picture of the result.
        PictureChoice("ui",SettingDefinitions.interfaceStyle.options,vm.look.uiStyle,vm.look::updateUiStyle)
        if(isEmberX)Note(stringResource(R.string.st_ember_x_uses_a_dark_cinema))
    }
        "media-page-layout" -> Section(SettingDefinitions.mediaPageLayout.title,
            stringResource(R.string.st_choose_movie_and_show_details_independently), id = "media-page-layout") {
            PictureChoice("page", SettingDefinitions.mediaPageLayout.options, vm.look.mediaPageLayout, vm.look::updateMediaPageLayout)
        }
        "navbar-style" -> Section(SettingDefinitions.navbarStyle.title,
            stringResource(R.string.st_choose_navigation_for_ember_ember_light),id="navbar-style") {
            if(app.ember.tv.data.NavbarStyles.available(vm.look.uiStyle))
                PictureChoice("nav",SettingDefinitions.navbarStyle.options,vm.look.navbarStyle,vm.look::updateNavbarStyle)
            else Note(stringResource(R.string.st_light_uses_its_own_navigation))
        }
        "theme" -> Section(stringResource(R.string.ui_theme), stringResource(R.string.ui_night_dark_day_light_backgrounds_and), id = "theme") {
            PictureChoice("theme", listOf("night" to stringResource(R.string.ui_night), "day" to stringResource(R.string.ui_day), "auto" to stringResource(R.string.ui_auto)),
                vm.look.theme, vm.look::updateTheme)
            ToggleRow(stringResource(R.string.ui_oled_mode), stringResource(R.string.ui_true_black_backgrounds_at_night_deeper), vm.look.oled) { vm.look.updateOled(!vm.look.oled) }
        }
        "screen_margins" -> Section(stringResource(R.string.ui_screen_margins), stringResource(R.string.ui_keeps_menus_and_the_clock_clear)) {
        // #215: a slider in half-percent steps; values are tenths of a percent.
        val none = stringResource(R.string.ui_none)
        StepSlider(stringResource(R.string.ui_screen_margins), MarginSteps.values, MarginSteps.of(vm.look.screenMargin), { if (it == 0) none else MarginSteps.label(it) }, width = androidx.compose.ui.unit.Dp.Unspecified) {
            vm.look.updateScreenMargin(MarginSteps.text(it))
        }
    }
        "interface-size" -> Section(stringResource(R.string.ui_interface_size), stringResource(R.string.ui_makes_everything_on_screen_smaller_or), id = "interface-size") {
        PictureChoice("uisize", UiSizes.LABELS, vm.look.uiSize, vm.look::updateUiSize)
    }
        "panel-text-size" -> Section("Compact menu text", "Keep the panel compact and give its labels more room.", id = "panel-text-size") {
            SettingToggle("Larger menu text", "Quick Settings and sliding menus.", vm.look.readablePanelText) {
                vm.look.updateReadablePanelText(!vm.look.readablePanelText)
            }
        }
        "text-size" -> Section(stringResource(R.string.ui_text_size), stringResource(R.string.ui_text_only_on_top_of_the), id = "text-size") {
        PictureChoice("textsize", UiSizes.LABELS, vm.look.textSize, vm.look::updateTextSize)
    }
        "remote_s_settings_button" -> Section(stringResource(R.string.ui_remote_s_settings_button), stringResource(R.string.ui_ember_the_remote_s_settings_or)) {
        // #931: "options": Menu opens the focused item's options; the Settings button still opens Ember's.
        Choice(listOf("ember" to "Ember", "options" to "Item options", "tv" to "TV or projector"), vm.look.remoteSettingsKey) { vm.look.updateRemoteSettingsKey(it) }
    }
        "auto-load" -> Section(stringResource(R.string.st_load_more_as_i_scroll), stringResource(R.string.st_discover_collections_media_libraries_and_epis), id = "auto-load") {
            SettingToggle(stringResource(R.string.st_load_more_as_i_scroll), null, vm.collections.autoPage) { vm.collections.updateAutoPage(!vm.collections.autoPage) }
        }
        // #724
        "mic-button" -> Section("Mic button", "Hold the remote's mic button and say a title: Ember's search listens, and opens the title's page when it finds one clear match.", id = "mic-button") {
            val context = androidx.compose.ui.platform.LocalContext.current
            var mode by remember { mutableStateOf(vm.prefs.micButton) }
            Choice(listOf("off" to "Google Assistant (off)", "ember" to "Ember, while Ember is on screen", "always" to "Ember, always"), mode, "Mic button") {
                mode = it; vm.prefs.micButton = it
                app.ember.tv.home.HomeButtonService.instance?.applyConfig()
            }
            if (mode != "off" && !app.ember.tv.home.DefaultHome.serviceOn(context))
                Text("This uses the Home button service. Turn it on in ${SettingsTab.DEFAULT_HOME.label}.", color = Mute, fontSize = 14.sp, modifier = Modifier.width(760.dp))
            // #745: on TVs where the button goes to Gemini or Google Assistant, they still answer; Ember takes the title.
            if (mode != "off") Text("Ember's search listens when the remote sends the button to Ember (Test the mic button once, in Storage & diagnostics, to find out). On TVs where Gemini or Google Assistant answers it instead, they still do, and the title they open comes to Ember (needs the row below).",
                color = Mute, fontSize = 14.sp, modifier = Modifier.width(760.dp))
            // #736
            if (mode != "off") SystemAccessBar()
            // #731
            if (mode != "off") GoogleVoiceAccessRow()
            // #740
            if (mode != "off") {
                var overApps by remember { mutableStateOf(vm.prefs.micOverApps) }
                Choice(listOf("app" to "Let Gemini open the app", "ember" to "Open Ember's page on top"),
                    if (overApps) "ember" else "app", "When Gemini sends a title to another app") {
                    overApps = it == "ember"; vm.prefs.micOverApps = overApps
                }
            }
        }
        // #757
        "fast-sideways" -> Section("Holding an arrow", "Ember moves one step at a time while you hold an arrow, so focus doesn't jump ahead.", id = "fast-sideways") {
            var fast by remember { mutableStateOf(vm.prefs.fastSideways) }
            SettingToggle("Fast sideways", "Holding Left or Right moves faster along rows.", fast) {
                fast = !fast; vm.prefs.fastSideways = fast; RepeatThrottle.fastSideways = fast
            }
        }
        "remote-sounds" -> Section(stringResource(R.string.st_remote_sounds), stringResource(R.string.st_a_soft_click_for_the_arrows), id = "remote-sounds") {
        val soundContext = androidx.compose.ui.platform.LocalContext.current
        SettingToggle(stringResource(R.string.st_remote_sounds), null, vm.look.remoteSounds) {
            vm.look.updateRemoteSounds(!vm.look.remoteSounds); RemoteSounds.warm(soundContext)
        }
    }
        "wallpaper" -> LightHomeSettings(vm)
        "app_icons" -> Section(stringResource(R.string.ui_app_icons), stringResource(R.string.ui_how_your_apps_looks_on_home)) {
            PictureChoice("apps", listOf("banner" to stringResource(R.string.ui_banners), "circle" to stringResource(R.string.ui_circles), "square" to "Squares"),
                AppShapes.normalize(vm.look.appIcons), vm.look::updateAppIcons)
        }
        "home_cards" -> Section(stringResource(R.string.ui_home_cards), stringResource(R.string.ui_wide_uses_each_title_s_backdrop)) {
            ButtonRow(spacing = 10.dp) {
                Chip(stringResource(R.string.ui_wide), selected = vm.look.modernCards != "poster") { vm.look.updateModernCards("wide") }
                Chip(stringResource(R.string.ui_poster), selected = vm.look.modernCards == "poster") { vm.look.updateModernCards("poster") }
            }

        }
        "device-performance" -> Section(SettingDefinitions.performance.title,stringResource(R.string.st_one_choice_sets_image_quality_effects),id="device-performance") {
            // #223: each profile as a picture: a meter for Low to Ultra, Auto choosing, Custom as sliders.
            PictureChoice("perf",app.ember.tv.data.DevicePerformance.choices(Art.display4K),vm.look.devicePerformance,vm.look::updateDevicePerformance)
            val effective=LocalRenderOptions.current
            Text(when(effective.profile) {
                "low"->"Low: Economy images, no frosted blur, minimal motion. For low-memory TVs."
                "medium"->"Medium: Balanced images, prepared frosted glass, subtle motion and focus colours."
                "ultra"->"Ultra: everything in High, with 4K card artwork and hero pictures on this 4K display."
                "custom"->"Custom: choose image quality and each effect below."
                else->"High: High-quality images and gentle glass refraction on supported Android 13+ devices."
            },color=Fg,fontSize=TvTokens.Type.Compact.sp)
            val performanceContext=androidx.compose.ui.platform.LocalContext.current
            if(vm.look.devicePerformance=="auto") {
                Text((if(app.ember.tv.BuildConfig.DEBUG)"Auto observation is paused in debug builds." else if(RuntimeBudgets.slowAuto)"Auto observed sustained slow frames and is using lighter effects." else "Auto is using ${app.ember.tv.data.DevicePerformance.label(effective.profile)} for this TV.")+
                    " Auto never picks Ultra.",color=Mute,fontSize=13.sp)
                Chip(stringResource(R.string.st_reset_auto_observations)) {RuntimeBudgets.reset(performanceContext)}
            }
            Text(stringResource(R.string.tx_pictures_up_to_glass, effective.heroMaxWidth, effective.heroMaxHeight)+glassModeLabel(effective),color=Mute,fontSize=13.sp)
            if(!Art.display4K)Note(stringResource(R.string.st_ultra_appears_on_a_4k_display))
            if(vm.look.devicePerformance=="custom") {
                Text(stringResource(R.string.tx_image_quality),fontSize=15.sp)
                ButtonRow(spacing = 10.dp) { listOf("economy" to "Economy","balanced" to "Balanced","high" to "High").forEach { (value, label) ->
                    Chip(label, selected = vm.look.artworkQuality == value) { vm.look.updateArtworkQuality(value) }
                } }
                var customDetails by rememberSaveable {mutableStateOf(false)}
                Chip(if(customDetails)stringResource(R.string.st_hide_individual_effects) else stringResource(R.string.st_customize_individual_effects)) {customDetails=!customDetails}
                if(customDetails)CustomPerformanceControls(vm)
            }
        }
        "density" -> Section(SettingDefinitions.density.title, stringResource(R.string.st_card_and_text_spacing_independent_of), id = "density") {
        PictureChoice("density", SettingDefinitions.density.options, vm.look.contentDensity, vm.look::updateContentDensity)
    }
        "artwork" -> Section(SettingDefinitions.artwork.title, stringResource(R.string.st_navigation_dock_menus_and_media_buttons), id = "artwork") {
        ToggleRow(stringResource(R.string.st_glass), null, vm.look.navigationGlass) { vm.look.updateNavigationGlass(!vm.look.navigationGlass) }
        // Solid works with Glass on or off; the see-through styles turn it on (#147).
        // #223: the same panel over a colourful page in each glass style.
        PictureChoice("glass",app.ember.tv.data.GlassStyle.choices,app.ember.tv.data.GlassStyle.normalize(vm.look.navigationGlassMethod)) {value->
            vm.look.updateNavigationGlassMethod(value)
            if(value!=app.ember.tv.data.GlassStyle.SOLID && !vm.look.navigationGlass)vm.look.updateNavigationGlass(true)
        }
        if(vm.look.navigationGlass || vm.look.navigationGlassMethod==app.ember.tv.data.GlassStyle.SOLID) {
            Note(stringResource(R.string.st_google_tv_draws_solid_panels_and))
            Note(stringResource(R.string.st_auto_follows_the_performance_profile_choose))
            Note(stringResource(R.string.st_now)+glassModeLabel(LocalRenderOptions.current)+stringResource(R.string.st_prepared_backgrounds_are_shared_and_reused))
        }
    }
        "accent_colour" -> Section(SettingDefinitions.colourTheme.title, stringResource(R.string.st_choose_colours_independently_of_the_interface), id="accent_colour") {
        ThemeColorPicker(vm.look.accent, vm.look::updateAccent)
        ToggleRow("Stronger colours", "Focus and main buttons use the theme's full colour instead of its pale tone.",
            vm.look.strongColours) { vm.look.updateStrongColours(!vm.look.strongColours) }
        // #695
        ToggleRow("Accent from the artwork", "On the media page and in the player, use the title's own colour for the progress bar, chosen tabs and the focus glow. Pictures without a clear colour keep yours.",
            vm.look.accentFromArtwork) { vm.look.updateAccentFromArtwork(!vm.look.accentFromArtwork) }

    }
    }
}

@Composable
private fun glassModeLabel(options:RenderOptions):String = when(GlassPolicy.mode(options,android.os.Build.VERSION.SDK_INT,pressured=RuntimeBudgets.pressured)) {
    GlassMode.TINT->if(options.solidSurfaces)"solid surfaces" else "tint and highlights"
    GlassMode.FROSTED->"cached frosted glass"
    GlassMode.LIQUID->"refractive glass"
}

// ---------------------------------------------------------------- Posters

/** Well-known titles for the preview: a movie and a series. */
internal val PREVIEW_TITLES = listOf(
    Meta(id = "tt0111161", type = "movie", name = "The Shawshank Redemption", poster = "https://images.metahub.space/poster/medium/tt0111161/img"),
    Meta(id = "tt0903747", type = "series", name = "Breaking Bad", poster = "https://images.metahub.space/poster/medium/tt0903747/img"),
    Meta(id = "tt0816692", type = "movie", name = "Interstellar", poster = "https://images.metahub.space/poster/medium/tt0816692/img"),
)

@Composable
internal fun PostersPage(vm: HomeViewModel, openKeys: () -> Unit) {
    @Suppress("UNUSED_VARIABLE")
    val rev = vm.keysRev // redraw when the RPDB key changes
    val c = vm.metadata.posterConfig
    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        Section(stringResource(R.string.ui_poster_enhancement), stringResource(R.string.ui_replaces_the_posters_on_home_discover)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ButtonRow(spacing = 10.dp) {
                    Chip(stringResource(R.string.ui_off_addon_posters), selected = c.provider == PosterConfig.OFF) { vm.metadata.updatePosterConfig { it.copy(provider = PosterConfig.OFF) } }
                    Chip(stringResource(R.string.ui_rpdb), selected = c.provider == PosterConfig.RPDB) { vm.metadata.updatePosterConfig { it.copy(provider = PosterConfig.RPDB) } }
                    Chip(stringResource(R.string.ui_better_posters), selected = c.provider == PosterConfig.BETTER) { vm.metadata.updatePosterConfig { it.copy(provider = PosterConfig.BETTER) } }
                }
                Text(
                    when (c.provider) {
                        PosterConfig.RPDB -> "RPDB (ratingposterdb.com) adds ratings to posters. Works with IMDb and TMDB ids."
                        PosterConfig.BETTER -> "Better Posters (btttr.cc) adds ratings, genres and tags. Free, no key. Needs an IMDb id."
                        else -> "Posters come from your addons as they are."
                    } + if (c.provider != PosterConfig.OFF) " Titles it does not know keep their addon poster." else "",
                    color = Mute,
                    fontSize = 13.sp,
                    modifier = Modifier.width(760.dp),
                )
            }
        }

        // #319: the poster service, its own options, a preview of the result, then landscape cards.
        when (c.provider) {
            PosterConfig.RPDB -> RpdbOptions(vm, c, openKeys)
            PosterConfig.BETTER -> BetterPostersOptions(vm, c)
        }

        if (c.provider != PosterConfig.OFF) {
            Section(stringResource(R.string.ui_preview)) {
                ButtonRow(spacing = 14.dp) {
                    PREVIEW_TITLES.forEach { m ->
                        PosterImage(m, Modifier.width(120.dp).height(180.dp).clip(RoundedCornerShape(10.dp)), c)
                    }
                }
            }
        }

        // #432
        Section("Poster ribbons", "A sash across the top-right corner of posters and cards, drawn by Ember itself.") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleRow("Show ribbons", "Made from what Ember already knows about each title. They work offline and need no RPDB or other key, with or without rating posters.", vm.look.posterRibbons) { vm.look.updatePosterRibbons(!vm.look.posterRibbons) }
                if (vm.look.posterRibbons) {
                    Text("Which ribbons, in this order:", color = Mute, fontSize = 13.sp)
                    ButtonRow(spacing = 10.dp) {
                        app.ember.tv.data.PosterRibbons.Kind.entries.forEach { k ->
                            Chip(k.label, selected = k in vm.look.ribbonKinds, maxLines = 1) { vm.look.toggleRibbonKind(k) }
                        }
                    }
                    // #568: one sash fits a corner; the other ribbons show as small tags under it.
                    Text("Corner sash. The other ribbons show as small tags under it:", color = Mute, fontSize = 13.sp)
                    ButtonRow(spacing = 10.dp) {
                        val P = app.ember.tv.data.PosterRibbons
                        (listOf(P.SASH_AUTO to "First that fits", P.SASH_NONE to "None, tags only") +
                            app.ember.tv.data.PosterRibbons.Kind.entries.filter { it in vm.look.ribbonKinds }.map { it.id to it.label }).forEach { (id, label) ->
                            Chip(label, selected = vm.look.ribbonSash == id, maxLines = 1) { vm.look.updateRibbonSash(id) }
                        }
                    }
                    Text("New: released this year. Age rating, genre, running time and rating appear when the addon or TMDB gives them.", color = Mute, fontSize = 13.sp, modifier = Modifier.width(760.dp))
                }
            }
        }

        Section(stringResource(R.string.ui_landscape_cards), stringResource(R.string.ui_landscape_cards_note)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val tier = Posters.rpdbTier()
                Choice(
                    listOf(
                        PosterConfig.LANDSCAPE_TITLE to stringResource(R.string.ui_landscape_title),
                        PosterConfig.LANDSCAPE_RPDB to stringResource(R.string.ui_landscape_rpdb),
                        PosterConfig.LANDSCAPE_PHOTO to stringResource(R.string.ui_landscape_photo),
                    ),
                    c.landscape,
                ) { v -> vm.metadata.updatePosterConfig { it.copy(landscape = v) } }
                Note(
                    when (c.landscape) {
                        PosterConfig.LANDSCAPE_RPDB -> if (tier >= 2) stringResource(R.string.ui_landscape_rpdb_note) else stringResource(R.string.ui_landscape_rpdb_tier, SettingsTab.KEYS.path)
                        PosterConfig.LANDSCAPE_PHOTO -> stringResource(R.string.ui_landscape_photo_note)
                        else -> stringResource(R.string.ui_landscape_title_note)
                    },
                )
            }
        }
    }
}

@Composable
internal fun RpdbOptions(vm: HomeViewModel, c: PosterConfig, openKeys: () -> Unit) {
    val entered = ApiKeys.isEntered("RPDB_API_KEY")
    val tier = Posters.rpdbTier()
    val paid = tier >= 1
    Section(stringResource(R.string.ui_key), if (entered) stringResource(R.string.st_your_key_tier, tier) else stringResource(R.string.st_using_the_free_key_it_gives)) {
        Chip(if (entered) stringResource(R.string.st_change_the_key_in_api_keys) else stringResource(R.string.st_add_your_key_in_api_keys)) { openKeys() }
    }
    Section(stringResource(R.string.ui_style), if (paid) stringResource(R.string.st_which_ratings_the_poster_shows) else stringResource(R.string.st_needs_a_paid_key_tier_1)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ButtonRow(spacing = 10.dp) {
                Posters.RPDB_STYLES.forEach { (id, label) ->
                    Chip(label, selected = c.rpdbStyle == id && paid) { if (paid) vm.metadata.updatePosterConfig { it.copy(rpdbStyle = id) } }
                }
            }
            ToggleRow(stringResource(R.string.ui_textless_artwork), null, c.rpdbTextless && paid) {
                if (paid) vm.metadata.updatePosterConfig { it.copy(rpdbTextless = !it.rpdbTextless) }
            }
        }
    }
    Section(stringResource(R.string.ui_language), if (paid) stringResource(R.string.st_poster_artwork_language_where_rpdb_has) else stringResource(R.string.st_needs_a_paid_key_tier_1)) {
        LanguageChips(selected = if (paid) c.rpdbLang else null) { lang -> if (paid) vm.metadata.updatePosterConfig { it.copy(rpdbLang = lang) } }
    }
}

@Composable
internal fun BetterPostersOptions(vm: HomeViewModel, c: PosterConfig) {
    Section(stringResource(R.string.ui_shown_on_the_poster)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ToggleRow(stringResource(R.string.ui_rating), null, c.bpRating) { vm.metadata.updatePosterConfig { it.copy(bpRating = !it.bpRating) } }
            ToggleRow(stringResource(R.string.ui_genre), null, c.bpGenre) { vm.metadata.updatePosterConfig { it.copy(bpGenre = !it.bpGenre) } }
            ToggleRow(stringResource(R.string.ui_quality_tags), stringResource(R.string.ui_4k_dolby_vision_atmos_badges), c.bpQuality) { vm.metadata.updatePosterConfig { it.copy(bpQuality = !it.bpQuality) } }
            ToggleRow(stringResource(R.string.ui_age_rating), stringResource(R.string.ui_pg_13_tv_ma_r), c.bpAgeRating) { vm.metadata.updatePosterConfig { it.copy(bpAgeRating = !it.bpAgeRating) } }
            ToggleRow(stringResource(R.string.ui_trending_tags), stringResource(R.string.ui_trending_new_imdb_3), c.bpTrending) { vm.metadata.updatePosterConfig { it.copy(bpTrending = !it.bpTrending) } }
        }
    }
    if (c.bpRating) {
        Section(stringResource(R.string.ui_rating_source)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(6.dp)) {
                item(key = "avg") { Chip(stringResource(R.string.ui_average), selected = c.bpRatingSource == null) { vm.metadata.updatePosterConfig { it.copy(bpRatingSource = null) } } }
                items(Posters.RATING_SOURCES, key = { it.first }) { (code, label) ->
                    Chip(label, selected = c.bpRatingSource == code) { vm.metadata.updatePosterConfig { it.copy(bpRatingSource = code) } }
                }
            }
        }
    }
    Section(stringResource(R.string.ui_language), stringResource(R.string.ui_poster_artwork_language)) {
        LanguageChips(selected = c.bpLang) { lang -> vm.metadata.updatePosterConfig { it.copy(bpLang = lang) } }
    }
}

@Composable
internal fun LanguageChips(selected: String?, onPick: (String?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(6.dp)) {
        item(key = "en") { Chip(stringResource(R.string.ui_english), selected = selected == null) { onPick(null) } }
        items(Posters.LANGUAGES, key = { it.first }) { (code, label) ->
            Chip(label, selected = selected == code) { onPick(code) }
        }
    }
}

// ---------------------------------------------------------------- Ratings

internal fun LazyListScope.ratingsPage(vm: HomeViewModel, openKeys: () -> Unit) {
    item(key = "ratingshead") { RatingsPart(vm, openKeys) }
}

/** The ratings section and, while ratings are on, each source with its switch and order (#570: one part, for the Advanced fold layout). */
@Composable
internal fun RatingsPart(vm: HomeViewModel, openKeys: () -> Unit) {
Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Section(stringResource(R.string.ui_ratings), stringResource(R.string.ui_shown_on_title_screens_under_the)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleRow(stringResource(R.string.ui_show_ratings), null, vm.metadata.ratingsOn) { vm.metadata.updateRatingsOn(!vm.metadata.ratingsOn) }
                Chip(stringResource(R.string.ui_api_keys)) { openKeys() }
                Text(
                    stringResource(R.string.ui_an_mdblist_key_gives_imdb_tmdb),
                    color = Mute,
                    fontSize = 13.sp,
                    modifier = Modifier.width(760.dp),
                )
            }
        }
    if (vm.metadata.ratingsOn) {
        val list = vm.metadata.ratingSources
        list.forEachIndexed { i, s -> androidx.compose.runtime.key(s.id) {
            @Suppress("UNUSED_VARIABLE")
            val rev = vm.keysRev
            val ready = when (s.id) {
                "trakt" -> ApiKeys.get("TRAKT_CLIENT_ID").isNotBlank() || ApiKeys.get("MDBLIST_API_KEY").isNotBlank()
                "metacritic", "tomatoes" -> ApiKeys.get("MDBLIST_API_KEY").isNotBlank() || ApiKeys.get("OMDB_API_KEY").isNotBlank()
                "popcorn" -> ApiKeys.get("MDBLIST_API_KEY").isNotBlank()
                "tmdb" -> ApiKeys.get("TMDB_API_KEY").isNotBlank() || ApiKeys.get("MDBLIST_API_KEY").isNotBlank()
                else -> true
            }
            val on = s.id !in vm.metadata.ratingsOff
            Row(
                modifier = Modifier.width(860.dp).background(Panel, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) { RatingIcon(s, height = 26) }
                Column(Modifier.weight(1f)) {
                    Text(s.label, fontSize = 16.sp)
                    Text(
                        (if (ready) "" else "Not available yet. ") + s.needs,
                        color = Mute,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SwitchChip("", on) { vm.metadata.toggleRatingSource(s.id) }
                MoveButton(s.label, i, list.lastIndex) { step -> vm.metadata.moveRatingSource(s.id, step) }
            }
        }
    }
}
}
}

// ---------------------------------------------------------------- Metadata (AniList, TVDB)

/** One On/Off setting in a section: the same full-width row as every other boolean setting (#36). */
@Composable
internal fun OnOff(label: String, on: Boolean, note: String? = null, onToggle: () -> Unit) =
    SettingToggle(label, note, on, onToggle = onToggle)

@Composable
internal fun MetadataPage(vm: HomeViewModel, openKeys: () -> Unit) {
    @Suppress("UNUSED_VARIABLE")
    val rev = vm.keysRev
    val c = vm.metadata.metaConfig
    val tvdbReady = ApiKeys.get("TVDB_API_KEY").isNotBlank()
    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        // #263: a catalog addon that serves its own details and artwork is used as it is.
        Section(stringResource(R.string.tx_addon_metadata), stringResource(R.string.tx_addon_metadata_about), id = "addon-metadata") {
            ToggleRow(stringResource(R.string.tx_addon_metadata_first), stringResource(R.string.tx_addon_metadata_first_note), c.addonFirst) {
                vm.metadata.updateMetaConfig { it.copy(addonFirst = !it.addonFirst) }
            }
        }
        Section(stringResource(R.string.ui_metadata), stringResource(R.string.ui_better_details_on_title_screens_anilist)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ButtonRow(spacing = 10.dp) {
                    Chip(stringResource(R.string.ui_fill_in_missing_details), selected = !c.replace) { vm.metadata.updateMetaConfig { it.copy(replace = false) } }
                    Chip(stringResource(R.string.ui_replace_the_addon_s_details), selected = c.replace) { vm.metadata.updateMetaConfig { it.copy(replace = true) } }
                }
                Text(
                    stringResource(R.string.ui_fill_in_keeps_what_your_addon),
                    color = Mute,
                    fontSize = 13.sp,
                    modifier = Modifier.width(760.dp),
                )
            }
        }

        Section(stringResource(R.string.ui_anilist_anime), stringResource(R.string.ui_free_no_key_found_by_title)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OnOff(stringResource(R.string.st_use_anilist), c.anilistOn) { vm.metadata.updateMetaConfig { it.copy(anilistOn = !it.anilistOn) } }
                if (c.anilistOn) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToggleRow(stringResource(R.string.ui_description), null, c.anilistDescription) { vm.metadata.updateMetaConfig { it.copy(anilistDescription = !it.anilistDescription) } }
                        ToggleRow(stringResource(R.string.ui_artwork), null, c.anilistArtwork) { vm.metadata.updateMetaConfig { it.copy(anilistArtwork = !it.anilistArtwork) } }
                        ToggleRow(stringResource(R.string.ui_genres), null, c.anilistGenres) { vm.metadata.updateMetaConfig { it.copy(anilistGenres = !it.anilistGenres) } }
                        ToggleRow(stringResource(R.string.ui_studio_status_next_episode), null, c.anilistDetails) { vm.metadata.updateMetaConfig { it.copy(anilistDetails = !it.anilistDetails) } }
                    }
                    Text(stringResource(R.string.ui_title), fontSize = 15.sp)
                    ButtonRow(spacing = 10.dp) {
                        listOf("addon" to "Addon's title", "english" to "English", "romaji" to "Romaji").forEach { (id, label) ->
                            Chip(label, selected = c.anilistTitle == id) { vm.metadata.updateMetaConfig { it.copy(anilistTitle = id) } }
                        }
                    }
                }
            }
        }

        Section(stringResource(R.string.ui_tvdb_tv_shows), if (tvdbReady) stringResource(R.string.st_using_your_tvdb_key) else stringResource(R.string.st_needs_a_tvdb_api_key)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OnOff(stringResource(R.string.st_use_tvdb), c.tvdbOn) { vm.metadata.updateMetaConfig { it.copy(tvdbOn = !it.tvdbOn) } }
                Chip(if (tvdbReady) stringResource(R.string.st_change_the_key_in_api_keys) else stringResource(R.string.ui_add_the_key_in_api_keys)) { openKeys() }
                if (c.tvdbOn) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToggleRow(stringResource(R.string.ui_description), null, c.tvdbDescription) { vm.metadata.updateMetaConfig { it.copy(tvdbDescription = !it.tvdbDescription) } }
                        ToggleRow(stringResource(R.string.ui_artwork), null, c.tvdbArtwork) { vm.metadata.updateMetaConfig { it.copy(tvdbArtwork = !it.tvdbArtwork) } }
                        ToggleRow(stringResource(R.string.ui_episode_names_and_thumbnails), null, c.tvdbEpisodes) { vm.metadata.updateMetaConfig { it.copy(tvdbEpisodes = !it.tvdbEpisodes) } }
                        ToggleRow(stringResource(R.string.ui_network_and_status), null, c.tvdbDetails) { vm.metadata.updateMetaConfig { it.copy(tvdbDetails = !it.tvdbDetails) } }
                        ToggleRow(stringResource(R.string.ui_also_for_anime), null, c.tvdbForAnime) { vm.metadata.updateMetaConfig { it.copy(tvdbForAnime = !it.tvdbForAnime) } }
                    }
                    Text(stringResource(R.string.ui_language), fontSize = 15.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(6.dp)) {
                        items(MetaEnhance.TVDB_LANGUAGES, key = { it.first }) { (code, label) ->
                            Chip(label, selected = c.tvdbLanguage == code) { vm.metadata.updateMetaConfig { it.copy(tvdbLanguage = code) } }
                        }
                    }
                    Text(
                        stringResource(R.string.ui_tvdb_is_found_by_the_title),
                        color = Mute,
                        fontSize = 12.sp,
                        modifier = Modifier.width(760.dp),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Features

/** Whole features on or off. Off features load nothing at start, so Home opens faster. */
@Composable
internal fun FeaturesPage(vm: HomeViewModel) {
    val F = app.ember.tv.data.Features
    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        SetupChecklist(vm)
        Section(stringResource(R.string.ui_features), stringResource(R.string.ui_switch_off_what_you_don_t)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleRow(stringResource(R.string.ui_live_tv), stringResource(R.string.ui_iptv_channels_the_guide_and_the), vm.featureOn(F.LIVE)) { vm.toggleFeature(F.LIVE) }
                ToggleRow(stringResource(R.string.ui_media_servers), stringResource(R.string.ui_plex_jellyfin_and_emby_rows_on), vm.featureOn(F.SERVERS)) { vm.toggleFeature(F.SERVERS) }
                ToggleRow(stringResource(R.string.ui_trackers), stringResource(R.string.ui_trakt_simkl_and_the_rest_continue), vm.featureOn(F.TRACKERS)) { vm.toggleFeature(F.TRACKERS) }
                ToggleRow(stringResource(R.string.ui_extra_home_rows), stringResource(R.string.ui_recommended_because_you_watched_hidden_gems), vm.featureOn(F.SMART_ROWS)) { vm.toggleFeature(F.SMART_ROWS) }
                ToggleRow(stringResource(R.string.ui_rotating_banner), stringResource(R.string.ui_the_large_picture_at_the_top), vm.heroOn) { vm.updateHeroOn(!vm.heroOn) }
                ToggleRow("Ad blocking", "Blocks ads in every app on the TV with your NextDNS profile (${SettingsTab.KEYS.path}). Needs ${SettingsTab.SYSTEM_ACCESS.path} once.", vm.featureOn(F.AD_BLOCK)) { vm.toggleFeature(F.AD_BLOCK) }
                ToggleRow(stringResource(R.string.ui_cast_crew), stringResource(R.string.ui_directors_and_cast_on_title_screens), vm.featureOn(F.CAST)) { vm.toggleFeature(F.CAST) }
                ToggleRow("Parents guide", "IMDb's community ratings for violence, language and more on title pages, from imdbapi.dev.", vm.featureOn(F.PARENTS_GUIDE)) { vm.toggleFeature(F.PARENTS_GUIDE) }
                ToggleRow("Collection and More like this", "A film's other parts and similar titles on its page, from TMDB.", vm.featureOn(F.RELATED),
                    unavailable = if (app.ember.tv.tracker.Tmdb.available) null else "Needs a TMDB key in ${SettingsTab.KEYS.path}.") { vm.toggleFeature(F.RELATED) }
                ToggleRow(stringResource(R.string.ui_ratings), stringResource(R.string.ui_imdb_trakt_and_other_ratings_on), vm.metadata.ratingsOn) { vm.metadata.updateRatingsOn(!vm.metadata.ratingsOn) }
                ToggleRow(stringResource(R.string.ui_refresh_in_the_background), stringResource(R.string.ui_every_few_hours_on_the_network), vm.backgroundRefresh) { vm.toggleBackgroundRefresh() }
            }
        }
        Section(stringResource(R.string.ui_off_unless_you_set_them_up)) {
            Note(
                stringResource(R.string.ui_where_to_watch_metadata_anilist_tvdb),
            )
        }
    }
}

/** #955: how warm the TV is, what the picture is sent as, and which apps use the most memory. */
@Composable
internal fun TvHealthSection() {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var report by remember { mutableStateOf<app.ember.tv.system.TvHealth.Report?>(null) }
    var checking by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun check() { if (!checking) { checking = true; scope.launch { report = runCatching { app.ember.tv.system.TvHealth.read(app) }.getOrNull(); checking = false } } }
    LaunchedEffect(Unit) { check() }
    Section("TV health", "How warm the TV is, the picture it's sent and the apps using the most memory.", id = "tv-health") {
        val r = report
        Text("Temperature: " + (r?.temperature ?: if (checking) "checking…" else "not reported by this TV"), color = Fg, fontSize = 15.sp)
        Text("Picture: " + (r?.picture ?: app.ember.tv.system.TvHealth.picture(app)), color = Fg, fontSize = 15.sp)
        Text("Using the most memory", color = Mute, fontSize = 13.sp)
        when {
            r == null && checking -> Text("Checking…", color = Mute, fontSize = 14.sp)
            r?.memory.isNullOrEmpty() -> Text("Needs System access.", color = Mute, fontSize = 14.sp)
            else -> r!!.memory.forEach { Text(it, color = Fg, fontSize = 14.sp) }
        }
        SettingActionRow(if (checking) "Checking…" else "Check again") { check() }
    }
}

/** #941: the first-start TV setup, run again by hand: memory, screen, sound, box speed and connection speed. */
@Composable
internal fun OptimizeForThisTvSection(vm: app.ember.tv.HomeViewModel) {
    Section("Optimize for this TV", "Checks this box and TV again, as on first start, and sets Ember up for them. Use it after moving Ember to another TV.", id = "optimize") {
        SettingActionRow(if (vm.tuningBusy) "Checking this TV…" else "Optimize for this TV",
            if (vm.tuningBusy) "Testing the box and the connection. This takes about ten seconds."
            else "Memory, screen, sound, box speed and connection speed. Sets the performance profile, buffer and frame-rate matching.") {
            if (!vm.tuningBusy) with(vm) { tuneForThisTv(full = true) }
        }
    }
}

/** #746: the mic button's test and capture tools, on Storage & diagnostics. */
/** Slow frames around key presses and Home scrolls, to find what makes scrolling pause. */
@Composable
internal fun ScrollTimingSection() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var open by remember { mutableStateOf(false) }
    val recording = ScrollTiming.recording.value
    Section("Scroll timing", "Records slow frames for a minute while you move around Home, and what took their time.", id = "scroll-timing") {
        SettingActionRow(if (recording) "Stop recording" else "Record scroll timing",
            if (recording) "Recording. Go to Home, move around the rows, then come back here." else "Starts a one-minute recording.") {
            if (recording) ScrollTiming.stop() else generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
                .filterIsInstance<android.app.Activity>().firstOrNull()?.let(ScrollTiming::start)
        }
        if (ScrollTiming.lines.isNotEmpty()) SettingActionRow("Show scroll timing", "${ScrollTiming.lines.size} lines") { open = true }
    }
    if (open) TvDialog({ open = false }, width = 1000.dp, height = 600.dp) {
        DialogHeading("Scroll timing")
        val lines = ScrollTiming.lines
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(lines.size) { i ->
                Focusable(onClick = {}, modifier = Modifier.fillMaxWidth(), radius = TvTokens.Shape.Small, focusedScale = TvTokens.Focus.None) {
                    Text(lines[i], fontSize = 12.sp, lineHeight = 15.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
        }
    }
}

@Composable
internal fun MicDiagnosticsSection() {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Each press restarts the timeout; a second press sets the same text, so the result alone could not key it.
    var presses by remember { mutableStateOf(0) }
    Section("Mic button", "What Ember sees when the remote's mic button is pressed, and what Google asks to open.", id = "mic-diagnostics") {
        SettingActionRow("Test the mic button", app.ember.tv.home.MicProbe.result ?: "Shows what Ember sees when you press it: a key, Google's listening screen, or nothing.") {
            app.ember.tv.home.MicProbe.arm(android.os.SystemClock.elapsedRealtime())
            app.ember.tv.home.HomeButtonService.instance?.applyConfig()
            presses++
        }
        LaunchedEffect(presses, app.ember.tv.home.MicProbe.result) {
            if (app.ember.tv.home.MicProbe.armed(android.os.SystemClock.elapsedRealtime())) {
                kotlinx.coroutines.delay(15_500); app.ember.tv.home.MicProbe.timedOut(android.os.SystemClock.elapsedRealtime())
                app.ember.tv.home.HomeButtonService.instance?.applyConfig()
            }
        }
        if (!app.ember.tv.home.DefaultHome.serviceOn(context)) Text("The test needs the Home button service on.", color = Mute, fontSize = 14.sp, modifier = Modifier.width(760.dp))
        VoiceRequestCaptureRow()
    }
}

/**
 * #731: Google Assistant and Gemini open titles on Google TV's own page, which nothing else can answer. Ember reads
 * what they heard from the TV's log instead, which needs the log permission, granted once through System access.
 */
@Composable
private fun GoogleVoiceAccessRow() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var granted by remember { mutableStateOf(app.ember.tv.home.GoogleVoiceLog.canRead(context)) }
    var note by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // #747: whether the Home button service is following Google's requests right now.
    // A plain field on the service, not state: read it again each second while the row shows.
    val following by androidx.compose.runtime.produceState(app.ember.tv.home.HomeButtonService.instance?.followingGoogle == true) {
        while (true) { value = app.ember.tv.home.HomeButtonService.instance?.followingGoogle == true; kotlinx.coroutines.delay(1_000) }
    }
    if (granted) Row(verticalAlignment = Alignment.CenterVertically) {
        ConnectionLight(if (following) app.ember.tv.system.SystemAccess.State.CONNECTED else app.ember.tv.system.SystemAccess.State.IDLE)
        Text(when {
                following -> "Following Google's requests"
                !app.ember.tv.home.DefaultHome.serviceOn(context) -> "Not following Google's requests: the Home button service is off"
                else -> "Not following Google's requests right now"
            },
            fontSize = 15.sp, modifier = Modifier.padding(start = 10.dp))
    }
    val detail = note ?: if (granted)
        "On. When Google Assistant or Gemini opens a title, Ember opens it instead. If the TV asks whether Ember may read its logs, choose Allow."
    else "Needs System access, once. Then asking Google Assistant or Gemini for a title opens it in Ember, even with Google TV's home off."
    SettingActionRow(if (granted) "Google Assistant and Gemini open titles in Ember" else "Let Google Assistant and Gemini open titles in Ember", detail) {
        if (granted) return@SettingActionRow
        scope.launch {
            note = "Asking the TV…"
            app.ember.tv.system.SystemAccess.run(context, "pm grant ${context.packageName} ${app.ember.tv.home.GoogleVoiceLog.READ_LOGS}; echo ember-ok", timeoutMs = 10_000)
            granted = app.ember.tv.home.GoogleVoiceLog.canRead(context)
            note = when {
                granted -> null
                app.ember.tv.system.SystemAccess.state.value != app.ember.tv.system.SystemAccess.State.CONNECTED ->
                    "System access isn't connected. Connect it in Settings › System › System access."
                else -> "The TV didn't allow it. Close Ember, open it again and try once more."
            }
            app.ember.tv.home.HomeButtonService.instance?.applyConfig()
        }
    }
}

/**
 * #726: "Capture Google's request": waits while you ask Google Assistant or Gemini for a title,
 * then shows what it tried to open. Shown on this TV only; nothing is sent anywhere.
 */
@Composable
private fun VoiceRequestCaptureRow() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val capture = app.ember.tv.home.VoiceRequestCapture
    var open by remember { mutableStateOf(capture.status.isNotEmpty()) }
    val status = capture.status
    val lines = capture.lines
    SettingActionRow("Capture Google's request", "Needs System access. Ask Google Assistant or Gemini for a title, and see what it tried to open.") {
        open = true; capture.start(context)
    }
    // Leaving Settings (Home button) without closing the window must not leave the log reader running.
    val stillOpen by androidx.compose.runtime.rememberUpdatedState(open)
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (stillOpen) capture.stop() } }
    if (open) TvDialog({ open = false; capture.stop() }, width = 900.dp, height = 560.dp) {
        DialogHeading("Google's request")
        SystemAccessBar() // #736
        Text(status, color = Mute, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(lines.size) { i ->
                Focusable(onClick = {}, modifier = Modifier.fillMaxWidth(), radius = TvTokens.Shape.Small, focusedScale = TvTokens.Focus.None) {
                    Text(lines[i], fontSize = 12.sp, lineHeight = 15.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
        }
        if (capture.running) SettingActionRow("Read the log now") { capture.readNow(context) }
    }
}
