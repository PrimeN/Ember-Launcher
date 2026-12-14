package app.ember.tv

import app.ember.tv.home.GoogleVoiceLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** #731: the lines Google's voice app writes on a Google TV, as captured on the TV. */
class GoogleVoiceLogTest {
    private val heard = "I/katniss_search_ConversationImpl( 1204): Final ASR result (transcription UI disabled): Spider-Man: Far From Home"
    private val page = "I/katniss_search_AppFlowEventLoggerImpl( 1204): AppFlowEvent=ROBIN_TV_LX_ENTITY_PAGE_EXECUTION_START, elapsedTime=PT44H41M51.251678185S, requestId=3ce1, queryId=3ce1, toolName=null"

    private val openApp = "I/katniss_search_RobinOpRequestStreamHandlerImpl( 1204): Handling RobinOp: OPEN_APP"

    @Test fun aTitleSentToAnotherAppIsMarkedSo() {
        val pairing = GoogleVoiceLog.Pairing()
        pairing.feed(GoogleVoiceLog.parse(heard)!!, 0)
        assertEquals(GoogleVoiceLog.Request("Spider-Man: Far From Home", otherApp = true), pairing.feed(GoogleVoiceLog.parse(openApp)!!, 4_000))
    }

    @Test fun askingForAnAppIsNotATitle() {
        val pairing = GoogleVoiceLog.Pairing()
        pairing.feed(GoogleVoiceLog.Line.Heard("open YouTube"), 0)
        assertNull(pairing.feed(GoogleVoiceLog.Line.OpenApp, 2_000))
    }

    @Test fun readsWhatWasHeard() =
        assertEquals(GoogleVoiceLog.Line.Heard("Spider-Man: Far From Home"), GoogleVoiceLog.parse(heard))

    @Test fun aTitlePageOpensTheWordsHeardBeforeIt() {
        val pairing = GoogleVoiceLog.Pairing()
        assertNull(pairing.feed(GoogleVoiceLog.parse(heard)!!, 1_000))
        assertEquals(GoogleVoiceLog.Request("Spider-Man: Far From Home", otherApp = false), pairing.feed(GoogleVoiceLog.parse(page)!!, 5_600))
        assertNull("Google's own page also logs OPEN_APP after it", pairing.feed(GoogleVoiceLog.parse(openApp)!!, 5_700))
        assertNull("used once", pairing.feed(GoogleVoiceLog.Line.TitlePage, 6_000))
    }

    @Test fun requestsThatOpenNoTitleAreLeftToGoogle() {
        val pairing = GoogleVoiceLog.Pairing()
        pairing.feed(GoogleVoiceLog.Line.Heard("what's the weather"), 0)
        assertNull(pairing.feed(GoogleVoiceLog.Line.TitlePage, GoogleVoiceLog.PAIR_MS + 1))
        assertNull(GoogleVoiceLog.parse("I/katniss_search_AppFlowEventLoggerImpl( 1204): AppFlowEvent=ROBIN_TV_VOICE_PLATE_HIDDEN"))
    }
}
