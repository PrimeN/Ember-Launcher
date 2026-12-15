package app.ember.tv.performance

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.ceil

@RunWith(AndroidJUnit4::class)
@LargeTest
class RemoteLatency {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)

    @Test fun homeToTitleAndBack() {
        val args = InstrumentationRegistry.getArguments()
        check(args.getString("profileGeneration") != "true")
        val first = requiredArgument(args, "firstCard")
        val second = requiredArgument(args, "secondCard")
        val action = requiredArgument(args, "titleAction")
        check(first != second) { "Use adjacent cards with distinct accessibility labels." }

        val samples = linkedMapOf(
            "startupDown" to mutableListOf<Long?>(),
            "right" to mutableListOf<Long?>(),
            "titleControls" to mutableListOf<Long?>(),
            "backToCard" to mutableListOf<Long?>(),
        )
        repeat(20) {
            device.executeShellCommand("am force-stop $PACKAGE")
            instrumentation.targetContext.startActivity(
                Intent(Intent.ACTION_MAIN)
                    .setComponent(ComponentName(PACKAGE, "app.ember.tv.MainActivity"))
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            if (!await { exists("Home") }) return@repeat
            samples.getValue("startupDown") += measure(KeyEvent.KEYCODE_DPAD_DOWN) { focused(first) }
            if (!focused(first)) return@repeat
            samples.getValue("right") += measure(KeyEvent.KEYCODE_DPAD_RIGHT) { focused(second) }
            if (!focused(second)) return@repeat
            samples.getValue("titleControls") += measure(KeyEvent.KEYCODE_DPAD_CENTER) {
                exists(action, requireAction = true)
            }
            if (!exists(action, requireAction = true)) return@repeat
            samples.getValue("backToCard") += measure(KeyEvent.KEYCODE_BACK) { focused(second) }
        }

        val result = Bundle()
        samples.forEach { (name, outcomes) ->
            val timings = outcomes.filterNotNull().sorted()
            result.putInt("${name}_samples", timings.size)
            result.putInt("${name}_misses", outcomes.size - timings.size)
            result.putInt("${name}_skipped", 20 - outcomes.size)
            if (timings.isNotEmpty()) {
                result.putLong("${name}_p50Ms", percentile(timings, 0.50))
                result.putLong("${name}_p95Ms", percentile(timings, 0.95))
            }
        }
        instrumentation.addResults(result)
        check(samples.values.all { outcomes -> outcomes.size == 20 && outcomes.none { it == null } }) {
            "One or more expected targets were missed. Check the supplied labels and Home layout."
        }
    }

    private fun measure(key: Int, reached: () -> Boolean): Long? {
        val started = SystemClock.uptimeMillis()
        val automation = instrumentation.uiAutomation
        val down = KeyEvent(started, started, KeyEvent.ACTION_DOWN, key, 0, 0,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_DPAD)
        check(automation.injectInputEvent(down, true)) { "Could not inject key $key." }
        check(automation.injectInputEvent(KeyEvent.changeAction(down, KeyEvent.ACTION_UP), true)) {
            "Could not release key $key."
        }
        return if (await(reached)) SystemClock.uptimeMillis() - started else null
    }

    // UiDevice selectors wait for the UI to become idle. Read the active accessibility
    // tree directly so that wait is not included in every latency sample.
    private fun focused(label: String): Boolean = withRoot { root ->
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return@withRoot false
        try {
            focused.matches(label)
        } finally {
            focused.recycle()
        }
    }

    private fun exists(label: String, requireAction: Boolean = false): Boolean =
        withRoot { root -> root.containsLabel(label, requireAction) }

    private fun withRoot(check: (AccessibilityNodeInfo) -> Boolean): Boolean {
        val root = instrumentation.uiAutomation.rootInActiveWindow ?: return false
        try {
            return root.packageName?.toString() == PACKAGE && check(root)
        } finally {
            root.recycle()
        }
    }

    private fun AccessibilityNodeInfo.matches(label: String): Boolean =
        text?.toString() == label || contentDescription?.toString() == label

    private fun AccessibilityNodeInfo.containsLabel(label: String, requireAction: Boolean): Boolean {
        if (matches(label) && (!requireAction || isEnabled && isClickable)) return true
        repeat(childCount) { index ->
            val child = getChild(index) ?: return@repeat
            val found = try {
                child.containsLabel(label, requireAction)
            } finally {
                child.recycle()
            }
            if (found) return true
        }
        return false
    }

    private fun await(reached: () -> Boolean): Boolean {
        val deadline = SystemClock.uptimeMillis() + 3_000
        do {
            if (reached()) return true
            SystemClock.sleep(16)
        } while (SystemClock.uptimeMillis() < deadline)
        return false
    }

    private fun requiredArgument(args: Bundle, key: String): String =
        requireNotNull(args.getString(key)?.takeIf { it.isNotBlank() }) { "Supply the $key accessibility label." }

    private fun percentile(sorted: List<Long>, fraction: Double): Long =
        sorted[ceil(sorted.size * fraction).toInt() - 1]
}
