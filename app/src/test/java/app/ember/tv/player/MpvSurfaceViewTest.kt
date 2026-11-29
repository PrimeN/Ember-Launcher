package app.ember.tv.player

import android.app.Activity
import android.app.Application
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MpvSurfaceViewTest {
    @Test
    fun stalledMpvCanRemoveItsViewWithoutRecreatingTheStandardSurface() {
        Robolectric.buildActivity(Activity::class.java).setup().use { activity ->
            val playerView = PlayerView(activity.get())
            activity.get().setContentView(playerView)
            val standard = playerView.videoSurfaceView as SurfaceView
            val parent = standard.parent as ViewGroup
            val shutter = playerView.findViewById<View>(androidx.media3.ui.R.id.exo_shutter)
            val holder = standard.holder
            val initialVisibility = standard.visibility
            val originalIndex = parent.indexOfChild(standard)
            val readStarted = CountDownLatch(1)
            val finishRead = CountDownLatch(1)
            val cleaned = CountDownLatch(1)
            val work = MpvWorkQueue({ it() }, { error("Unexpected mpv error") })

            try {
                val mpv = MpvSurfaceView(standard)
                mpv.attach()
                assertNotSame(holder, mpv.view.holder)
                assertTrue(parent.indexOfChild(mpv.view) < parent.indexOfChild(shutter))
                work.execute {
                    readStarted.countDown()
                    check(finishRead.await(10, TimeUnit.SECONDS))
                }
                assertTrue(readStarted.await(5, TimeUnit.SECONDS))

                mpv.detach()
                work.close { cleaned.countDown() }
                assertNull(mpv.view.parent)
                assertEquals(1L, cleaned.count)
                assertSame(standard, playerView.videoSurfaceView)
                assertSame(holder, standard.holder)
                assertSame(parent, standard.parent)
                assertEquals(originalIndex, parent.indexOfChild(standard))
                assertEquals(initialVisibility, standard.visibility)

                val next = MpvSurfaceView(standard)
                next.attach()
                assertNotSame(mpv.view.holder, next.view.holder)
                next.detach()
                finishRead.countDown()
                assertTrue(cleaned.await(5, TimeUnit.SECONDS))
            } finally {
                finishRead.countDown()
                work.close {}
            }
        }
    }
}
