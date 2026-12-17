package app.ember.tv.ui

import androidx.compose.runtime.getValue
import kotlin.math.roundToInt
import androidx.compose.ui.layout.layout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import app.ember.tv.data.*
import kotlinx.coroutines.launch

/**
 * True while the Sidebar sits at the page's start edge: the start-edge key on a page (the hero's
 * first button, a carousel) goes to the Sidebar instead of paging back (#375).
 */
internal val LocalSideNavigation = androidx.compose.runtime.staticCompositionLocalOf { false }

/** The page occupies a stable rectangle; the expanded menu is drawn over that rectangle. */
@Composable
internal fun LauncherNavbarFrame(style:String,launcher:String,position:String,tabs:List<String>,current:String,
    weather:String?,profile:Profile,onTab:(String)->Unit,onProfile:()->Unit,modifier:Modifier=Modifier,
    /**
     * #873, #893: on a page that scrolls the bar away (Home), how far the page has scrolled from its top,
     * in pixels. The bar is then drawn over the page and moves up with it; null keeps it fixed above.
     */
    scrolled:(()->Float)?=null,
    content:@Composable (Boolean)->Unit) {
    val chosen=NavbarStyles.normalize(style)
    val enabled=NavbarStyles.available(launcher) && current!=NavTabs.SETTINGS
    val side=NavbarStyles.side(chosen,launcher,current)
    val owner=LocalNavigationFocus.current
    val active=navigationTabForPage(current,tabs)
    var expanded by remember(chosen,enabled,profile.id) {mutableStateOf(false)}
    var menuHadFocus by remember(chosen,enabled,profile.id) {mutableStateOf(false)}
    // The profile menu opens in its own window; the panel stays open behind it.
    var profileOpen by remember(chosen,enabled,profile.id) {mutableStateOf(false)}
    var panelFocused by remember(chosen,enabled,profile.id) {mutableStateOf(false)}
    val profileRow=remember {FocusRequester()}
    val scope=rememberCoroutineScope()
    val focus=androidx.compose.ui.platform.LocalFocusManager.current
    val duration=PolishMotion.duration(TvTokens.Motion.Rail,LocalRenderOptions.current,LocalReduceMotion.current)
    val reveal=remember(chosen) {Animatable(0f)}
    val latestPage by rememberUpdatedState(current)
    // Start-up and TV wake (#103) put focus on the page's tab, which for Collapsed is the handle.
    // Only focus that follows a remote press opens the menu (#127).
    var lastKey by remember {mutableLongStateOf(-1L)}
    fun pressedJustNow()=lastKey>=0 && android.os.SystemClock.uptimeMillis()-lastKey<NavbarStyles.HANDLE_PRESS_MS
    fun close(page:String=latestPage) {
        expanded=false;menuHadFocus=false
        scope.launch {
            repeat(2){withFrameNanos { }}
            if(owner==null)focus.clearFocus() else runCatching {owner.content(page).requestFocus()}
        }
    }
    LaunchedEffect(expanded) {
        if(expanded) {
            reveal.snapTo(0f)
            if(owner!=null)requestSettingsFocus({owner.tab(active).requestFocus()},{withFrameNanos { }}) {}
            reveal.animateTo(1f,tween(duration))
        } else reveal.snapTo(0f)
    }
    BackHandler(enabled=expanded && !profileOpen){close()}
    LaunchedEffect(profileOpen) {
        // Closed after choosing a profile or an action: the panel closes too, unless focus came back to it.
        if(!profileOpen && expanded) {repeat(2){withFrameNanos { }};if(!panelFocused){expanded=false;menuHadFocus=false}}
    }
    BoxWithConstraints(modifier.fillMaxSize().onPreviewKeyEvent {
        // Only the d-pad opens the menu by moving onto the handle; Back putting focus there must not (#376).
        if(it.type==KeyEventType.KeyDown)lastKey=if(NavbarStyles.opensHandle(it.nativeKeyEvent.keyCode))android.os.SystemClock.uptimeMillis() else -1L
        false
    }) {
        val panelHeight=(maxHeight-76.dp).coerceAtLeast(100.dp)
        val panelWidth=minOf(240.dp*LocalDensity.current.fontScale.coerceIn(1f,1.5f),maxWidth-32.dp)
        val topBar:@Composable ()->Unit = { NavbarScope(chosen) {
                when(chosen) {
                    NavbarStyles.EMBER -> ModernTopBar(tabs,current,onTab,weather,profile,onProfile=onProfile)
                    NavbarStyles.CINEMA -> CinemaNavbar(tabs,current,onTab,weather,profile,onProfile)
                    else -> Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal=24.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        // The profile is the first row of the opened menu (#369).
                        GlassControl(tabTitle(active),null,Modifier.testTag("navbar_handle")
                            .then(if(!expanded && owner!=null)Modifier.navigationTabTarget(owner,active) else Modifier)
                            .focusProperties {canFocus=!expanded;if(owner!=null)down=owner.content(current)}
                            .onFocusChanged {if(it.isFocused && pressedJustNow())expanded=true}
                            .pointerInput(Unit){awaitPointerEventScope {while(true)if(awaitPointerEvent().type==PointerEventType.Enter)expanded=true}},
                            selected=true,dropdown=true) {expanded=true}
                        Spacer(Modifier.weight(1f))
                        NavbarStatus(weather)
                    }
                }
            } }
        // #893: one layout for every page, so a page keeps its place in the composition when the bar's mode
        // changes. With [scrolled] (Home) the page fills the screen and starts below the bar, which sits over it
        // and moves up with it; otherwise the page starts under the bar.
        val showBar=enabled && !side
        val overlay=showBar && scrolled!=null
        var barHeight by remember { mutableIntStateOf(0) }
        var barFocused by remember { mutableStateOf(false) }
        val density=LocalDensity.current
        androidx.compose.ui.layout.Layout(modifier=Modifier.fillMaxSize().padding(start=if(side)SidebarRailWidth else 0.dp), content={
            Box(Modifier.testTag("navbar_content")) {
                androidx.compose.runtime.CompositionLocalProvider(LocalSideNavigation provides side,
                    LocalTopBarInset provides if(overlay) with(density) { barHeight.toDp() } else 0.dp) {content(side)}
            }
            if (showBar) Box(Modifier.onFocusChanged { barFocused = it.hasFocus }.focusGroup().graphicsLayer {
                val shift = if (barFocused) 0f else scrolled?.invoke()?.coerceIn(0f, barHeight.toFloat()) ?: 0f
                translationY = -shift
                alpha = if (barHeight == 0) 1f else 1f - shift / barHeight
            }) { topBar() }
        }) { measurables, constraints ->
            val bar=if(measurables.size>1) measurables[1].measure(constraints.copy(minHeight=0)) else null
            val height=bar?.height ?: 0
            if(height!=barHeight) barHeight=height
            val top=if(overlay) 0 else height
            val page=measurables[0].measure(androidx.compose.ui.unit.Constraints.fixed(constraints.maxWidth,(constraints.maxHeight-top).coerceAtLeast(0)))
            layout(constraints.maxWidth,constraints.maxHeight) {
                page.place(0,top)
                bar?.place(0,0)
            }
        }
        if(enabled && side) NavbarScope(NavbarStyles.SIDEBAR) {
            SidebarMenu(tabs,current,onTab,weather,profile,onProfile)
        }
        if(enabled && chosen==NavbarStyles.COLLAPSED && expanded) {
            Box(Modifier.padding(top=64.dp).fillMaxSize().background(Color.Black.copy(alpha=.32f))
                .pointerInput(Unit){detectTapGestures {close()}})
            NavbarScope(chosen) {
                Column(Modifier.align(Alignment.TopStart).padding(start=24.dp,top=64.dp).width(panelWidth)
                    .heightIn(max=panelHeight).graphicsLayer {alpha=reveal.value;translationX=-20.dp.toPx()*(1f-reveal.value)}
                    .matteMenuSurface(RoundedCornerShape(20.dp)).padding(8.dp)
                    .onFocusChanged {
                        panelFocused=it.hasFocus
                        if(it.hasFocus)menuHadFocus=true else if(menuHadFocus && !profileOpen){expanded=false;menuHadFocus=false}
                    }
                    .navigationFocusGroup {runCatching {owner?.tab(active)?.requestFocus()==true}.getOrDefault(false)}
                    // Back closes the open menu before any page's own Back sees it (#376).
                    .onPreviewKeyEvent {if(!profileOpen && isBackKey(it)){if(it.type==KeyEventType.KeyUp)close();true} else false}
                    .verticalScroll(rememberScrollState()).testTag("navbar_expanded"),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    val entries=NavbarStyles.entries(tabs)
                    val rtl=androidx.compose.ui.platform.LocalLayoutDirection.current==androidx.compose.ui.unit.LayoutDirection.Rtl
                    ProfileMenuButton(profile,Modifier.fillMaxWidth(),size=32.dp,onFallback={onProfile();close()},row=true,
                        anchorModifier=Modifier.testTag("navbar_profile").focusRequester(profileRow).focusProperties {
                            if(owner!=null){down=entries.firstOrNull()?.let(owner::tab) ?: FocusRequester.Default
                                if(rtl)left=owner.content(current) else right=owner.content(current)}
                        },onOpenChanged={profileOpen=it})
                    Box(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=2.dp).height(1.dp).background(Fg.copy(alpha=.12f)))
                    entries.forEachIndexed {index,id->key(id) {
                        NavbarTab(id,active==id,Modifier.fillMaxWidth().height(42.dp)
                            .then(if(owner!=null)Modifier.navigationTabTarget(owner,id) else Modifier)
                            .focusProperties {
                                if(owner!=null) {
                                    if(rtl)left=owner.content(current) else right=owner.content(current)
                                    up=entries.getOrNull(index-1)?.let(owner::tab) ?: profileRow
                                    down=entries.getOrNull(index+1)?.let(owner::tab) ?: FocusRequester.Default
                                }
                            }) {onTab(id);close(id)}
                    }}
                    Spacer(Modifier.height(4.dp))
                    GlassControl("Screensaver",Icons.Outlined.Image,Modifier.fillMaxWidth()) {onTab(NavTabs.SCREENSAVER);close()}
                    GlassControl("Settings",Icons.Outlined.Settings,Modifier.fillMaxWidth()) {onTab(NavTabs.QUICK);close()}
                }
            }
        }
    }
}

/** Back or Escape, on press or release. */
internal fun isBackKey(e:androidx.compose.ui.input.key.KeyEvent)=
    e.nativeKeyEvent.keyCode==android.view.KeyEvent.KEYCODE_BACK || e.nativeKeyEvent.keyCode==android.view.KeyEvent.KEYCODE_ESCAPE

/** Menus that open over artwork: a matte panel in the theme's colour, so what is behind does not show through. */
@Composable
internal fun Modifier.matteMenuSurface(shape:androidx.compose.ui.graphics.Shape):Modifier {
    val fill=FloatingPanelStyle.background
    return this.clip(shape).background(Brush.verticalGradient(listOf(fill.copy(alpha=.97f),fill.copy(alpha=.93f))),shape)
        .border(1.dp,Fg.copy(alpha=.10f),shape)
}

@Composable
private fun NavbarScope(style:String,content:@Composable ()->Unit) {
    // Day pages are light: Collapsed and Cinema Bar keep night colours only over the dark theme (#128).
    val night=NavbarStyles.forcesNight(style,Ui.isDay)
    CompositionLocalProvider(LocalInterfaceStyle provides InterfaceStyles.MODERN,
        LocalNight provides (night || LocalNight.current)) {
        CompositionLocalProvider(LocalContentColor provides if(night)Color.White else Fg,content=content)
    }
}

@Composable
private fun NavbarStatus(weather:String?) {
    Column(Modifier.widthIn(max=170.dp),horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            EmberLogo(22.dp,Fg);Text(rememberLauncherTime(),fontSize=14.sp,color=Fg,maxLines=1,style=OverArt)
        }
        weather?.takeIf {it.isNotBlank()}?.let {Text(it,color=Fg.copy(alpha=.85f),fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis,style=OverArt)}
    }
}

/** Spacious transparent cinema header; only its top fade shades the artwork. */
@Composable
private fun CinemaNavbar(tabs:List<String>,current:String,onTab:(String)->Unit,weather:String?,profile:Profile,onProfile:()->Unit) {
    val owner=LocalNavigationFocus.current
    val entries=NavbarStyles.entries(tabs)
    val active=navigationTabForPage(current,tabs)
    val rtl=androidx.compose.ui.platform.LocalLayoutDirection.current==androidx.compose.ui.unit.LayoutDirection.Rtl
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val compact=maxWidth<1000.dp
    val fade=if(Ui.isDay && !LocalNight.current)Ink.copy(alpha=.72f) else Color.Black.copy(alpha=.42f)
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(fade,Color.Transparent)))
        .padding(horizontal=24.dp,vertical=12.dp)
        .navigationFocusGroup {runCatching {owner?.tab(active)?.requestFocus()==true}.getOrDefault(false)},
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        ProfileMenuButton(profile,size=36.dp,onFallback=onProfile)
        val tabsScroll=rememberScrollState()
        // #866: tabs that don't all fit fade out at the edge they continue past.
        Row(Modifier.weight(1f).overflowFade(tabsScroll).horizontalScroll(tabsScroll),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            entries.forEachIndexed {index,id->key(id) {
                NavbarTab(id,active==id,Modifier.height(44.dp)
                    .then(if(owner!=null)Modifier.navigationTabTarget(owner,id) else Modifier)
                    .focusProperties {if(owner!=null){
                        left=entries.getOrNull(index+choiceStep(false,rtl))?.let(owner::tab) ?: FocusRequester.Default
                        right=entries.getOrNull(index+choiceStep(true,rtl))?.let(owner::tab) ?: FocusRequester.Default
                        down=owner.content(current)
                    }}.openNavigationTab(id,active==id){onTab(id)},compact=compact) {onTab(id)}
            }}
        }
        ToolbarIcon("Screensaver",Icons.Outlined.Image){onTab(NavTabs.SCREENSAVER)}
        ToolbarIcon("Quick settings",Icons.Outlined.Settings){onTab(NavTabs.QUICK)}
        NavbarStatus(weather)
    }
    }
}

@Composable
private fun NavbarTab(id:String,selected:Boolean,modifier:Modifier=Modifier,compact:Boolean=false,onClick:()->Unit) {
    val title=tabTitle(id)
    Focusable(onClick,modifier.testTag("navbar_tab_$id").semantics {this.selected=selected;role=Role.Tab;contentDescription=title},
        radius=TvTokens.Shape.Card,container=if(selected)Fg.copy(alpha=.14f) else Color.Transparent,
        focusedContainer=PillColor,focusedContent=OnPillColor,outline=false,focusedScale=TvTokens.Focus.None) {
        Row(Modifier.padding(horizontal=if(compact)8.dp else 12.dp).heightIn(min=42.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(if(compact)6.dp else 9.dp)) {
            NavGlyph(id,LocalContentColor.current)
            Text(title,fontSize=if(compact)14.sp else 16.sp,fontWeight=FontWeight.Medium, // #865: one weight, so the tab keeps its width
                
                maxLines=1,softWrap=false,overflow=TextOverflow.Ellipsis,modifier=Modifier.testTag("navbar_label_$id"))
        }
    }
}

/** #893: how far the top bar reaches down over a page that scrolls it away; 0 when the bar sits above the page. */
internal val LocalTopBarInset = androidx.compose.runtime.compositionLocalOf { 0.dp }
