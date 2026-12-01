package app.ember.tv.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.outlined.Info
import app.ember.tv.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import app.ember.tv.data.CatalogDef
import androidx.compose.ui.platform.testTag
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

// Settings pages, split out of SettingsScreen.kt. Watching: player, addons, catalogs, Live TV, subtitles, stream format, where to watch, Play button.

// ---------------------------------------------------------------- Playback



// ---------------------------------------------------------------- Player engine

/** One setting with several answers (#270): a row showing the current answer that opens a menu; [label] defaults to the section title. */
@Composable
internal fun Choice(options: List<Pair<String, String>>, selected: String, label: String? = null, unavailable: String? = null, onPick: (String) -> Unit) {
    val title = label ?: LocalSettingsSection.current.orEmpty()
    var open by remember { mutableStateOf(false) }
    val value = options.firstOrNull { it.first == selected }?.second ?: selected
    options.forEach { RecordSettingOption(it.second) }
    SettingValueRow(title, value, unavailable = unavailable) { open = true }
    if (open) OptionMenu(title, options.map { (id, text) -> MenuOption(text, selected = id == selected) { onPick(id) } }) { open = false }
}

@Composable
internal fun Note(text: String) = Text(text, color = Mute, fontSize = 12.sp, modifier = Modifier.width(760.dp))

/** A labelled progress bar for downloading and installing an update (#212). */
@Composable
internal fun UpdateProgressBar(stage: String, progress: Float) {
    val p = progress.coerceIn(0f, 1f)
    Column(Modifier.width(560.dp).semantics(mergeDescendants = true) { contentDescription = "$stage the update, ${(p * 100).toInt()} percent" },
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(stage, fontSize = 14.sp, color = Fg, modifier = Modifier.weight(1f))
            Text("${(p * 100).toInt()}%", fontSize = 14.sp, color = Fg)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Fg.copy(alpha = .18f))) {
            Box(Modifier.fillMaxWidth(p).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary))
        }
    }
}

/** Settings > System > Updates: new versions from the GitHub repository; Ember installs them and restarts. */
@Composable
internal fun UpdatesSection(vm: HomeViewModel) {
    var changelog by remember { mutableStateOf(false) }
    val u = vm.updates
    val version = "Version ${app.ember.tv.BuildConfig.VERSION_NAME} (${app.ember.tv.BuildConfig.VERSION_CODE})"
    Column(Modifier.settingsAnchor("updates"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 1. One row: checks, or installs what the check found; the bar shows while it downloads and installs.
        val ready = u.update
        val busy = u.updateProgress != null || u.installProgress != null
        val status = when {
            u.updateProgress != null -> "Downloading ${ready?.name.orEmpty()}… OK cancels"
            u.installProgress != null -> "Installing ${ready?.name.orEmpty()}…"
            ready != null -> "${ready.name} is ready · OK installs it"
            u.updateMessage != null -> u.updateMessage!!
            u.checkedAt > 0 -> "Up to date · checked " + app.ember.tv.data.DisplayDates.dateTime(u.checkedAt)
            else -> "OK checks now"
        }
        SettingActionRow("Check for updates", status, value = version) {
            when {
                u.updateProgress != null -> u.cancelUpdate()
                busy -> Unit
                ready != null -> u.installUpdate()
                else -> u.checkForUpdate(manual = true)
            }
        }
        u.updateProgress?.let { UpdateProgressBar("Downloading", it) }
        u.installProgress?.let { UpdateProgressBar("Installing", it) }
        // 2.
        ToggleRow("Check automatically", "Once a day, from Ember's releases on GitHub", u.updateAutoCheck) { u.toggleUpdateAutoCheck() }
        // 3.
        ToggleRow("Get test releases", "Also offer releases still being tested, before they reach everyone. They may have bugs.", u.updateBeta) { u.toggleUpdateBeta() }
        // 4.
        SettingActionRow(stringResource(R.string.ui_changelog), "What's new in each release", chevron = true) { changelog = true }
    }
    if (changelog) ChangelogDialog { changelog = false }
}

/** Every release, newest first; OK opens one with its full list of changes. */
@Composable
private fun ChangelogDialog(close: () -> Unit) {
    var open by remember { mutableStateOf<app.ember.tv.data.About.Release?>(null) }
    TvDialog(close, width = 820.dp, scrollContent = true) {
        DialogHeading(stringResource(R.string.ui_changelog))
        app.ember.tv.data.About.CHANGELOG.forEach { r ->
            SettingActionRow(r.version + "  ·  " + r.title,
                if (r.version == app.ember.tv.BuildConfig.VERSION_NAME) "Installed now" else null, chevron = true) { open = r }
        }
    }
    open?.let { r ->
        TvDialog({ open = null }, width = 820.dp, scrollContent = true) {
            DialogHeading("${r.version} · ${r.title}")
            r.changes.forEach { c -> Text("•  $c", fontSize = 15.sp, lineHeight = 22.sp, color = Fg) }
        }
    }
}
