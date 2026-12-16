package app.ember.tv

import android.app.Application
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import app.ember.tv.ui.EmberTheme
import app.ember.tv.ui.ModernHero
import app.ember.tv.data.Meta
import app.ember.tv.ui.HeroPictureFade
import app.ember.tv.ui.ReadyArtwork
import org.junit.Rule
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class HeroTransitionUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun anInterruptedFadeNeverMountsThreePictures() {
        val target = mutableStateOf(art("A"))
        compose.setContent {
            HeroPictureFade(target.value, crossfade = true) { picture ->
                Box(Modifier.fillMaxSize().testTag("hero-${picture.meta?.id}"))
            }
        }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { Snapshot.withMutableSnapshot { target.value = art("B") } }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("hero-A").assertExists()
        compose.onNodeWithTag("hero-B").assertExists()

        compose.runOnIdle { Snapshot.withMutableSnapshot { target.value = art("C") } }
        val picture = hasTestTag("hero-A") or hasTestTag("hero-B") or hasTestTag("hero-C")
        repeat(12) {
            compose.mainClock.advanceTimeByFrame()
            assertTrue(compose.onAllNodes(picture).fetchSemanticsNodes().size in 1..2)
        }
        compose.onNodeWithTag("hero-A").assertDoesNotExist()
        compose.onNodeWithTag("hero-C").assertExists()
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithTag("hero-B").assertDoesNotExist()
        compose.onNodeWithTag("hero-C").assertExists()
    }

    @Test fun aSharperDecodeOfTheSameTitleDoesNotStartAnotherFade() {
        val target = mutableStateOf(art("A", "preview"))
        compose.setContent {
            HeroPictureFade(target.value, crossfade = true) { picture ->
                Box(Modifier.fillMaxSize().testTag(picture.source.orEmpty()))
            }
        }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { Snapshot.withMutableSnapshot { target.value = art("A", "sharp") } }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("preview").assertDoesNotExist()
        compose.onNodeWithTag("sharp").assertExists()
    }

    @Test fun lateMetadataUpdatesTheHeroTextWithoutAnOutgoingCopy() {
        val target = mutableStateOf(Meta(id = "A", name = "First name"))
        compose.setContent {
            EmberTheme(0) {
                ModernHero(listOf(target.value), 0, {}, 300.dp,
                    { false }, {}, {}, {}, false)
            }
        }
        compose.onNodeWithContentDescription("First name").assertExists()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { Snapshot.withMutableSnapshot { target.value = target.value.copy(name = "Updated name") } }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithContentDescription("First name").assertDoesNotExist()
        compose.onNodeWithContentDescription("Updated name").assertExists()
    }

    private fun art(id: String, source: String = id): ReadyArtwork =
        ReadyArtwork(Meta(id = id, type = "movie"), ColorDrawable(android.graphics.Color.BLACK), source = source)
}
