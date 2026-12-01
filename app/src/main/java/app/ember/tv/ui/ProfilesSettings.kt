package app.ember.tv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.ember.tv.HomeViewModel
import app.ember.tv.R
import app.ember.tv.data.KidsContentPolicy
import app.ember.tv.data.Profile
import app.ember.tv.data.ProfileAvatars

/** A small heading over a group of rows. */
@Composable
private fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Mute, letterSpacing = 1.6.sp,
        modifier = modifier.padding(start = 6.dp, top = 10.dp))
}

/** Settings > Profiles & PIN: Manage profiles opens the profiles on their own screen; the PIN follows. */
@Composable
internal fun ProfilesPage(vm: HomeViewModel) {
    var managing by remember { mutableStateOf(false) }
    var settingPin by remember { mutableStateOf(false) }
    val count = vm.profiles.all.size
    Column(Modifier.settingsAnchor("Profiles"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingActionRow(stringResource(R.string.ui_manage_profiles), "Add, edit, lock or delete profiles",
            value = if (count == 1) "1 profile" else "$count profiles", chevron = true) { managing = true }
        if (count > 1) ToggleRow(stringResource(R.string.ui_ask_who_s_watching), stringResource(R.string.ui_show_the_profiles_when_ember_starts),
            vm.profiles.askProfileAtStart) { vm.profiles.toggleAskProfileAtStart() }
        GroupLabel(stringResource(R.string.ui_pin))
        SettingActionRow(if (vm.pin.pinSet) stringResource(R.string.st_change_pin) else stringResource(R.string.st_set_a_pin),
            stringResource(R.string.ui_a_four_digit_pin_guards_kids), value = if (vm.pin.pinSet) "Set" else "Not set", chevron = true) {
            if (vm.pin.pinSet) vm.pin.withPin("Enter the current PIN") { settingPin = true } else settingPin = true
        }
        if (vm.pin.pinSet && vm.profiles.all.none { KidsContentPolicy.restricted(it) })
            SettingActionRow(stringResource(R.string.ui_remove_pin), null) { vm.pin.withPin("Enter the PIN to remove it") { vm.pin.setPin(null) } }
        if (vm.profiles.all.any { KidsContentPolicy.restricted(it) }) Note(stringResource(R.string.st_remove_kids_content_locks_before_removing))
        if (!vm.pin.pinSet && vm.profiles.all.any { it.kids }) Note(stringResource(R.string.ui_no_pin_yet_a_kids_profile))
    }
    if (managing) ManageProfilesScreen(vm) { managing = false }
    if (settingPin) PinPad("Choose a new PIN", onDone = { pin -> vm.pin.setPin(pin); settingPin = false; true }, onCancel = { settingPin = false })
}

/** A full-screen page over Settings, with the accent glowing softly behind it. */
@Composable
private fun FullScreenPage(close: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogMotion()
        androidx.compose.runtime.CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides Fg) {
            val accent = MaterialTheme.colorScheme.primary
            Box(Modifier.fillMaxSize().background(Ink)
                .background(Brush.radialGradient(listOf(accent.copy(alpha = .22f), Color.Transparent), radius = 1400f)), content = content)
        }
    }
}

@Composable
private fun Breadcrumb(vararg parts: String) {
    Text(parts.joinToString("  ›  "), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Fg.copy(alpha = .85f), maxLines = 1)
}

/** Manage profiles: each profile as a large round avatar; OK edits it. Add profile and Add kids profile follow. */
@Composable
private fun ManageProfilesScreen(vm: HomeViewModel, close: () -> Unit) {
    var editing by remember { mutableStateOf<String?>(null) }
    var newKids by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    FullScreenPage(close) {
        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp)) {
            Breadcrumb("Settings", "Profiles & PIN", "Manage profiles")
            Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("Manage profiles", fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
                Text("Select a profile to edit it, or add a new one", fontSize = 15.sp, color = Fg.copy(alpha = .8f), modifier = Modifier.padding(top = 8.dp, bottom = 30.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.Top) {
                    vm.profiles.all.forEachIndexed { i, p ->
                        Column(Modifier.width(128.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box {
                                ProfileAvatar(p, 112.dp, if (i == 0) Modifier.focusRequester(first) else Modifier) { editing = p.id }
                                if (p.kids) Box(Modifier.align(Alignment.BottomEnd).size(30.dp).clip(CircleShape).background(Ink).border(2.dp, Fg, CircleShape),
                                    contentAlignment = Alignment.Center) {
                                    androidx.tv.material3.Icon(Icons.Outlined.Lock, null, Modifier.size(16.dp), tint = Fg)
                                }
                            }
                            Text(p.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            (if (p.id == vm.profiles.profileId) "IN USE" else if (p.kids) "KIDS" else null)?.let {
                                Text(it, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    AddCircle(stringResource(R.string.ui_add_profile), Icons.Outlined.Add) { editing = vm.profiles.addProfile(kids = false) }
                    AddCircle(stringResource(R.string.ui_add_kids_profile), Icons.Outlined.ChildCare) { newKids = true }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("OK", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(WashHi).padding(horizontal = 9.dp, vertical = 4.dp))
                Text("  Edit profile", fontSize = 14.sp)
            }
        }
    }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
    if (newKids) KidsSetupDialog(vm, null, close = { newKids = false }, onReady = { editing = it })
    editing?.let { id -> ProfileEditorScreen(vm, id) { editing = null } }
}

@Composable
private fun AddCircle(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Column(Modifier.width(128.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Focusable(onClick = onClick, modifier = Modifier.size(112.dp).border(2.dp, Fg.copy(alpha = .6f), CircleShape).semantics { contentDescription = label },
            radius = TvTokens.Shape.Pill, container = Color.Transparent, focusedContainer = PillColor, focusedContent = OnPillColor,
            focusedScale = TvTokens.Focus.Round) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                androidx.tv.material3.Icon(icon, null, Modifier.size(36.dp), tint = androidx.tv.material3.LocalContentColor.current)
            }
        }
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, textAlign = TextAlign.Center)
    }
}

/**
 * One profile's editor: its avatar and name on the left with what it can reach, the avatar choices
 * on the right. Changes apply as they are made; Done (or Back) saves the name.
 */
@Composable
private fun ProfileEditorScreen(vm: HomeViewModel, id: String, close: () -> Unit) {
    val p = vm.profiles.all.firstOrNull { it.id == id } ?: run { close(); return }
    var name by remember(id) { mutableStateOf(p.name) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var kidsSetup by remember { mutableStateOf<Profile?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var settingPin by remember { mutableStateOf(false) }
    var pendingLockChange by remember { mutableStateOf<(() -> Unit)?>(null) }
    val update: ((Profile) -> Profile) -> Unit = { change -> vm.profiles.updateProfile(id, change) }
    val done = { update { it.copy(name = name.trim().take(24).ifBlank { it.name }) }; close() }
    FullScreenPage(done) {
        Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { Breadcrumb("Profiles", name.ifBlank { p.name }) }
                if (p.id != vm.profiles.profileId) Chip(stringResource(R.string.ui_use_this_profile)) { done(); vm.profiles.switchProfile(p.id) }
                if (vm.profiles.all.size > 1) Chip(stringResource(R.string.ui_delete)) { deleting = true }
                Chip("Done", selected = true) { done() }
            }
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                // ---- left: who it is and what it can reach
                Column(Modifier.width(360.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileFace(p, 104.dp)
                        Text(name.ifBlank { "Profile name" }, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    GroupLabel("Name")
                    TextInput(name, { name = it.take(24) }, "Profile name", width = 352)
                    GroupLabel("Access")
                    ToggleRow(stringResource(R.string.ui_kids_profile), stringResource(R.string.ui_asks_for_the_pin_to_open), p.kids) {
                        if (!p.kids) kidsSetup = p.copy(kids = true, personal = false, kidsSetupRequired = true)
                        else update { it.copy(kids = false) }
                    }
                    if (p.kids) SettingActionRow(if (p.kidsSetupComplete) stringResource(R.string.st_review_parent_setup) else stringResource(R.string.st_complete_parent_setup),
                        null, chevron = true) { kidsSetup = p }
                    if (!p.kids) ToggleRow(stringResource(R.string.ui_personal_rows), stringResource(R.string.ui_continue_watching_up_next_your_watchlist), p.personal) {
                        update { it.copy(personal = !it.personal) }
                    }
                    ToggleRow(stringResource(R.string.ui_live_tv), "Show Live TV for this profile", p.live) { update { it.copy(live = !it.live) } }
                    SettingActionRow("Catalogs", "Which catalogs it sees", value = p.catalogs?.let { "${it.size} on" } ?: "All", chevron = true) { sheet = "catalogs" }
                    SettingActionRow("Apps", "Which apps it can open", value = p.apps?.let { "${it.size} on" } ?: "All", chevron = true) { sheet = "apps" }
                    if (p.kids) SettingActionRow("Content locks", "Rating limit and blocked genres", chevron = true) { sheet = "locks" }
                    SettingActionRow(stringResource(R.string.st_local_activity), stringResource(R.string.st_local_history_resume_positions_and_remembered),
                        value = if (p.activityMode == "shared") "Shared household" else "This profile", chevron = true) {
                        update { it.copy(activityMode = app.ember.tv.data.LocalActivity.mode(if (it.activityMode == "shared") "local" else "shared")) }
                    }
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Mute.copy(alpha = .35f)))
                // ---- right: the avatar
                AvatarChooser(p, update, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
    when (sheet) {
        "catalogs" -> TvDialog({ sheet = null }, width = 720.dp, scrollContent = true) {
            DialogHeading("Catalogs")
            ToggleRow(stringResource(R.string.ui_all_catalogs), stringResource(R.string.ui_off_only_the_catalogs_ticked_below), p.catalogs == null) {
                update { it.copy(catalogs = if (it.catalogs == null) emptySet() else null) }
            }
            p.catalogs?.let { allowed ->
                if (vm.allCatalogs.isEmpty()) Text(stringResource(R.string.ui_catalogs_appear_here_once_the_addons), color = Mute, fontSize = 13.sp)
                vm.allCatalogs.filter { it.homeable || it.browsable }.forEach { c ->
                    ToggleRow(c.label, c.addon.name, c.key in allowed) {
                        update { it.copy(catalogs = (it.catalogs ?: emptySet()).let { set -> if (c.key in set) set - c.key else set + c.key }) }
                    }
                }
            }
        }
        "apps" -> TvDialog({ sheet = null }, width = 720.dp, scrollContent = true) {
            DialogHeading("Apps")
            ToggleRow(stringResource(R.string.ui_all_apps), stringResource(R.string.ui_off_only_the_apps_ticked_below), p.apps == null) {
                update { it.copy(apps = if (it.apps == null) emptySet() else null) }
            }
            p.apps?.let { allowed ->
                vm.apps.forEach { a ->
                    ToggleRow(a.label, null, a.pkg in allowed) {
                        update { it.copy(apps = (it.apps ?: emptySet()).let { set -> if (a.pkg in set) set - a.pkg else set + a.pkg }) }
                    }
                }
            }
        }
        "locks" -> TvDialog({ sheet = null }, width = 760.dp, scrollContent = true) {
            DialogHeading("Content locks")
            KidsContentSettings(p) { change ->
                val save = { update(change) }
                if (vm.pin.pinSet || !KidsContentPolicy.restricted(change(p))) save() else { pendingLockChange = save; settingPin = true }
            }
        }
    }
    kidsSetup?.let { KidsSetupDialog(vm, it, close = { kidsSetup = null }) }
    if (deleting) ConfirmDestructive("Delete ${p.name}?", "This removes the profile. It does not delete history on connected tracker accounts.", { deleting = false }) {
        deleting = false
        close()
        vm.profiles.deleteProfile(id)
    }
    if (settingPin) PinPad("Choose a new PIN", onDone = { pin ->
        vm.pin.setPin(pin); pendingLockChange?.invoke(); pendingLockChange = null; settingPin = false; true
    }, onCancel = { settingPin = false; pendingLockChange = null })
}

/** The avatar: ready-made avatars, a letter on a colour, or a photo. Focusing an avatar shows its name. */
@Composable
private fun AvatarChooser(p: Profile, update: ((Profile) -> Profile) -> Unit, modifier: Modifier) {
    var tab by remember { mutableIntStateOf(0) }
    var focusedName by remember { mutableStateOf<String?>(null) }
    var choosingPhoto by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GroupLabel("Avatar", Modifier.padding(top = 0.dp))
        Segments(listOf("Avatars", "Colours", "Photo"), tab) { tab = it }
        when (tab) {
            0 -> {
                LazyVerticalGrid(GridCells.Adaptive(84.dp), Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(10.dp)) {
                    items(ProfileAvatars.all, key = { it.slug }) { a ->
                        val chosen = p.avatar == a.slug && Profile.usablePhoto(p.photo) == null
                        Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                            Focusable(onClick = { update { it.copy(avatar = a.slug, photo = null) } },
                                modifier = Modifier.size(64.dp).onFocusChanged { if (it.isFocused) focusedName = a.name }
                                    .semantics { contentDescription = a.name; selected = chosen },
                                radius = TvTokens.Shape.Pill, container = Color(a.color), focusedContainer = Color(a.color), focusedScale = TvTokens.Focus.Round) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Image(painterResource(a.drawable), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(.82f))
                                }
                            }
                            if (chosen) Box(Modifier.size(72.dp).border(2.dp, Fg, CircleShape))
                        }
                    }
                }
                Text(focusedName ?: "Focus an avatar to see its name", fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            1 -> {
                ProfileColorPicker(p.color) { color -> update { it.copy(color = color, avatar = null, photo = null) } }
                Text("A letter on a colour.", color = Mute, fontSize = 13.sp)
            }
            else -> {
                ButtonRow(spacing = 10.dp) {
                    Chip(if (p.photo == null) stringResource(R.string.st_use_a_photo) else stringResource(R.string.st_change_photo)) { choosingPhoto = true }
                    if (p.photo != null) Chip(stringResource(R.string.st_remove_photo)) { update { it.copy(photo = null) } }
                }
                Text("A picture on this TV or from a web link.", color = Mute, fontSize = 13.sp)
            }
        }
    }
    if (choosingPhoto) ProfilePhotoPicker(p.name, { choosingPhoto = false }) { photo -> update { it.copy(photo = photo) }; choosingPhoto = false }
}
