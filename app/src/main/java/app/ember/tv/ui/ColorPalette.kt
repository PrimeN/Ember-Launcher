package app.ember.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme
import app.ember.tv.data.ColorThemes

/** Home colors from the launcher resources and Ember's companion settings colors. */
internal object ModernEmberColors {
    val Background = Color(0xFF0E0E0F)
    val Surface = Color(0xFF1E1F20)
    val SurfaceHi = Color(0xFF282A2C)
    val Focus = Color(0xFFE4F3FF)
    val OnFocus = Color(0xFF001222)
    val NavigationSelected = Color(0x1AE8EAED)
    val NavigationIdleText = Color(0xB2E8EAED)
    val Blue = Color(0xFF5286EC)
    val PaleBlue = Color(0xFFD2E1F8)
    val Muted = Color(0xFF989CA3)
}

/** Theme colors for the dashboard and its interaction states. */
internal object AndroidTvDashboardColors {
    val Panel = Color(0xFF131D23)
    val Resting = Color(0x0ADFF3FF)
    val Selected = Color(0x0FDFF3FF)
    val Focus = Color(0xFFE4F3FF)
    val OnFocus = Color(0xFF001222)
    val Text = Color(0xFFE4F3FF)
    val Muted = Color(0xFF989CA3)
    val FocusedMuted = Color(0xFF445664)
    val FocusedIcon = Color(0xFF004A77)
    val Scrim = Scrims.Strong
}

internal val LocalAndroidTvDashboard = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * Ember, Blue, Green and Rose (#150): every colour role comes from the accent, not the TV library's
 * purple defaults, and panels take a faint touch of it. Charcoal, Android TV and Red have their own.
 */
internal object AccentTones {
    private val tinted=setOf(0,2,3,4)

    fun toned(index:Int):Boolean = ColorThemes.normalize(index) in tinted

    fun page(index:Int):Color = ThemeLadders.of(index,day=false,oled=false).page
    fun panel(index:Int,oled:Boolean):Color = ThemeLadders.of(index,day=false,oled=oled).card
    fun panelHi(index:Int,oled:Boolean):Color = ThemeLadders.of(index,day=false,oled=oled).raised
    /** Night glass (#155): the theme's card step; null for themes with their own glass. */
    fun glass(index:Int,oled:Boolean):Color? = if(!toned(index))null else ThemeLadders.of(index,day=false,oled=oled).card

    /** The accent turned round the colour wheel, as Search's glow does. */
    fun turned(color:Color,degrees:Float):Color {
        val r=color.red;val g=color.green;val b=color.blue
        val max=maxOf(r,g,b);val d=max-minOf(r,g,b)
        val h=when {d==0f->0f;max==r->60f*(((g-b)/d)%6f);max==g->60f*((b-r)/d+2f);else->60f*((r-g)/d+4f)}
        val hue=((h+degrees)%360f+360f)%360f
        val sat=if(max==0f)0f else d/max
        fun f(n:Int):Float { val k=(n+hue/60f)%6f; return max-max*sat*maxOf(0f,minOf(k,4f-k,1f)) }
        return Color(f(5),f(3),f(1),color.alpha)
    }

    /** Darkened just enough for white text to read on it (4.5:1). */
    fun deepen(color:Color,start:Float=.18f):Color {
        var amount=start
        var c=lerp(color,Color.Black,amount)
        while(contrast(Color.White,c)<4.6 && amount<.9f) { amount+=.03f; c=lerp(color,Color.Black,amount) }
        return c
    }

    /** Very dark text in the colour's own hue, for text on the accent. */
    fun ink(color:Color):Color = lerp(color,Color.Black,.86f)

    fun contrast(a:Color,b:Color):Double {
        val x=a.luminance().toDouble();val y=b.luminance().toDouble()
        return (maxOf(x,y)+.05)/(minOf(x,y)+.05)
    }
}

/** Neutral charcoal surfaces with cool grey highlights. */
internal object ShadowEmberColors {
    val Accent=Color(0xFF565A60)
    val Background=Color(0xFF0E0E0F)
    val Surface=Color(0xFF1D1E21)
    val SurfaceHi=Color(0xFF26282B)
    val Focus=Color(0xFFECEDEF)
    val OnFocus=Color(0xFF1A1B1E)
    val Muted=Color(0xFFB9BEC5)
}

internal val isShadowEmber:Boolean
    @Composable @ReadOnlyComposable get()=LocalAccentIndex.current==ColorThemes.SHADOW_EMBER

/** Settings tints stay charcoal instead of mixing the bright focus colour into every panel. */
internal fun shadowSurfaceTint(amount:Float,day:Boolean,oled:Boolean):Color =
    androidx.compose.ui.graphics.lerp(if(day)Color(0xFFF1F2F4) else if(oled)Color.Black else ShadowEmberColors.Background,
        if(day)Color(0xFFB9BEC5) else Color(0xFF46494F),amount.coerceIn(0f,1f))

internal val isModernEmber:Boolean
    @Composable @ReadOnlyComposable get()=LocalAccentIndex.current==ColorThemes.MODERN_EMBER

/**
 * One theme's surfaces, darkest first (page, panel, card, focused or raised card, top step), its
 * text, and its focus colours: the pale focus by default, the full accent with Stronger colours.
 */
internal class ThemeLadder(
    val page:Color,val panel:Color,val card:Color,val raised:Color,val top:Color,
    /** Main and secondary text, opaque. */
    val text:Color,val secondary:Color,
    /** The default focus and primary-button fill, and the text and secondary text and icons on it. */
    val pale:Color,val onPale:Color,val paleSecondary:Color,val paleIcon:Color,
    /** The base colour of the state washes (resting, selected, hover, pressed). */
    val wash:Color,
    /** Stronger colours: the theme's full accent for focus, and its text. */
    val accent:Color,val onAccent:Color,
) {
    fun focus(strong:Boolean):Color = if(strong)accent else pale
    fun onFocus(strong:Boolean):Color = if(strong)onAccent else onPale
    fun focusSecondary(strong:Boolean):Color = if(strong)lerp(onAccent,accent,.30f) else paleSecondary
    fun focusIcon(strong:Boolean):Color = if(strong)onAccent else paleIcon
    fun washBase(strong:Boolean):Color = if(strong)accent else wash
}

/** The surface ladders of every colour theme, for night, OLED night and day. */
internal object ThemeLadders {
    /** State wash alphas: resting, selected, hover or secondary-button fill, pressed, chosen. */
    const val RESTING=0x0A/255f
    const val SELECTED=0x0F/255f
    const val HOVER=0x1F/255f
    const val PRESSED=0x33/255f
    const val CHOSEN=0x52/255f
    /** A focused surface while pressed. */
    const val PRESSED_FOCUS=0xCC/255f
    /** A checked or active control track, as a share of its colour. */
    const val TRACK=.26f
    val NightText=Color(0xFFE8EAED)
    val DayText=Color(0xFF1F1F1F)
    val NightDisabled=Color(0x4DFFFFFF)
    val DayDisabled=Color(0x4D1F1F1F)

    private fun night(page:Long,panel:Long,card:Long,raised:Long,top:Long,pale:Long,onPale:Long,wash:Long,accent:Long,onAccent:Long,
        text:Color?=null,secondary:Color?=null,paleSecondary:Color?=null,paleIcon:Color?=null):ThemeLadder {
        val p=Color(panel);val pl=Color(pale);val on=Color(onPale);val ac=Color(accent)
        return ThemeLadder(Color(page),p,Color(card),Color(raised),Color(top),
            text ?: lerp(p,NightText,.95f),secondary ?: lerp(p,NightText,.62f),
            pl,on,paleSecondary ?: lerp(on,pl,.30f),paleIcon ?: lerp(on,ac,.35f),
            Color(wash),ac,Color(onAccent))
    }

    /** Indexed like [Accents]; the retired Blue reads as Ember. */
    private val nights:List<ThemeLadder> by lazy {
        val ember=night(0xFF0F0D0C,0xFF171412,0xFF211C19,0xFF2B2521,0xFF36302B,0xFFFFE2D2,0xFF3A1300,0xFFFFD2BC,0xFFFF7A2F,0xFF2A0E00)
        listOf(
            ember,
            night(0xFF0E0E0F,0xFF151618,0xFF1D1E21,0xFF26282B,0xFF313337,0xFFECEDEF,0xFF1A1B1E,0xFFE9EBEE,0xFFC8CCD4,0xFF16171A),
            ember,
            night(0xFF0C0F0E,0xFF131816,0xFF1A201E,0xFF232B28,0xFF2D3733,0xFFCFF3E1,0xFF00391F,0xFFBDEED5,0xFF34D399,0xFF00281A),
            night(0xFF100D0E,0xFF181316,0xFF211A1E,0xFF2B2227,0xFF362C31,0xFFFFD9E3,0xFF3E0019,0xFFFFC9D7,0xFFFF5C8A,0xFF2E0012),
            night(0xFF0E0E0F,0xFF141516,0xFF1E1F20,0xFF282A2C,0xFF333537,0xFFE4F3FF,0xFF001222,0xFFDFF3FF,0xFF1B6EF3,0xFFFFFFFF,
                text=AndroidTvDashboardColors.Text,secondary=AndroidTvDashboardColors.Muted,
                paleSecondary=AndroidTvDashboardColors.FocusedMuted,paleIcon=AndroidTvDashboardColors.FocusedIcon),
            night(0xFF0E0C0C,0xFF161313,0xFF1F1A1A,0xFF292222,0xFF342C2C,0xFFFFDAD6,0xFF410002,0xFFFFC7C1,0xFFE50914,0xFFFFFFFF),
        )
    }

    /** OLED: a true black page, every other step one lower. */
    private val oleds:List<ThemeLadder> by lazy {
        nights.map { n -> ThemeLadder(Color.Black,n.page,n.panel,n.card,n.raised,n.text,n.secondary,
            n.pale,n.onPale,n.paleSecondary,n.paleIcon,n.wash,n.accent,n.onAccent) }
    }

    /** Day: near-white steps with a touch of the theme's colour, and its deep tone for focus. */
    private val days:List<ThemeLadder> by lazy {
        nights.map { n ->
            val hue=n.accent
            fun step(base:Long,amount:Float)=lerp(Color(base),hue,amount)
            val panel=step(0xFFF5F6F8,.03f)
            val deep=AccentTones.deepen(hue,.30f)
            ThemeLadder(step(0xFFEEF0F3,.04f),panel,step(0xFFFFFFFF,.015f),step(0xFFE4E6EA,.06f),step(0xFFD9DCE1,.08f),
                lerp(panel,DayText,.90f),lerp(panel,DayText,.70f),
                deep,Color.White,lerp(Color.White,deep,.25f),Color.White,
                deep,AccentTones.deepen(hue,0f),Color.White)
        }
    }

    fun of(index:Int,day:Boolean,oled:Boolean):ThemeLadder {
        val i=ColorThemes.normalize(index)
        return when { day->days[i]; oled->oleds[i]; else->nights[i] }
    }
}

/**
 * #847: the black behind text on artwork comes in Google TV's three fixed strengths, so text reads
 * the same on the hero, title pages, cards and panels.
 */
internal object Scrims {
    const val LIGHT = .30f
    const val MEDIUM = .72f
    const val STRONG = .80f
    val Light = Color.Black.copy(alpha = LIGHT)
    val Medium = Color.Black.copy(alpha = MEDIUM)
    val Strong = Color.Black.copy(alpha = STRONG)
}

/** Text badges coloured by what they say, the same in every theme; other tags take a neutral wash. */
internal object TextBadgeColors {
    /** Fill and text for [meaning], or null for the neutral wash. */
    fun of(meaning:app.ember.tv.data.BadgeMeaning):Pair<Color,Color>? = when(meaning) {
        app.ember.tv.data.BadgeMeaning.RESOLUTION->Color(0xFFC2E7FF) to Color(0xFF004A77)
        app.ember.tv.data.BadgeMeaning.HDR->Color(0xFFFFE7A8) to Color(0xFF4A3400)
        app.ember.tv.data.BadgeMeaning.AUDIO->Color(0xFFE9DDFF) to Color(0xFF381E72)
        app.ember.tv.data.BadgeMeaning.NEW->Color(0xFFC4EED0) to Color(0xFF0F5223)
        app.ember.tv.data.BadgeMeaning.LIVE->Color(0xFFF9DEDC) to Color(0xFF8C1D18)
        app.ember.tv.data.BadgeMeaning.OTHER->null
    }
    fun neutral(day:Boolean):Pair<Color,Color> = (if(day)ThemeLadders.DayText else ThemeLadders.NightText).let {
        it.copy(alpha=ThemeLadders.HOVER) to it.copy(alpha=.95f)
    }
    fun of(text:String,day:Boolean):Pair<Color,Color> = of(app.ember.tv.data.BadgeMeaning.of(text)) ?: neutral(day)
    val Live:Pair<Color,Color> get()=of(app.ember.tv.data.BadgeMeaning.LIVE)!!
    val New:Pair<Color,Color> get()=of(app.ember.tv.data.BadgeMeaning.NEW)!!
}

/** Pure palette construction also applies to player windows and is contrast-testable. */
internal fun emberColorScheme(accentIndex:Int,day:Boolean,oled:Boolean):androidx.tv.material3.ColorScheme {
    val accent=Accents.getOrElse(accentIndex){Accents[0]}.second
    val steps=ThemeLadders.of(accentIndex,day,oled)
    val line=if(day)ThemeLadders.DayText else ThemeLadders.NightText
    if(accentIndex==ColorThemes.CINEMA_RED && !day)return darkColorScheme(
        primary=Color(0xFFE50914),onPrimary=Color.White,
        primaryContainer=Color(0xFF4B1018),onPrimaryContainer=EmberXColors.Text,
        secondary=EmberXColors.Secondary,onSecondary=EmberXColors.Background,
        secondaryContainer=EmberXColors.Selected,onSecondaryContainer=EmberXColors.Text,
        background=steps.page,onBackground=EmberXColors.Text,
        surface=steps.card,onSurface=EmberXColors.Text,
        surfaceVariant=steps.raised,onSurfaceVariant=EmberXColors.Secondary,
        tertiary=Color(0xFFF5C518),onTertiary=Color.Black,
        border=line.copy(alpha=.12f),borderVariant=line.copy(alpha=.10f),
    )
    if(accentIndex==ColorThemes.SHADOW_EMBER) return if(day) lightColorScheme(
        primary=steps.pale,onPrimary=Color.White,
        primaryContainer=Color(0xFFDDE1E6),onPrimaryContainer=ShadowEmberColors.OnFocus,
        secondary=Color(0xFF535B66),onSecondary=Color.White,
        secondaryContainer=Color(0xFFE0E3E8),onSecondaryContainer=Color(0xFF242930),
        tertiary=Color(0xFF4D5C62),onTertiary=Color.White,
        tertiaryContainer=Color(0xFFDAE4E7),onTertiaryContainer=Color(0xFF1D2B30),
        background=steps.page,onBackground=ShadowEmberColors.OnFocus,
        surface=steps.card,onSurface=ShadowEmberColors.OnFocus,
        surfaceVariant=steps.raised,onSurfaceVariant=Color(0xFF454B54),
        border=line.copy(alpha=.12f),borderVariant=line.copy(alpha=.10f),
    ) else darkColorScheme(
        primary=ShadowEmberColors.Focus,onPrimary=ShadowEmberColors.OnFocus,
        primaryContainer=Color(0xFF41454C),onPrimaryContainer=Color(0xFFE6E9ED),
        secondary=Color(0xFFC1C7CF),onSecondary=Color(0xFF252A32),
        secondaryContainer=Color(0xFF3D434C),onSecondaryContainer=Color(0xFFE0E5EB),
        tertiary=Color(0xFFBDC9CE),onTertiary=Color(0xFF233137),
        tertiaryContainer=Color(0xFF39474D),onTertiaryContainer=Color(0xFFDEE9ED),
        background=steps.page,onBackground=ThemeLadders.NightText,
        surface=steps.card,onSurface=ThemeLadders.NightText,
        surfaceVariant=steps.raised,onSurfaceVariant=ShadowEmberColors.Muted,
        border=line.copy(alpha=.12f),borderVariant=line.copy(alpha=.10f),
    )
    if(accentIndex==ColorThemes.MODERN_EMBER) return if(day) lightColorScheme(
        primary=steps.pale,onPrimary=Color.White,
        primaryContainer=Color(0xFFD6E2F7),onPrimaryContainer=Color(0xFF14284A),
        secondary=Color(0xFF4D5D7A),onSecondary=Color.White,
        secondaryContainer=Color(0xFFDCE4F2),onSecondaryContainer=Color(0xFF1D2A40),
        tertiary=Color(0xFF2559C4),onTertiary=Color.White,
        tertiaryContainer=Color(0xFFD8E4FB),onTertiaryContainer=Color(0xFF0F2A5C),
        background=steps.page,onBackground=ThemeLadders.DayText,
        surface=steps.card,onSurface=ThemeLadders.DayText,
        surfaceVariant=steps.raised,onSurfaceVariant=Color(0xFF46536B),
        border=line.copy(alpha=.12f),borderVariant=line.copy(alpha=.10f),
    ) else darkColorScheme(
        primary=ModernEmberColors.Focus,onPrimary=ModernEmberColors.OnFocus,
        primaryContainer=Color(0xFF2F3B55),onPrimaryContainer=Color(0xFFE3EAF7),
        secondary=ModernEmberColors.PaleBlue,onSecondary=Color(0xFF1C2B45),
        secondaryContainer=Color(0xFF34405A),onSecondaryContainer=Color(0xFFDDE5F5),
        tertiary=ModernEmberColors.Blue,onTertiary=Color(0xFF0A1630),
        tertiaryContainer=Color(0xFF223C6E),onTertiaryContainer=Color(0xFFD6E3FF),
        background=steps.page,onBackground=ThemeLadders.NightText,
        surface=steps.card,onSurface=ThemeLadders.NightText,
        surfaceVariant=steps.raised,onSurfaceVariant=ModernEmberColors.Muted,
        border=line.copy(alpha=.12f),borderVariant=line.copy(alpha=.10f),
    )
    // Ember, Blue, Green, Rose (#150), and Red by day.
    val turn=AccentTones.turned(accent,38f)
    if(day) {
        val deep=AccentTones.deepen(accent)
        val third=AccentTones.deepen(turn,.30f)
        return lightColorScheme(
            primary=deep,onPrimary=Color.White,
            primaryContainer=lerp(Color.White,accent,.20f),onPrimaryContainer=lerp(accent,Color.Black,.72f),
            secondary=AccentTones.deepen(lerp(deep,Color(0xFF4A4F57),.45f),0f),onSecondary=Color.White,
            secondaryContainer=lerp(Color(0xFFF3F3F3),accent,.12f),onSecondaryContainer=lerp(accent,Color.Black,.74f),
            tertiary=third,onTertiary=Color.White,
            tertiaryContainer=lerp(Color.White,turn,.18f),onTertiaryContainer=lerp(turn,Color.Black,.74f),
            background=steps.page,onBackground=ThemeLadders.DayText,
            surface=steps.card,onSurface=ThemeLadders.DayText,
            surfaceVariant=steps.raised,onSurfaceVariant=Color(0xFF45484E),
            border=line.copy(alpha=.12f),borderVariant=line.copy(alpha=.10f),
        )
    }
    val row=ThemeLadders.of(accentIndex,day=false,oled=false).card
    val third=lerp(turn,Color.White,.35f)
    return darkColorScheme(
        primary=accent,onPrimary=AccentTones.ink(accent),
        primaryContainer=lerp(row,accent,.30f),onPrimaryContainer=lerp(accent,Color.White,.82f),
        secondary=lerp(accent,Color.White,.45f),onSecondary=AccentTones.ink(accent),
        secondaryContainer=lerp(row,accent,.18f),onSecondaryContainer=lerp(accent,Color.White,.86f),
        tertiary=third,onTertiary=AccentTones.ink(third),
        tertiaryContainer=lerp(row,turn,.24f),onTertiaryContainer=lerp(turn,Color.White,.84f),
        background=steps.page,onBackground=ThemeLadders.NightText,
        surface=steps.card,onSurface=ThemeLadders.NightText,
        surfaceVariant=steps.raised,onSurfaceVariant=lerp(Color(0xFFC4C7CC),accent,.08f),
        border=line.copy(alpha=.12f),borderVariant=line.copy(alpha=.10f),
    )
}

/** The phone setup page is always dark, so it takes the theme's night accent even in the day theme (#156). */
internal fun phonePageAccent(accentIndex: Int): String {
    val c = emberColorScheme(accentIndex, day = false, oled = false).primary
    fun part(v: Float) = (v * 255f + .5f).toInt().coerceIn(0, 255)
    return String.format(java.util.Locale.ROOT, "#%02X%02X%02X", part(c.red), part(c.green), part(c.blue))
}
