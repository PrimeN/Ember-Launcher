package app.ember.tv.player

import android.app.Activity
import android.app.Application
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VideoSurfaceHandoffTest {
    @Test fun handoffReattachesTheViewAndImmediatelyPreservesItsSlotForStandard() {
        Robolectric.buildActivity(Activity::class.java).setup().use { controller ->
            val activity = controller.get()
            val parent = FrameLayout(activity)
            activity.setContentView(parent)
            val texture = SurfaceTexture(false)
            val bufferSurface = Surface(texture)
            try {
                // Robolectric models view attachment but has no system compositor to supply a buffer queue.
                val video = object : SurfaceView(activity) {
                    private val baseHolder = super.getHolder()
                    private val validHolder = object : SurfaceHolder by baseHolder {
                        override fun getSurface() = bufferSurface
                    }
                    override fun getHolder(): SurfaceHolder = validHolder
                }
                parent.addView(View(activity))
                parent.addView(video)
                parent.addView(View(activity))
                val layout = video.layoutParams
                val events = mutableListOf<String>()
                video.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewDetachedFromWindow(view: View) { events.add("detach") }
                    override fun onViewAttachedToWindow(view: View) { events.add("attach") }
                })

                repeat(2) {
                    renewVideoSurface(video)
                    assertSame(video, parent.getChildAt(1))
                    assertSame(layout, video.layoutParams)
                    assertEquals(View.VISIBLE, video.visibility)
                }
                assertEquals(listOf("detach", "attach", "detach", "attach"), events)
            } finally {
                bufferSurface.release()
                texture.release()
            }
        }
    }
}
