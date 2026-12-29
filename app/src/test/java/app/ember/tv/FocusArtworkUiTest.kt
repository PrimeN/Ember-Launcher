package app.ember.tv

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import app.ember.tv.data.FocusBackground
import app.ember.tv.data.mediaKey
import app.ember.tv.ui.*
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FocusArtworkUiTest {
    @get:Rule val compose=createComposeRule()
    private val context:Application get()=RuntimeEnvironment.getApplication()
    private lateinit var loader:ImageLoader
    private var load:suspend (String)->Drawable={throw IOException("Artwork unavailable")}
    private val published=AtomicReference<ReadyArtwork?>()
    private val errors=java.util.Collections.synchronizedList(mutableListOf<String>())

    @Before fun images() {
        Ui.day=true
        loader=ImageLoader.Builder(context).eventListener(object:coil.EventListener {
            override fun onError(request:coil.request.ImageRequest,result:coil.request.ErrorResult) {
                errors.add("${request.data}: ${result.throwable}")
            }
        }).components {
            add(object:Fetcher.Factory<android.net.Uri> {
                override fun create(data:android.net.Uri,options:Options,imageLoader:ImageLoader):Fetcher? =
                    if(data.scheme!="fixture")null else object:Fetcher {
                        override suspend fun fetch():FetchResult=DrawableResult(load(data.toString()),false,DataSource.NETWORK)
                    }
            })
        }.build()
        Coil.setImageLoader(loader)
    }
    @After fun clean() {loader.shutdown();Coil.reset();Ui.day=false}

    private fun image(color:Int,width:Int=160,height:Int=90)=BitmapDrawable(context.resources,
        Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888).apply {eraseColor(color)})
    private fun shownColor()=(published.get()?.drawable as? BitmapDrawable)?.bitmap?.getPixel(0,0)
    private fun awaitColor(color:Int) {
        try {compose.waitUntil(5000) {compose.waitForIdle();shownColor()==color}}
        catch(error:ComposeTimeoutException) {
            fail("Expected selected artwork $color, found ${shownColor()} (${published.get()?.drawable}); image errors: $errors")
        }
    }

    private fun scene(state:FocusBackdropState,mode:String=FocusBackground.ARTWORK,navigation:Boolean=false) {
        val nav=NavigationFocus()
        compose.setContent {
            CompositionLocalProvider(LocalArtworkPresented provides {published.set(it)},LocalNavigationFocus provides nav,
                LocalPhotoBackground provides (mode==FocusBackground.ARTWORK),
                LocalRenderOptions provides RenderOptions(glass=false,quality="balanced")) {
                EmberTheme(0) {
                    Box(Modifier.size(600.dp,340.dp).background(Color.White).testTag("scene")) {
                        FocusBackdropLayer(state,false,mode,FocusBackground.OFF)
                        ArtworkPageContent {
                        androidx.tv.material3.Text("Selected media",color=Fg,modifier=Modifier.testTag("caption"))
                        if(navigation) {
                            var selected by remember {mutableStateOf("home")}
                            Row(Modifier.fillMaxWidth().initialNavigationFocus(nav,selected,true)) {
                                for((index,id) in listOf("search","home","live").withIndex()) {
                                    Box(Modifier.size(60.dp).navigationTabTarget(nav,id).focusProperties {
                                        val tabs=listOf("search","home","live")
                                        right=tabs.getOrNull(index+1)?.let(nav::tab) ?: FocusRequester.Cancel
                                    }.openNavigationTab(id,selected==id){selected=id}.testTag(id).focusable())
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
    }

    @Test fun glowPaletteUsesTheDecodedTileWithoutAnotherImageRequest() = runBlocking {
        val tile = image(android.graphics.Color.BLUE)
        val expected = requireNotNull(paletteFromBitmap(tile.bitmap))
        val attempts = AtomicInteger()
        val key = paletteKey("fixture://decoded-glow")

        assertEquals(expected, LightPalettes.resolve(key, tile.bitmap) { attempts.incrementAndGet(); expected })
        assertEquals(0, attempts.get())
        assertFalse(tile.bitmap.isRecycled)
    }

    @Test fun tilesWaitingForTheSamePaletteShareOneFallbackRequest() = runBlocking {
        val tile = image(android.graphics.Color.RED)
        val expected = requireNotNull(paletteFromBitmap(tile.bitmap))
        val key = paletteKey("fixture://shared-glow")
        val attempts = AtomicInteger()
        val loading = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val request: suspend () -> Color? = {
            attempts.incrementAndGet()
            loading.complete(Unit)
            finish.await()
            expected
        }

        val first = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            LightPalettes.resolve(key, null, request)
        }
        val second = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            LightPalettes.resolve(key, null, request)
        }
        withTimeout(5_000) { loading.await() }
        finish.complete(Unit)
        assertEquals(expected, first.await())
        assertEquals(expected, second.await())
        assertEquals(1, attempts.get())
    }

    @Test fun abandoningTheLastPaletteSubscriberCancelsItsFallback() = runBlocking {
        val loading = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val key = paletteKey("fixture://abandoned-glow")
        val subscriber = async {
            LightPalettes.resolve(key, null) {
                loading.complete(Unit)
                try { awaitCancellation() }
                finally { cancelled.complete(Unit) }
            }
        }
        withTimeout(5_000) { loading.await() }
        subscriber.cancelAndJoin()
        withTimeout(5_000) { cancelled.await() }
        assertTrue(subscriber.isCancelled)
    }

    private fun paletteKey(source: String) =
        PaletteKey("test", app.ember.tv.data.ArtworkCaches.revision.value, source)

    @Test fun pulseAnimatesOnlyTheFocusedOutlineAndRespectsReduceMotion() {
        val card = FocusRequester()
        val next = FocusRequester()
        var reduced by mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(
                LocalCardFocusStyle provides app.ember.tv.data.CardFocusStyle.PULSE,
                LocalRenderOptions provides RenderOptions(),
                LocalReduceMotion provides reduced,
                LocalAppFocusGlow provides false,
            ) {
                EmberTheme(0) {
                    Row(Modifier.padding(8.dp)) {
                        // #885: the ring sits outside the card, so the area around it is captured too.
                        Box(Modifier.testTag("pulseArea").padding(8.dp)) {
                        Focusable(
                            onClick = {},
                            modifier = Modifier.size(96.dp).focusRequester(card).testTag("pulse"),
                            container = Color.Black,
                            focusedScale = 1f,
                            card = true,
                            glowColor = Color.White,
                        ) {}
                        }
                        Box(Modifier.size(96.dp).focusRequester(next).focusable())
                    }
                }
            }
        }

        fun cardPixels() = compose.onNodeWithTag("pulse").captureToImage().toPixelMap()
        fun areaPixels() = compose.onNodeWithTag("pulseArea").captureToImage().toPixelMap()
        fun topEdge(pixels: androidx.compose.ui.graphics.PixelMap) = pixels[pixels.width / 2, 0]
        // The ring: 3 dp outside the card, 3 dp wide; the card starts 8 dp into the area.
        fun ring(pixels: androidx.compose.ui.graphics.PixelMap) = pixels[pixels.width / 2, with(compose.density) { (8.dp - 4.5.dp).roundToPx() }]
        fun center(pixels: androidx.compose.ui.graphics.PixelMap) = pixels[pixels.width / 2, pixels.height / 2]

        compose.mainClock.autoAdvance = false
        compose.runOnIdle { card.requestFocus() }
        compose.mainClock.advanceTimeBy(96)
        compose.onNodeWithTag("pulse").assertIsFocused()
        val bright = areaPixels()
        // The ring lands bright and eases to a tenth over 1.6 s.
        compose.mainClock.advanceTimeBy(1_500)
        val dim = areaPixels()
        // Compare the whole colour: the ring is reddish, so red alone barely changes against the light page.
        fun distance(a: Color, b: Color) = kotlin.math.abs(a.red - b.red) + kotlin.math.abs(a.green - b.green) + kotlin.math.abs(a.blue - b.blue)
        assertTrue("ring ${ring(bright)} then ${ring(dim)}", distance(ring(bright), ring(dim)) > .2f)
        assertEquals(Color.Black, center(cardPixels()))

        compose.runOnIdle { reduced = true }
        compose.mainClock.advanceTimeBy(96)
        val steady = topEdge(cardPixels())
        assertTrue("a steady outline when motion is reduced", steady.red > .5f)
        compose.mainClock.advanceTimeBy(1_280)
        assertEquals(steady, topEdge(cardPixels()))

        compose.runOnIdle { next.requestFocus() }
        compose.mainClock.advanceTimeBy(96)
        assertEquals(Color.Black, topEdge(cardPixels()))
    }

    @Test fun homeRowPlacesAnOffscreenReturnCardBeforeRequestingFocus() {
        val items = (1..20).map {
            app.ember.tv.data.Meta(id = "return-$it", type = "movie", name = "Return card $it")
        }
        val exact = items.last()
        val origin = CardOrigin("profile", "home", 0, exact.mediaKey(), row = "return-row")
        FocusMemory.state.focused = origin
        FocusMemory.state.open(origin.item)
        FocusMemory.state.beginReturn()

        try {
            compose.setContent {
                CompositionLocalProvider(LocalFocusProfile provides "profile", LocalFocusScene provides "home") {
                    EmberTheme(0) {
                        MediaRow(items, wide = false, isSaved = { false }, rowKey = "return-row", homeScroll = true) {}
                    }
                }
            }
            compose.onNodeWithContentDescription("Return card 20", substring = true).assertIsFocused()
            assertNull(FocusMemory.pending)
        } finally {
            FocusMemory.state.clear()
            FocusMemory.state.focused = null
        }
    }

    @Test fun homeRestoresTheLastSelectionWhenReenteringMixedRows() {
        fun titles(row: String) = (1..4).map {
            app.ember.tv.data.Meta(id = "$row-$it", type = "movie", name = "$row card $it")
        }
        val posters = titles("Poster")
        val landscapes = titles("Landscape")
        compose.setContent {
            EmberTheme(0) {
                Column {
                    MediaRow(posters, wide = false, isSaved = { false }, onSeeAll = {}, rowKey = "posters", homeScroll = true) {}
                    MediaRow(landscapes, wide = true, isSaved = { false }, rowKey = "landscapes", homeScroll = true) {}
                }
            }
        }

        val seeAll = compose.onNodeWithText(context.getString(R.string.tx_see_all).trimEnd('›', ' '))
        val landscape = compose.onNodeWithContentDescription("Landscape card 1", substring = true)
        seeAll.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        seeAll.performKeyInput { pressKey(Key.DirectionDown) }
        landscape.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        landscape.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        seeAll.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        landscape.assertIsFocused()
    }

    @Test fun cinematicCarouselOpensTheSideMenuFromAnyTitleInLtr() = carouselReturnsAtLeadingEdge(false)

    @Test fun cinematicCarouselOpensTheSideMenuFromAnyTitleInRtl() = carouselReturnsAtLeadingEdge(true)

    private fun carouselReturnsAtLeadingEdge(rtl: Boolean) {
        val titles = listOf(
            app.ember.tv.data.Meta(id = "edge-first", type = "movie", name = "Start title"),
            app.ember.tv.data.Meta(id = "edge-second", type = "movie", name = "Next title"),
        )
        val opened = AtomicReference<String>()
        compose.setContent {
            CompositionLocalProvider(
                LocalSideNavigation provides true,
                androidx.compose.ui.platform.LocalLayoutDirection provides
                    (if (rtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr),
            ) {
                EmberTheme(0) {
                    Row(Modifier.width(600.dp)) {
                        Box(Modifier.size(60.dp).testTag("sidebar").focusable())
                        Box(Modifier.weight(1f)) {
                            WidgetCarousel("edge-test", titles, 200.dp, { false }, { opened.set(it.id) },
                                rotating = false, onFocus = {})
                        }
                    }
                }
            }
        }
        val widget = compose.onNodeWithTag("widget_carousel")
        widget.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        compose.mainClock.autoAdvance = false
        val previous = if (rtl) Key.DirectionRight else Key.DirectionLeft
        val forward = if (rtl) Key.DirectionLeft else Key.DirectionRight
        widget.performKeyInput { pressKey(forward) }
        compose.mainClock.advanceTimeBy(650)
        widget.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        assertEquals("edge-second", opened.get())

        // With the side menu, the edge toward it opens it from the second title too.
        widget.performKeyInput { pressKey(previous) }
        compose.onNodeWithTag("sidebar").assertIsFocused()
    }

    @Test fun cinematicCarouselOpensTheVisibleTitleWhileNewArtworkIsPending() {
        val waiting = AtomicBoolean(false)
        val pending = CompletableDeferred<Unit>()
        val opened = AtomicReference<String>()
        load = { url ->
            if (url.endsWith("carousel-next")) {
                waiting.set(true)
                pending.await()
            }
            image(android.graphics.Color.BLUE)
        }
        val titles = listOf(
            app.ember.tv.data.Meta(id = "carousel-first", type = "movie", name = "First title", background = "fixture://carousel-first"),
            app.ember.tv.data.Meta(id = "carousel-next", type = "movie", name = "Next title", background = "fixture://carousel-next"),
        )
        compose.setContent {
            EmberTheme(0) {
                WidgetCarousel("artwork-regression", titles, 200.dp, { false }, { opened.set(it.id) },
                    rotating = false, onFocus = {})
            }
        }
        val widget = compose.onNodeWithTag("widget_carousel")
        widget.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        compose.mainClock.autoAdvance = false
        widget.performKeyInput { pressKey(Key.DirectionRight) }
        compose.mainClock.advanceTimeBy(96)
        compose.waitUntil(5_000) { waiting.get() }
        widget.assertIsFocused().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        assertEquals("carousel-first", opened.get())

        compose.mainClock.advanceTimeBy(550)
        widget.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        assertEquals("carousel-next", opened.get())
        pending.complete(Unit)
    }

    @Test fun homePanelHoldsThePreviousTitleUntilTheNewArtworkOrFallbackIsReady() {
        val release = CompletableDeferred<Unit>()
        load = { url ->
            if (url.endsWith("second")) release.await()
            image(android.graphics.Color.BLUE)
        }
        val first = HomePanelSubject.Title(app.ember.tv.data.Meta(id = "first", background = "fixture://first"))
        val second = HomePanelSubject.Title(app.ember.tv.data.Meta(id = "second", background = "fixture://second"))
        val panel = HomePanelBackdrop().apply { subject = first }
        compose.setContent {
            EmberTheme(0) { HomePanelArt(panel, Modifier.size(400.dp, 210.dp)) }
        }
        compose.waitUntil(5_000) { compose.waitForIdle(); panel.shownSubject == first }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { panel.subject = second } }
        compose.mainClock.advanceTimeBy(96)
        compose.runOnIdle { assertEquals(first, panel.shownSubject) }
        compose.mainClock.advanceTimeBy(530)
        compose.runOnIdle { assertEquals(second, panel.shownSubject) }
        release.complete(Unit)
    }

    @Test fun failedServerBackdropFallsBackToPosterAndKeepsDayColoursVibrant() {
        val poster=image(android.graphics.Color.BLUE)
        val attempts=java.util.Collections.synchronizedList(mutableListOf<String>())
        load={url->attempts.add(url);if(url.endsWith("backdrop"))throw IOException("Missing backdrop") else poster}
        val tile=FocusTile(FocusTileKind.MEDIA,"server-movie","fixture://backdrop","fixture://poster")
        val state=FocusBackdropState().apply {focus(tile,FocusTileImage(image(android.graphics.Color.RED,100,150),"card"))}
        scene(state)
        awaitColor(android.graphics.Color.BLUE)
        assertEquals(listOf("fixture://backdrop","fixture://poster"),attempts.toList())
        var clear=Color.Unspecified
        try {
            // Publishing a drawable precedes AsyncImage's presentation of it. Wait for the
            // actual frame; persistent blank/washed-out artwork still fails the same check.
            compose.waitUntil(5000) {
                val pixels=compose.onNodeWithTag("scene").captureToImage().toPixelMap()
                clear=pixels[pixels.width*9/10,pixels.height/2]
                clear.blue>.95f && clear.red<.05f && clear.green<.05f
            }
        } catch (_:ComposeTimeoutException) {
            fail("Day mode must render the selected backdrop without washing it white: $clear")
        }
        assertTrue("Day mode must not wash the background white: $clear",clear.blue>.95f && clear.red<.05f && clear.green<.05f)
        val text=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithTag("caption").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) {it(text)}
        assertTrue("Captions must stay light over the vivid photo",text.single().layoutInput.style.color.red>.8f)
    }

    @Test fun stalledArtworkKeepsTheSelectedWideCardVisibleAndNavigationResponsive() {
        val started=AtomicBoolean(false)
        val pending=CompletableDeferred<Drawable>()
        load={started.set(true);pending.await()}
        val state=FocusBackdropState().apply {
            focus(FocusTile(FocusTileKind.MEDIA,"server-movie","fixture://pending"),
                FocusTileImage(image(android.graphics.Color.RED,160,90),"card"))
        }
        scene(state,navigation=true)
        compose.waitUntil(5000) {started.get() && shownColor()==android.graphics.Color.RED}
        compose.onRoot().performKeyInput {keyDown(Key.DirectionRight);keyUp(Key.DirectionRight)}
        compose.onNodeWithTag("live").assertIsFocused()
        assertFalse("Navigation must work before artwork completes",pending.isCompleted)
    }

    @Test fun aPosterIsNotStretchedAcrossTheScreenWhileTheWidePictureLoads() {
        // #56: a portrait tile picture does not stand in; the tinted background stays.
        val started=AtomicBoolean(false)
        val pending=CompletableDeferred<Drawable>()
        load={started.set(true);pending.await()}
        val state=FocusBackdropState().apply {
            focus(FocusTile(FocusTileKind.MEDIA,"poster-only","fixture://pending"),
                FocusTileImage(image(android.graphics.Color.RED,100,150),"card"))
        }
        scene(state)
        compose.waitUntil(5000) {started.get()}
        compose.runOnIdle {assertNull(published.get()?.drawable)}
        pending.complete(image(android.graphics.Color.BLUE))
        awaitColor(android.graphics.Color.BLUE)
    }

    @Test fun aLateImageCannotReplaceTheNewSelection() {
        val pending=CompletableDeferred<Drawable>()
        val started=AtomicBoolean(false)
        load={started.set(true);pending.await()}
        val state=FocusBackdropState().apply {
            focus(FocusTile(FocusTileKind.MEDIA,"old","fixture://pending"),FocusTileImage(image(android.graphics.Color.RED),"old"))
        }
        scene(state)
        compose.waitUntil(5000) {started.get()}
        compose.runOnIdle {state.focus(FocusTile(FocusTileKind.MEDIA,"new",null),FocusTileImage(image(android.graphics.Color.GREEN),"new"))}
        awaitColor(android.graphics.Color.GREEN)
        pending.complete(image(android.graphics.Color.BLUE))
        compose.runOnIdle {assertEquals(android.graphics.Color.GREEN,shownColor())}
    }

    @Test fun themeOnlyDoesNotFetchOrPublishSelectedArtwork() {
        val requested=AtomicBoolean(false)
        load={requested.set(true);image(android.graphics.Color.BLUE)}
        val state=FocusBackdropState().apply {focus(FocusTile(FocusTileKind.MEDIA,"movie","fixture://art"),null)}
        scene(state,FocusBackground.OFF)
        compose.runOnIdle {assertFalse(requested.get());assertNull(published.get()?.drawable)}
    }
}
