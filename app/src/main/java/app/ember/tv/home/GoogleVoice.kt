package app.ember.tv.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * #725: on Chromecast-style remotes the mic button never reaches apps as a key; it opens Google's listening
 * screen directly. Ember watches for that screen, reads the words it shows, closes it and searches in Ember.
 */
internal object GoogleVoice {
    /** Google's voice search and Assistant on Android TV and Google TV. */
    val PACKAGES = setOf("com.google.android.katniss", "com.google.android.apps.tvsearch",
        "com.google.android.googlequicksearchbox", "com.google.android.apps.googleassistant")

    /** Google's own prompts and labels, never what you said. */
    private val prompts = Regex(
        "^(?:listening|listening\\.\\.\\.|listening…|speak now|say something|try saying.*|hi[,!]? how can i help.*|how can i help.*|" +
            "searching.*|ok google|hey google|cancel|search|google|google assistant|assistant|mic|microphone|" +
            "tap to speak|didn't catch that.*|sorry.*|there are several ways to watch.*|pick an app.*)$",
        RegexOption.IGNORE_CASE)

    /** What you said, picked from the texts on Google's screen: the longest that isn't one of its prompts. */
    fun transcript(texts: List<String>): String? = texts.asSequence()
        .map { it.trim().trim('"', '“', '”', '\'').trim() }
        .filter { it.length >= 2 && it.length <= 120 && !prompts.matches(it) && it.any(Char::isLetterOrDigit) }
        .maxByOrNull { it.length }

    /** Seconds of no change in the words before they count as finished. */
    const val SETTLE_MS = 1_200L
    /** How long Ember waits for any words before listening itself instead. */
    const val GIVE_UP_MS = 10_000L
}

/** #725: "Test the mic button": what Ember saw after the last press, shown under the Mic button setting. */
internal object MicProbe {
    var armedUntil = 0L
        private set
    var result by mutableStateOf<String?>(null)
        private set

    fun arm(now: Long) { armedUntil = now + 15_000; result = "Press the mic button on the remote now…" }
    fun armed(now: Long) = now < armedUntil
    fun saw(now: Long, what: String) { if (armed(now)) { result = what; armedUntil = 0 } }
    fun timedOut(now: Long) { if (armedUntil in 1..now) { armedUntil = 0; result = "Nothing reached Ember in 15 seconds: no key, and no Google listening screen." } }
}
