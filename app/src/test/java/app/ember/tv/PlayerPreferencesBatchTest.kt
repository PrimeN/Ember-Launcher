package app.ember.tv

import app.ember.tv.player.Playback
import app.ember.tv.player.PlaybackConfig
import app.ember.tv.tracker.episodesBody
import app.ember.tv.ui.SeekSteps
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPreferencesBatchTest {
    @Test fun audioLanguagesMatchAcrossCodeStyles() {
        assertTrue(Playback.sameLanguage("eng", "en"))
        assertTrue(Playback.sameLanguage("fre", "fr"))
        assertTrue(Playback.sameLanguage("ger", "de"))
        assertTrue(Playback.sameLanguage("en-US", "en"))
        assertFalse(Playback.sameLanguage("spa", "en"))
    }

    @Test fun chosenAudioLanguagesComeFirst() {
        assertEquals(listOf("fr", "en"), Playback.audioLanguages(PlaybackConfig(audioLanguages = listOf("fr", "en"))))
        assertEquals(1, Playback.audioLanguages(PlaybackConfig()).size)
    }

    @Test fun seekStepsKeepTodaysDefaults() {
        val c = PlaybackConfig()
        assertEquals(10, c.seekStepSec)
        assertEquals(30, c.seekLongStepSec)
        assertEquals(30, SeekSteps.near(SeekSteps.long, 31))
        assertEquals("1 min 30 s", SeekSteps.label(90))
    }

    @Test fun episodesGoInOneRequestBySeason() {
        val body = episodesBody(buildJsonObject { put("imdb", "tt1") }, listOf(2 to 1, 1 to 2, 1 to 1)).toString()
        assertTrue(body.contains("\"seasons\":[{\"number\":1,\"episodes\":[{\"number\":1},{\"number\":2}]},{\"number\":2"))
    }
}
