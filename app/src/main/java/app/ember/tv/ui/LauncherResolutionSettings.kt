package app.ember.tv.ui

import android.graphics.drawable.BitmapDrawable
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.tv.material3.Text
import app.ember.tv.data.DevicePerformance
import java.util.Locale

/** Keep dimensions only. A diagnostics page can show the last successful request after leaving Home. */
internal object ArtworkResolution {
    data class Sample(val request: Pair<Int, Int>, val decoded: Pair<Int, Int>?)
    var latest by mutableStateOf<Sample?>(null)
        private set

    fun record(artwork: ReadyArtwork) {
        val request = artwork.requestSize ?: return
        val drawable = artwork.drawable ?: return
        val bitmap = (drawable as? BitmapDrawable)?.bitmap?.takeUnless { it.isRecycled }
        latest = Sample(request, bitmap?.let { it.width to it.height })
    }
}

@Composable
internal fun LauncherResolutionSettings() {
    val view = LocalView.current
    val manager = LocalContext.current.getSystemService(DisplayManager::class.java)
    var mode by remember(view) { mutableStateOf(view.display?.mode) }
    DisposableEffect(view, manager) {
        fun update(id: Int) {
            if (id == view.display?.displayId) mode = view.display?.mode
        }
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = update(displayId)
            override fun onDisplayChanged(displayId: Int) = update(displayId)
            override fun onDisplayRemoved(displayId: Int) = update(displayId)
        }
        mode = view.display?.mode
        manager?.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        onDispose { manager?.unregisterDisplayListener(listener) }
    }
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val options = LocalRenderOptions.current
    val sample = ArtworkResolution.latest
    fun line(label: String, value: String) = "$label · $value"

    Section("Launcher resolution", "Display output, Ember's window and artwork resolution.", id = "launcher-resolution") {
        Text(line("Display output", mode?.let { "${it.physicalWidth} × ${it.physicalHeight} · ${"%.2f".format(Locale.ROOT, it.refreshRate)} Hz" } ?: "Unavailable"), color = Fg)
        Text(line("App window", if (window != IntSize.Zero) "${window.width} × ${window.height} px" else "Unavailable"), color = Fg)
        Text(line("UI density and text scale", "%.2f× · %.2f×".format(Locale.ROOT, density.density, density.fontScale)), color = Fg)
        Text(line("Artwork profile", "${DevicePerformance.label(options.profile)} · ${options.quality} · up to ${options.heroMaxWidth} × ${options.heroMaxHeight} px"), color = Fg)
        if (sample != null) {
            Text(line("Last hero request", "${sample.request.first} × ${sample.request.second} px"), color = Fg)
            Text(line("Decoded bitmap", sample.decoded?.let { "${it.first} × ${it.second} px" } ?: "Unavailable for this drawable"), color = Fg)
        } else Note("Open Home or a media page with artwork to see its decode size.")
    }
}
