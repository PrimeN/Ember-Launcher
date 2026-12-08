package app.ember.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.ember.tv.data.SourceRules
import app.ember.tv.data.StreamOption

/**
 * #663: the sources panel's filters. They are the Hide sources rules from Settings, so a choice here
 * is saved, applies to every title and shows in Settings too. A chip that is on shows its sources;
 * turning it off hides them. Your own media servers' copies are never hidden.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SourceFilterSheet(streams: List<StreamOption>, rules: SourceRules, change: ((SourceRules) -> SourceRules) -> Unit, close: () -> Unit) {
    val all = remember(streams) { streams.filter { it.serverRef == null && it.serverPlayback == null } }
    val shown = all.count { !rules.hides(it) }
    TvDialog(close, width = 760.dp, height = 520.dp, scrollContent = true) {
        Text("Filters · $shown of ${all.size} sources", fontSize = TvTokens.Type.Section.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.padding(top = 6.dp))
        @Composable fun section(title: String, values: List<String>, hidden: Set<String>, count: (String) -> Int, toggle: (String) -> Unit) {
            val list = (values + hidden).distinct()
            if (list.isEmpty()) return
            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title.uppercase(), fontSize = 12.sp, color = Mute, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    list.forEach { v ->
                        val n = count(v)
                        Chip(if (n > 0) "$v  $n" else v, selected = v !in hidden, maxLines = 1) { toggle(v) }
                    }
                }
            }
        }
        fun present(key: (StreamOption) -> String, order: List<String>) =
            all.map(key).filter { it.isNotBlank() }.distinct().sortedBy { order.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } }
        section("Resolution", present({ it.qualityLabel }, SourceRules.QUALITIES), rules.qualities, { v -> all.count { it.qualityLabel == v } }) { v -> change { it.copy(qualities = it.toggle(it.qualities, v)) } }
        section("HDR", present({ SourceRules.hdrKey(it.hdr) }, SourceRules.HDR), rules.hdr, { v -> all.count { SourceRules.hdrKey(it.hdr) == v } }) { v -> change { it.copy(hdr = it.toggle(it.hdr, v)) } }
        section("Audio", present({ it.audio }, SourceRules.AUDIO), rules.audio, { v -> all.count { it.audio == v } }) { v -> change { it.copy(audio = it.toggle(it.audio, v)) } }
        section("Source", present({ it.source }, SourceRules.RELEASES), rules.releases, { v -> all.count { it.source == v } }) { v -> change { it.copy(releases = it.toggle(it.releases, v)) } }
        section("Codec", present({ it.codec }, SourceRules.CODECS), rules.codecs, { v -> all.count { it.codec == v } }) { v -> change { it.copy(codecs = it.toggle(it.codecs, v)) } }
        section("Addon", present({ it.addonName }, emptyList()), rules.addons, { v -> all.count { it.addonName == v } }) { v -> change { it.copy(addons = it.toggle(it.addons, v)) } }
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("OTHER", fontSize = 12.sp, color = Mute, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Un-cached", selected = !rules.uncached, maxLines = 1) { change { it.copy(uncached = !it.uncached) } }
                Chip("CAM", selected = !rules.cam, maxLines = 1) { change { it.copy(cam = !it.cam) } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip("Show all", maxLines = 1) {
                change { it.copy(uncached = false, cam = false, qualities = emptySet(), hdr = emptySet(), codecs = emptySet(), releases = emptySet(), addons = emptySet(), audio = emptySet()) }
            }
            Spacer(Modifier.weight(1f))
            Chip("Done", maxLines = 1, onClick = close)
        }
    }
}
