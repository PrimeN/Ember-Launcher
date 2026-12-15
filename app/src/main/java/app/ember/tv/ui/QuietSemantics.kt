package app.ember.tv.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.runtime.getValue

/**
 * #755 (after Nuvio Arc): any switched-on accessibility service makes Compose keep its description of the screen up
 * to date on every change, which costs a TV box a third or more of its late frames. When the only services are
 * Ember's own Home button service or a launcher's, which read nothing in Ember, that description is left empty. A
 * screen reader (TalkBack, or anything exploring by touch) always gets the full screen.
 */
internal object QuietSemantics {
    /** Launchers whose service is only there for their own buttons. Add one only once it's known what it reads. */
    private val LAUNCHERS = setOf("com.spocky.projengmenu")

    fun onlyQuietServices(own: String, packages: List<String>, touchExploration: Boolean): Boolean =
        !touchExploration && packages.isNotEmpty() && packages.all { it == own || it in LAUNCHERS }

    /** Packages in the system's "package/class:package/class" list. */
    fun packagesIn(setting: String?): List<String> =
        setting.orEmpty().split(':').map { it.substringBefore('/').trim() }.filter { it.isNotEmpty() }

    fun now(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
        if (!manager.isEnabled) return false
        val running = runCatching {
            manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .map { it.resolveInfo?.serviceInfo?.packageName.orEmpty() }
        }.getOrDefault(emptyList())
        val listed = packagesIn(runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull())
        return onlyQuietServices(context.packageName, running + listed, manager.isTouchExplorationEnabled)
    }
}

/** [QuietSemantics.now], checked again whenever accessibility or its services change, or Ember comes back. */
@Composable
internal fun rememberQuietSemantics(): State<Boolean> {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val state = remember(context) { mutableStateOf(QuietSemantics.now(context)) }
    DisposableEffect(context, owner) {
        val update = { state.value = QuietSemantics.now(context) }
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val onState = AccessibilityManager.AccessibilityStateChangeListener { update() }
        val onTouch = AccessibilityManager.TouchExplorationStateChangeListener { update() }
        manager?.addAccessibilityStateChangeListener(onState)
        manager?.addTouchExplorationStateChangeListener(onTouch)
        val onServices = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && manager != null)
            AccessibilityManager.AccessibilityServicesStateChangeListener { update() }
                .also { manager.addAccessibilityServicesStateChangeListener(context.mainExecutor, it) }
        else null
        val onSetting = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) = update() }
        listOf(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, Settings.Secure.ACCESSIBILITY_ENABLED).forEach {
            runCatching { context.contentResolver.registerContentObserver(Settings.Secure.getUriFor(it), false, onSetting) }
        }
        val onResume = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) update() }
        owner.lifecycle.addObserver(onResume)
        update()
        onDispose {
            manager?.removeAccessibilityStateChangeListener(onState)
            manager?.removeTouchExplorationStateChangeListener(onTouch)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && onServices != null) manager?.removeAccessibilityServicesStateChangeListener(onServices)
            context.contentResolver.unregisterContentObserver(onSetting)
            owner.lifecycle.removeObserver(onResume)
        }
    }
    return state
}

/**
 * #766 (after NuvioTVLauncher): Ember is the app in front. Work that only matters on screen (hero banners turning,
 * Live TV's minute tick) waits while another app is in front, instead of loading artwork behind a film.
 */
@Composable
internal fun rememberInFront(): Boolean {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return state.isAtLeast(Lifecycle.State.RESUMED)
}
