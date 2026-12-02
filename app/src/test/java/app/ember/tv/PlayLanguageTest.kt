package app.ember.tv

import app.ember.tv.data.PlayPicker
import app.ember.tv.data.PlayRules
import app.ember.tv.data.StreamInfoParser
import app.ember.tv.data.StreamOption
import app.ember.tv.data.TvProfile
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

/** #532: the Play button plays in the TV's language or English, never another language. */
class PlayLanguageTest {
    private fun s(name: String, quality: String, title: String) = StreamOption(
        addonName = "Addon", name = name, title = title, url = "https://x/$name", infoHash = null, fileIdx = null,
        quality = quality, hdr = "", codec = "HEVC", audio = "", source = "", releaseGroup = "",
        sizeGb = 10.0, seeders = null, cached = true, debrid = true, serverRef = null,
        info = StreamInfoParser.parse("Addon", buildJsonObject { put("name", JsonPrimitive("Addon")); put("title", JsonPrimitive(title)) }),
    )

    private val italian4k = s("it", "4K", "Movie 2024 2160p ITALIAN")
    private val untagged = s("plain", "FHD", "Movie 2024 1080p")
    private val french = s("fr", "FHD", "Movie 2024 1080p FRENCH")

    @Test fun englishTvSkipsOtherLanguages() =
        assertEquals("plain", PlayPicker.pick(listOf(italian4k, untagged), emptyList(), PlayRules(language = "English"))?.name)

    @Test fun frenchTvPlaysFrenchFirst() =
        assertEquals("fr", PlayPicker.pick(listOf(italian4k, untagged, french), emptyList(), PlayRules(language = "French"))?.name)

    @Test fun nothingInTheLanguageSaysSo() {
        val r = PlayRules(language = "English")
        assertNull(PlayPicker.pick(listOf(italian4k), emptyList(), r))
        assertEquals("none in English", PlayPicker.reason(listOf(italian4k), emptyList(), r))
    }

    @Test fun withoutTheRuleAnyLanguagePlays() =
        assertEquals("it", PlayPicker.pick(listOf(italian4k, untagged), emptyList(), PlayRules())?.name)

    @Test fun tvLanguageByEnglishName() {
        assertEquals("French", TvProfile.tvLanguage(Locale.FRENCH))
        assertEquals("English", TvProfile.tvLanguage(Locale.US))
    }
}
