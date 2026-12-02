package app.ember.tv.ui

import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import app.ember.tv.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.border
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Add
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.ember.tv.HomeViewModel
import kotlinx.coroutines.delay

/**
 * "Who's watching?": a full page of large round avatars, as on Manage profiles. OK on one switches
 * to it; Add profile creates one here; Manage profiles opens Settings > Profiles.
 */
@Composable
fun ProfilePicker(vm: HomeViewModel, onManage: () -> Unit) {
    val first = remember { FocusRequester() }
    var adding by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf<app.ember.tv.data.Profile?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    FullScreenPage({ vm.profiles.showProfilePicker = false }) {
        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(stringResource(R.string.ui_who_s_watching), fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
                Text("Choose a profile", fontSize = 15.sp, color = Fg.copy(alpha = .8f), modifier = Modifier.padding(top = 8.dp, bottom = 30.dp))
                // #539: every profile fits on one line; with many, the avatars get smaller.
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val count = vm.profiles.all.size + 1
                val gap = if (count > 6) 16.dp else 26.dp
                val avatar = ((maxWidth - gap * (count - 1)) / count - 16.dp).coerceIn(56.dp, 112.dp)
                val small = avatar < 96.dp
                Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Top) {
                    vm.profiles.all.forEach { p ->
                        val current = p.id == vm.profiles.profileId
                        Column(Modifier.width(avatar + 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box {
                                ProfileAvatar(p, avatar, if (current) Modifier.focusRequester(first) else Modifier, onLongClick = { options = p }) {
                                    if (current) vm.profiles.showProfilePicker = false else vm.profiles.switchProfile(p.id)
                                }
                                if (p.kids) Box(Modifier.align(Alignment.BottomEnd).size(if (small) 24.dp else 30.dp).clip(CircleShape).background(Ink).border(2.dp, Fg, CircleShape),
                                    contentAlignment = Alignment.Center) {
                                    androidx.tv.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Lock, null, Modifier.size(16.dp), tint = Fg)
                                }
                            }
                            Text(p.name, fontSize = if (small) 14.sp else 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            (if (current) "IN USE" else if (p.kids) "KIDS" else if (p.admin) "ADMIN" else null)?.let {
                                Text(it, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    AddCircle(stringResource(R.string.ui_add_profile), androidx.compose.material.icons.Icons.Outlined.Add, avatar) {
                        // #534: from a Kids profile, a new profile needs the PIN, as its settings do.
                        if (vm.profiles.profile.kids && vm.pin.pinSet) vm.pin.withPin("Enter the PIN") { adding = true } else adding = true
                    }
                }
                }
            }
            Chip(stringResource(R.string.ui_manage_profiles)) {
                vm.profiles.showProfilePicker = false
                onManage()
            }
        }
    }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { first.requestFocus() }
    }
    if (adding) ProfileEditorScreen(vm, null) { adding = false }
    // Holding OK on a profile: its settings (behind the PIN from a Kids profile, as Settings is).
    options?.let { p ->
        OptionMenu(p.name, listOf(MenuOption("Profile settings") {
            options = null
            if (vm.profiles.profile.kids && vm.pin.pinSet) vm.pin.withPin("Enter the PIN") { editing = p.id } else editing = p.id
        }), { options = null })
    }
    editing?.let { id -> ProfileEditorScreen(vm, id) { editing = null } }
}

/**
 * Four-digit PIN pad for the remote. [onDone] gets the digits; it returns false for a wrong PIN,
 * which clears the pad and says so.
 */
@Composable
fun PinPad(title: String, onDone: (String) -> Boolean, onCancel: () -> Unit, vm: HomeViewModel? = null) {
    var digits by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    TvDialog(onCancel,width=380.dp,scrollContent=true,horizontalAlignment=Alignment.CenterHorizontally) {
        DialogHeading(title)
        ButtonRow(spacing = 14.dp) {
            repeat(4) { i ->
                Box(
                    Modifier.size(16.dp).clip(CircleShape)
                        .background(if (i < digits.length) MaterialTheme.colorScheme.primary else Fg.copy(alpha = 0.25f)),
                )
            }
        }
        Text(
            when {
                vm != null && vm.pin.pinWait > 0 -> "Too many tries. Wait ${vm.pin.pinWait} s."
                wrong -> "Wrong PIN. Try again."
                else -> " "
            },
            color = LiveRed,
            fontSize = 13.sp,
        )
        val keys = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "✕"))
        keys.forEachIndexed { r, row ->
            Row(Modifier.widthIn(max=252.dp).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                row.forEachIndexed { c, k ->
                    Box(Modifier.weight(1f).then(if(r==0 && c==0)Modifier.focusRequester(first) else Modifier)) {
                        Chip(k, modifier = Modifier.fillMaxWidth()) {
                            when (k) {
                                "⌫" -> digits = digits.dropLast(1)
                                "✕" -> onCancel()
                                else -> if (digits.length < 4) {
                                    digits += k
                                    wrong = false
                                    if (digits.length == 4) {
                                        val ok = onDone(digits)
                                        if (!ok) {
                                            wrong = true
                                            digits = ""
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

    }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { first.requestFocus() }
    }
}

/** Every choice previews the actual avatar colour; only activation changes the saved selection. */
@Composable
internal fun ProfileColorPicker(selected:Int,onSelect:(Int)->Unit) {
    val names=stringArrayResource(R.array.profile_color_names)
    val colors=app.ember.tv.data.Profile.COLORS
    val current=selected.takeIf {it in colors.indices} ?: 0
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.profile_color_current,names[current]),fontSize=TvTokens.Type.CompactBody.sp,color=Mute)
        ButtonRow(Modifier.selectableGroup(),spacing=10.dp) {
            colors.forEachIndexed {index,value->
                val color=Color(value)
                val label=names[index]
                var focused by remember {mutableStateOf(false)}
                Box(contentAlignment=Alignment.Center) {
                    Focusable(onClick={onSelect(index)},modifier=Modifier.size(44.dp)
                        .onFocusChanged {focused=it.isFocused}.semantics {
                            contentDescription=label
                            this.selected=index==current
                        },role=Role.RadioButton,radius=TvTokens.Shape.Pill,
                        container=color,focusedContainer=color,focusedContent=readablePillText(color),focusedScale=TvTokens.Focus.Round) {
                        Box(Modifier.size(44.dp),contentAlignment=Alignment.Center) {
                            if(index==current)MaterialGlyph(Icons.Outlined.Check,readablePillText(color),22.dp)
                        }
                    }
                    ToolbarHint(label,focused)
                }
            }
        }
    }
}
