package app.ember.tv.player

import android.view.SurfaceView
import android.view.ViewGroup

/** mpv must never own the buffer queue that Media3 will reclaim on a switch back. */
internal class MpvSurfaceView(private val standard: SurfaceView) {
    val view = SurfaceView(standard.context).apply {
        setZOrderMediaOverlay(true)
    }

    fun attach() {
        val parent = standard.parent as? ViewGroup ?: return
        // Keep the content frame's sizing and leave the shutter, subtitles and controls above mpv.
        parent.addView(view, parent.indexOfChild(standard) + 1,
            ViewGroup.LayoutParams(standard.layoutParams.width, standard.layoutParams.height))
    }

    fun detach() {
        (view.parent as? ViewGroup)?.removeView(view)
    }
}
