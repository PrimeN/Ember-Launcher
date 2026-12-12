package app.ember.tv

import app.ember.tv.home.GoogleVoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoogleVoiceTest {
    @Test fun picksWhatWasSaidOverGooglesPrompts() {
        assertEquals("play Spider-Man Far From Home",
            GoogleVoice.transcript(listOf("Listening…", "“play Spider-Man Far From Home”", "Cancel", "Google Assistant")))
        assertEquals("Dune", GoogleVoice.transcript(listOf("Hi, how can I help?", "Dune")))
    }

    @Test fun nothingSaidYet() {
        assertNull(GoogleVoice.transcript(listOf("Listening...", "Speak now", "Try saying \"What's on tonight\"", "")))
    }
}
