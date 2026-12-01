package app.ember.tv.ui

import app.ember.tv.saveApiKey

import androidx.compose.ui.res.stringResource
import app.ember.tv.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyRow
import app.ember.tv.screensaver.Photos
import app.ember.tv.screensaver.ScreensaverFeed
import app.ember.tv.HomeViewModel
import app.ember.tv.data.NavTabs
import app.ember.tv.data.Prefs
import app.ember.tv.tracker.SmartRows
import app.ember.tv.tracker.LinkMode
import app.ember.tv.tracker.Tracker
import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import app.ember.tv.MainActivity
import app.ember.tv.data.ApiKeys
import app.ember.tv.data.Legal
import app.ember.tv.data.About
import app.ember.tv.data.MetaEnhance
import androidx.compose.ui.draw.clip
import app.ember.tv.data.Meta
import app.ember.tv.data.Posters
import app.ember.tv.data.PosterConfig
import app.ember.tv.data.Backup
import app.ember.tv.data.Profile
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Settings pages, split out of SettingsScreen.kt. Accounts: API keys and profiles.

// ---------------------------------------------------------------- API keys

@Composable
internal fun ApiKeysHeader(vm: HomeViewModel) {
    Section(stringResource(R.string.ui_api_keys), stringResource(R.string.ui_for_services_that_need_one_keys)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.ui_typing_a_long_key_with_the),
                color = Mute,
                fontSize = 13.sp,
                modifier = Modifier.width(760.dp),
            )
            vm.keysMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp) }
        }
    }
}

/**
 * Settings > API keys as a grid of services (#214): each tile shows whether its key is there and
 * whether it is Required or Optional; OK opens the service's dialog to read about it and enter keys.
 */
@Composable
internal fun ApiKeysGrid(vm: HomeViewModel) {
    @Suppress("UNUSED_VARIABLE")
    val rev = vm.keysRev // read so the tiles redraw after a save
    var open by remember { mutableStateOf<ApiKeys.Service?>(null) }
    val services = ApiKeys.SERVICES.sortedWith(compareBy({ !ApiKeys.required(it) }, { it.name.lowercase() }))
    // #447: brand rows, the keys Ember needs first, then the optional ones.
    val (required, optional) = services.partition { ApiKeys.required(it) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (required.isNotEmpty()) ServiceCardGroup("Needed", "Ember needs these for posters, details and sign-in", required.map(::keyCard)) { c -> open = services.firstOrNull { it.name == c.id } }
        ServiceCardGroup("Optional", "Extra artwork, ratings, subtitles, AI and more", optional.map(::keyCard)) { c -> open = services.firstOrNull { it.name == c.id } }
    }
    open?.let { s -> ApiKeyDialog(vm, s) { open = null } }
}

/** #447: an API key service as a brand row: what it's for and whether its key is set. */
internal fun keyCard(s: ApiKeys.Service): ServiceCardInfo {
    val status = ApiKeys.status(ApiKeys.ready(s), ApiKeys.required(s))
    return ServiceCardInfo(s.name, s.name, s.usedFor.removePrefix("Optional AI: ").removePrefix("Optional: ").removePrefix("Optional ").substringBefore(". ").removeSuffix(".").replaceFirstChar { it.uppercase() },
        status = when (status) { ApiKeys.Status.SET -> "Key set"; ApiKeys.Status.MISSING_REQUIRED -> "Needs a key"; ApiKeys.Status.MISSING_OPTIONAL -> "No key" },
        state = when (status) { ApiKeys.Status.SET -> ServiceState.READY; ApiKeys.Status.MISSING_REQUIRED -> ServiceState.ATTENTION; ApiKeys.Status.MISSING_OPTIONAL -> ServiceState.OFF },
        brand = ServiceBrands.of(s.name))
}

private fun keyMark(status: ApiKeys.Status) = when (status) {
    ApiKeys.Status.SET -> ServiceMark.OK; ApiKeys.Status.MISSING_REQUIRED -> ServiceMark.PROBLEM; ApiKeys.Status.MISSING_OPTIONAL -> ServiceMark.OFF
}

/** A service's dialog (#214): what it's for, its limits, where to get a key, and the fields. */
@Composable
private fun ApiKeyDialog(vm: HomeViewModel, s: ApiKeys.Service, close: () -> Unit) {
    @Suppress("UNUSED_VARIABLE")
    val rev = vm.keysRev
    MediaDialog(s.name, close, resizeForKeyboard = true, wide = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ServiceStatusMark(keyMark(ApiKeys.status(ApiKeys.ready(s), ApiKeys.required(s))))
            ServiceTag(if (ApiKeys.required(s)) "Required" else "Optional", ApiKeys.required(s))
            Text(if (ApiKeys.ready(s)) "Key set" else "No key yet", fontSize = 14.sp)
        }
        Text(s.usedFor, fontSize = 14.sp)
        ApiKeys.LIMITS[s.name]?.let { Text(stringResource(R.string.tx_limits, it), color = Mute, fontSize = 13.sp) }
        Text(stringResource(R.string.ui_get_one, s.where), color = Mute, fontSize = 13.sp)
        vm.keysMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp) }
        s.fields.forEach { f -> KeyField(vm, f) }
        if (s.name == app.ember.tv.system.AdBlockDns.SERVICE) AdBlockStatus(vm)
        ButtonRow { Chip(stringResource(R.string.st_done)) { close() } }
    }
}

/** #409: whether ad blocking is on, and what it still needs. */
@Composable
private fun AdBlockStatus(vm: HomeViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val state = remember(vm.keysRev, vm.featuresOff) { app.ember.tv.system.AdBlockDns.refresh(context) }
    when (state) {
        app.ember.tv.system.AdBlockDns.State.ON -> Text("Ad blocking is on for the whole TV.", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
        app.ember.tv.system.AdBlockDns.State.FEATURE_OFF -> Text("Ad blocking is switched off in ${SettingsTab.FEATURES.path}.", color = Mute, fontSize = 13.sp)
        app.ember.tv.system.AdBlockDns.State.NEEDS_ACCESS -> {
            Text("Ember needs System access once to turn it on.", color = Mute, fontSize = 13.sp)
            ButtonRow { Chip("Open System access") { vm.openSettingsPage(SettingsTab.SYSTEM_ACCESS.name) } }
        }
        app.ember.tv.system.AdBlockDns.State.NO_PROFILE -> Unit
    }
}

@Composable
internal fun ApiKeyCard(vm: HomeViewModel, s: ApiKeys.Service) {
    @Suppress("UNUSED_VARIABLE")
    val rev = vm.keysRev // read so the card redraws after a save
    val ready = s.fields.filterNot { it.optional }.all { ApiKeys.get(it.id).isNotBlank() }
    Column(
        modifier = Modifier.width(760.dp).background(Panel, RoundedCornerShape(12.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(s.name, fontSize = 18.sp)
            Text(if (ready) "Ready" else "Not set", color = if (ready) MaterialTheme.colorScheme.primary else Mute, fontSize = 13.sp)
        }
        Text(s.usedFor, color = Mute, fontSize = 13.sp)
        Text(stringResource(R.string.ui_get_one, s.where), color = Mute, fontSize = 12.sp)
        s.fields.forEach { f -> KeyField(vm, f) }
    }
}

@Composable
internal fun KeyField(vm: HomeViewModel, f: ApiKeys.Field) {
    var value by remember(f.id) { mutableStateOf("") }
    val entered = ApiKeys.isEntered(f.id)
    val current = ApiKeys.get(f.id)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            f.label + ": " + when {
                entered -> "entered on this TV (${ApiKeys.hint(current)})"
                current.isNotBlank() -> "built into the app (${ApiKeys.hint(current)})"
                else -> "not set"
            },
            fontSize = 14.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TextInput(value, { value = it }, if (entered || current.isNotBlank()) "New ${f.label.lowercase()}" else f.label)
            Chip(stringResource(R.string.ui_save)) {
                if (value.isNotBlank()) {
                    vm.saveApiKey(f.id, value)
                    value = ""
                }
            }
            var removing by remember(f.id) { mutableStateOf(false) }
            if (entered) Chip(stringResource(R.string.ui_remove)) { removing = true }
            if (removing) ConfirmDestructive("Remove your ${f.label}?",
                "Ember goes back to the key built into the app if it has one. Otherwise, features that need it stop working until you enter it again.",
                { removing = false }, stringResource(R.string.ui_remove)) { vm.saveApiKey(f.id, "") }
        }
    }
}

// ---------------------------------------------------------------- Profiles

/** A profile's photo (#222): one of the pictures on this TV, or a link to one. */
@Composable
internal fun ProfilePhotoPicker(name: String, close: () -> Unit, onPick: (String) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Photos.granted(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    var pictures by remember { mutableStateOf<List<String>?>(null) }
    var link by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(allowed) {
        if (allowed) pictures = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { Photos.slides(context, null, ProfilePhotos.MAX).map { it.image } }.getOrDefault(emptyList()) }
    }
    MediaDialog("Photo for $name", close, resizeForKeyboard = true, wide = true) {
        Text(stringResource(R.string.tx_from_this_tv_s_pictures), fontSize = 15.sp)
        when {
            !allowed -> Chip(stringResource(R.string.ui_allow_access_to_pictures)) { ask.launch(Photos.permission) }
            pictures == null -> Text(stringResource(R.string.tx_loading), color = Mute, fontSize = 13.sp)
            pictures!!.isEmpty() -> Text(stringResource(R.string.ui_no_pictures_found_on_this_tv), color = Mute, fontSize = 13.sp)
            else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                pictures!!.chunked(ProfilePhotos.PER_ROW).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        line.forEach { uri ->
                            Focusable(onClick = { onPick(uri) }, modifier = Modifier.size(96.dp).testTag("profile_photo").semantics { contentDescription = "Photo " + (pictures!!.indexOf(uri) + 1) }, radius = TvTokens.Shape.Pill, container = PanelHi, focusedScale = TvTokens.Focus.Round) {
                                coil.compose.AsyncImage(uri, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(CircleShape))
                            }
                        }
                    }
                }
            }
        }
        Text(stringResource(R.string.tx_or_a_link_to_a_picture), fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TextInput(link, { link = it.take(500) }, "https://…")
            Chip(stringResource(R.string.st_use_this_picture)) { Profile.usablePhoto(link)?.let(onPick) ?: run { message = "Enter a link that starts with https://." } }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp) }
        ButtonRow { Chip(stringResource(R.string.ui_cancel)) { close() } }
    }
}

internal object ProfilePhotos { const val MAX = 24; const val PER_ROW = 8 }

/** Settings > Profiles: add, edit and remove profiles, and the PIN that guards Kids profiles. */
