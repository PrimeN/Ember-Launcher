package app.ember.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.ember.tv.data.SourceRules
import app.ember.tv.data.StreamOption

/** How many sources each section has, for the Sections chips. */
internal data class SourceSectionCounts(val yourMedia: Int, val services: Int, val addons: Int)

/** #665: the filters as a dialog the width of the sources panel, for pages without that panel. */
@Composable
internal fun SourceFilterSheet(streams: List<StreamOption>, sections: SourceSectionCounts, rules: SourceRules,
    change: ((SourceRules) -> SourceRules) -> Unit, close: () -> Unit) {
    TvDialog(close, width = 400.dp, height = 520.dp, contentPadding = 16.dp) {
        SourceFilterContent(streams, sections, rules, change, close)
    }
}

/**
 * #663: the sources panel's filters. They are the Hide sources rules from Settings, so a choice here
 * is saved, applies to every title and shows in Settings too. #666: green with a dot when a value
 * shows, red and struck through when it is hidden. #667: whole sections can be hidden too.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SourceFilterContent(streams: List<StreamOption>, sections: SourceSectionCounts, rules: SourceRules,
    change: ((SourceRules) -> SourceRules) -> Unit, close: () -> Unit, modifier: Modifier = Modifier) {
    val all = remember(streams) { streams.filter { it.serverRef == null && it.serverPlayback == null } }
    val shown = all.count { !rules.hides(it) }
    val done = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { done.requestFocus() } }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Filters · $shown of ${all.size}", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Chip("Show all", maxLines = 1) {
                change { it.copy(uncached = false, cam = false, qualities = emptySet(), hdr = emptySet(), codecs = emptySet(), releases = emptySet(),
                    addons = emptySet(), audio = emptySet(), groups = emptySet()) }
            }
            Chip("Done", modifier = Modifier.focusRequester(done), maxLines = 1, onClick = close)
        }
        @Composable fun section(title: String, values: List<String>, hidden: Set<String>, count: (String) -> Int, toggle: (String) -> Unit) {
            val list = (values + hidden).distinct()
            if (list.isEmpty()) return
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title.uppercase(), fontSize = 12.sp, color = Mute, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    list.forEach { v -> OnOffChip(v, count(v), v !in hidden) { toggle(v) } }
                }
            }
        }
        fun present(key: (StreamOption) -> String, order: List<String>) =
            all.map(key).filter { it.isNotBlank() }.distinct().sortedBy { order.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } }
        val sectionCount = mapOf(SourceRules.YOUR_MEDIA to sections.yourMedia, SourceRules.SERVICES to sections.services, SourceRules.ADDONS to sections.addons)
        section("Sections", SourceRules.GROUPS.filter { (sectionCount[it] ?: 0) > 0 }, rules.groups, { sectionCount[it] ?: 0 }) { v -> change { it.copy(groups = it.toggle(it.groups, v)) } }
        section("Resolution", present({ it.qualityLabel }, SourceRules.QUALITIES), rules.qualities, { v -> all.count { it.qualityLabel == v } }) { v -> change { it.copy(qualities = it.toggle(it.qualities, v)) } }
        section("HDR", present({ SourceRules.hdrKey(it.hdr) }, SourceRules.HDR), rules.hdr, { v -> all.count { SourceRules.hdrKey(it.hdr) == v } }) { v -> change { it.copy(hdr = it.toggle(it.hdr, v)) } }
        section("Audio", present({ it.audio }, SourceRules.AUDIO), rules.audio, { v -> all.count { it.audio == v } }) { v -> change { it.copy(audio = it.toggle(it.audio, v)) } }
        section("Source", present({ it.source }, SourceRules.RELEASES), rules.releases, { v -> all.count { it.source == v } }) { v -> change { it.copy(releases = it.toggle(it.releases, v)) } }
        section("Codec", present({ it.codec }, SourceRules.CODECS), rules.codecs, { v -> all.count { it.codec == v } }) { v -> change { it.copy(codecs = it.toggle(it.codecs, v)) } }
        section("Addon", present({ it.addonName }, emptyList()), rules.addons, { v -> all.count { it.addonName == v } }) { v -> change { it.copy(addons = it.toggle(it.addons, v)) } }
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("OTHER", fontSize = 12.sp, color = Mute, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OnOffChip("Un-cached", all.count { it.kind == app.ember.tv.data.SourceKind.UNCACHED }, !rules.uncached) { change { it.copy(uncached = !it.uncached) } }
                OnOffChip("CAM", 0, !rules.cam) { change { it.copy(cam = !it.cam) } }
            }
        }
    }
}

private val OnGreen = Color(0xFF5BD07A)
private val OffRed = Color(0xFFFF5A4E)

/** #666: on is green with a dot; off is red, struck through, with an ✕. */
@Composable
private fun OnOffChip(label: String, count: Int, on: Boolean, toggle: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val tone = if (on) OnGreen else OffRed
    Focusable(onClick = toggle, modifier = Modifier.onFocusChanged { focused = it.isFocused }
        .semantics { contentDescription = label; stateDescription = if (on) "Shown" else "Hidden" },
        radius = TvTokens.Shape.Pill, container = tone.copy(alpha = .18f), focusedContainer = PillColor, focusedContent = OnPillColor, outline = false) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (on) Box(Modifier.size(8.dp).clip(CircleShape).background(tone))
            else Text("✕", fontSize = 12.sp, color = if (focused) OnPillColor else tone, fontWeight = FontWeight.Bold)
            Text(label, fontSize = 13.sp, maxLines = 1, textDecoration = if (on) null else TextDecoration.LineThrough,
                color = if (focused) OnPillColor else if (on) Color.White else Color.White.copy(alpha = .7f))
            if (count > 0) Text("$count", fontSize = 12.sp, color = if (focused) OnPillColor.copy(alpha = .7f) else Mute)
        }
    }
}
