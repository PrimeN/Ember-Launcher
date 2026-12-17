package app.ember.tv.ui

import androidx.compose.ui.res.stringResource
import app.ember.tv.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.Text
import app.ember.tv.data.Profile

internal class ProfileMenuConfig(
    val profiles: List<Profile>,
    val actions: List<ProfileMenuAction>,
    val onOpenChanged: (Boolean) -> Unit,
    val onSwitch: (String) -> Unit,
    val onAction: (ProfileMenuAction) -> Unit,
    /** Opens the full-page "Who's watching?" instead of the drop-down menu. */
    val onPicker: (() -> Unit)? = null,
)

internal val LocalProfileMenu = compositionLocalOf<ProfileMenuConfig?> { null }

/** The width of one profile (avatar, name, tag) in the profile menu. */
private val PROFILE_TILE = 80.dp

/** Popup belongs to its avatar, so details, top navigation and side navigation share one menu. */
@Composable
internal fun ProfileMenuButton(profile: Profile, modifier: Modifier = Modifier, size: Dp = 42.dp,
    onFallback: () -> Unit = {}, row: Boolean = false, anchorModifier: Modifier = Modifier, onOpenChanged: (Boolean) -> Unit = {}) {
    val menu = LocalProfileMenu.current
    val currentMenu by rememberUpdatedState(menu)
    var open by remember(profile.id) { mutableStateOf(false) }
    var restore by remember { mutableStateOf(false) }
    val anchorFocus = remember { FocusRequester() }
    val profileFocus = remember(profile.id) { FocusRequester() }
    val density = LocalDensity.current
    val position = remember(density) { with(density) { ProfileMenuPosition(12.dp.roundToPx(), 16.dp.roundToPx()) } }
    val windowSize = LocalWindowInfo.current.containerSize
    val availableWidth = with(density) { (windowSize.width - 32.dp.roundToPx()).coerceAtLeast(1).toDp() }
    var anchorTop by remember { mutableIntStateOf(0) }
    var anchorBottom by remember { mutableIntStateOf(0) }
    val availableHeight = with(density) {
        val space = maxOf(windowSize.height - anchorBottom - 28.dp.roundToPx(), anchorTop - 28.dp.roundToPx())
        space.coerceAtLeast(1).toDp()
    }
    val currentOpenChanged by rememberUpdatedState(onOpenChanged)
    fun close(returnFocus: Boolean) {
        restore = returnFocus
        open = false
        currentMenu?.onOpenChanged?.invoke(false)
        currentOpenChanged(false)
    }
    DisposableEffect(Unit) { onDispose { currentMenu?.onOpenChanged?.invoke(false) } }
    LaunchedEffect(open) {
        if (!open && restore) {
            restore = false
            withFrameNanos { }
            runCatching { anchorFocus.requestFocus() }
        }
    }
    Box(modifier.onGloballyPositioned {
        val bounds = it.boundsInWindow()
        anchorTop = bounds.top.toInt()
        anchorBottom = bounds.bottom.toInt()
    }) {
        val anchor = anchorModifier.focusRequester(anchorFocus).semantics {
            contentDescription = "Profile: ${profile.name}. Open profile menu"
            stateDescription = if (open) "Expanded" else "Collapsed"
        }
        val show = {
            if (menu?.onPicker != null) menu.onPicker.invoke()
            else if (menu == null) onFallback() else {
                open = true
                menu.onOpenChanged(true)
                onOpenChanged(true)
            }
        }
        // In a menu panel the profile is a row like the others: its picture and name.
        if (row) Focusable(onClick = show, modifier = anchor.fillMaxWidth().heightIn(min = 52.dp), radius = TvTokens.Shape.Card,
            container = Color.Transparent, focusedContainer = PillColor, focusedContent = OnPillColor, outline = false,
            focusedScale = TvTokens.Focus.None) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProfileFace(profile, size)
                Column(Modifier.weight(1f)) {
                    Text(profile.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (profile.kids) "Kids profile" else "Switch profile", fontSize = TvTokens.Type.Caption.sp,
                        color = androidx.tv.material3.LocalContentColor.current.copy(alpha = .7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else ProfileAvatar(profile, size, anchor, navbar = true, onClick = show)
        if (open && menu != null) {
            // Measured only while the menu is open: Home uses the full-page picker, so this is rarely needed.
            // As wide as the widest part: the avatar row (each profile and Add), the longest action or the
            // header lines, plus the panel's padding. Measured, so it fits any language or text size.
            val measurer = androidx.compose.ui.text.rememberTextMeasurer()
            val currentLine = profile.name + if (profile.kids) " · Kids" else " · Current profile"
            val menuWidth = remember(menu?.profiles?.size, menu?.actions, currentLine, density, availableWidth, measurer) {
                with(density) {
                    fun width(text: String, size: androidx.compose.ui.unit.TextUnit, weight: FontWeight) =
                        measurer.measure(text, androidx.compose.ui.text.TextStyle(fontFamily = EmberFont, fontSize = size, fontWeight = weight), softWrap = false, maxLines = 1).size.width.toDp()
                    val count = (menu?.profiles?.size ?: 1) + 1
                    val avatars = PROFILE_TILE * count + 10.dp * (count - 1) + 8.dp
                    val actions = menu?.actions?.maxOfOrNull { width(it.label, 13.sp, FontWeight.Medium) + 46.dp } ?: 0.dp
                    val header = maxOf(width("Who's watching?", 13.sp, FontWeight.SemiBold), width(currentLine, TvTokens.Type.Caption.sp, FontWeight.Normal).coerceAtMost(160.dp))
                    MenuSizing.profileMenuWidth(maxOf(avatars, actions, header) + 20.dp + 8.dp, availableWidth, fontScale)
                }
            }
            Popup(popupPositionProvider = position, onDismissRequest = { close(true) },
                properties = PopupProperties(focusable = true)) {
                PopupBackdrop()
                // Popup controls must not replace the underlying page's remembered focus target.
                CompositionLocalProvider(LocalFocusScene provides null, LocalFloating provides true) {
                    Column(Modifier.guardOpeningPress().width(menuWidth).sceneEnter(profile.id,panel=true)
                        .heightIn(max = availableHeight)
                        .floatingPanelSurface()
                        .verticalScroll(rememberMenuScrollState()).padding(10.dp).focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(stringResource(R.string.ui_who_s_watching), color = Fg, fontSize = TvTokens.Type.Compact.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        // Large round avatars with their names, like Manage profiles; then Add profile.
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberMenuScrollState()).padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                            menu.profiles.forEach { p -> key(p.id) {
                                val active = p.id == profile.id
                                Column(Modifier.width(PROFILE_TILE), horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.border(if (active) 2.dp else 0.dp,
                                        if (active) Fg else Color.Transparent, CircleShape).padding(4.dp)) {
                                        ProfileAvatar(p, 58.dp,
                                            (if (active) Modifier.focusRequester(profileFocus) else Modifier).semantics {
                                                contentDescription = p.name + if (p.kids) ", Kids profile" else ", Profile"
                                                selected = active
                                            }) {
                                            close(p.id == profile.id)
                                            if (!active) menu.onSwitch(p.id)
                                        }
                                    }
                                    Text(p.name, color = Fg, fontSize = 13.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                    (if (active) "IN USE" else if (p.kids) "KIDS" else null)?.let {
                                        Text(it, color = androidx.tv.material3.MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp, maxLines = 1)
                                    }
                                }
                            } }
                            Column(Modifier.width(PROFILE_TILE), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Focusable(onClick = { close(false); menu.onAction(ProfileMenuAction.PROFILES) },
                                    modifier = Modifier.padding(4.dp).size(58.dp).border(2.dp, Mute.copy(alpha = .6f), CircleShape).semantics { contentDescription = "Add or manage profiles" },
                                    radius = TvTokens.Shape.Pill, container = Color.Transparent, focusedContainer = PillColor, focusedContent=OnPillColor, focusedScale = TvTokens.Focus.Round) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        MaterialGlyph(Icons.Outlined.Add, androidx.tv.material3.LocalContentColor.current)
                                    }
                                }
                                Text(stringResource(R.string.ui_add_profile), color = Fg, fontSize = 13.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        menu.actions.forEach { action -> key(action) {
                            ProfileMenuRow(action) { close(false); menu.onAction(action) }
                        } }
                    }
                }
                LaunchedEffect(profile.id) {
                    withFrameNanos { }
                    runCatching { profileFocus.requestFocus() }
                }
            }
        }
    }
}

@Composable
private fun ProfileMenuRow(action: ProfileMenuAction, onClick: () -> Unit) {
    val icon = when (action) {
        ProfileMenuAction.WATCHLIST -> Icons.Outlined.BookmarkBorder
        ProfileMenuAction.CONTINUE -> Icons.Outlined.PlayCircleOutline
        ProfileMenuAction.RECENT -> Icons.Outlined.History
        ProfileMenuAction.LIBRARY -> Icons.Outlined.VideoLibrary
        ProfileMenuAction.PROFILES -> Icons.Outlined.ManageAccounts
    }
    MenuActionRow(action.label, icon = icon, onClick = onClick)
}
