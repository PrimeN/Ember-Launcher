package app.ember.tv.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import app.ember.tv.data.NavTabs
import kotlinx.coroutines.launch

/** Stable requesters per scene keep hover navigation from stealing content focus. */
class NavigationFocus {
    internal val startup=InitialNavigationFocusState()
    internal var pendingContent by androidx.compose.runtime.mutableStateOf<String?>(null)
    private val tabs = mutableMapOf<String, FocusRequester>()
    private val placedTabs = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
    internal var focusedTab by androidx.compose.runtime.mutableStateOf<String?>(null); private set
    internal fun tabPlaced(id: String) { placedTabs[id] = true }
    internal fun tabReady(id: String) = placedTabs[id] == true
    internal fun tabFocus(id: String, focused: Boolean) {
        if (focused) focusedTab = id else if (focusedTab == id) focusedTab = null
    }
    internal fun tabDetached(id: String) { placedTabs.remove(id); tabFocus(id, false) }
    private val pages = mutableMapOf<String, FocusRequester>()
    private val targets = androidx.compose.runtime.mutableStateMapOf<String, FocusRequester>()
    private val last = androidx.compose.runtime.mutableStateMapOf<String, String>()
    fun tab(id: String) = tabs.getOrPut(id) { FocusRequester() }
    fun page(id: String) = pages.getOrPut(id) { FocusRequester() }
    fun register(scene: String, item: String, requester: FocusRequester) { targets["$scene/$item"] = requester }
    fun unregister(scene: String, item: String, requester: FocusRequester) {
        if (targets["$scene/$item"] === requester) targets.remove("$scene/$item")
    }
    fun focused(scene: String, item: String) { last[scene] = item }
    fun preferred(scene: String): FocusRequester? = last[scene]?.let { targets["$scene/$it"] }
    fun content(scene: String): FocusRequester = preferred(scene) ?: page(scene)
    internal fun requestTarget(scene: String, item: String) = request(targets["$scene/$item"])
    internal fun requestTab(id: String) = request(tab(id))
    /** The tab of the page on screen; set by the page host. */
    internal var activeTab: String? = null
    internal fun requestActiveTab() = activeTab?.let { requestTab(it) } ?: false
    internal fun requestPage(scene: String) = request(page(scene))
    internal fun requestContent(scene: String) = request(preferred(scene)) || requestPage(scene)

    private fun request(target: FocusRequester?): Boolean =
        target != null && runCatching { target.requestFocus() }.getOrDefault(false)
}

val LocalNavigationFocus = staticCompositionLocalOf<NavigationFocus?> { null }
val LocalFocusScene = staticCompositionLocalOf<String?> { null }
val LocalSceneInteractive = compositionLocalOf { true }
/**
 * #947: the same, as a state read where it is used (in an effect, a derived value or a focus callback),
 * so the many cards on a page don't all rebuild when the page opens or is hidden.
 */
internal val LocalSceneInteractiveState = compositionLocalOf<androidx.compose.runtime.State<Boolean>> { SceneAlwaysInteractive }
private object SceneAlwaysInteractive : androidx.compose.runtime.State<Boolean> { override val value = true }

/** Home shortcuts can open personal pages without requiring a permanent navigation tab. */
internal fun resolveNavigationPage(page:String,visible:List<String>,personal:Boolean):String {
    val personalPage=page in setOf(NavTabs.WATCHLIST,NavTabs.PROGRESS,NavTabs.RECENT,NavTabs.LIBRARY)
    return when {
        personalPage && !personal -> NavTabs.HOME
        page in visible || personalPage || page==NavTabs.DISCOVER -> page
        else -> NavTabs.HOME
    }
}

/** Personal pages can be opened without having a visible tab of their own. */
internal fun navigationTabForPage(page: String, visible: List<String>): String = when {
    page in visible -> page
    page in listOf(NavTabs.WATCHLIST, NavTabs.PROGRESS, NavTabs.RECENT) && NavTabs.LIBRARY in visible -> NavTabs.LIBRARY
    NavTabs.HOME in visible -> NavTabs.HOME
    else -> visible.firstOrNull { it != NavTabs.SEARCH } ?: NavTabs.SEARCH
}

@Composable
fun Modifier.sceneContent(id: String, tab: String, side: Boolean = false, enabled: Boolean = true): Modifier {
    val focus = LocalNavigationFocus.current ?: return this
    val rtl=androidx.compose.ui.platform.LocalLayoutDirection.current==androidx.compose.ui.unit.LayoutDirection.Rtl
    return sceneFocusGroup(focus.page(id),
        restore = { runCatching { focus.preferred(id)?.requestFocus() == true }.getOrDefault(false) },
        leave = { direction ->
            if (enabled && returnsToNavigation(direction,side,rtl))
                runCatching { focus.tab(tab).requestFocus() }.getOrDefault(false)
            else false
        })
}

/** One owner for enter/exit callbacks: focusRestorer would overwrite this exit route. */
internal fun Modifier.sceneFocusGroup(page: FocusRequester, restore: () -> Boolean,
    holdEdges: Boolean = true, leave: (FocusDirection) -> Boolean): Modifier = focusRequester(page).focusProperties {
        onEnter = {
            // A direct request (e.g. a Settings search destination) must keep its own target.
            if (requestedFocusDirection != FocusDirection.Enter) restore()
        }
        onExit = {
            // #931: a held arrow stops at the page's edge; only a new press leaves it.
            if (holdEdges && HeldArrow.active) cancelFocusChange()
            // Compose detects the new active target and reports Redirected. Canceling here
            // would instead report the original D-pad move as Cancelled after redirecting it.
            else leave(requestedFocusDirection)
        }
    }.focusGroup()

/** Details has its own Back control; leaving it must never target a hidden navigation tab. */
internal fun Modifier.detailsFocusGroup(page:FocusRequester,restore:()->Boolean,back:()->Boolean):Modifier =
    sceneFocusGroup(page,restore) {direction->if(direction==FocusDirection.Up)back() else false}

/** Guide rows enter the ruler first; its vertical exits own carousel/channel transfers. */
internal fun Modifier.liveRulerFocusGroup(page:FocusRequester,up:()->Boolean,down:()->Boolean):Modifier =
    sceneFocusGroup(page,restore={false},holdEdges=false) {direction->when(direction) {
        FocusDirection.Up->up()
        FocusDirection.Down->down()
        else->false
    }}

/** Cover the whole bar, including Profile and actions, before geometric entry chooses a child. */
internal fun Modifier.navigationFocusGroup(returnToActive: () -> Boolean): Modifier = focusProperties {
    onEnter = { if (requestedFocusDirection == FocusDirection.Up) returnToActive() }
}.focusGroup()

/** How long focus rests on a page tab before it opens. */
internal object NavigationSettle {
    const val MILLIS = 140L
}

/** Page tabs follow remote focus and pointer hover. Dialog/action buttons still use OK. */
fun Modifier.openNavigationTab(
    id: String,
    selected: Boolean,
    enabled: Boolean = true,
    enterKey: Key = Key.DirectionDown,
    open: () -> Unit,
): Modifier {
    if (!enabled || id == NavTabs.QUICK) return this
    return composed {
        val currentSelected by rememberUpdatedState(selected)
        val currentOpen by rememberUpdatedState(open)
        // Wait while focus passes along the bar. Only a key directed into the page bypasses the delay.
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val owner = LocalNavigationFocus.current
        val pending = androidx.compose.runtime.remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
        onFocusChanged {
            val waiting = pending[0]?.takeIf { job -> job.isActive }
            if (it.isFocused && (owner == null || !owner.startup.established || owner.startup.replaying)) {
                // Start-up: the first presses (queued before Home was ready) open their pages at once.
                waiting?.cancel(); pending[0] = null
                if (!currentSelected) currentOpen()
            } else if (it.isFocused) {
                if (!currentSelected && waiting == null) pending[0] = scope.launch {
                    kotlinx.coroutines.delay(NavigationSettle.MILLIS)
                    if (!currentSelected) currentOpen()
                }
            } else {
                pending[0]?.cancel()
                pending[0] = null
            }
        }
            .onPreviewKeyEvent { event ->
                if (owner == null || currentSelected || event.key != enterKey || event.type != KeyEventType.KeyDown)
                    return@onPreviewKeyEvent false
                pending[0]?.cancel()
                pending[0] = null
                owner.pendingContent = id
                currentOpen()
                true
            }
            .pointerInput(id) {
                awaitPointerEventScope {
                    while (true) {
                        if (awaitPointerEvent().type == PointerEventType.Enter && !currentSelected) currentOpen()
                    }
                }
            }
    }
}

/** Startup observes the actual attached tab instead of any focus inside the page group. */
internal fun Modifier.navigationTabTarget(owner: NavigationFocus, id: String): Modifier = composed {
    androidx.compose.runtime.DisposableEffect(owner, id) {
        onDispose { owner.tabDetached(id) }
    }
    focusRequester(owner.tab(id))
        .onFocusChanged { owner.tabFocus(id, it.isFocused) }
        .then(Modifier.onGloballyPositioned { owner.tabPlaced(id) })
}
