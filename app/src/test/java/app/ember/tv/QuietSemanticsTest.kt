package app.ember.tv

import app.ember.tv.ui.QuietSemantics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #755: the screen description is left out only for Ember's own service and known launchers'. */
class QuietSemanticsTest {
    private val me = "app.ember.tv"

    @Test fun onlyEmbersOwnServiceIsQuiet() = assertTrue(QuietSemantics.onlyQuietServices(me, listOf(me, me), false))
    @Test fun aLauncherServiceIsQuiet() = assertTrue(QuietSemantics.onlyQuietServices(me, listOf(me, "com.spocky.projengmenu"), false))
    @Test fun aScreenReaderGetsTheScreen() = assertFalse(QuietSemantics.onlyQuietServices(me, listOf(me, "com.google.android.marvin.talkback"), false))
    @Test fun touchExplorationGetsTheScreen() = assertFalse(QuietSemantics.onlyQuietServices(me, listOf(me), true))
    @Test fun noServicesMeansNothingToQuiet() = assertFalse(QuietSemantics.onlyQuietServices(me, emptyList(), false))
    @Test fun readsTheSystemList() = assertEquals(listOf(me, "a.b"),
        QuietSemantics.packagesIn("app.ember.tv/app.ember.tv.home.HomeButtonService:a.b/.S"))
}
