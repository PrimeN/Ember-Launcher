package app.ember.tv.ui

import androidx.compose.ui.unit.em
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme

/**
 * Colour themes (Settings > Appearance). Ember is the logo's orange (the default); Charcoal uses
 * neutral charcoal and cool grey surfaces; Android TV follows Google TV's own system colours and
 * reuses the blue branding. Stored by position, so new ones go at the end. Renamed in #148 (were
 * Shadow Ember, Blue ember, Green flame, Rose ember, Modern Ember and Cinema red).
 */
val Accents = listOf(
    "Ember" to Color(0xFFFF7A2F),
    "Charcoal" to ShadowEmberColors.Accent,
    // Sulphur burns blue.
    "Blue" to Color(0xFF4F94FF),
    // Copper burns green.
    "Green" to Color(0xFF34D399),
    // Strontium burns crimson.
    "Rose" to Color(0xFFFF5C8A),
    "Android TV" to ModernEmberColors.Focus,
    "Red" to Color(0xFFE50914),
)

/** The accent's position in [Accents], for drawings that come in each colourway (the logo). */
val LocalInterfaceStyle = androidx.compose.runtime.staticCompositionLocalOf { app.ember.tv.data.InterfaceStyles.MODERN }

val LocalAccentIndex = androidx.compose.runtime.staticCompositionLocalOf { 0 }

/**
 * Which look is in use. Modern (the default) uses soft surfaces with full-bleed
 * artwork and pill tabs. Light uses an apps-first Home. Set by HomeViewModel from Settings >
 * Appearance. Reading it in composition makes the screens redraw when it changes.
 */
object Ui {
    /** Light: the modern colours with an apps-first Home (wallpaper, Watch next, app dock). */
    private var lightChoice by mutableStateOf(false)
    var emberX by mutableStateOf(false)
    var light:Boolean
        get()=lightChoice && !emberX
        set(value){lightChoice=value}
    /** Day colours (light backgrounds, dark text). Modern and Light looks only; set from Theme: Day, or Auto by the clock. */
    var day by mutableStateOf(false)
    /** OLED: true black backgrounds at night, for OLED TVs and to save power. Modern and Light looks only. */
    var oled by mutableStateOf(false)
    /** Stronger colours: focus and primary buttons take the theme's full accent instead of its pale focus colour. */
    var strong by mutableStateOf(false)

    val isDay: Boolean get() = day && !emberX
    val isOled: Boolean get() = oled && !day
}

/** True inside modern Settings, which sits on a page tinted with the accent colour. */
val LocalSlate = androidx.compose.runtime.staticCompositionLocalOf { false }

/** True inside floating panels (Quick settings, filters). They stay dark in the day theme. */
val LocalFloating = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Keeps night colours inside, whatever the theme (Light Home sits on a dark wallpaper). */
val LocalNight = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Day colours apply here: modern look, day theme, and not inside the dark floating panel or Light Home. */
private val dayHere: Boolean
    @Composable @ReadOnlyComposable
    get() = Ui.isDay && !LocalFloating.current && !LocalNight.current

/** #449: status text on panels: a problem and a warning, readable on the day theme's light panels too. */
val StatusBad: Color
    @Composable @ReadOnlyComposable
    get() = if (dayHere) Color(0xFFB3261E) else Color(0xFFFF8A80)
val StatusWarn: Color
    @Composable @ReadOnlyComposable
    get() = if (dayHere) Color(0xFF8A5300) else Color(0xFFFFC66B)

// The colours below follow the look and theme, so every screen picks them up.
val Ink: Color
    @Composable @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.background

/** The current theme's surface ladder: day or night here, OLED at night. */
internal val ladderHere: ThemeLadder
    @Composable @ReadOnlyComposable get() = ThemeLadders.of(LocalAccentIndex.current, dayHere, Ui.isOled)

/** The night ladder, for floating panels and Light Home, which stay dark in the day theme. */
private val nightLadder: ThemeLadder
    @Composable @ReadOnlyComposable get() = ThemeLadders.of(LocalAccentIndex.current, false, Ui.isOled)

val Panel: Color
    @Composable @ReadOnlyComposable
    get() = when {
        isEmberX -> EmberXColors.Surface
        LocalSlate.current -> Tint.of(0.24f)
        LocalFloating.current -> nightLadder.raised
        LocalNight.current -> nightLadder.card
        else -> MaterialTheme.colorScheme.surface
    }
val PanelHi: Color
    @Composable @ReadOnlyComposable
    get() = when {
        isEmberX -> EmberXColors.SurfaceHi
        LocalSlate.current -> Tint.of(0.34f)
        LocalFloating.current -> nightLadder.top
        LocalNight.current -> nightLadder.raised
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
/**
 * The glass material's own tint (#42), for the dock and unsampled glass: Day, Night and OLED
 * (true black) each get their own, and Ember X uses its surface. Sampled glass uses [PanelHi].
 */
@Composable @ReadOnlyComposable
internal fun glassTint(day: Boolean): Color = when {
    isEmberX -> EmberXColors.Surface
    day -> ThemeLadders.of(LocalAccentIndex.current, true, false).raised
    else -> nightLadder.card
}

/** Secondary text: an opaque grey from the theme's text and panel colours. */
val Mute: Color
    @Composable @ReadOnlyComposable
    get() = when {
        LocalAndroidTvDashboard.current -> AndroidTvDashboardColors.Muted
        isEmberX -> EmberXColors.Secondary
        LocalSlate.current -> lerp(if (dayHere) Color(0xFF5B5F66) else Color(0xFFC8CCD4), MaterialTheme.colorScheme.primary, 0.18f)
        else -> ladderHere.secondary
    }

/** Main text and icon colour. */
val Fg: Color
    @Composable @ReadOnlyComposable
    get() = when {
        LocalAndroidTvDashboard.current -> AndroidTvDashboardColors.Text
        isEmberX -> EmberXColors.Text
        else -> ladderHere.text
    }

/** Text and icons on a disabled control. */
val DisabledInk: Color
    @Composable @ReadOnlyComposable
    get() = if (dayHere && !isEmberX) ThemeLadders.DayDisabled else ThemeLadders.NightDisabled

/** Fill for unselected pills and round buttons (the secondary-button wash): the theme's wash, or its accent with Stronger colours. */
val Wash: Color
    @Composable @ReadOnlyComposable
    get() = if(isEmberX)Color.White.copy(alpha=.07f) else ladderHere.washBase(Ui.strong).copy(alpha=ThemeLadders.HOVER)
/** A chosen pill (selected tab, chip or button): a stronger wash; the title's colour wins on its own page (#695). */
val WashHi: Color
    @Composable @ReadOnlyComposable
    get() = if(isEmberX)EmberXColors.Selected else LocalArtworkAccent.current?.copy(alpha = if (dayHere) 0.24f else 0.34f)
        ?: ladderHere.washBase(Ui.strong).copy(alpha = if (dayHere) ThemeLadders.PRESSED else ThemeLadders.CHOSEN)

/** #697: the accent as a colour to draw with (WashHi without its transparency): Google blue in the Android TV look. */
val AccentInk: Color
    @Composable @ReadOnlyComposable
    get() = LocalArtworkAccent.current ?: if(isEmberX)EmberXColors.Accent
        else if(isModernEmber && !dayHere)ModernEmberColors.Blue else MaterialTheme.colorScheme.primary

/** A focused pill and the primary button: the theme's pale focus colour, or its full accent with Stronger colours. */
val PillColor: Color
    @Composable @ReadOnlyComposable
    get() = when {
        LocalAndroidTvDashboard.current -> AndroidTvDashboardColors.Focus
        isEmberX -> Color.White
        else -> ladderHere.focus(Ui.strong)
    }
val OnPillColor: Color
    @Composable @ReadOnlyComposable
    get() = when {
        LocalAndroidTvDashboard.current -> AndroidTvDashboardColors.OnFocus
        isEmberX -> readablePillText(PillColor)
        else -> ladderHere.onFocus(Ui.strong)
    }
/** Secondary text on a focused pill. */
val OnPillMuted: Color
    @Composable @ReadOnlyComposable
    get() = when {
        LocalAndroidTvDashboard.current -> AndroidTvDashboardColors.FocusedMuted
        isEmberX -> OnPillColor.copy(alpha = .75f)
        else -> ladderHere.focusSecondary(Ui.strong)
    }
/** Icons on a focused pill. */
val OnPillIcon: Color
    @Composable @ReadOnlyComposable
    get() = when {
        LocalAndroidTvDashboard.current -> AndroidTvDashboardColors.FocusedIcon
        isEmberX -> OnPillColor
        else -> ladderHere.focusIcon(Ui.strong)
    }

internal fun readablePillText(surface:Color):Color =
    if((surface.luminance()+.05f)/.05f >= 1.05f/(surface.luminance()+.05f))Color.Black else Color.White

internal val usesAndroidTvNavigationColors: Boolean
    @Composable @ReadOnlyComposable get() = isModernEmber && !isEmberX && !dayHere

/** The card focus outline: the same colour as a focused pill. */
val Ring: Color
    @Composable @ReadOnlyComposable
    get() = when {
        isEmberX -> Color.White
        else -> ladderHere.focus(Ui.strong)
    }

/**
 * #864: Google Sans Flex (SIL Open Font License), cut to its upright, regular-width design with the
 * weight axis kept, so every weight from Light to Bold comes from one small file.
 */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val EmberFont: androidx.compose.ui.text.font.FontFamily = androidx.compose.ui.text.font.FontFamily(
    listOf(300, 400, 500, 600, 700).map { weight ->
        androidx.compose.ui.text.font.Font(app.ember.tv.R.font.google_sans_flex, androidx.compose.ui.text.font.FontWeight(weight),
            variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(weight)))
    })

/**
 * #472: body and label text keep their line spacing in proportion to their size. The stock styles
 * fix it in sp (24 sp for 16 sp text), so a 12 sp line under a card was spaced like 16 sp text.
 */
val EmberTypography: androidx.tv.material3.Typography = androidx.tv.material3.Typography().let { t ->
    fun androidx.compose.ui.text.TextStyle.even() = copy(lineHeight = 1.32.em)
    // #864: every style in Google Sans Flex.
    fun androidx.compose.ui.text.TextStyle.ember() = copy(fontFamily = EmberFont)
    t.copy(
        displayLarge = t.displayLarge.ember(), displayMedium = t.displayMedium.ember(), displaySmall = t.displaySmall.ember(),
        headlineLarge = t.headlineLarge.ember(), headlineMedium = t.headlineMedium.ember(), headlineSmall = t.headlineSmall.ember(),
        titleLarge = t.titleLarge.ember(), titleMedium = t.titleMedium.ember(), titleSmall = t.titleSmall.ember(),
        bodyLarge = t.bodyLarge.even().ember(), bodyMedium = t.bodyMedium.even().ember(), bodySmall = t.bodySmall.even().ember(),
        labelLarge = t.labelLarge.even().ember(), labelMedium = t.labelMedium.even().ember(), labelSmall = t.labelSmall.even().ember())
}


/** A text badge's fill and text, by what it says. */
@Composable @ReadOnlyComposable
internal fun textBadgeColors(text: String): Pair<Color, Color> = TextBadgeColors.of(text, dayHere && !isEmberX)

/** The "LIVE" badge and the guide's now-line. */
val LiveRed = Color(0xFFE53935)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EmberTheme(accentIndex: Int, interfaceStyle: String = app.ember.tv.data.InterfaceStyles.MODERN, content: @Composable () -> Unit) {
    val index=app.ember.tv.data.ColorThemes.normalize(accentIndex)
    val style = app.ember.tv.data.InterfaceStyles.normalize(interfaceStyle)
    val scheme = emberColorScheme(index,style!=app.ember.tv.data.InterfaceStyles.EMBER_X && Ui.isDay && !LocalNight.current,Ui.isOled)
    MaterialTheme(typography = app.ember.tv.ui.EmberTypography, colorScheme = scheme) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAccentIndex provides index, LocalInterfaceStyle provides style, content = content)
    }
}

/**
 * Colours for modern Settings mixed from the selected colour theme, so the page follows
 * the chosen theme colour and the day, night or OLED theme.
 */
object Tint {
    /** The accent mixed into the page background colour ([amount] 0..1). */
    @Composable @ReadOnlyComposable
    fun of(amount: Float): Color = when {
        isEmberX -> EmberXColors.Surface
        isShadowEmber -> shadowSurfaceTint(amount,dayHere,Ui.isOled)
        // Android TV (#150): slate navy, not violet.
        isModernEmber && dayHere -> lerp(ladderHere.page,Color(0xFF8FA3C8),amount*.6f)
        isModernEmber -> lerp(ladderHere.page,Color(0xFF4A5E86),amount)
        dayHere -> lerp(ladderHere.page, MaterialTheme.colorScheme.primary, amount * 0.8f)
        Ui.isOled -> lerp(Color.Black, MaterialTheme.colorScheme.primary, amount * 0.55f)
        else -> lerp(ladderHere.page, MaterialTheme.colorScheme.primary, amount)
    }

    /** Text colour with a touch of the accent. */
    @Composable @ReadOnlyComposable
    fun ink(amount: Float): Color =
        lerp(if (dayHere) Color(0xFF1F1F1F) else Color.White, MaterialTheme.colorScheme.primary, amount)

    /** The focused card in the side list and on switch rows, and its text. */
    @Composable @ReadOnlyComposable
    fun card(): Color = PillColor

    @Composable @ReadOnlyComposable
    fun cardText(): Color = OnPillColor

    /** The round icon behind a focused entry. */
    @Composable @ReadOnlyComposable
    fun cardIcon(): Color = if (dayHere) lerp(Color(0xFF3A3B42), MaterialTheme.colorScheme.primary, 0.35f) else lerp(Color.White, MaterialTheme.colorScheme.primary, 0.28f)

    /** The accent made readable on the focused card. */
    @Composable @ReadOnlyComposable
    fun deep(): Color = if (dayHere) lerp(MaterialTheme.colorScheme.primary, Color.White, 0.35f) else lerp(MaterialTheme.colorScheme.primary, Color.Black, 0.45f)
}

/** #328: a soft halo in the opposite tone, so the clock and weather stay readable over any artwork. */
internal val OverArt: androidx.compose.ui.text.TextStyle
    @Composable @ReadOnlyComposable
    get() = androidx.compose.ui.text.TextStyle(fontFamily = EmberFont, shadow = androidx.compose.ui.graphics.Shadow(
        if (Fg.luminance() > .5f) Color(0xCC000000) else Color(0xCCFFFFFF), androidx.compose.ui.geometry.Offset(0f, 1f), 8f))
