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
import androidx.compose.material.icons.outlined.Check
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
            if (vm.pin.pinSet) vm.pin.withPin("Enter the current PIN", always = true) { settingPin = true } else settingPin = true
        }
        if (vm.pin.pinSet && vm.profiles.all.none { KidsContentPolicy.restricted(it) })
            SettingActionRow(stringResource(R.string.ui_remove_pin), null) { vm.pin.withPin("Enter the PIN to remove it", always = true) { vm.pin.setPin(null) } }
        // #582
        if (vm.pin.pinSet) StepSlider("Ask for the PIN again", PinGrace.values, PinGrace.near(vm.pin.grace), PinGrace::label,
            width = androidx.compose.ui.unit.Dp.Unspecified) { vm.pin.updateGrace(it) }
        if (vm.profiles.all.any { KidsContentPolicy.restricted(it) }) Note(stringResource(R.string.st_remove_kids_content_locks_before_removing))
        if (!vm.pin.pinSet && vm.profiles.all.any { it.kids }) Note(stringResource(R.string.ui_no_pin_yet_a_kids_profile))
    }
    if (managing) ManageProfilesScreen(vm) { managing = false }
    if (settingPin) PinPad("Choose a new PIN", onDone = { pin -> vm.pin.setPin(pin); settingPin = false; true }, onCancel = { settingPin = false })
}

/** #582: minutes a right PIN is remembered; Kids profiles always ask. */
internal object PinGrace {
    val values = listOf(0, 1, 5, 15, 30, 60)
    fun near(v: Int): Int = values.minByOrNull { kotlin.math.abs(it - v) } ?: 0
    fun label(m: Int): String = when (m) { 0 -> "Every time"; 60 -> "After 1 hour"; else -> "After $m min" }
}

/** A full-screen page over Settings, with the accent glowing softly behind it. */
@Composable
internal fun FullScreenPage(close: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogMotion()
        androidx.compose.runtime.CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides Fg) {
            // The theme's own page background, as Search and Live TV use.
            Box(Modifier.fillMaxSize()) {
                SearchBackdrop()
                content()
            }
        }
    }
}

@Composable
internal fun Breadcrumb(vararg parts: String) {
    Text(parts.joinToString("  ›  "), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Fg.copy(alpha = .85f), maxLines = 1)
}

/** Manage profiles: each profile as a large round avatar; OK edits it. Add profile and Add kids profile follow. */
@Composable
private fun ManageProfilesScreen(vm: HomeViewModel, close: () -> Unit) {
    var editing by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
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
                            (if (p.id == vm.profiles.profileId) "IN USE" else if (p.kids) "KIDS" else if (p.admin) "ADMIN" else null)?.let {
                                Text(it, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    AddCircle(stringResource(R.string.ui_add_profile), Icons.Outlined.Add) { adding = true }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("OK", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(WashHi).padding(horizontal = 9.dp, vertical = 4.dp))
                Text("  Edit profile", fontSize = 14.sp)
            }
        }
    }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
    if (adding) ProfileEditorScreen(vm, null) { adding = false }
    editing?.let { id -> ProfileEditorScreen(vm, id) { editing = null } }
}

@Composable
internal fun AddCircle(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, avatar: androidx.compose.ui.unit.Dp = 112.dp, onClick: () -> Unit) {
    Column(Modifier.width(avatar + 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Focusable(onClick = onClick, modifier = Modifier.size(avatar).border(2.dp, Fg.copy(alpha = .6f), CircleShape).semantics { contentDescription = label },
            radius = TvTokens.Shape.Pill, container = Color.Transparent, focusedContainer = PillColor, focusedContent = OnPillColor,
            focusedScale = TvTokens.Focus.Round) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                androidx.tv.material3.Icon(icon, null, Modifier.size(36.dp), tint = androidx.tv.material3.LocalContentColor.current)
            }
        }
        Text(label, fontSize = if (avatar < 96.dp) 14.sp else 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, textAlign = TextAlign.Center)
    }
}

/**
 * One profile's editor, for a new profile ([id] null) or an existing one. It works on a copy:
 * nothing is saved until Save (or Create); Cancel and Back leave the profile as it was.
 * Turning Kids on finishes in the guided kids setup after Save.
 */
@Composable
internal fun ProfileEditorScreen(vm: HomeViewModel, id: String?, close: () -> Unit) {
    val original = id?.let { i -> vm.profiles.all.firstOrNull { it.id == i } }
    if (id != null && original == null) { LaunchedEffect(Unit) { close() }; return }
    var draft by remember(id) { mutableStateOf(original ?: Profile(java.util.UUID.randomUUID().toString().take(8), "",
        color = vm.profiles.all.size % Profile.COLORS.size, activityMode = app.ember.tv.data.LocalActivity.LOCAL)) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var kidsSetup by remember { mutableStateOf<Profile?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var settingPin by remember { mutableStateOf(false) }
    val p = draft
    val update: ((Profile) -> Profile) -> Unit = { change -> draft = change(draft) }
    val title = p.name.trim().ifBlank { original?.name ?: "New profile" }
    fun save() {
        val ready = draft.copy(name = draft.name.trim().take(24).ifBlank { original?.name ?: "Profile ${vm.profiles.all.size + 1}" })
        if (KidsContentPolicy.restricted(ready) && !vm.pin.pinSet) { settingPin = true; return }
        // A profile turning into a Kids profile goes through the guided setup, which saves it.
        if (ready.kids && (original?.kids != true || ready.kidsSetupRequired) && !ready.kidsSetupComplete) { kidsSetup = ready; return }
        if (original == null) {
            val newId = vm.profiles.addProfile(kids = false)
            vm.profiles.updateProfile(newId) { ready.copy(id = newId) }
        } else vm.profiles.updateProfile(original.id) { ready }
        close()
    }
    FullScreenPage(close) {
        Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { Breadcrumb("Profiles", if (original == null) "New profile" else title) }
                if (original != null && original.id != vm.profiles.profileId) Chip(stringResource(R.string.ui_use_this_profile)) { vm.profiles.switchProfile(original.id); close() }
                if (original != null && vm.profiles.all.size > 1) Chip(stringResource(R.string.ui_delete)) { deleting = true }
                Chip(stringResource(R.string.ui_cancel)) { close() }
                Chip(if (original == null) "Create" else "Save", selected = true) { save() }
            }
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                // ---- left: who it is and what it can reach
                Column(Modifier.width(360.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileFace(p, 104.dp)
                        Text(p.name.ifBlank { "Profile name" }, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    GroupLabel("Name")
                    TextInput(p.name, { v -> update { it.copy(name = v.take(24)) } }, "Profile name", width = 352)
                    GroupLabel("Profile type")
                    val type = when { p.admin -> 2; p.kids -> 1; else -> 0 }
                    Segments(listOf("Standard", "Kids", "Admin"), type, fill = true) { chosen ->
                        if (chosen != type) update {
                            when (chosen) {
                                // Kids starting points: family-sounding catalogs, apps that don't change the TV or open the web.
                                1 -> it.copy(kids = true, admin = false, personal = false, live = false, kidsSetupRequired = true,
                                    catalogs = vm.allCatalogs.filter { c -> Profile.KIDS_WORDS.containsMatchIn(c.label) }.map { c -> c.key }.toSet(),
                                    apps = vm.apps.filterNot { a -> Profile.KIDS_BLOCKED.containsMatchIn(a.pkg) }.map { a -> a.pkg }.toSet())
                                // Admin: nothing blocked or hidden.
                                2 -> it.copy(admin = true, kids = false, catalogs = null, apps = null, live = true, personal = true,
                                    lockedGenre = null, maxTvRating = null)
                                else -> it.copy(kids = false, admin = false)
                            }
                        }
                    }
                    Text(when (type) {
                        1 -> stringResource(R.string.ui_asks_for_the_pin_to_open)
                        2 -> "Nothing blocked or hidden: every catalog, app and Live TV."
                        else -> "Choose what it can see below."
                    }, color = Mute, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
                    GroupLabel("Access")
                    if (!p.kids) ToggleRow(stringResource(R.string.ui_personal_rows), stringResource(R.string.ui_continue_watching_up_next_your_watchlist), p.personal) {
                        update { it.copy(personal = !it.personal) }
                    }
                    if (!p.admin) {
                        ToggleRow(stringResource(R.string.ui_live_tv), "Show Live TV for this profile", p.live) { update { it.copy(live = !it.live) } }
                        SettingActionRow("Catalogs", "Which catalogs it sees", value = p.catalogs?.let { "${it.size} on" } ?: "All", chevron = true) { sheet = "catalogs" }
                        SettingActionRow("Apps", "Which apps it can open", value = p.apps?.let { "${it.size} on" } ?: "All", chevron = true) { sheet = "apps" }
                    }
                    if (p.kids) SettingActionRow("Content locks", "Rating limit and blocked genres", chevron = true) { sheet = "locks" }
                    // #581
                    ToggleRow("Lock addons", if (vm.pin.pinSet) "Installing, removing, moving or pausing this profile's addons asks for the PIN."
                        else "Set a PIN first (Settings › Profiles).", p.addonsLocked) { if (vm.pin.pinSet) update { it.copy(addonsLocked = !it.addonsLocked) } }
                    SettingActionRow(stringResource(R.string.st_local_activity), stringResource(R.string.st_local_history_resume_positions_and_remembered),
                        value = if (p.activityMode == app.ember.tv.data.LocalActivity.SHARED) "Shared household" else "This profile", chevron = true) {
                        update { it.copy(activityMode = if (it.activityMode == app.ember.tv.data.LocalActivity.SHARED) app.ember.tv.data.LocalActivity.LOCAL else app.ember.tv.data.LocalActivity.SHARED) }
                    }
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Mute.copy(alpha = .35f)))
                // ---- right: the avatar
                AvatarChooser(p, update, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
    when (sheet) {
        "catalogs" -> CatalogPicker(vm, p.catalogs, { sheet = null }) { value -> update { it.copy(catalogs = value) } }
        "apps" -> AppPicker(vm, p.apps, { sheet = null }) { value -> update { it.copy(apps = value) } }
        "locks" -> TvDialog({ sheet = null }, width = 760.dp, scrollContent = true) {
            DialogHeading("Content locks")
            KidsContentSettings(p) { change -> update(change) }
        }
    }
    kidsSetup?.let { ready -> KidsSetupDialog(vm, ready, close = { kidsSetup = null; if (vm.profiles.all.any { it.id == ready.id && it.kids }) close() }) }
    if (deleting && original != null) ConfirmDestructive("Delete ${original.name}?", "This removes the profile. It does not delete history on connected tracker accounts.", { deleting = false }) {
        deleting = false
        close()
        vm.profiles.deleteProfile(original.id)
    }
    if (settingPin) PinPad("Choose a new PIN", onDone = { pin -> vm.pin.setPin(pin); settingPin = false; save(); true }, onCancel = { settingPin = false })
}

/**
 * Which catalogs a profile sees: All, or picked from cards sorted by addon, kind or name, filtered
 * by addon and kind, with on and off for everything shown.
 */
@Composable
private fun CatalogPicker(vm: HomeViewModel, selected: Set<String>?, close: () -> Unit, onChange: (Set<String>?) -> Unit) {
    val all = remember(vm.allCatalogs) { vm.allCatalogs.filter { it.homeable || it.browsable } }
    var kind by remember { mutableIntStateOf(0) }
    var addon by remember { mutableStateOf<String?>(null) }
    var sort by remember { mutableIntStateOf(0) }
    val sorts = listOf("By addon", "A to Z", "On first")
    val addonNames = remember(all) { all.map { it.addon.name }.distinct() }
    fun kindOf(type: String) = when (type) { "movie" -> 1; "series", "anime", "tv" -> 2; else -> 3 }
    val shown = remember(all, kind, addon, sort, selected) {
        all.filter { (kind == 0 || kindOf(it.type) == kind) && (addon == null || it.addon.name == addon) }.let { list ->
            when (sort) {
                1 -> list.sortedBy { it.label.lowercase() }
                2 -> list.sortedWith(compareBy({ selected != null && it.key !in selected }, { it.label.lowercase() }))
                else -> list.sortedWith(compareBy({ it.addon.name.lowercase() }, { it.label.lowercase() }))
            }
        }
    }
    TvDialog(close, width = 1000.dp, height = 640.dp) {
        DialogHeading("Catalogs")
        ToggleRow(stringResource(R.string.ui_all_catalogs), if (selected == null) "Every catalog, including new ones" else "${selected.size} of ${all.size} on",
            selected == null) { onChange(if (selected == null) all.map { it.key }.toSet() else null) }
        if (selected != null) {
            if (all.isEmpty()) Text(stringResource(R.string.ui_catalogs_appear_here_once_the_addons), color = Mute, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Segments(listOf("All", "Movies", "Shows", "Other"), kind) { kind = it }
                Chip(sorts[sort]) { sort = (sort + 1) % sorts.size }
                Chip("Turn on shown") { onChange(selected + shown.map { it.key }) }
                Chip("Turn off shown") { onChange(selected - shown.map { it.key }.toSet()) }
            }
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(6.dp)) {
                item { Chip("All addons", selected = addon == null) { addon = null } }
                items(addonNames.size) { i ->
                    val name = addonNames[i]
                    Chip(name, selected = addon == name) { addon = name }
                }
            }
            LazyVerticalGrid(GridCells.Adaptive(220.dp), Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(8.dp)) {
                items(shown, key = { it.key }) { c ->
                    val on = c.key in selected
                    Focusable(onClick = { onChange(if (on) selected - c.key else selected + c.key) },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = c.label; this.selected = on },
                        radius = TvTokens.Shape.Control, container = if (on) MaterialTheme.colorScheme.primary.copy(alpha = .3f) else Wash,
                        focusedContainer = PillColor, focusedContent = OnPillColor, outline = false, focusedScale = TvTokens.Focus.Control) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(c.label, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(c.addon.name + " · " + listOf("", "Movies", "Shows", "Other")[kindOf(c.type)], fontSize = 12.sp,
                                    color = androidx.tv.material3.LocalContentColor.current.copy(alpha = .7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (on) androidx.tv.material3.Icon(Icons.Outlined.Check, null, Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Which apps a profile can open: All, or picked from a grid of the apps' own pictures. */
@Composable
private fun AppPicker(vm: HomeViewModel, selected: Set<String>?, close: () -> Unit, onChange: (Set<String>?) -> Unit) {
    val apps = vm.apps
    TvDialog(close, width = 1000.dp, height = 640.dp) {
        DialogHeading("Apps")
        ToggleRow(stringResource(R.string.ui_all_apps), if (selected == null) "Every app, including new ones" else "${selected.size} of ${apps.size} on",
            selected == null) { onChange(if (selected == null) apps.map { it.pkg }.toSet() else null) }
        if (selected != null) {
            ButtonRow(spacing = 10.dp) {
                Chip("Turn all on") { onChange(apps.map { it.pkg }.toSet()) }
                Chip("Turn all off") { onChange(emptySet()) }
            }
            Text("Dimmed apps are off. OK turns one on or off.", color = Mute, fontSize = 13.sp)
            LazyVerticalGrid(GridCells.Adaptive(160.dp), Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(14.dp)) {
                items(apps, key = { it.pkg }) { a ->
                    val on = a.pkg in selected
                    val toggle = { onChange(if (on) selected - a.pkg else selected + a.pkg) }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box {
                            AppTile(a, dim = !on, onClick = toggle, onLongClick = toggle, width = 150.dp)
                            if (on) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center) {
                                androidx.tv.material3.Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                        Text(a.label, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (on) Fg else Mute)
                    }
                }
            }
        }
    }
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
