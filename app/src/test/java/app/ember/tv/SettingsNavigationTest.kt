package app.ember.tv

import app.ember.tv.ui.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SettingsNavigationTest {
    @Test fun categoryTopicsRetainEveryExistingPageExactlyOnce() {
        val pages=SettingsCategory.entries.flatMap {it.pages}+SettingsTab.SEARCH
        // #164: pages that joined another are reached through the page that holds them.
        assertEquals(SettingsTab.entries.filterNot {it.merged}.toSet(),pages.toSet())
        // #463: pages that belong together share one.
        assertEquals(setOf(SettingsTab.HOME_ROWS,SettingsTab.HOME_TOOLS,SettingsTab.SCREENSAVER,SettingsTab.WEATHER,SettingsTab.TOP_MENU,SettingsTab.PERFORMANCE,
            SettingsTab.WATCH_STATUS,SettingsTab.STREMIO,SettingsTab.CATALOGS,SettingsTab.STREAMING,SettingsTab.CACHE),
            SettingsTab.entries.filter {it.merged}.toSet())
        SettingsTab.entries.filter {it.merged}.forEach {page->assertFalse(page.host.merged);assertEquals(page.group,page.host.group)}
        assertEquals(pages.size,pages.distinct().size)
        assertEquals(8,SettingsCategory.entries.size)
    }
    @Test fun externalDestinationsOpenTheirPageInTheCorrectCategory() {
        SettingsTab.entries.forEach {page->
            val location=SettingsLocation.jump(page.name)!!
            assertEquals(page.host,location.page)
            assertEquals(page.group,location.category.representative.group)
        }
        assertNull(SettingsLocation.jump("removed-page"))
    }
    @Test fun compactAllSettingsOpensTheOverviewAndSearchOpensItsPage() {
        assertEquals(SettingsLocation(),SettingsLocation.jump(SettingsLocation.OVERVIEW))
        assertEquals(SettingsTab.SEARCH,SettingsLocation.category(SettingsCategory.SEARCH).page)
        assertNull(SettingsLocation.category(SettingsCategory.LOOK).page)
    }
    @Test fun backFromEveryTopicReturnsToItsOwnCategoryWithoutLosingThePageIdentity() {
        SettingsTab.entries.filter {it!=SettingsTab.SEARCH}.forEach {page->
            val location=SettingsLocation.open(page)
            assertEquals(SettingsLocation(location.category),location.topics())
            assertTrue(page.host in location.topics()!!.category.pages)
        }
        assertNull(SettingsLocation.open(SettingsTab.SEARCH).topics())
        assertNull(SettingsLocation().topics())
    }
    @Test fun restoredPageDeterminesCategoryAndInvalidSavedRoutesHaveASafeFallback() {
        assertEquals(SettingsLocation.open(SettingsTab.SERVERS),SettingsLocation.restore("GENERAL","SERVERS"))
        assertEquals(SettingsLocation(SettingsCategory.PLAYBACK),SettingsLocation.restore("PLAYBACK","old-page"))
        assertEquals(SettingsLocation(),SettingsLocation.restore("old-category","old-page"))
        assertEquals(SettingsLocation.open(SettingsTab.SEARCH),SettingsLocation.restore("SEARCH",""))
    }
    @Test fun relatedSettingsShareACategory() {
        // #463: seven groups by task.
        assertEquals(listOf(SettingsCategory.SEARCH,SettingsCategory.HOME,SettingsCategory.LOOK,SettingsCategory.PLAYBACK,SettingsCategory.SOURCES,
            SettingsCategory.ACCOUNTS,SettingsCategory.SYSTEM,SettingsCategory.ABOUT),SettingsCategory.entries)
        assertEquals(listOf(SettingsTab.WIDGETS,SettingsTab.LIGHT_HOME,SettingsTab.HOME_EXTRAS),SettingsCategory.HOME.pages)
        assertEquals(listOf(SettingsTab.APPEARANCE,SettingsTab.POSTERS,SettingsTab.SIZE),SettingsCategory.LOOK.pages)
        assertEquals(listOf(SettingsTab.PLAYER,SettingsTab.PLAY_BUTTON,SettingsTab.HIDE_SOURCES,SettingsTab.AUDIO_VIDEO,SettingsTab.SUBTITLES),SettingsCategory.PLAYBACK.pages)
        assertEquals(listOf(SettingsTab.ADDONS,SettingsTab.DISCOVER,SettingsTab.METADATA,SettingsTab.LIVE),SettingsCategory.SOURCES.pages)
        assertEquals(listOf(SettingsTab.PROFILES,SettingsTab.TRACKERS,SettingsTab.SERVERS,SettingsTab.KEYS),SettingsCategory.ACCOUNTS.pages)
        // #705: Remote and System access are pages of their own again.
        assertEquals(listOf(SettingsTab.DEFAULT_HOME,SettingsTab.REMOTE,SettingsTab.SYSTEM_ACCESS,SettingsTab.DEVICE_TOOLS,SettingsTab.PHONE,SettingsTab.BACKUP,SettingsTab.FEATURES,SettingsTab.DEBUG),SettingsCategory.SYSTEM.pages)
        assertEquals(SettingsTab.WIDGETS,SettingsLocation.open(SettingsTab.HOME_TOOLS).page)
        assertEquals(SettingsTab.SIZE,SettingsLocation.open(SettingsTab.PERFORMANCE).page)
        assertEquals(SettingsTab.PLAYER,SettingsLocation.open(SettingsTab.WATCH_STATUS).page)
        assertEquals(SettingsTab.PLAY_BUTTON,SettingsLocation.open(SettingsTab.STREMIO).page)
        assertEquals(SettingsTab.METADATA,SettingsLocation.open(SettingsTab.STREAMING).page)
        assertEquals(SettingsTab.SYSTEM_ACCESS,SettingsLocation.open(SettingsTab.SYSTEM_ACCESS).page)
        assertEquals(SettingsTab.UPDATES,SettingsLocation.open(SettingsTab.UPDATES).page)
        assertEquals("Settings › Watching › Choosing a stream",SettingsTab.STREMIO.path)
        assertEquals(SettingsTab.REMOTE,SettingsLocation.jump("REMOTE")!!.page);assertEquals(SettingsTab.ADDONS,SettingsLocation.open(SettingsTab.CATALOGS).page)
        assertEquals(SettingsTab.HOME_EXTRAS,SettingsLocation.restore("HOME","SCREENSAVER").page)
        assertTrue(SettingsMerges.diagnosticsKeys.containsAll(CACHE_KEYS));assertEquals(0,SettingsMerges.diagnosticsKeys.indexOf(CACHE_KEYS.first()))
        assertEquals(SettingsMerges.diagnosticsKeys.size,SettingsMerges.diagnosticsKeys.distinct().size)
        assertEquals(SettingsCategory.SYSTEM,SettingsCategory.of(SettingsTab.DEFAULT_HOME))
        assertEquals(SettingsCategory.HOME,SettingsCategory.of(SettingsTab.WEATHER))
        assertEquals(SettingsCategory.HOME,SettingsCategory.of(SettingsTab.SCREENSAVER))
        assertEquals(SettingsCategory.LOOK,SettingsCategory.of(SettingsTab.POSTERS))
        assertEquals(SettingsCategory.PLAYBACK,SettingsCategory.of(SettingsTab.AUDIO_VIDEO))
        // About and Legal have their own section (#67).
        assertEquals(SettingsCategory.ABOUT,SettingsCategory.of(SettingsTab.LEGAL))
        assertEquals(SettingsCategory.ABOUT,SettingsCategory.of(SettingsTab.ABOUT))
        assertEquals(listOf(SettingsTab.ABOUT,SettingsTab.LEGAL,SettingsTab.UPDATES),SettingsCategory.ABOUT.pages)
        // Every page is in the search index.
        assertEquals(SettingsTab.entries.toSet()-SettingsTab.SEARCH,SETTINGS_INDEX.map {it.first}.toSet())
    }
    @Test fun advancedIptvSearchTargetsTheDisclosureInsteadOfOnlyThePageTop() {
        val hit=SettingDefinitions.matching("user agent").single()
        assertEquals(SettingsTab.LIVE,hit.tab)
        assertEquals("iptv-advanced",hit.id)
    }
    @Test fun delayedLazyFocusRetriesAfterLayoutWithoutInvokingTheFallback()=runBlocking {
        var attempts=0;var frames=0;var fallback=false
        assertTrue(requestSettingsFocus({++attempts==2},{frames++},{fallback=true}))
        assertEquals(2,attempts);assertEquals(2,frames);assertFalse(fallback)
    }
    @Test fun unavailableFocusHasABoundedRetryAndReturnsToAnExistingControl()=runBlocking {
        var attempts=0;var fallback=false
        assertFalse(requestSettingsFocus({attempts++;error("not attached")},{},{fallback=true}))
        assertEquals(3,attempts);assertTrue(fallback)
    }
    @Test fun staleSidebarRestorationCannotUndoPageOrTopicFocusHandoffs() {
        val detail=SettingsLocation.open(SettingsTab.APPEARANCE)
        val overview=detail.topics()!!
        assertEquals(detail,detail.fromSidebar(SettingsCategory.SEARCH,true))
        assertEquals(overview,overview.fromSidebar(SettingsCategory.SEARCH,true))
        assertEquals(detail,detail.fromSidebar(SettingsCategory.LOOK,false))
        assertEquals(SettingsLocation.open(SettingsTab.SEARCH),overview.fromSidebar(SettingsCategory.SEARCH,false))
    }
}
