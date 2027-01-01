package app.ember.tv

import app.ember.tv.home.DefaultHome
import app.ember.tv.system.Lighter
import app.ember.tv.system.TuneUp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TuneUpTest {
    @Test fun theSetupAppOwningTheWifiIsSeen() {
        assertEquals(true, TuneUp.setupOwnsWifi("cname=${DefaultHome.SETUP_WRAITH}\ncname=android.uid.system:1000\n"))
        assertEquals(false, TuneUp.setupOwnsWifi("cname=android.uid.system:1000\n"))
        assertNull(TuneUp.setupOwnsWifi(null))
        assertNull(TuneUp.setupOwnsWifi("  "))
    }

    @Test fun keepingCastingLeavesTheSetupAppOn() {
        val stock = listOf("com.google.android.apps.tv.launcherx", DefaultHome.SETUP_WRAITH)
        assertEquals(listOf("com.google.android.apps.tv.launcherx"), TuneUp.homesOff(stock, TuneUp.Home.KEEP_CAST))
        assertEquals(stock, TuneUp.homesOff(stock, TuneUp.Home.BOTH_OFF))
        assertTrue(TuneUp.homesOff(stock, TuneUp.Home.LEAVE).isEmpty())
    }

    @Test fun theVoiceAssistantAndScreenReaderAreNeverTickedForYou() {
        val ticked = TuneUp.recommended(Lighter.EXTRAS)
        assertFalse("com.google.android.katniss" in ticked)
        assertFalse("com.google.android.marvin.talkback" in ticked)
        assertTrue("com.google.android.feedback" in ticked)
    }

    @Test fun everyExtraIsListedOnceWithAPlainPackageName() {
        val all = Lighter.EXTRAS.flatMap { it.all }
        assertEquals(all.size, all.toSet().size)
        assertTrue(all.all { Regex("[A-Za-z0-9_.]+").matches(it) })
    }

    @Test fun appsAreTurnedOffAFewAtATime() {
        assertEquals(listOf(4, 4, 1), TuneUp.batches((1..9).map { "p$it" }).map { it.size })
    }

    @Test fun theStepsRunInOrder() {
        assertEquals(TuneUp.MEMORY, TuneUp.next(TuneUp.CHECK))
        assertEquals(TuneUp.APPLY, TuneUp.next(TuneUp.APPLY))
        assertNull(TuneUp.previous(TuneUp.CHECK))
        assertEquals(TuneUp.STORAGE, TuneUp.previous(TuneUp.APPLY))
    }

    @Test fun theSummarySaysWhatWillHappen() {
        val plan = TuneUp.Plan(freeMemory = true, extrasOff = setOf("com.google.android.feedback"), home = TuneUp.Home.KEEP_CAST, animations = "0.5")
        val lines = TuneUp.summary(plan, Lighter.EXTRAS, reclaimable = true)
        assertTrue(lines.any { it.startsWith("Turn off 1 extra:") })
        assertTrue("Make Ember Home; keep casting" in lines)
        assertTrue("Animations: fast" in lines)
    }
}
