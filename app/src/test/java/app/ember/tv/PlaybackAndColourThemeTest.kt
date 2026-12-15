package app.ember.tv

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.ember.tv.data.*
import app.ember.tv.ui.*
import org.junit.Assert.*
import org.junit.Test

class PlaybackAndColourThemeTest {
    private fun stream(quality:String="4K",hdr:String="DV",audio:String="Atmos",server:String?=null)=StreamOption(
        addonName=if(server==null)"Test add-on" else "Plex",name="Source",title="Source",
        url="https://example.test/video",infoHash=null,fileIdx=null,quality=quality,hdr=hdr,codec="HEVC",audio=audio,
        source="",releaseGroup="",sizeGb=10.0,seeders=null,cached=true,serverRef=server)

    @Test fun noSourceIsDisabledAndCheckingIsDifferentFromConfirmedEmpty() {
        val empty=detailsPlaybackPresentation("Resume 00:01:39",DetailsPlaybackTarget.CHOOSE,null,MediaSourcePresentation(0,false),null)
        assertFalse(empty.enabled)
        assertEquals("No source available",empty.label)
        assertNull(empty.detail)
        val checking=detailsPlaybackPresentation("Play",DetailsPlaybackTarget.CHOOSE,null,MediaSourcePresentation(0,true),null)
        assertFalse(checking.enabled)
        assertEquals("Finding sources…",checking.label)
    }

    @Test fun arrivingAddOnSourceEnablesResumeAndShowsItsActualOptions() {
        val source=stream()
        val target=detailsPlaybackTarget(true,true,0,true)
        val action=detailsPlaybackPresentation("Resume 00:01:39",target,source,MediaSourcePresentation(1,true),null)
        assertEquals(DetailsPlaybackTarget.SOURCE,target)
        assertTrue(action.enabled)
        assertEquals("Resume 00:01:39",action.label)
        assertEquals("Test add-on · 4K · DV · Atmos",action.detail)
        assertEquals("Test add-on",detailsPlaybackPresentation("Play",target,stream("","",""),MediaSourcePresentation(1,false),null).detail)
    }

    @Test fun manualModeAndRulesRejectingAutomaticChoiceKeepTheSourceChooserAvailable() {
        val source=stream()
        assertNull(PlayPicker.pick(listOf(source),emptyList(),PlayRules(maxQuality="HD")))
        for(automatic in listOf(false,true)) {
            val target=detailsPlaybackTarget(automatic,false,0,false)
            val action=detailsPlaybackPresentation("Play",target,null,MediaSourcePresentation(2,false),null)
            assertEquals(DetailsPlaybackTarget.CHOOSE,target)
            assertTrue(action.enabled)
            assertEquals("Choose a source · 2 options",action.detail)
        }
        val manual=detailsPlaybackPresentation("Play",detailsPlaybackTarget(false,true,0,false),source,MediaSourcePresentation(1,false),null)
        assertEquals("Choose a source · 1 option",manual.detail)
    }

    @Test fun singleInstalledServiceRetainsPlaybackAndShowsItsName() {
        val target=detailsPlaybackTarget(true,false,1,false,true)
        val action=detailsPlaybackPresentation("Play",target,null,MediaSourcePresentation(1,false),"Service")
        assertEquals(DetailsPlaybackTarget.SERVICE,target)
        assertTrue(action.enabled)
        assertEquals("Open in Service",action.label)
        assertEquals(null,action.detail)
    }

    @Test fun bestSourceStillHonoursServerPriorityAndQualityCap() {
        val addon=stream()
        val server=stream("FHD",server="server|item")
        assertEquals(server,PlayPicker.pick(listOf(addon),listOf(server),PlayRules()))
        assertEquals(addon,PlayPicker.pick(listOf(addon),listOf(server),PlayRules(serverFirst=false)))
        assertEquals(server,PlayPicker.pick(listOf(addon),listOf(server),PlayRules(maxQuality="FHD")))
    }

    @Test fun modernPaletteIsAppendedWithoutChangingSavedColoursOrBrandAliases() {
        assertEquals(listOf("Ember","Charcoal","Blue","Green","Rose"),Accents.take(5).map{it.first})
        assertEquals("Android TV",Accents[ColorThemes.MODERN_EMBER].first)
        for(i in listOf(0,1,3,4))assertEquals(i,ColorThemes.artworkIndex(i))
        // #208: Blue is no longer offered; it keeps its place and reads as Ember.
        assertEquals(0,ColorThemes.normalize(ColorThemes.RETIRED_BLUE));assertEquals(0,ColorThemes.artworkIndex(ColorThemes.RETIRED_BLUE))
        assertFalse(ColorThemes.offered(2));assertTrue((0..ColorThemes.LAST).filter {it!=2}.all(ColorThemes::offered))
        assertFalse(app.ember.tv.ui.SettingDefinitions.colourTheme.options.any {it.second=="Blue"})
        assertEquals(2,ColorThemes.artworkIndex(ColorThemes.MODERN_EMBER))
        // #150: the page keeps Ember's near-black with only a faint touch of its orange.
        val page=emberColorScheme(0,false,false).background
        assertTrue(page.red>=page.blue && page.luminance()<.012f)
        assertEquals(Color(0xFFFF7A2F),emberColorScheme(0,false,false).primary)
    }

    private fun contrast(a:Color,b:Color):Double {
        val x=a.luminance().toDouble();val y=b.luminance().toDouble()
        return (maxOf(x,y)+.05)/(minOf(x,y)+.05)
    }

    @Test fun modernDayNightAndOledKeepReadableTextAndDistinctColourSurfaces() {
        for(day in listOf(false,true))for(oled in listOf(false,true)) {
            val c=emberColorScheme(ColorThemes.MODERN_EMBER,day,oled)
            listOf(c.onBackground to c.background,c.onSurface to c.surface,c.onSurfaceVariant to c.surfaceVariant,
                c.onPrimary to c.primary,c.onSecondary to c.secondary,c.onTertiary to c.tertiary,
                c.onPrimaryContainer to c.primaryContainer,c.onSecondaryContainer to c.secondaryContainer,
                c.onTertiaryContainer to c.tertiaryContainer).forEach { (text,background)->assertTrue("Contrast ${contrast(text,background)}",contrast(text,background)>=4.5) }
            assertNotEquals(c.primary,c.secondary)
            assertNotEquals(c.secondary,c.tertiary)
            if(day)assertEquals(ModernEmberColors.DayBackground,c.background)
            else assertEquals(if(oled)Color.Black else ModernEmberColors.Background,c.background)
        }
    }

    @Test fun shadowEmberReusesTheSavedGreySlotAndSearchFindsItsNewName() {
        assertEquals(1,ColorThemes.SHADOW_EMBER)
        assertEquals(1,ColorThemes.artworkIndex(ColorThemes.SHADOW_EMBER))
        assertEquals("Charcoal",Accents[ColorThemes.SHADOW_EMBER].first)
        assertEquals("accent_colour",SettingDefinitions.matching("Charcoal").single().id)
        assertEquals("accent_colour",SettingDefinitions.matching("Shadow Ember").single().id)
        assertEquals("accent_colour",SettingDefinitions.matching("dark grey").single().id)
        assertEquals("1",SettingDefinitions.colourTheme.options.single {it.second=="Charcoal"}.first)
        assertTrue(ShadowEmberColors.Accent.luminance()<Color(0xFFB0A49C).luminance())
    }

    @Test fun shadowDayNightAndOledKeepAllPaletteRolesReadable() {
        for(day in listOf(false,true))for(oled in listOf(false,true)) {
            val c=emberColorScheme(ColorThemes.SHADOW_EMBER,day,oled)
            listOf(c.onBackground to c.background,c.onSurface to c.surface,c.onSurfaceVariant to c.surfaceVariant,
                c.onPrimary to c.primary,c.onSecondary to c.secondary,c.onTertiary to c.tertiary,
                c.onPrimaryContainer to c.primaryContainer,c.onSecondaryContainer to c.secondaryContainer,
                c.onTertiaryContainer to c.tertiaryContainer).forEach {(text,background)->
                assertTrue("Shadow contrast ${contrast(text,background)}",contrast(text,background)>=4.5)
            }
            if(!day) {
                assertEquals(if(oled)Color.Black else ShadowEmberColors.Background,c.background)
                assertTrue(c.surface.luminance()<.025f)
                assertTrue(c.surfaceVariant.luminance()>c.surface.luminance())
            }
        }
    }

    @Test fun shadowSettingsTintsStayDarkWithoutLosingTextContrast() {
        for(oled in listOf(false,true))for(amount in listOf(0f,.05f,.18f,.24f,.34f,1f)) {
            val dark=shadowSurfaceTint(amount,false,oled)
            assertTrue(contrast(Color(0xFFE8EAED),dark)>=4.5)
            assertTrue(dark.luminance()<.08f)
            assertTrue(contrast(Color(0xFF1F1F1F),shadowSurfaceTint(amount,true,oled))>=4.5)
        }
    }

    @Test fun colourSearchAndBothSettingsMenusShareTheSavedThemeChoice() {
        val hit=SettingDefinitions.matching("Android TV").single()
        assertEquals("accent_colour",hit.id)
        // #148: every old theme name still finds the setting.
        for(old in listOf("Shadow Ember","Blue ember","Green flame","Rose ember","Modern Ember","Cinema red"))
            assertEquals(old,"accent_colour",SettingDefinitions.matching(old).single().id)
        assertTrue(hit.id in appearanceKeys("modern"))
        assertTrue(hit.id in appearanceKeys("light"))
        assertEquals(ColorThemes.MODERN_EMBER.toString(),hit.options.single{it.second=="Android TV"}.first)
    }

    @Test fun mediaButtonsUseNavigationFocusAndSelectionWithoutFillingDisabledActions() {
        for(focus in listOf(ModernEmberColors.Focus,ModernEmberColors.DayPrimary)) {
            val selection=focus.copy(alpha=.34f)
            assertEquals(androidx.compose.ui.graphics.Color.Transparent,detailsActionFill(true,false,false,focus,selection))
            assertEquals(focus,detailsActionFill(true,true,false,focus,selection))
            assertEquals(selection,detailsActionFill(true,false,true,focus,selection))
            assertEquals(androidx.compose.ui.graphics.Color.Transparent,detailsActionFill(false,true,true,focus,selection))
        }
    }

    private fun hsv(color:Color):FloatArray {
        val r=color.red;val g=color.green;val b=color.blue
        val max=maxOf(r,g,b);val d=max-minOf(r,g,b)
        val h=when {d==0f->0f;max==r->60f*(((g-b)/d)%6f);max==g->60f*((b-r)/d+2f);else->60f*((r-g)/d+4f)}
        return floatArrayOf((h+360f)%360f,if(max==0f)0f else d/max,max)
    }

    @Test fun androidTvFollowsGoogleTvsSystemColours() {
        // #802: Home and Dashboard use separate colors from the launcher resources.
        val c=emberColorScheme(ColorThemes.MODERN_EMBER,day=false,oled=false)
        assertEquals(Color(0xFF0E0E0F),c.background)
        assertEquals(Color(0xFFE8EAED),c.primary)
        assertEquals(Color(0xFF0E0E0F),c.onPrimary)
        assertEquals(Color(0x1AE8EAED),ModernEmberColors.NavigationSelected)
        assertEquals(Color(0xB2E8EAED),ModernEmberColors.NavigationIdleText)
        assertEquals(Color(0xFF131D23),AndroidTvDashboardColors.Panel)
        assertEquals(Color(0x0ADFF3FF),AndroidTvDashboardColors.Resting)
        assertEquals(Color(0x0FDFF3FF),AndroidTvDashboardColors.Selected)
        assertEquals(Color(0xFFE4F3FF),AndroidTvDashboardColors.Focus)
        assertEquals(Color(0xFF001222),AndroidTvDashboardColors.OnFocus)
        assertTrue(contrast(AndroidTvDashboardColors.FocusedMuted, AndroidTvDashboardColors.Focus) >= 4.5)
        assertTrue(contrast(AndroidTvDashboardColors.Muted, AndroidTvDashboardColors.Panel) >= 4.5)
        for(panel in listOf(c.surface,c.surfaceVariant,c.primaryContainer,c.secondaryContainer)) {
            val h=hsv(panel)
            assertTrue("navy, not purple: ${h[0]}",h[0] in 212f..228f)
            assertTrue("dark",h[2]<.36f)
        }
        assertTrue(c.surface.luminance()>c.background.luminance())
        assertTrue(c.surfaceVariant.luminance()>c.surface.luminance())
        assertTrue("focus pill is near white",ModernEmberColors.Focus.luminance()>.75f)
        assertTrue(contrast(ModernEmberColors.OnFocus,ModernEmberColors.Focus)>=7.0)
        val blue=hsv(ModernEmberColors.Blue)
        assertTrue("selection is Google blue: ${blue[0]}",blue[0] in 212f..228f)
        assertEquals(ModernEmberColors.Blue,c.tertiary)
        assertTrue("search glow stays navy",hsv(SearchGlow.GoogleNavy)[0] in 212f..228f)
        for(day in listOf(false,true))for(role in emberColorScheme(ColorThemes.MODERN_EMBER,day,false).let {listOf(it.secondary,it.secondaryContainer,it.tertiaryContainer)})
            assertTrue("no violet left: ${hsv(role)[0]}",hsv(role)[0] !in 245f..300f)
    }

    @Test fun accentThemesDeriveEveryRoleFromTheirOwnColour() {
        // #150: Ember, Blue, Green and Rose no longer fall back to the library's purple secondary and containers.
        for(index in listOf(0,2,3,4))for(day in listOf(false,true))for(oled in listOf(false,true)) {
            val c=emberColorScheme(index,day,oled)
            listOf(c.onBackground to c.background,c.onSurface to c.surface,c.onSurfaceVariant to c.surfaceVariant,
                c.onPrimary to c.primary,c.onSecondary to c.secondary,c.onTertiary to c.tertiary,
                c.onPrimaryContainer to c.primaryContainer,c.onSecondaryContainer to c.secondaryContainer,
                c.onTertiaryContainer to c.tertiaryContainer).forEach {(text,background)->
                assertTrue("${Accents[index].first} day=$day oled=$oled contrast ${contrast(text,background)}",contrast(text,background)>=4.5)
            }
            val accent=hsv(Accents[index].second)[0]
            for(role in listOf(c.secondary,c.primaryContainer,c.secondaryContainer)) {
                val turn=kotlin.math.abs(hsv(role)[0]-accent).let {minOf(it,360f-it)}
                assertTrue("${Accents[index].first}: ${hsv(role)[0]} follows the accent $accent",turn<20f)
            }
            if(!day && !oled) {
                assertTrue(c.surface.luminance()<.025f)
                assertTrue(c.surfaceVariant.luminance()>c.surface.luminance())
            }
        }
        // Charcoal stays neutral.
        val charcoal=emberColorScheme(ColorThemes.SHADOW_EMBER,false,false)
        assertTrue(hsv(charcoal.surface)[1]<.18f)
    }

    @Test fun glassTakesATouchOfTheAccentOnlyInTheAccentThemes() {
        // #155
        // Blue (2) is no longer offered (#208).
        for(index in listOf(0,3,4))for(oled in listOf(false,true)) {
            val glass=AccentTones.glass(index,oled)!!
            assertTrue(glass.luminance()<.03f)
            val turn=kotlin.math.abs(hsv(glass)[0]-hsv(Accents[index].second)[0]).let {minOf(it,360f-it)}
            assertTrue("${Accents[index].first} glass leans to its accent: ${hsv(glass)[0]}",turn<40f)
        }
        for(index in listOf(ColorThemes.SHADOW_EMBER,ColorThemes.MODERN_EMBER,ColorThemes.CINEMA_RED))assertNull(AccentTones.glass(index,false))
    }

    @Test fun thePhonePageUsesEachThemesNightAccent() {
        // #156: near-black text sits on it, whatever the TV's day or night theme.
        for(index in Accents.indices) {
            val hex=phonePageAccent(index)
            assertTrue(hex,Regex("#[0-9A-F]{6}").matches(hex))
            val accent=emberColorScheme(index,false,false).primary
            assertTrue("${Accents[index].first} $hex",contrast(Color(0xFF111111),accent)>=3.0)
        }
        assertEquals("#FF7A2F",phonePageAccent(0))
    }
}
