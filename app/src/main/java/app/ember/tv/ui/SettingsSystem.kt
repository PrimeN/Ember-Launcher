package app.ember.tv.ui

import app.ember.tv.phoneHandler
import app.ember.tv.resetTabs
import app.ember.tv.toggleTab

import app.ember.tv.addServer
import app.ember.tv.disconnectPlex
import app.ember.tv.disconnectTracker
import app.ember.tv.discoverServers
import app.ember.tv.linkUsername
import app.ember.tv.refreshPhotos
import app.ember.tv.removeServer
import app.ember.tv.startLink
import app.ember.tv.startPlexLink
import app.ember.tv.toggleScreensaverSource
import app.ember.tv.toggleTracker
import app.ember.tv.toggleTrackerReports
import app.ember.tv.quickConnect
import app.ember.tv.toggleTrackerSync
import app.ember.tv.syncTrackers
import app.ember.tv.applyHeldRemovals
import app.ember.tv.updatePhotoFolder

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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.compose.ui.graphics.toArgb
import androidx.tv.material3.Text
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyRow
import app.ember.tv.screensaver.Photos
import app.ember.tv.screensaver.ScreensaverFeed
import app.ember.tv.HomeViewModel
import app.ember.tv.data.NavTabs
import app.ember.tv.data.Prefs
import app.ember.tv.data.AutoBackup
import app.ember.tv.tracker.SmartRows
import app.ember.tv.tracker.LinkMode
import app.ember.tv.tracker.Tracker
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
import app.ember.tv.MainActivity
import app.ember.tv.data.ApiKeys
import app.ember.tv.data.Legal
import app.ember.tv.data.About
import app.ember.tv.data.MetaEnhance
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import app.ember.tv.data.Meta
import app.ember.tv.data.Posters
import app.ember.tv.data.PosterConfig
import app.ember.tv.data.Backup
import app.ember.tv.data.Profile
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Settings pages, split out of SettingsScreen.kt. System and accounts pages that share helpers: trackers, media servers, weather, screensaver, backup, restore, phone setup.

// ---------------------------------------------------------------- Backup & restore

/** What a backup holds, shown on both the Back up and Restore pages. */
internal const val BACKUP_CONTENTS =
    "One file with everything: settings, top menu, Home rows, addons, watchlist, screensaver, playback positions, tracker and media server sign-ins, and API keys entered here."

@Composable
internal fun BackupStatus(vm: HomeViewModel) {
    if (vm.backup.backupBusy) Text(stringResource(R.string.ui_working), color = Mute, fontSize = 14.sp)
    vm.backup.backupMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp) }
}

@Composable
internal fun PassphraseField(value: String, onChange: (String) -> Unit, restoring: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextInput(value, onChange, if (restoring) "Passphrase, if the backup has one" else "Passphrase (recommended)", password = true)
        Text(
            when {
                restoring -> "Only needed for backups saved with a passphrase."
                value.isEmpty() -> "Without a passphrase the file is plain text, and anyone who gets it can use your sign-ins and keys."
                else -> "The backup is encrypted with this passphrase. It is not saved anywhere, so keep it safe: without it the backup cannot be restored."
            },
            color = Mute,
            fontSize = 13.sp,
            modifier = Modifier.widthIn(max = 760.dp),
        )
    }
}

/** A small heading over a group of rows on the Backup page. */
@Composable
private fun BackupGroupLabel(text: String) {
    Text(text.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Mute, letterSpacing = 1.6.sp,
        modifier = Modifier.padding(start = 6.dp, top = 10.dp))
}

/** Backup & restore: two groups of rows; each opens what it needs in a window. */
@Composable
internal fun BackupPage(vm: HomeViewModel) {
    var open by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.backup.refreshAutoBackups(); vm.backup.refreshBackupFiles() }
    // A checked backup waits for confirmation in its own window.
    LaunchedEffect(vm.backup.pendingRestore) { if (vm.backup.pendingRestore != null) open = null }
    val autoMode = AutoBackup.choices.firstOrNull { it.first == vm.backup.autoBackupMode }?.second ?: "Off"
    val lastAuto = vm.backup.autoBackups.firstOrNull()?.let { "last " + AutoBackup.label(it) } ?: "none yet"
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BackupStatus(vm)
        BackupGroupLabel(stringResource(R.string.ui_back_up))
        Column(Modifier.settingsAnchor("Back up"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingActionRow("Back up now", "Saves a backup file on this TV", chevron = true) { open = "save" }
            SettingActionRow("Save a backup to your phone", "Scan a code, then download the file on your phone or computer", chevron = true) { open = "phone-save" }
            SettingActionRow("Automatic backups", "$autoMode · $lastAuto", chevron = true) { open = "auto" }
        }
        BackupGroupLabel(stringResource(R.string.ui_restore))
        Column(Modifier.settingsAnchor("Restore"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingActionRow("Restore from this TV", "Backup files and automatic backups saved here", chevron = true) { open = "tv" }
            SettingActionRow("Restore from your phone", "Send a backup file from your phone or computer", chevron = true) { open = "phone-restore" }
            SettingActionRow("Restore from a web link", "A direct link to a backup file, for a new TV or after a reset", chevron = true) { open = "link" }
        }
    }
    val close = { open = null }
    when (open) {
        "save" -> SaveBackupDialog(vm, close)
        "phone-save" -> PhoneBackupDialog(vm, "Save a backup to your phone", "backup", "3. Enter a passphrase and download the file.", close)
        "auto" -> AutoBackupDialog(vm, close)
        "tv" -> RestoreFromTvDialog(vm, close)
        "phone-restore" -> PhoneBackupDialog(vm, "Restore from your phone", "restore", "3. Choose the backup file and send it to the TV.", close)
        "link" -> RestoreFromLinkDialog(vm, close)
    }
    vm.backup.pendingRestore?.let { (_, sum) -> RestoreConfirmDialog(vm, sum) }
}

@Composable
private fun SaveBackupDialog(vm: HomeViewModel, close: () -> Unit) {
    var passphrase by remember { mutableStateOf("") }
    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { vm.backup.saveBackupTo(it, passphrase) }
    }
    TvDialog(close, width = 820.dp, height = 600.dp, resizeForKeyboard = true, scrollContent = true) {
        DialogHeading("Back up now")
        Text(BACKUP_CONTENTS, color = Mute, fontSize = 13.sp)
        PassphraseField(passphrase, { passphrase = it }, restoring = false)
        ButtonRow(spacing = 10.dp) {
            Chip(stringResource(R.string.ui_save_to_downloads)) { vm.backup.saveBackupToDownloads(passphrase) }
            if (vm.backup.backupPickerAvailable) Chip(stringResource(R.string.ui_choose_where_to_save)) { createFile.launch(Backup.fileName()) }
        }
        Text(stringResource(R.string.ui_saves_to_download_ember_on_this), color = Mute, fontSize = 12.sp)
        BackupStatus(vm)
    }
}

@Composable
private fun AutoBackupDialog(vm: HomeViewModel, close: () -> Unit) {
    TvDialog(close, width = 820.dp, scrollContent = true) {
        DialogHeading("Automatic backups")
        Text("Kept on this TV, encrypted, newest ${AutoBackup.KEEP}. They restore on this TV only and are removed if Ember is uninstalled.", color = Mute, fontSize = 13.sp)
        Choice(AutoBackup.choices, vm.backup.autoBackupMode, "Back up automatically") { vm.backup.chooseAutoBackupMode(it) }
        Text(listOfNotNull(vm.backup.autoBackups.firstOrNull()?.let { "Last: " + AutoBackup.label(it) } ?: "None yet.",
            vm.backup.autoBackupError?.let { "The last attempt failed: $it" }).joinToString(" "), color = Mute, fontSize = 13.sp)
        Chip("Back up now") { vm.backup.autoBackupNow() }
        BackupStatus(vm)
    }
}

@Composable
private fun RestoreFromTvDialog(vm: HomeViewModel, close: () -> Unit) {
    var passphrase by remember { mutableStateOf("") }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.backup.openBackup(it, passphrase) }
    }
    @Composable fun Saved(name: String, date: String?, restore: () -> Unit) {
        Row(Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            date?.let { Text(it, color = Mute, fontSize = 13.sp) }
            Chip(stringResource(R.string.ui_restore)) { restore() }
        }
    }
    TvDialog(close, width = 820.dp, height = 620.dp, resizeForKeyboard = true, scrollContent = true) {
        DialogHeading("Restore from this TV")
        BackupStatus(vm)
        if (vm.backup.autoBackups.isNotEmpty()) {
            Text("Automatic backups · no passphrase needed", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            vm.backup.autoBackups.forEach { saved -> Saved(AutoBackup.label(saved), null) { vm.backup.openAutoBackup(saved) } }
        }
        Text("Backup files", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        PassphraseField(passphrase, { passphrase = it }, restoring = true)
        if (vm.backup.backupFiles.isEmpty()) Text(stringResource(R.string.ui_no_backups_saved_on_this_tv), color = Mute, fontSize = 13.sp)
        else vm.backup.backupFiles.take(8).forEach { f ->
            Saved(f.name, app.ember.tv.data.DisplayDates.dateTime(f.modified)) { vm.backup.openBackup(f.uri, passphrase) }
        }
        if (vm.backup.backupPickerAvailable) Chip(stringResource(R.string.ui_choose_a_backup_file)) { openFile.launch(arrayOf("*/*")) }
    }
}

@Composable
private fun RestoreFromLinkDialog(vm: HomeViewModel, close: () -> Unit) {
    var passphrase by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    TvDialog(close, width = 820.dp, height = 600.dp, resizeForKeyboard = true, scrollContent = true) {
        DialogHeading("Restore from a web link")
        Text(stringResource(R.string.ui_put_the_backup_somewhere_the_tv), color = Mute, fontSize = 13.sp)
        TextInput(link, { link = it }, "Direct link to a backup file", width = 700)
        PassphraseField(passphrase, { passphrase = it }, restoring = true)
        Chip(stringResource(R.string.ui_restore_from_link)) { vm.backup.openBackupLink(link, passphrase) }
        BackupStatus(vm)
    }
}

/** A short phone session that opens straight on the phone page's backup or restore section. */
@Composable
private fun PhoneBackupDialog(vm: HomeViewModel, title: String, section: String, lastStep: String, close: () -> Unit) {
    val setup = remember { app.ember.tv.phone.PhoneSetup(vm::phoneHandler, phonePageAccent(vm.look.accent)) }
    var link by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var seconds by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    androidx.compose.runtime.DisposableEffect(setup) {
        link = runCatching { setup.start() }.getOrNull()
        if (link == null) { setup.stop(); failed = true }
        onDispose { setup.stop(); vm.clearPendingContent() }
    }
    LaunchedEffect(link) {
        while (link != null) {
            val remaining = setup.remainingMillis
            if (remaining <= 0) { close(); break }
            seconds = (remaining + 999) / 1000
            delay(1000)
        }
    }
    TvDialog(close, width = 760.dp) {
        DialogHeading(title)
        val l = link
        if (l == null) Text(if (failed) stringResource(R.string.ui_this_tv_has_no_address_on) else stringResource(R.string.ui_working), color = Mute, fontSize = 14.sp)
        else Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            val page = "$l&tab=backup&s=$section"
            QrCode(page, 200.dp)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ui_1_connect_your_phone_to_the), fontSize = 15.sp)
                Text(stringResource(R.string.ui_2_scan_the_code_with_the), fontSize = 15.sp)
                Text(lastStep, fontSize = 15.sp)
                Text(stringResource(R.string.ui_or_open_this_address), color = Mute, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                Text(page, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.tx_turns_off_in_02d_02d, seconds / 60, seconds % 60), color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
            }
        }
        BackupStatus(vm)
    }
}

@Composable
private fun RestoreConfirmDialog(vm: HomeViewModel, sum: Backup.Summary) {
    TvDialog({ vm.backup.cancelRestore() }, width = 640.dp) {
        DialogHeading(stringResource(R.string.ui_restore_this_backup))
        Text(
            listOfNotNull(
                sum.created?.let { "Made ${it.take(16).replace('T', ' ')}" },
                "${sum.addons} addon" + if (sum.addons == 1) "" else "s",
                "${sum.signIns} sign-in" + if (sum.signIns == 1) "" else "s",
                "${sum.keys} API key" + if (sum.keys == 1) "" else "s",
            ).joinToString(" · "),
            fontSize = 14.sp,
        )
        Text(stringResource(R.string.ui_everything_on_this_tv_is_replaced), color = Mute, fontSize = 13.sp)
        EditorFooter(stringResource(R.string.ui_cancel), { vm.backup.cancelRestore() }, null) {
            PrimaryAction(stringResource(R.string.ui_restore_and_restart), danger = true) { vm.backup.confirmRestore() }
        }
    }
}

/**
 * #245: which tabs the navbar shows, one switch each. Tabs keep their place; Home and Settings are
 * always shown. Lives on Appearance beside the navbar's style.
 */
@Composable
internal fun TopMenuSection(vm: HomeViewModel) {
    Section(stringResource(R.string.st_navbar_tabs), stringResource(R.string.st_switch_tabs_on_or_off_home), id = "navbar-tabs") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ButtonRow(spacing = 10.dp) {
                vm.nav.filterNot { NavTabs.locked(it.first) }.forEach { (id, shown) ->
                    SwitchChip(tabTitle(id), shown, Modifier.testTag("tab_switch_$id")) { vm.toggleTab(id) }
                }
            }
            val hidden = vm.nav.count { !it.second && !NavTabs.locked(it.first) }
            Text(if (hidden == 0) "Every tab is shown." else "$hidden ${if (hidden == 1) "tab is" else "tabs are"} off. Off tabs stay reachable from Settings and search.", color = Mute, fontSize = 13.sp)
            Chip(stringResource(R.string.ui_reset_to_default)) { vm.resetTabs() }
        }
    }
    // #875: Android 12 and later ask before Ember may see the paired remote's battery level.
    val context = androidx.compose.ui.platform.LocalContext.current
    var needsBluetooth by remember { mutableStateOf(app.ember.tv.data.RemoteBattery.needsPermission(context)) }
    val askBluetooth = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { needsBluetooth = app.ember.tv.data.RemoteBattery.needsPermission(context) }
    Section("Remote battery", "The connected remote's battery level, next to the clock in the top bar.", id = "remote-battery") {
        if (needsBluetooth) Chip("Allow access to the paired remote") { askBluetooth.launch(android.Manifest.permission.BLUETOOTH_CONNECT) }
        else Text("Shown when the connected remote reports its level.", color = Mute, fontSize = 13.sp)
    }
}

/** Region and explanation for Where to watch; the service rows follow it in the list. */
@Composable
internal fun StreamingServicesHeader(vm: HomeViewModel, openKeys: () -> Unit) {
    @Suppress("UNUSED_VARIABLE")
    val rev = vm.keysRev
    var region by remember { mutableStateOf("") }
    Section(stringResource(R.string.ui_where_to_watch), stringResource(R.string.ui_lists_the_streaming_services_that_have)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ButtonRow(spacing = 10.dp) {
                Chip(stringResource(R.string.ui_off), selected = vm.watch.watchProvider == "off") { vm.watch.updateWatchProvider("off") }
                Chip(stringResource(R.string.ui_tmdb_justwatch_data), selected = vm.watch.watchProvider == "tmdb") { vm.watch.updateWatchProvider("tmdb") }
                Chip(stringResource(R.string.ui_watchmode), selected = vm.watch.watchProvider == "watchmode") { vm.watch.updateWatchProvider("watchmode") }
                Chip(stringResource(R.string.st_streaming_availability), selected = vm.watch.watchProvider == "streaming") { vm.watch.updateWatchProvider("streaming") }
            }
            Text(
                when (vm.watch.watchProvider) {
                    "streaming" -> "Direct title links, quality and regional prices through RapidAPI. Requires a Streaming Availability plan; results are cached to reduce quota use. Other title features work without it."
                    "tmdb" -> "Free with your TMDB key and no monthly limit. Data from JustWatch: subscription, free, rent and buy, for 140+ countries. " +
                        "No prices or links into the apps: a service opens its app (or its store page)."
                    "watchmode" -> "Opens titles directly in the service's app where it can, and shows prices and quality. " +
                        "The free plan allows about 1,000 lookups a month."
                    else -> "Off: title screens show no streaming services."
                },
                color = Mute,
                fontSize = 13.sp,
                modifier = Modifier.width(760.dp),
            )
            if (vm.watch.watchProvider != "off") {
                if (!vm.watch.whereToWatchReady) {
                    Text(
                        when (vm.watch.watchProvider) {
                            "tmdb" -> "Needs a TMDB API key."
                            "streaming" -> "Needs a Streaming Availability RapidAPI key and an active provider plan."
                            else -> "Needs a Watchmode API key (free at api.watchmode.com)."
                        },
                        color = Mute,
                        fontSize = 14.sp,
                        modifier = Modifier.width(760.dp),
                    )
                    Chip(stringResource(R.string.ui_add_the_key_in_api_keys)) { openKeys() }
                } else {
                    Text(stringResource(R.string.ui_region_line, vm.watch.watchRegion), fontSize = 15.sp)
                    vm.watch.servicesMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextInput(region, { region = it }, "Two-letter country, for example US")
                        Chip(stringResource(R.string.ui_set_region)) { vm.watch.updateWatchRegion(region) }
                    }
                    Text(stringResource(R.string.ui_your_services_ones_with_an_installed), fontSize = 15.sp)
                    if (vm.watch.listedServices.isEmpty()) Text(
                        if (vm.watch.servicesLoading) stringResource(R.string.ui_loading_services)
                        else if (vm.watch.servicesMessage != null) "Set the region again to retry."
                        else "No services available for this region.", color = Mute, fontSize = 13.sp)
                }
            }
        }
    }
}

/** The tiles on Settings > Media servers (#220). */
internal object MediaServerTiles {
    const val PLEX = "plex"; const val ADD = "add-server"
    data class Server(val key: String, val name: String, val kind: String, val user: String, val signedOut: Boolean, val failing: Boolean)
    fun of(plex: Boolean, plexSignedOut: Boolean, plexUser: String?, servers: List<Server>): List<ServiceTileInfo> = buildList {
        add(ServiceTileInfo(PLEX, "Plex", when { !plex -> ServiceMark.OFF; plexSignedOut -> ServiceMark.PROBLEM; else -> ServiceMark.OK },
            tag = when { !plex -> "Not connected"; plexSignedOut -> "Signed out"; else -> "Connected" }, line = if (plex) plexUser ?: "Account owner" else null))
        servers.forEach { s -> add(ServiceTileInfo(s.key, s.name, if (s.signedOut || s.failing) ServiceMark.PROBLEM else ServiceMark.OK,
            tag = (if (s.kind == "emby") "Emby" else "Jellyfin") + if (s.signedOut) " · signed out" else "", line = s.user.takeIf { it.isNotBlank() })) }
        add(ServiceTileInfo(ADD, "Add a server", ServiceMark.ADD, tag = "Jellyfin or Emby"))
    }
    /** #447: the same servers as brand rows. */
    fun cards(plex: Boolean, plexSignedOut: Boolean, plexUser: String?, servers: List<Server>): List<ServiceCardInfo> = buildList {
        add(ServiceCardInfo(PLEX, "Plex", "One sign-in for every server on your Plex account",
            status = when { !plex -> "Not connected"; plexSignedOut -> "Signed out · sign in again"; else -> "Connected as ${plexUser ?: "account owner"}" },
            state = when { !plex -> ServiceState.OFF; plexSignedOut -> ServiceState.PROBLEM; else -> ServiceState.READY }, brand = ServiceBrands.of("plex")))
        servers.forEach { s ->
            val kind = if (s.kind == "emby") "Emby" else "Jellyfin"
            add(ServiceCardInfo(s.key, s.name, "$kind server",
                status = when { s.signedOut -> "Signed out · sign in again"; s.failing -> "Not responding · check"; s.user.isNotBlank() -> "Connected as ${s.user}"; else -> "Connected" },
                state = if (s.signedOut || s.failing) ServiceState.PROBLEM else ServiceState.READY, brand = ServiceBrands.of(s.kind)))
        }
        add(ServiceCardInfo(ADD, "Add a server", "Jellyfin or Emby, by address and sign-in", "", ServiceState.ADD))
    }
}

@Composable
internal fun MediaServersSection(vm: HomeViewModel) {
    var choosingUser by remember { mutableStateOf(false) }
    var userAccount by remember { mutableStateOf<app.ember.tv.mediaserver.ServerAccount?>(null) }
    var kind by remember { mutableStateOf("jellyfin") }
    var url by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val signedOut = vm.serversSignedOut

    // #220: Plex, each Jellyfin and Emby server, and adding one, as tiles with their status; OK opens the details.
    var open by remember { mutableStateOf<String?>(null) }
    val health = vm.serverHealth.associateBy { it.id }
    Section(stringResource(R.string.ui_media_servers), stringResource(R.string.ui_continue_and_recently_added_rows_from)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            vm.serverMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp) }
            val servers = vm.serverAccounts.map { MediaServerTiles.Server(it.key, it.name, it.kind, it.userName, it.key in signedOut, health[it.key]?.failed == true) }
            ServiceCardGroup(stringResource(R.string.ui_servers), stringResource(R.string.ui_your_plex_account_and_jellyfin_or_emby),
                MediaServerTiles.cards(vm.plexConnected, "plex" in signedOut, vm.plexUserName, servers)) { open = it.id }
        }
    }
    when (val id = open) {
        null -> {}
        MediaServerTiles.PLEX -> MediaDialog("Plex", { open = null }, wide = true) {
            // Plex: one sign-in covers every server on the account.
            Column(
                modifier = Modifier.width(760.dp).background(Panel, RoundedCornerShape(12.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.ui_plex), fontSize = 18.sp)
                    Text(if (!vm.plexConnected) "Not connected" else if ("plex" in signedOut) "Signed out" else "Connected", color = Mute, fontSize = 13.sp)
                }
                if (vm.plexConnected && "plex" in signedOut) {
                    // #94: Plex refused the saved sign-in.
                    Text(stringResource(R.string.tx_plex_no_longer_accepts_ember_s), color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    Chip(stringResource(R.string.st_sign_in_again)) { vm.startPlexLink() }
                }
                Text(stringResource(R.string.ui_sign_in_with_a_code_at), color = Mute, fontSize = 13.sp)
                if (vm.plexConnected) {
                    Note(stringResource(R.string.st_user, (vm.plexUserName ?: "Account owner")))
                    ButtonRow(spacing = 8.dp) {
                        Chip(stringResource(R.string.st_switch_user)) { userAccount = null; choosingUser = true }
                        Chip(stringResource(R.string.ui_disconnect)) { vm.disconnectPlex() }
                    }
                    // #545: Plex's free live channels, with Plex's guide, on the Live TV page.
                    val plexLive = vm.iptv.sources.firstOrNull { it.kind == app.ember.tv.iptv.PlexLive.KIND }
                    ToggleRow("Plex live TV", if (vm.iptvSetup.iptvAdding) "Loading Plex's channels…"
                        else "Plex's free live channels and their guide on the Live TV page.", plexLive != null) {
                        if (plexLive != null) vm.iptv.remove(plexLive.id)
                        else vm.iptvSetup.addIptvSource(app.ember.tv.iptv.PlexLive.KIND, "", "", "", "", "", "", "ts") {}
                    }
                    vm.iptvSetup.iptvAddMessage?.takeIf { plexLive == null && !vm.iptvSetup.iptvAdding }?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp) }
                    // #559
                    Text(app.ember.tv.iptv.PlexLive.NOTICE, color = Mute, fontSize = 12.sp, lineHeight = 16.sp)
                } else Chip(stringResource(R.string.ui_connect_plex)) { vm.startPlexLink() }
            }

            ButtonRow { Chip(stringResource(R.string.st_done)) { open = null } }
        }
        MediaServerTiles.ADD -> MediaDialog("Add a Jellyfin or Emby server", { open = null }, resizeForKeyboard = true, wide = true) {
            vm.serverMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp) }
            Column(
                modifier = Modifier.width(760.dp).background(Panel, RoundedCornerShape(12.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.ui_add_a_jellyfin_or_emby_server), fontSize = 18.sp)
                Chip(if (vm.discovering) stringResource(R.string.st_looking) else stringResource(R.string.st_find_servers_on_my_network)) { vm.discoverServers() }
                vm.found?.forEach { f ->
                    if (f.kind == "plex") {
                        Text(
                            "Plex server found: ${f.name}. " + if (vm.plexConnected) "It is already on your account." else "Connect Plex above to use it.",
                            color = Mute,
                            fontSize = 13.sp,
                        )
                    } else {
                        Chip(stringResource(R.string.ui_use_server, f.name, f.kind.replaceFirstChar { it.uppercase() }, f.url)) {
                            kind = f.kind
                            url = f.url
                        }
                    }
                }
                ButtonRow(spacing = 10.dp) {
                    Chip(stringResource(R.string.ui_jellyfin), selected = kind == "jellyfin") { kind = "jellyfin" }
                    Chip(stringResource(R.string.ui_emby), selected = kind == "emby") { kind = "emby" }
                }
                TextInput(url, { url = it }, "Server address, for example 192.168.1.20:8096")
                TextInput(user, { user = it }, "Username")
                TextInput(password, { password = it }, "Password", password = true)
                ButtonRow(spacing = 10.dp) {
                    Chip(stringResource(R.string.ui_add_server)) {
                        vm.addServer(kind, url, user, password)
                        password = ""
                    }
                    // #97: approve a code from the Jellyfin app instead of typing a password.
                    if (kind == "jellyfin") Chip(stringResource(R.string.st_use_quick_connect)) { vm.quickConnect(url) }
                }
                if (kind == "jellyfin") Text(stringResource(R.string.tx_quick_connect_enter_the_address_then),
                    color = Mute, fontSize = 12.sp)
            }
            ButtonRow { Chip(stringResource(R.string.st_done)) { open = null } }
        }
        else -> vm.serverAccounts.firstOrNull { it.key == id }?.let { a ->
            MediaDialog(a.name, { open = null }, wide = true) {
                Row(
                    modifier = Modifier.width(760.dp).background(Panel, RoundedCornerShape(12.dp)).padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(a.name, fontSize = 18.sp)
                        if (a.userName.isNotBlank()) Note(stringResource(R.string.st_user, a.userName))
                        Text("${a.kind.replaceFirstChar { it.uppercase() }} · ${a.url}", color = Mute, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (a.key in signedOut) Text(stringResource(R.string.tx_this_server_signed_ember_out_device),
                            color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    }
                    // #94: fills in the form below with this server, ready for the password or Quick Connect.
                    if (a.key in signedOut) Chip(stringResource(R.string.st_sign_in_again)) { kind = a.kind; url = a.url; user = a.userName; password = ""; open = MediaServerTiles.ADD }
                    Chip(stringResource(R.string.st_switch_user)) { userAccount = a; choosingUser = true }
                    var removing by remember(a.key) { mutableStateOf(false) }
                    Chip(stringResource(R.string.ui_remove)) { removing = true }
                    if (removing) ConfirmDestructive("Remove ${a.name}?",
                        "Ember signs out of this server and stops showing its libraries. Nothing is deleted on the server.",
                        { removing = false }, stringResource(R.string.ui_remove)) { vm.removeServer(a.key) }
                }
            
                ButtonRow { Chip(stringResource(R.string.st_done)) { open = null } }
            }
        }
    }
    if (choosingUser) ServerUserPicker(vm, userAccount) { choosingUser = false }
}

@Composable
internal fun ScreensaverSection(vm: HomeViewModel) {
    val context = LocalContext.current
    val askForPictures = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshPhotos() }
    Section(stringResource(R.string.ui_screensaver), stringResource(R.string.screensaver_manual_summary)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ButtonRow {
                Chip(stringResource(R.string.ui_screensaver_now)) { QuickActions.screensaver(context) }
                Chip(stringResource(R.string.screensaver_tv_settings)) { QuickActions.open(context, android.provider.Settings.ACTION_DREAM_SETTINGS) }
            }
            // #224: each source as a picture; any number can be on.
            PictureToggles("saver", ScreensaverFeed.ALL.map { (id, label) -> id to label.substringBefore(" (") }, vm.screensaverSources.toSet()) { vm.toggleScreensaverSource(it) }
            Note(stringResource(R.string.st_paintings_come_from_the_cleveland_museum))
            if (ScreensaverFeed.PHOTOS in vm.screensaverSources) {
                if (!vm.photosAllowed) {
                    Text(stringResource(R.string.ui_ember_needs_permission_to_read_pictures), color = Mute, fontSize = 13.sp)
                    Chip(stringResource(R.string.ui_allow_access_to_pictures)) { askForPictures.launch(Photos.permission) }
                } else if (vm.photoFolders.isEmpty()) {
                    Text(stringResource(R.string.ui_no_pictures_found_on_this_tv), color = Mute, fontSize = 13.sp)
                } else {
                    Text(stringResource(R.string.ui_folder), fontSize = 15.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(6.dp)) {
                        item(key = "all") { Chip(stringResource(R.string.ui_all_folders), selected = vm.photoFolder == null) { vm.updatePhotoFolder(null) } }
                        items(vm.photoFolders, key = { it.first }) { (name, count) ->
                            Chip("$name ($count)", selected = vm.photoFolder == name) { vm.updatePhotoFolder(name) }
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.ui_paintings_are_public_domain_works_from),
                color = Mute,
                fontSize = 12.sp,
                modifier = Modifier.width(760.dp),
            )
        }
    }
}

@Composable
internal fun WeatherSection(vm: HomeViewModel) {
    var city by remember { mutableStateOf("") }
    Section(stringResource(R.string.ui_weather), stringResource(R.string.ui_shown_in_the_top_bar_and)) {
        ButtonRow {app.ember.tv.weather.WeatherProviders.choices.forEach {(id,label)->Chip(label,selected=vm.weather.provider==id){vm.weather.updateProvider(id)}}}
        SettingToggle(stringResource(R.string.st_use_fallback_weather_sources),null,vm.weather.fallback){vm.weather.updateFallback(!vm.weather.fallback)}
        vm.weather.details?.let {Text("${it.source} · " + if(vm.weather.updatedAt>0)app.ember.tv.data.DisplayDates.dateTime(vm.weather.updatedAt) else "Saved forecast",color=Mute,fontSize=13.sp)}
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                vm.weather.weatherPlaceName?.let { "Showing weather for $it" + (vm.weather.weatherText?.let { w -> ": $w" } ?: "") } ?: "Off",
                fontSize = 15.sp,
            )
            vm.weather.weatherMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp) }
            TextInput(city, { city = it }, "City, for example Toronto")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(6.dp)) {
                item(key = "city") { Chip(stringResource(R.string.ui_use_this_city)) { vm.weather.setWeatherCity(city) } }
                item(key = "approx") { Chip(stringResource(R.string.ui_use_my_approximate_area)) { vm.weather.useApproximateLocation() } }
                item(key = "unit") { Chip(if (vm.weather.fahrenheit) stringResource(R.string.st_showing_f) else stringResource(R.string.st_showing_c)) { vm.weather.updateFahrenheit(!vm.weather.fahrenheit) } }
                if (vm.weather.weatherPlaceName != null) item(key = "off") { Chip(stringResource(R.string.ui_turn_off)) { vm.weather.weatherOff() } }
            }
            Text(
                stringResource(R.string.ui_approximate_area_guesses_your_city_from),
                color = Mute,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
internal fun TextInput(value: String, onChange: (String) -> Unit, placeholder: String, password: Boolean = false, width: Int = 520, numeric: Boolean = false) {
    TvTextField(value, onChange, Modifier.width(width.dp), placeholder = placeholder, password = password, keyboardType = if(numeric)androidx.compose.ui.text.input.KeyboardType.Number else androidx.compose.ui.text.input.KeyboardType.Text)
}

/** Keep trackers in sync (#90): the switch, the last round, and drops waiting for your say. */
@Composable
internal fun TrackerSyncCard(vm: HomeViewModel) {
    Column(
        modifier = Modifier.width(960.dp).background(Panel, RoundedCornerShape(TvTokens.Shape.Panel.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.tx_keep_trackers_in_sync), fontSize = 18.sp)
        Text(stringResource(R.string.tx_copies_watched_history_watchlist_and_ratings) +
            "both ways, including removals. The first sync copies everything each one already has.", color = Mute, fontSize = 13.sp)
        ToggleRow(stringResource(R.string.st_sync), null, vm.trackerSyncOn) { vm.toggleTrackerSync() }
        if (vm.trackerSyncOn && !vm.trackerSyncBusy) Chip(stringResource(R.string.st_sync_now)) { vm.syncTrackers(force = true) }
        vm.trackerSyncStatus?.let { Text(it, color = Mute, fontSize = 13.sp) }
        if (vm.trackerSyncHeld.isNotEmpty()) {
            Text(vm.trackerSyncHeld.entries.joinToString(" ") { (name, n) -> "$name suddenly reports $n fewer titles than last time." } +
                " Those removals were not copied to your other trackers, in case it was a bad read. Check on the service, then:",
                color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
            Chip(stringResource(R.string.st_copy_those_removals_too)) { vm.applyHeldRemovals() }
        }
        Text(stringResource(R.string.tx_not_synced_simkl_watchlist_removals_simkl),
            color = Mute, fontSize = 12.sp)
    }
}

/** Settings > Trackers as tiles with their status (#221); OK opens a tracker's details. */
@Composable
internal fun TrackersGrid(vm: HomeViewModel, openKeys: () -> Unit) {
    @Suppress("UNUSED_VARIABLE")
    val rev = vm.trackerRev
    val health = vm.trackerHealth.associateBy { it.id }
    var open by remember { mutableStateOf<String?>(null) }
    ServiceCardGroup(stringResource(R.string.ui_accounts), stringResource(R.string.ui_connect_and_manage_tracking_services),
        vm.hub.trackers.map { t -> trackerCard(t, health[t.id]?.failed == true, t.id in vm.trackersOff) }) { open = it.id }
    vm.hub.trackers.firstOrNull { it.id == open }?.let { t ->
        MediaDialog(t.name, { open = null }, resizeForKeyboard = true, wide = true) {
            TrackerRow(vm, t) { open = null; openKeys() }
            ButtonRow { Chip(stringResource(R.string.st_done)) { open = null } }
        }
    }
}

/** A tracker's tile: connected (or failing), needs a key, or not connected. */
internal fun trackerTile(t: Tracker, failing: Boolean, hidden: Boolean): ServiceTileInfo {
    val connected = t.configured && t.isConnected()
    return ServiceTileInfo(t.id, t.name,
        when { connected && failing -> ServiceMark.PROBLEM; connected -> ServiceMark.OK; else -> ServiceMark.OFF },
        tag = when { !t.configured -> "Needs a key"; connected && hidden -> "Hidden on Home"; connected -> "Connected"; else -> "Not connected" },
        line = if (connected) t.accountLabel() else null)
}

/**
 * #447: which tracker powers Continue watching, the watchlist and Recently watched, for this profile:
 * all connected ones (the default) or one. It sets the same switches as a widget's Include from;
 * Ember's own progress and media servers are left as they are, and watching is still reported to
 * every tracker that reports it.
 */
@Composable
internal fun TrackerSourcesCard(vm: HomeViewModel) {
    @Suppress("UNUSED_VARIABLE")
    val rev = vm.trackerRev
    val profile = vm.profiles.profileId
    val connected = vm.hub.trackers.filter { it.configured && it.isConnected() }
    // #449: nothing to choose between until a tracker is connected.
    if (connected.isEmpty()) return
    var picking by remember { mutableStateOf<Pair<String, String>?>(null) }
    fun name(choice: String) = when (choice) {
        app.ember.tv.data.PersonalListSources.ALL -> if (connected.size == 1) connected[0].name else "All connected"
        app.ember.tv.data.PersonalListSources.MIXED -> "Your own mix"
        else -> vm.hub.trackers.firstOrNull { it.id == choice }?.name ?: choice
    }
    val rows = listOf(
        Triple("continue", "Continue watching", "Which progress powers resume and Continue watching"),
        Triple("watchlist", "Watchlist", "Which watchlist Home and your Library show"),
        Triple("recent", "Recently watched", "Which history fills Recently watched"),
    )
    Column(Modifier.width(960.dp).background(Panel, RoundedCornerShape(TvTokens.Shape.Panel.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Sources", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("Choose where ${vm.profile.name}'s lists come from. What you watch is still reported to every connected tracker.", fontSize = 13.sp, color = Mute)
        }
        rows.forEach { (list, title, about) ->
            val choice = vm.sections.trackerChoice(profile, list)
            val brand = ServiceBrands.of(choice)
            ServiceCard(ServiceCardInfo("source:$list", title, about, name(choice),
                if (choice == app.ember.tv.data.PersonalListSources.MIXED) ServiceState.ATTENTION else ServiceState.READY,
                brand = brand?.copy(logo = null))) { picking = list to title }
        }
        Text("Media servers and Ember's own progress always count. For finer control, edit the list's widget on Home.", fontSize = 12.sp, color = Mute,
            modifier = Modifier.padding(horizontal = 6.dp))
    }
    picking?.let { (list, title) ->
        val now = vm.sections.trackerChoice(profile, list)
        val options = buildList {
            add(MenuOption("All connected trackers", now == app.ember.tv.data.PersonalListSources.ALL) { vm.sections.setTrackerChoice(profile, list, app.ember.tv.data.PersonalListSources.ALL) })
            (connected + vm.hub.trackers.filter { it.id == now }).distinctBy { it.id }.forEach { t ->
                add(MenuOption("Only ${t.name}", now == t.id) { vm.sections.setTrackerChoice(profile, list, t.id) })
            }
        }
        OptionMenu(title, options) { picking = null }
    }
}

/** #447: a tracker as a brand row: what it syncs, and connected as whom, signed out or needing a key. */
internal fun trackerCard(t: Tracker, failing: Boolean, hidden: Boolean): ServiceCardInfo {
    val connected = t.configured && t.isConnected()
    val who = t.accountLabel()?.substringBefore(" · ")?.takeIf { it.isNotBlank() }
    return ServiceCardInfo(t.id, t.name, TrackerAbout.of(t.id),
        status = when {
            !t.configured -> "Needs an API key"
            connected && failing -> "Not responding · check"
            connected -> listOfNotNull(who?.let { "Connected as $it" } ?: "Connected", if (hidden) "hidden on Home" else null).joinToString(" · ")
            else -> "Not connected"
        },
        state = when { !t.configured -> ServiceState.ATTENTION; connected && failing -> ServiceState.PROBLEM; connected -> ServiceState.READY; else -> ServiceState.OFF },
        brand = ServiceBrands.of(t.id), dim = connected && hidden)
}

internal object TrackerAbout {
    fun of(id: String): String = when (id) {
        "trakt" -> "Watchlist, progress, history, scrobbles and your lists"
        "simkl" -> "Lists, watched history, progress and scrobbles"
        "wetrakr" -> "Progress, watchlist and scrobbles"
        "anilist", "mal" -> "Anime progress and lists"
        else -> "Watch history and progress"
    }
}

@Composable
internal fun TrackerRow(vm: HomeViewModel, t: Tracker, openKeys: () -> Unit) {
    @Suppress("UNUSED_VARIABLE")
    val rev = vm.trackerRev // read so this row redraws after sign-in changes
    val connected = t.isConnected()
    var username by remember(t.id) { mutableStateOf("") }

    Column(
        modifier = Modifier
            .width(760.dp)
            .background(Panel, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(t.name, fontSize = 18.sp)
            Text(
                when {
                    !t.configured -> "Needs an API key"
                    connected -> "Connected" + (t.accountLabel()?.let { " · $it" } ?: "")
                    else -> "Not connected"
                },
                color = Mute,
                fontSize = 13.sp,
            )
        }
        Text(t.blurb, color = Mute, fontSize = 13.sp)
        when {
            !t.configured -> Chip(stringResource(R.string.ui_add_the_key_in_api_keys)) { openKeys() }
            connected -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleRow(stringResource(R.string.ui_use_on_home), null, t.id !in vm.trackersOff) { vm.toggleTracker(t.id) }
                // Separate from Home (#80): a hidden tracker still hears what you watch unless this is off.
                if (t.scrobbles) ToggleRow(stringResource(R.string.ui_report_what_i_watch), null, t.id !in vm.trackersQuiet) { vm.toggleTrackerReports(t.id) }
                Chip(stringResource(R.string.ui_disconnect)) { vm.disconnectTracker(t.id) }
            }
            t.mode == LinkMode.DEVICE_CODE -> Chip(stringResource(R.string.ui_connect_name, t.name)) { vm.startLink(t.id) }
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextInput(username, { username = it }, "Your ${t.name} username")
                Chip(stringResource(R.string.ui_link_account)) { vm.linkUsername(t.id, username) }
            }
        }
    }
}

// ---------------------------------------------------------------- Phone setup

/** Explicit, non-persistent opt-in. The server independently enforces the same 30-minute lease. */
@Composable
internal fun PhoneSetupPage(vm: HomeViewModel) {
    // #156: the phone page is always dark, so it takes the theme's night accent even in the day theme.
    val accentHex = phonePageAccent(vm.look.accent)
    val setup = remember(vm.profiles.profileId) { app.ember.tv.phone.PhoneSetup(vm::phoneHandler, accentHex) }
    var link by remember(setup) { mutableStateOf<String?>(null) }
    var seconds by remember(setup) { androidx.compose.runtime.mutableLongStateOf(0L) }
    var status by remember(setup) { mutableStateOf("Phone setup is off. Turn it on when you are ready to connect.") }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val startError = stringResource(R.string.ui_this_tv_has_no_address_on)
    fun disable(message: String) {
        setup.stop()
        vm.clearPendingContent()
        link = null
        seconds = 0
        status = message
    }
    androidx.compose.runtime.DisposableEffect(setup, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE || event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                disable("Phone setup turned off when Ember left the foreground. Turn it on to reconnect.")
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            setup.stop()
            vm.clearPendingContent()
            vm.clearPhoneLog()
        }
    }
    LaunchedEffect(setup, link) {
        while (link != null) {
            val remaining = setup.remainingMillis
            if (remaining <= 0) {
                disable("The 15-minute session expired. Turn Phone setup on again and scan the new code.")
                break
            }
            seconds = (remaining + 999) / 1000
            delay(1000)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        Section(stringResource(R.string.ui_set_up_from_your_phone), stringResource(R.string.ui_no_typing_with_the_remote_add)) {
            ToggleRow(stringResource(R.string.settings_phone), stringResource(R.string.st_off_by_default_automatically_turns_off), link != null) {
                if (link != null) disable("Phone setup is off. The previous link no longer works.")
                else {
                    val started = runCatching { setup.start() }.getOrNull()
                    if (started == null) {
                        setup.stop()
                        status = startError
                    } else {
                        seconds = (setup.remainingMillis + 999) / 1000
                        link = started
                    }
                }
            }
            val l = link
            if (l == null) {
                Note(status)
            } else {
                Text(stringResource(R.string.tx_turns_off_in_02d_02d, seconds / 60, seconds % 60),
                    color = MaterialTheme.colorScheme.primary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    QrCode(l, 210.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.width(420.dp)) {
                        Text(stringResource(R.string.ui_1_connect_your_phone_to_the), fontSize = 15.sp)
                        Text(stringResource(R.string.ui_2_scan_the_code_with_the), fontSize = 15.sp)
                        Text(stringResource(R.string.ui_3_fill_in_what_you_need), fontSize = 15.sp)
                        Text(stringResource(R.string.ui_or_open_this_address), color = Mute, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                        Text(l, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Note(stringResource(R.string.ui_the_page_works_only_while_this))
                        // #152
                        Note(stringResource(R.string.st_if_the_browser_says_it_can))
                    }
                }
            }
        }
        vm.pendingContent?.let { pending ->
            Section(stringResource(R.string.st_review_phone_change), pending.summary) {
                ButtonRow {
                    Chip(if (vm.approvingContent) stringResource(R.string.st_saving) else stringResource(R.string.st_approve)) { vm.approveContent() }
                    Chip(stringResource(R.string.st_reject)) { if (!vm.approvingContent) vm.clearPendingContent() }
                }
            }
        }
        Section(stringResource(R.string.ui_received_from_your_phone)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (vm.phoneLog.isEmpty()) Note(stringResource(R.string.ui_nothing_yet))
                vm.phoneLog.forEach { Text("• $it", fontSize = 14.sp) }
                vm.iptvSetup.iptvAddMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp) }
            }
        }
        PhoneRemoteSection(vm, accentHex)
    }
}

/**
 * #241: the phone remote. Unlike Phone setup it does not time out; a password keeps others on the
 * network out. Off by default.
 */
@Composable
private fun PhoneRemoteSection(vm: HomeViewModel, accentHex: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val auth = remember { app.ember.tv.remote.PhoneRemote.auth(context) }
    var on by remember { mutableStateOf(app.ember.tv.remote.PhoneRemote.enabled(context)) }
    var hasPassword by remember { mutableStateOf(auth.hasPassword) }
    var phones by remember { mutableIntStateOf(auth.phones) }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val url = app.ember.tv.remote.PhoneRemote.url
    LaunchedEffect(on) { if (on) app.ember.tv.remote.PhoneRemote.sync(context, vm, accentHex) }
    Section(stringResource(R.string.st_phone_remote), stringResource(R.string.st_control_ember_from_your_phone_s)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ToggleRow(stringResource(R.string.st_phone_remote), stringResource(R.string.st_off_by_default_works_on_your), on) {
                val next = !on
                val started = app.ember.tv.remote.PhoneRemote.setEnabled(context, vm, next, accentHex)
                on = next
                message = if (next && started == null) "This TV has no address on the home network. Connect it to Wi-Fi or Ethernet." else null
            }
            if (on) {
                Text(if (hasPassword) "Password set · ${if (phones == 1) "1 phone signed in" else "$phones phones signed in"}" else "No password: anyone on your home network can use the remote.",
                    color = if (hasPassword) Mute else MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvTextField(password, { password = it.take(128) }, Modifier.width(320.dp), placeholder = if (hasPassword) "New password" else "Password (4 characters or more)", password = true)
                    Chip(if (hasPassword) stringResource(R.string.st_change_password) else stringResource(R.string.st_set_password)) {
                        message = auth.setPassword(password) ?: "Password saved. Phones sign in with it once.".also { hasPassword = true; phones = 0; password = "" }
                    }
                    if (hasPassword) Chip(stringResource(R.string.st_remove_password)) { auth.clearPassword(); hasPassword = false; phones = 0; message = "Password removed." }
                    if (hasPassword && phones > 0) Chip(stringResource(R.string.st_sign_out_all_phones)) { auth.signOutAll(); phones = 0; message = "Every phone must sign in again." }
                }
                url?.let { l ->
                    Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                        QrCode(l, 170.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.width(460.dp)) {
                            Text(stringResource(R.string.tx_scan_the_code_or_open_this), fontSize = 15.sp)
                            Text(l, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            Note(stringResource(R.string.st_add_it_to_your_phone_s))
                        }
                    }
                }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp) }
        }
    }
}

/**
 * #587: upcoming episodes from Trakt as a calendar a phone can subscribe to on the home network,
 * or download as a file from Phone setup.
 */
@Composable
internal fun CalendarLinkSection(vm: HomeViewModel) {
    val trakt = vm.hub.trakt() != null
    Section("Calendar of upcoming episodes", if (!trakt) "Connect Trakt first: the calendar lists new episodes of the shows you follow there."
        else "New episodes of the shows you follow on Trakt, and release dates of films you follow there, in your phone's calendar.", id = "calendar-link") {
        ToggleRow("Calendar link on this network", if (vm.calendarLink) "On while Ember runs. Anyone on your home network with the link can see the list."
            else "Off. You can still download the calendar as a file from Phone setup.", vm.calendarLink) { vm.updateCalendarLink(!vm.calendarLink) }
        if (vm.calendarLink) {
            val link = remember(vm.calendarToken) { app.ember.tv.system.CalendarServer.link(app.ember.tv.phone.PhoneSetup.localAddress(), vm.calendarToken) }
            if (link == null) Note("This TV isn't on a home network right now.")
            else Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                QrCode(link, 150.dp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.width(560.dp)) {
                    Text(link, fontSize = 14.sp)
                    Note("Scan with an iPhone to subscribe in Calendar. It updates while your phone is on the same Wi-Fi as this TV. Google Calendar fetches from the internet and can't reach your TV: use the file from Phone setup instead.")
                    Chip("New link", maxLines = 1) { vm.renewCalendarLink() }
                }
            }
        }
    }
}

/** A QR code drawn with ZXing's encoder, dark on white with a quiet border. */
@Composable
internal fun QrCode(text: String, size: androidx.compose.ui.unit.Dp) {
    val matrix = remember(text) {
        runCatching {
            com.google.zxing.qrcode.QRCodeWriter().encode(
                text, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0,
                mapOf(com.google.zxing.EncodeHintType.MARGIN to 1),
            )
        }.getOrNull()
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp)) {
        if (matrix != null) {
            // The modules are built into one path per size, not drawn as thousands of rects on every draw.
            Box(Modifier.fillMaxSize().drawWithCache {
                val cell = this.size.width / matrix.width
                val path = androidx.compose.ui.graphics.Path()
                for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
                    if (matrix.get(x, y)) path.addRect(androidx.compose.ui.geometry.Rect(x * cell, y * cell, x * cell + cell + 0.5f, y * cell + cell + 0.5f))
                }
                onDrawBehind { drawPath(path, Color.Black) }
            })
        }
    }
}
