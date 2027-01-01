package app.ember.tv.ui

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.ember.tv.home.DefaultHome
import app.ember.tv.system.Lighter
import app.ember.tv.system.SystemAccess
import app.ember.tv.system.TvHealth
import app.ember.tv.system.TuneUp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * #956 Tune up this TV: Check, Memory, Extras, Home, Storage and Apply, one screen at a time. Nothing changes on the
 * TV until Apply; Undo everything on the System access page puts it all back.
 */
@Composable
internal fun TuneUpGuide(close: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val state by SystemAccess.state.collectAsState()
    val connected = state == SystemAccess.State.CONNECTED
    val fire = remember { Lighter.isFireTv(ctx) }
    val extras = remember { Lighter.extrasOn(ctx) }
    val stock = remember { DefaultHome.stockPackages(ctx) }
    val homeDone = remember { DefaultHome.emberIsDefault(ctx) && stock.none { DefaultHome.isEnabled(ctx, it) } }
    val homeChoice = !fire && stock.isNotEmpty() && !homeDone
    val youtube = remember { DefaultHome.isInstalled(ctx, TuneUp.YOUTUBE) }
    val scale = remember { Lighter.animationScale(ctx) }
    var plan by remember {
        mutableStateOf(TuneUp.Plan(
            extrasOff = TuneUp.recommended(extras),
            home = if (homeChoice) TuneUp.Home.KEEP_CAST else TuneUp.Home.LEAVE,
            youtubeButton = homeChoice && youtube,
            animations = if (scale > 0.9f) "0.5" else null,
            scanningOff = Lighter.scanningOn(ctx),
        ))
    }
    var step by remember { mutableStateOf(TuneUp.CHECK) }
    var wifi by remember { mutableStateOf<Boolean?>(null) }
    var wifiChecked by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<List<String>?>(null) }
    val next = remember { FocusRequester() }

    LaunchedEffect(step, connected) {
        if (step == TuneUp.HOME && connected && !wifiChecked && DefaultHome.isInstalled(ctx, DefaultHome.SETUP_WRAITH)) {
            wifi = TuneUp.checkWifi(ctx); wifiChecked = true
            if (wifi != false && plan.home == TuneUp.Home.BOTH_OFF) plan = plan.copy(home = TuneUp.Home.KEEP_CAST)
        }
    }

    val problem = if (step != TuneUp.CHECK || connected) null else "Connect first."
    MediaDialog("Tune up this TV", { if (!running) close() }, wide = true, scrollBody = false, initialFocus = next) {
        EditorSteps(TuneUp.steps, step, "tuneup_", done = { id -> TuneUp.steps.indexOfFirst { it.first == id } < TuneUp.steps.indexOfFirst { it.first == step } }) { id ->
            if (!running && result == null && (connected || id == TuneUp.CHECK)) step = id
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberMenuScrollState()).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (step) {
                TuneUp.CHECK -> CheckStep(ctx)
                TuneUp.MEMORY -> MemoryStep(ctx, plan) { plan = it }
                TuneUp.EXTRAS -> ExtrasStep(extras, plan) { plan = it }
                TuneUp.HOME -> HomeStep(ctx, fire, homeDone, stock, youtube, wifi, wifiChecked || !DefaultHome.isInstalled(ctx, DefaultHome.SETUP_WRAITH), plan) { plan = it }
                TuneUp.STORAGE -> StorageStep(plan) { plan = it }
                else -> ApplyStep(TuneUp.summary(plan, extras, Lighter.canReclaim), running, progress, status, result)
            }
        }
        EditorFooter(if (step == TuneUp.CHECK || result != null) "Close" else "Back", {
            if (running) return@EditorFooter
            val back = TuneUp.previous(step)
            if (back == null || result != null) close() else step = back
        }, problem) {
            when {
                result != null -> PrimaryAction("Done", modifier = Modifier.focusRequester(next)) { close() }
                step == TuneUp.APPLY -> PrimaryAction(if (running) "Working…" else "Apply", ready = !running, modifier = Modifier.focusRequester(next)) {
                    if (running) return@PrimaryAction
                    running = true
                    scope.launch {
                        result = runCatching {
                            TuneUp.apply(ctx, plan, extras) { share, what -> progress = share; status = what }
                        }.getOrElse { listOf("Something went wrong part way. What was done stays done; Undo everything puts it back.") }
                        running = false
                    }
                }
                else -> PrimaryAction("Next: " + TuneUp.steps.first { it.first == TuneUp.next(step) }.second, ready = problem == null,
                    modifier = Modifier.focusRequester(next)) { if (problem == null) step = TuneUp.next(step) }
            }
        }
    }
}

@Composable
private fun CheckStep(ctx: Context) {
    EditorHeading("Check", "Ember connects to the TV once, then reads what it's working with. Nothing changes until the last step.")
    val devOn = remember { SystemAccess.developerOptionsOn(ctx) }
    val memory = remember { Lighter.memory(ctx) }
    var health by remember { mutableStateOf<TvHealth.Report?>(null) }
    LaunchedEffect(Unit) { health = runCatching { TvHealth.read(ctx) }.getOrNull() }
    val storage = remember {
        runCatching { android.os.StatFs(android.os.Environment.getDataDirectory().path).availableBytes }.getOrDefault(0L)
    }
    Fact("This TV", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
    Fact("Memory", Lighter.memoryLine(memory))
    Fact("Storage", Lighter.sizeLine(storage) + " free")
    health?.temperature?.let { Fact("Temperature", it) }
    val context = LocalContext.current
    if (!devOn) SettingActionRow("Turn on Developer options",
        if (Lighter.isFireTv(ctx)) "Settings › My Fire TV › About: press OK on the device's name 7 times. Then turn on ADB debugging."
        else "Settings › System › About › Android TV OS build: press OK 7 times.") {
        DefaultHome.open(context, Settings.ACTION_DEVICE_INFO_SETTINGS)
    }
    SystemAccessBar()
}

@Composable
private fun Fact(name: String, value: String) {
    Row {
        Text(name, Modifier.width(160.dp), color = Mute, fontSize = 14.sp)
        Text(value, fontSize = 14.sp)
    }
}

@Composable
private fun MemoryStep(ctx: Context, plan: TuneUp.Plan, change: (TuneUp.Plan) -> Unit) {
    val memory = remember { Lighter.memory(ctx) }
    EditorHeading("Memory", "Memory now: ${Lighter.memoryLine(memory)}.")
    EditorSwitch("Free memory now", "Asks background apps to let go of memory, then closes the ones waiting idle. They open again normally.", plan.freeMemory) {
        change(plan.copy(freeMemory = !plan.freeMemory))
    }
    var apps by remember { mutableStateOf<List<Lighter.BackgroundApp>?>(null) }
    LaunchedEffect(Unit) { apps = withContext(Dispatchers.IO) { Lighter.backgroundApps(ctx) } }
    EditorLabel("Apps in the background")
    Note("Off keeps an app from running once you leave it. It still opens and plays normally. Leave on the apps that download, play music or show notifications.")
    when {
        apps == null -> Note("Reading your apps…")
        apps!!.isEmpty() -> Note("You haven't installed any apps.")
        else -> apps!!.forEach { a ->
            val allowed = a.allowed && a.pkg !in plan.noBackground
            EditorSwitch(a.name, if (allowed) "Can run in the background" else "Closed when you leave it", allowed) {
                if (!a.allowed) return@EditorSwitch // already kept from the background; Undo everything gives it back
                change(plan.copy(noBackground = if (a.pkg in plan.noBackground) plan.noBackground - a.pkg else plan.noBackground + a.pkg))
            }
        }
    }
}

@Composable
private fun ExtrasStep(extras: List<Lighter.Extra>, plan: TuneUp.Plan, change: (TuneUp.Plan) -> Unit) {
    EditorHeading("Turn off extras", "The recommended ones are ticked. Each says what you'd lose. They stay installed and can be turned back on.")
    if (extras.isEmpty()) { Note("Nothing left to turn off on this TV."); return }
    extras.groupBy { it.group }.forEach { (group, items) ->
        EditorLabel(if (group == Lighter.TRACKING) "$group · recommended" else group)
        items.forEach { e ->
            val off = e.pkg in plan.extrasOff
            EditorSwitch("Turn off " + e.name, (if (e.warn) "⚠ " else "") + "Lose: " + e.loses.replaceFirstChar { it.lowercase() }, off) {
                change(plan.copy(extrasOff = if (off) plan.extrasOff - e.pkg else plan.extrasOff + e.pkg))
            }
        }
    }
}

@Composable
private fun HomeStep(ctx: Context, fire: Boolean, done: Boolean, stock: List<String>, youtube: Boolean, wifi: Boolean?, checked: Boolean,
    plan: TuneUp.Plan, change: (TuneUp.Plan) -> Unit) {
    EditorHeading("Make Ember Home", "Checked before anything is turned off.")
    when {
        fire -> { Note("Fire TV doesn't let another app be Home. The Home button service can open Ember when you press Home: it's in Settings › ${SettingsTab.DEFAULT_HOME.label}."); return }
        done -> { Note("Ember is already Home and the TV's own home is off."); return }
        stock.isEmpty() -> { Note("This TV has no home of its own to turn off."); return }
    }
    val setup = DefaultHome.SETUP_WRAITH in stock
    if (setup) {
        when {
            !checked -> Notice("Checking your Wi-Fi…", NoticeKind.INFO)
            wifi == false -> Notice("✓ Your Wi-Fi is safe: it isn't tied to the setup app.", NoticeKind.OK)
            wifi == true -> Notice("Your Wi-Fi was saved during the TV's first setup, so it belongs to the setup app. Turning that app off would forget " +
                "your network. To turn both off later, forget your network in the TV's network settings and join it again, then run this again.", NoticeKind.STOP)
            else -> Notice("The TV didn't say which app owns your Wi-Fi, so the setup app stays on.", NoticeKind.STOP)
        }
        Notice("⚠ Turning off the setup app also stops phones casting to this TV after a restart.", NoticeKind.WARN)
    }
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (setup) {
            ChoiceCard("Keep casting", "The setup app stays on. The TV's own home is off.", plan.home == TuneUp.Home.KEEP_CAST, width = 280.dp, aboutLines = 2) {
                change(plan.copy(home = TuneUp.Home.KEEP_CAST))
            }
            ChoiceCard("Turn both off", if (wifi == false) "Ember is always Home. No casting." else "Not while your Wi-Fi belongs to the setup app.",
                plan.home == TuneUp.Home.BOTH_OFF, width = 280.dp, aboutLines = 2) {
                if (wifi == false) change(plan.copy(home = TuneUp.Home.BOTH_OFF))
            }
        } else ChoiceCard("Make Ember Home", "The TV's own home is switched off; it stays installed.", plan.home != TuneUp.Home.LEAVE, width = 280.dp, aboutLines = 2) {
            change(plan.copy(home = TuneUp.Home.KEEP_CAST))
        }
        ChoiceCard("Leave it", "The TV's home stays as it is.", plan.home == TuneUp.Home.LEAVE, width = 240.dp, aboutLines = 2) {
            change(plan.copy(home = TuneUp.Home.LEAVE, youtubeButton = false))
        }
    }
    if (setup && wifi == true) SettingActionRow("Open network settings", "Forget your network there, then join it again.") {
        DefaultHome.open(context, Settings.ACTION_WIFI_SETTINGS)
    }
    // #960
    if (youtube && plan.home != TuneUp.Home.LEAVE) EditorSwitch("The remote's YouTube button opens YouTube",
        "With the TV's own home off that button does nothing. Ember's Home button service catches it instead; on slower TVs moving around can feel a little slower.",
        plan.youtubeButton) { change(plan.copy(youtubeButton = !plan.youtubeButton)) }
}

@Composable
private fun StorageStep(plan: TuneUp.Plan, change: (TuneUp.Plan) -> Unit) {
    EditorHeading("Storage and speed", "Small changes that add up on a busy TV.")
    if (Lighter.canReclaim) EditorSwitch("Reclaim storage", "Removes the Play Store updates of the apps turned off. Turning one back on brings its update back.", plan.reclaim) {
        change(plan.copy(reclaim = !plan.reclaim))
    }
    EditorLabel("Animations")
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(null to "As they are", "0.5" to "Fast", "0" to "Off").forEach { (v, name) ->
            ChoiceCard(name, when (v) { null -> "No change."; "0.5" -> "Recommended: quicker, still smooth."; else -> "Instant, no motion." },
                plan.animations == v, width = 220.dp, aboutLines = 1) { change(plan.copy(animations = v)) }
        }
    }
    EditorSwitch("Stop scanning while Wi-Fi and Bluetooth are off", "The TV keeps looking for networks and devices otherwise. Off saves a little.", plan.scanningOff) {
        change(plan.copy(scanningOff = !plan.scanningOff))
    }
}

@Composable
private fun ApplyStep(summary: List<String>, running: Boolean, progress: Float, status: String, result: List<String>?) {
    when {
        result != null -> {
            EditorHeading("Done", "Changed your mind? Settings › System › System access › Undo everything puts it all back.")
            result.forEach { Text("• $it", fontSize = 15.sp) }
        }
        running -> {
            EditorHeading("Working…", "Apps are turned off a few at a time, with pauses, so the TV keeps up. Keep Ember open.")
            Box(Modifier.width(720.dp).height(8.dp).background(Wash, RoundedCornerShape(50))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).fillMaxHeight().background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50)))
            }
            Text(status, color = Mute, fontSize = 14.sp)
        }
        else -> {
            EditorHeading("Ready", "This is what happens. Everything can be undone.")
            if (summary.isEmpty()) Note("Nothing is chosen. Go back to pick something, or close.")
            summary.forEach { Text("• $it", fontSize = 15.sp) }
        }
    }
}

/** A coloured line: checking, safe, a warning, or a stop. */
@Composable
private fun Notice(text: String, kind: Int) {
    val (bg, fg) = when (kind) {
        NoticeKind.OK -> Color(0xFF04342C) to Color(0xFF9FE1CB)
        NoticeKind.WARN -> Color(0xFF412402) to Color(0xFFFAC775)
        NoticeKind.STOP -> Color(0xFF4A1B1B) to Color(0xFFFFB4AB)
        else -> Wash to Fg
    }
    Text(text, Modifier.width(880.dp).background(bg, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 10.dp), color = fg, fontSize = 14.sp)
}

private object NoticeKind {
    const val INFO = 0
    const val OK = 1
    const val WARN = 2
    const val STOP = 3
}

/** #959: on first start, once Home has settled, the guide is offered. */
@Composable
internal fun TuneUpOffer(start: () -> Unit, later: () -> Unit) {
    MediaDialog("Tune up this TV?", later) {
        Text("Ember can make this TV lighter and quieter: free memory, turn off tracking and apps you don't use, and make Ember Home. " +
            "It takes a few minutes, you choose each change, and everything can be undone.", color = Mute, fontSize = 15.sp)
        Text("You can also start it any time from Settings › System › System access.", color = Mute, fontSize = 13.sp)
        EditorFooter("Not now", later, null) { PrimaryAction("Start") { start() } }
    }
}
