package app.ember.tv.player

import android.content.Context
import android.view.Surface
import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.MPVNode

/**
 * The compatibility engine's libmpv: mpv-android-lib 0.2.2 as in NuvioTV (one MPV instance per player),
 * under the small API Ember's [MpvPlayer] was written against.
 */
internal object MPVLib {
    object MpvFormat {
        const val MPV_FORMAT_NONE = 0
        const val MPV_FORMAT_STRING = 1
        const val MPV_FORMAT_FLAG = 3
        const val MPV_FORMAT_INT64 = 4
        const val MPV_FORMAT_DOUBLE = 5
    }

    object MpvEvent {
        const val MPV_EVENT_START_FILE = 6
        const val MPV_EVENT_END_FILE = 7
        const val MPV_EVENT_FILE_LOADED = 8
        const val MPV_EVENT_VIDEO_RECONFIG = 17
        const val MPV_EVENT_PLAYBACK_RESTART = 21
    }

    object MpvEndFileReason {
        const val MPV_END_FILE_REASON_EOF = 0
        const val MPV_END_FILE_REASON_STOP = 2
        const val MPV_END_FILE_REASON_QUIT = 3
        const val MPV_END_FILE_REASON_ERROR = 4
        const val MPV_END_FILE_REASON_REDIRECT = 5

        fun of(reason: String?): Int = when (reason) {
            "eof" -> MPV_END_FILE_REASON_EOF
            "stop" -> MPV_END_FILE_REASON_STOP
            "quit" -> MPV_END_FILE_REASON_QUIT
            "error" -> MPV_END_FILE_REASON_ERROR
            "redirect" -> MPV_END_FILE_REASON_REDIRECT
            else -> -1
        }
    }

    interface EventObserver {
        fun eventProperty(property: String)
        fun eventProperty(property: String, value: Long)
        fun eventProperty(property: String, value: Boolean)
        fun eventProperty(property: String, value: String)
        fun eventProperty(property: String, value: Double)
        fun event(eventId: Int)
        fun eventEndFile(reason: Int, error: Int)
    }

    fun create(context: Context): MpvNative? = runCatching { MpvNative(context.applicationContext) }.getOrNull()
}

/** One libmpv core. Calls come from Ember's mpv work thread, as before. */
internal class MpvNative(context: Context) {
    // 0.2.x creates and initializes the core in the constructor; options set afterwards apply at once.
    private val mpv = MPV(context)
    private val observers = mutableMapOf<MPVLib.EventObserver, MPV.EventObserver>()

    /** mpv-android-lib asks for log messages on creation; Ember turns mpv's log off (it can carry links). */
    fun requestLogMessages(level: String): Int = setOptionString("msg-level", if (level == "no") "all=no" else "all=$level")
    fun setOptionString(name: String, value: String): Int = mpv.setOptionString(name, value)
    fun init() = Unit
    fun destroy() = runCatching { mpv.close() }.let { }
    fun attachSurface(surface: Surface) = mpv.attachSurface(surface)
    fun detachSurface() = mpv.detachSurface()
    fun command(args: Array<String>): Int = runCatching { mpv.command(*args) }.getOrDefault(-1)
    fun observeProperty(name: String, format: Int) = mpv.observeProperty(name, format)
    fun getPropertyString(name: String): String? = runCatching { mpv.getPropertyString(name) }.getOrNull()
    fun getPropertyInt(name: String): Int? = runCatching { mpv.getPropertyInt(name) }.getOrNull()
    fun getPropertyDouble(name: String): Double? = runCatching { mpv.getPropertyDouble(name) }.getOrNull()
    fun getPropertyBoolean(name: String): Boolean? = runCatching { mpv.getPropertyBoolean(name) }.getOrNull()
    fun setPropertyString(name: String, value: String) { runCatching { mpv.setPropertyString(name, value) } }
    fun setPropertyInt(name: String, value: Int) { runCatching { mpv.setPropertyInt(name, value) } }
    fun setPropertyDouble(name: String, value: Double) { runCatching { mpv.setPropertyDouble(name, value) } }
    fun setPropertyBoolean(name: String, value: Boolean) { runCatching { mpv.setPropertyBoolean(name, value) } }

    fun addObserver(o: MPVLib.EventObserver) {
        val bridge = object : MPV.EventObserver {
            override fun eventProperty(property: String) = o.eventProperty(property)
            override fun eventProperty(property: String, value: Long) = o.eventProperty(property, value)
            override fun eventProperty(property: String, value: Boolean) = o.eventProperty(property, value)
            override fun eventProperty(property: String, value: String) = o.eventProperty(property, value)
            override fun eventProperty(property: String, value: Double) = o.eventProperty(property, value)
            override fun eventProperty(property: String, value: MPVNode) = o.eventProperty(property)
            override fun event(eventId: Int, data: MPVNode) {
                if (eventId == MPVLib.MpvEvent.MPV_EVENT_END_FILE) {
                    val reason = runCatching { data.get("reason")?.asString() }.getOrNull()
                    o.eventEndFile(MPVLib.MpvEndFileReason.of(reason), 0)
                }
                o.event(eventId)
            }
        }
        synchronized(observers) { observers[o] = bridge }
        mpv.addObserver(bridge)
    }

    fun removeObserver(o: MPVLib.EventObserver) {
        val bridge = synchronized(observers) { observers.remove(o) } ?: return
        mpv.removeObserver(bridge)
    }
}
