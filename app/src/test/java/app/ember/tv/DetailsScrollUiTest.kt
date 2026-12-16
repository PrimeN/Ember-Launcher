package app.ember.tv

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import app.ember.tv.ui.DetailsBringIntoViewSpec
import app.ember.tv.ui.DetailsPageScrollSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@OptIn(ExperimentalFoundationApi::class)
class DetailsScrollUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun downAlignsTheDetailsTitleAndUpRestoresTheHeader() {
        val list = page()
        compose.onNodeWithTag("play").performSemanticsAction(SemanticsActions.RequestFocus)
        compose.onNodeWithTag("play").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("season").assertIsFocused()
        compose.runOnIdle {
            val title = list().layoutInfo.visibleItemsInfo.first { it.key == "glassTitle" }
            assertTrue(title.offset in -1..1)
        }

        compose.onNodeWithTag("season").performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithTag("play").assertIsFocused()
        compose.runOnIdle {
            assertEquals(0, list().firstVisibleItemIndex)
            assertTrue(list().firstVisibleItemScrollOffset <= 1)
        }
    }

    @Test fun upReversesTheSameScrollBeforeDetailsSettles() {
        val list = page()
        compose.onNodeWithTag("play").performSemanticsAction(SemanticsActions.RequestFocus)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("play").performKeyInput { pressKey(Key.DirectionDown) }
        compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithTag("season").assertIsFocused()
        compose.onNodeWithTag("season").performKeyInput { pressKey(Key.DirectionUp) }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithTag("play").assertIsFocused()
        compose.runOnIdle {
            assertEquals(0, list().firstVisibleItemIndex)
            assertTrue(list().firstVisibleItemScrollOffset <= 1)
        }
    }

    private fun page(): () -> LazyListState {
        lateinit var list: LazyListState
        compose.setContent {
            list = rememberLazyListState()
            val focus = remember { BooleanArray(1) }
            val spec = remember(list) {
                DetailsPageScrollSpec(list, DetailsBringIntoViewSpec(14f), fullHero = true,
                    actionsFocused = { focus[0] }, headingFocused = { false }, sourcesFocused = { false })
            }
            CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
                LazyColumn(
                    modifier = Modifier.size(640.dp, 420.dp),
                    state = list,
                    contentPadding = PaddingValues(top = 8.dp),
                ) {
                    item(key = "header") {
                        Box(Modifier.fillMaxWidth().height(400.dp), contentAlignment = Alignment.BottomCenter) {
                            Box(Modifier.size(100.dp, 60.dp).testTag("play")
                                .onFocusChanged { focus[0] = it.isFocused }.focusable())
                        }
                    }
                    item(key = "glassTitle") { Spacer(Modifier.height(54.dp)) }
                    item(key = "seasons") { Box(Modifier.size(100.dp, 60.dp).testTag("season").focusable()) }
                    item { Spacer(Modifier.height(500.dp)) }
                }
            }
        }
        return { list }
    }
}
