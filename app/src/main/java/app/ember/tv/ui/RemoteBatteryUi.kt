package app.ember.tv.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Battery1Bar
import androidx.compose.material.icons.outlined.Battery3Bar
import androidx.compose.material.icons.outlined.Battery5Bar
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import app.ember.tv.data.RemoteBattery
import kotlinx.coroutines.delay

/** #875: the connected remote's battery, read now, when it changes or connects, and every quarter hour. */
@Composable
internal fun rememberRemoteBattery(): Int? {
    val context = LocalContext.current.applicationContext
    val level by produceState<Int?>(null, context) {
        value = RemoteBattery.level(context)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) { value = RemoteBattery.level(context) }
        }
        val filter = IntentFilter().apply {
            addAction(RemoteBattery.CHANGED)
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        runCatching { androidx.core.content.ContextCompat.registerReceiver(context, receiver, filter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED) }
        try {
            while (true) { delay(15 * 60_000L); value = RemoteBattery.level(context) }
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
    return level
}

/** A small battery mark and percentage; nothing when no connected remote reports a level. */
@Composable
internal fun RemoteBatteryStatus(level: Int?, colour: Color, modifier: Modifier = Modifier) {
    if (level == null) return
    val icon = when {
        level <= 10 -> Icons.Outlined.BatteryAlert
        level <= 35 -> Icons.Outlined.Battery1Bar
        level <= 60 -> Icons.Outlined.Battery3Bar
        level <= 85 -> Icons.Outlined.Battery5Bar
        else -> Icons.Outlined.BatteryFull
    }
    Row(modifier.semantics { contentDescription = "Remote battery $level percent" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Icon(icon, contentDescription = null, tint = colour, modifier = Modifier.size(16.dp))
        Text("$level%", fontSize = 12.sp, color = colour, maxLines = 1)
    }
}
