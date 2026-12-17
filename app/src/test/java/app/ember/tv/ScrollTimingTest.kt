package app.ember.tv

import android.app.Activity
import android.app.Application
import android.os.Looper
import app.ember.tv.ui.ScrollTiming
import java.util.concurrent.TimeUnit.SECONDS
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class ScrollTimingTest {
    @After fun stopRecording() = ScrollTiming.stop()

    @Test fun idleRecordingStopsAtItsDeadline() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        val main = shadowOf(Looper.getMainLooper())
        ScrollTiming.start(activity)

        main.idleFor(59, SECONDS)
        assertTrue(ScrollTiming.recording.value)
        main.idleFor(1, SECONDS)
        assertFalse(ScrollTiming.recording.value)
    }

    @Test fun theOldWindowAndDeadlineCannotStopANewRecording() {
        val first = Robolectric.buildActivity(Activity::class.java).get()
        val second = Robolectric.buildActivity(Activity::class.java).get()
        val main = shadowOf(Looper.getMainLooper())
        ScrollTiming.start(first)
        main.idleFor(30, SECONDS)
        ScrollTiming.start(second)

        ScrollTiming.stop(first)
        main.idleFor(30, SECONDS)
        assertTrue(ScrollTiming.recording.value)
        ScrollTiming.stop(second)
        assertFalse(ScrollTiming.recording.value)
    }
}
