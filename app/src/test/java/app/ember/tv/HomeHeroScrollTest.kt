package app.ember.tv

import android.app.Application
import android.content.pm.PackageManager
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import app.ember.tv.data.Meta
import app.ember.tv.ui.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class)
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
class HomeHeroScrollTest {
    @get:Rule val compose=createComposeRule()

    @Test fun movingToContentHidesWholeHeroAndUpRestoresIt() = checkScrolling()
    @Test fun shortHeroAlsoClearsWhenMovingIntoRows() = checkScrolling(height=300)
    @Test fun reorderedHeroStillClearsAndRestores() = checkScrolling(leading=true)
    @Test fun oversizedHeroKeepsItsInternalScroll() = checkScrolling(height=600)
    @Test fun tvWatchlistFocusSettlesAndReturnsToTheHero() = checkScrolling(tv=true)
    @Test fun tvShortHeroWatchlistFocusSettlesAndReturnsToTheHero() = checkScrolling(height=300,tv=true)
    @Test fun tvReorderedHeroStillSettles() = checkScrolling(leading=true,tv=true)
    @Test fun tvOversizedHeroStillScrolls() = checkScrolling(height=600,tv=true)

    @Test fun tvPolicyDoesNotPullTheHeroBackAfterTheFirstWatchlistRowIsAligned() {
        val app: Application = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK,true)
        lateinit var state: LazyListState
        lateinit var normal: androidx.compose.foundation.gestures.BringIntoViewSpec
        lateinit var bring: HomeBringIntoViewSpec
        compose.setContent {
            state=rememberLazyListState()
            normal=LocalBringIntoViewSpec.current
            bring=remember {HomeBringIntoViewSpec(state,normal,{false},{true},0)}
            LazyColumn(state=state,modifier=Modifier.size(800.dp,500.dp).testTag("home"),
                contentPadding=PaddingValues(top=4.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                item(key="hero") {Box(Modifier.height(400.dp))}
                item(key="watchlist") {Box(Modifier.height(200.dp))}
                item(key="later") {Box(Modifier.height(200.dp))}
                item {Spacer(Modifier.height(600.dp))}
            }
        }
        compose.onNodeWithTag("home").performScrollToKey("watchlist")
        compose.runOnIdle {runBlocking {state.scrollToItem(1,-state.layoutInfo.viewportStartOffset)}}
        compose.runOnIdle {
            val info=state.layoutInfo
            val row=info.visibleItemsInfo.first {it.key=="watchlist"}
            val top=(row.offset-info.viewportStartOffset).toFloat()+32f
            val height=(info.viewportEndOffset-info.viewportStartOffset).toFloat()
            assertTrue("This reproduction must use the real TV pivot policy",normal.calculateScrollDistance(top,100f,height)<0f)
            assertEquals("An aligned watchlist must not pull the hidden hero back into view",0f,
                bring.calculateScrollDistance(top,100f,height),.5f)
            val withoutHero=HomeBringIntoViewSpec(state,normal,{false},{true},-1)
            assertEquals(normal.calculateScrollDistance(top,100f,height),withoutHero.calculateScrollDistance(top,100f,height),0f)
        }
        compose.onNodeWithTag("home").performScrollToKey("later")
        compose.runOnIdle {
            val info=state.layoutInfo
            val row=info.visibleItemsInfo.first {it.key=="later"}
            val top=(row.offset-info.viewportStartOffset).toFloat()+32f
            val height=(info.viewportEndOffset-info.viewportStartOffset).toFloat()
            assertEquals("Later rows keep the ordinary TV pivot",normal.calculateScrollDistance(top,100f,height),
                bring.calculateScrollDistance(top,100f,height),.5f)
        }
    }

    @Test fun homeMediaRowAlignsTapsAndReversalsToTheLeadingEdge() =
        checkHorizontalScrolling(androidx.compose.ui.unit.LayoutDirection.Ltr)

    @Test fun homeMediaRowAlignsToTheRightEdgeInRtl() =
        checkHorizontalScrolling(androidx.compose.ui.unit.LayoutDirection.Rtl)

    private fun checkHorizontalScrolling(direction: androidx.compose.ui.unit.LayoutDirection) {
        val rtl = direction == androidx.compose.ui.unit.LayoutDirection.Rtl
        val forward = if (rtl) Key.DirectionLeft else Key.DirectionRight
        val back = if (rtl) Key.DirectionRight else Key.DirectionLeft
        lateinit var state: LazyListState
        compose.setContent {
            state = rememberLazyListState()
            val bring = remember(state, direction) { HomeMediaRowBringIntoViewSpec(state, direction) }
            CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides direction,
                LocalBringIntoViewSpec provides HomeFocusScrollHandled,
            ) {
                LazyRow(
                    modifier = Modifier.width(320.dp).homeFocusScroll(state, bring, vertical = false,
                        reducedMotion = false, direction = direction),
                    state = state,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(12) { index ->
                        Box(Modifier.size(80.dp).testTag("poster-$index").focusable())
                    }
                }
            }
        }

        fun poster(index: Int) = compose.onNodeWithTag("poster-$index")
        fun assertAligned(index: Int) = compose.runOnIdle {
            assertEquals(index, state.firstVisibleItemIndex)
            assertTrue(state.firstVisibleItemScrollOffset <= 1)
        }
        poster(0).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        compose.mainClock.autoAdvance = false
        poster(0).performKeyInput { pressKey(forward) }
        poster(1).assertIsFocused()
        compose.mainClock.advanceTimeBy(32)
        compose.runOnIdle {
            val stride = state.layoutInfo.visibleItemsInfo.first().size + state.layoutInfo.mainAxisItemSpacing
            assertEquals(0, state.firstVisibleItemIndex)
            val offset = state.firstVisibleItemScrollOffset
            assertTrue("Expected an intermediate position across a $stride px step, got $offset", offset in 1 until stride * 3 / 4)
        }
        poster(1).performKeyInput { pressKey(back) }
        poster(0).assertIsFocused()
        compose.mainClock.advanceTimeBy(600)
        assertAligned(0)

        poster(0).performKeyInput { pressKey(forward) }
        compose.mainClock.advanceTimeBy(120)
        var beforeNextTap = 0
        var stride = 0
        compose.runOnIdle {
            stride = state.layoutInfo.visibleItemsInfo.first().size + state.layoutInfo.mainAxisItemSpacing
            beforeNextTap = state.firstVisibleItemIndex * stride + state.firstVisibleItemScrollOffset
        }
        poster(1).performKeyInput { pressKey(forward) }
        poster(2).assertIsFocused()
        compose.mainClock.advanceTimeBy(32)
        compose.runOnIdle {
            val position = state.firstVisibleItemIndex * stride + state.firstVisibleItemScrollOffset
            // The key press itself takes 50 ms, so this spans about 80 ms of a glide moving roughly a twentieth of
            // a card a frame. A burst (a jump to the new card) would cover most of a card.
            assertTrue("Retargeting should continue the scroll without a burst of speed, moved ${position - beforeNextTap} of $stride",
                position - beforeNextTap in 1 until stride / 2)
        }
        compose.mainClock.advanceTimeBy(600)
        assertAligned(2)
        poster(2).performKeyInput { pressKey(back) }
        poster(1).performKeyInput { pressKey(back) }
        compose.mainClock.advanceTimeBy(600)
        assertAligned(0)

        compose.mainClock.autoAdvance = true
        for (index in 0..5) poster(index).performKeyInput { pressKey(forward) }
        poster(6).assertIsFocused()
        assertAligned(6)
        poster(6).performKeyInput { pressKey(back) }
        poster(5).assertIsFocused()
        assertAligned(5)
    }

    @Test fun movingAcrossMediaCardsDoesNotRetargetTheirColumn() {
        lateinit var column: LazyListState
        var inset = 40f
        compose.setContent {
            column = rememberLazyListState()
            val normal = LocalBringIntoViewSpec.current
            val vertical = remember { HomeBringIntoViewSpec(column, normal, { false }, { true }, -1, panelInset = { inset }) }
            CompositionLocalProvider(LocalBringIntoViewSpec provides HomeFocusScrollHandled) {
                LazyColumn(Modifier.height(300.dp).homeFocusScroll(column, vertical, vertical = true, reducedMotion = false), column) {
                    items(6) { row ->
                        val state = rememberLazyListState()
                        val horizontal = remember(state) { HomeMediaRowBringIntoViewSpec(state, androidx.compose.ui.unit.LayoutDirection.Ltr) }
                        LazyRow(Modifier.width(320.dp).homeFocusScroll(state, horizontal, vertical = false, reducedMotion = false), state) {
                            items(8) { card ->
                                Box(Modifier.size(100.dp).testTag("row-$row-card-$card").focusable())
                            }
                        }
                    }
                }
            }
        }

        val first = compose.onNodeWithTag("row-0-card-0")
        first.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        compose.mainClock.autoAdvance = false
        first.performKeyInput { pressKey(Key.DirectionDown) }
        compose.mainClock.advanceTimeBy(96)
        compose.runOnIdle {
            assertTrue(column.isScrollInProgress)
            inset = 85f
        }
        compose.onNodeWithTag("row-1-card-0").performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithTag("row-1-card-1").assertIsFocused()
        compose.mainClock.advanceTimeBy(600)
        compose.runOnIdle {
            assertEquals(40f, column.layoutInfo.visibleItemsInfo.first { it.index == 1 }.offset.toFloat(), 1f)
        }
    }

    @Test fun verticalFocusScrollKeepsItsDestinationDuringLayoutChanges() {
        lateinit var state: LazyListState
        var inset = 40f
        compose.setContent {
            state = rememberLazyListState()
            val normal = LocalBringIntoViewSpec.current
            val alignment = remember { HomeBringIntoViewSpec(state, normal, { false }, { true }, -1, panelInset = { inset }) }
            CompositionLocalProvider(LocalBringIntoViewSpec provides HomeFocusScrollHandled) {
                LazyColumn(
                    Modifier.height(240.dp).homeFocusScroll(state, alignment, vertical = true, reducedMotion = false),
                    state,
                ) {
                    items(12) { index -> Box(Modifier.size(100.dp).testTag("row-$index").focusable()) }
                }
            }
        }

        val first = compose.onNodeWithTag("row-0")
        first.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        compose.mainClock.autoAdvance = false
        first.performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("row-1").assertIsFocused()
        compose.mainClock.advanceTimeBy(32)
        compose.runOnIdle {
            assertEquals(0, state.firstVisibleItemIndex)
            assertTrue(state.firstVisibleItemScrollOffset in 1..45)
            inset = 85f
        }
        compose.mainClock.advanceTimeBy(600)
        compose.runOnIdle {
            assertEquals(40f, state.layoutInfo.visibleItemsInfo.first { it.index == 1 }.offset.toFloat(), 1f)
        }
    }

    private fun checkScrolling(leading: Boolean=false, height: Int=400, tv: Boolean=false) {
        val app: Application = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK,tv)
        lateinit var state: LazyListState
        val firstCard=FocusRequester()
        compose.setContent {
            state=rememberLazyListState()
            var focused by remember {mutableStateOf(false)}
            ReleaseHiddenHeroFocus(state,focused)
            val normal=LocalBringIntoViewSpec.current
            val bring=remember {HomeBringIntoViewSpec(state,normal,{focused},{height<=500},if(leading)1 else 0)}
            EmberTheme(0) {
                CompositionLocalProvider(LocalBringIntoViewSpec provides HomeFocusScrollHandled) {
                    LazyColumn(state=state,modifier=Modifier.size(800.dp,500.dp)
                        .homeFocusScroll(state, bring, vertical = true, reducedMotion = false).clipToBounds().testTag("home"),
                        verticalArrangement=Arrangement.spacedBy(14.dp)) {
                        if(leading)item(key="before") {Spacer(Modifier.height(120.dp))}
                        item(key="hero") {
                            CompositionLocalProvider(LocalBringIntoViewSpec provides normal) {
                                val titles=listOf(Meta(id="featured",type="movie",name="Featured title"))
                                Box(Modifier.homeFocusAnchor(height <= 500)) {
                                    ModernHero(titles,0,{},height.dp,{false},{},{},{},false,onFocusState={focused=it})
                                }
                            }
                        }
                        item(key="cards") {
                            CompositionLocalProvider(LocalBringIntoViewSpec provides normal) {
                                LazyRow(Modifier.height(100.dp)) {
                                    items(8) { index ->
                                        Box(Modifier.size(100.dp).then(if(index==0)Modifier.focusRequester(firstCard) else Modifier)
                                            .testTag("card-$index").focusable())
                                    }
                                }
                            }
                        }
                        item {Spacer(Modifier.height(600.dp))}
                    }
                }
            }
        }
        if(tv)compose.mainClock.autoAdvance=false
        compose.onNodeWithText("Watch now").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        compose.onNodeWithText("Watch now").performKeyInput {pressKey(Key.DirectionDown)}
        if(tv) {
            compose.mainClock.advanceTimeBy(1600)
            var settled=0 to 0
            compose.runOnIdle {settled=state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset}
            repeat(12) {
                compose.mainClock.advanceTimeByFrame()
                compose.runOnIdle {assertEquals("TV scrolling must converge rather than oscillate",settled,
                    state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset)}
            }
        }
        compose.onNodeWithTag("card-0").assertIsFocused()
        compose.runOnIdle {
            assertTrue("No hero tail should remain when focus is in the content row",
                state.layoutInfo.visibleItemsInfo.none {it.key=="hero" && it.offset+it.size>state.layoutInfo.viewportStartOffset})
        }
        compose.onNodeWithTag("card-0").performKeyInput {pressKey(Key.DirectionRight)}
        compose.onNodeWithTag("card-1").assertIsFocused()
        compose.onNodeWithTag("card-1").performKeyInput {pressKey(Key.DirectionLeft)}
        compose.onNodeWithTag("card-0").performKeyInput {pressKey(Key.DirectionUp)}
        if(tv)compose.mainClock.advanceTimeBy(1600)
        compose.onNodeWithText("Watch now").assertIsFocused()
        compose.runOnIdle {
            val hero=state.layoutInfo.visibleItemsInfo.first {it.key=="hero"}
            val fraction=HeroLayout.visibleFraction(hero.offset,hero.size,state.layoutInfo.viewportStartOffset,state.layoutInfo.viewportEndOffset)
            if(height<=500)assertEquals(1f,fraction,0f) else assertTrue(fraction>0f)
        }
        compose.onNodeWithTag("home").performScrollToKey("cards")
        if(tv)compose.mainClock.advanceTimeBy(64)
        compose.onAllNodes(hasText("Watch now") and isFocused()).assertCountEquals(0)
        compose.runOnIdle {
            assertTrue("Explicit scrolling must also remove the hero",
                state.layoutInfo.visibleItemsInfo.none {it.key=="hero" && it.offset+it.size>state.layoutInfo.viewportStartOffset})
        }
    }
}
