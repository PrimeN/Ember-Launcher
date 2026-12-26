package app.ember.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Place
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import app.ember.tv.R
import app.ember.tv.data.*
import app.ember.tv.discover.ExploreRef
import app.ember.tv.discover.ExploreRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Cast & crew (#92, redesigned in #416): a full person page. Their photo, roles and facts on the
 * left with the biography; on the right Overview (best known titles), Filmography (every title,
 * filtered and sorted), Awards (from Wikidata) and Photos. When several people share the name,
 * you pick one; Ember never guesses. Back closes it and cancels the requests.
 */
@Composable
internal fun PersonDialog(person:Person,current:Meta,close:()->Unit,
    filterTitles:suspend(List<Meta>)->List<Meta>,open:(Meta)->Unit) {
    val context=LocalContext.current
    val repo=remember {ExploreRepository(File(context.cacheDir,"person-credits"))}
    val firstTab=remember {FocusRequester()}
    val firstChoice=remember {FocusRequester()}
    val retryFocus=remember {FocusRequester()}
    var attempt by remember {mutableIntStateOf(0)}
    var loading by remember {mutableStateOf(true)}
    var choices by remember {mutableStateOf<List<ExploreRef>>(emptyList())}
    var selected by remember {mutableStateOf<ExploreRef?>(null)}
    var page by remember {mutableStateOf<ExploreRepository.PersonPage?>(null)}
    var credits by remember {mutableStateOf<List<ExploreRepository.PersonCredit>>(emptyList())}
    var message by remember {mutableStateOf<String?>(null)}
    var canRetry by remember {mutableStateOf(false)}

    LaunchedEffect(attempt,selected) {
        loading=true;message=null;canRetry=false;choices=emptyList();page=null;credits=emptyList()
        try {
            if(!repo.configured) {message="Add a TMDB API key in ${SettingsTab.KEYS.path} to see their page.";return@LaunchedEffect}
            // #620: never wait forever: a slow or stalled answer ends with a message and Try again.
            kotlinx.coroutines.withTimeout(25_000L) {
            val known=selected ?: person.tmdbId?.takeIf {it>0}?.let {ExploreRef(it,person.name,person.photo)}
            val candidates=if(known!=null)listOf(known) else repo.search(person.name,false)
            val identity=known ?: ExploreRepository.personIdentity(person,candidates)
            if(identity==null) {
                choices=candidates
                if(candidates.isEmpty())message="TMDB doesn't know anyone called ${person.name}."
            } else {
                var loaded=repo.personPage(identity.id)
                // #928: an id that came with the title but belongs to someone with another name is not
                // this person; they are found by name instead (with a choice when several share it).
                if(selected==null && known!=null && !ExploreRepository.sameName(loaded.name,person.name)) {
                    val found=repo.search(person.name,false)
                    val other=ExploreRepository.personIdentity(person.copy(tmdbId=null),found)
                    if(other==null) { choices=found; if(found.isEmpty())message="TMDB doesn't know anyone called ${person.name}."; return@withTimeout }
                    loaded=repo.personPage(other.id)
                }
                // Parental and hidden-title rules apply to their titles like everywhere else; this title itself is left out.
                val allowed=otherPersonTitles(current,filterTitles(loaded.titles.map {it.meta})).map {it.mediaKey()}.toSet()
                credits=loaded.credits.filter {it.meta.mediaKey() in allowed}
                page=loaded
                if(credits.isEmpty())message="No titles to show for them here."
            }
            }
        } catch(_:kotlinx.coroutines.TimeoutCancellationException) {message="TMDB is taking too long to answer.";canRetry=true}
        catch(e:CancellationException) {throw e}
        catch(_:Exception) {message="Could not load their page. Check the connection.";canRetry=true}
        finally {loading=false}
    }
    // canRetry is a key too: after a failure page and choices stay as they were while loading.
    LaunchedEffect(page,choices,canRetry) {
        withFrameNanos { }
        when {
            choices.isNotEmpty() -> runCatching {firstChoice.requestFocus()}
            page==null && canRetry -> runCatching {retryFocus.requestFocus()}
            else -> runCatching {firstTab.requestFocus()}
        }
    }

    val titles=remember(credits) {credits.distinctBy {it.meta.type to it.meta.tmdbId}}
    val photo=person.photo ?: page?.photo ?: selected?.image
    val backdrop=remember(titles) {titles.filter {it.meta.background!=null && it.votes>=50}.maxByOrNull {kotlin.math.ln(1.0+it.votes)*it.rating}?.meta?.background
        ?.replace("/w780/","/w1280/")}

    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        DialogMotion()
        CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides Fg) {
            Box(Modifier.fillMaxSize().background(Ink)) {
                // The backdrop: their best known title, fading into the page on the left and below.
                if(backdrop!=null)Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.66f).height(330.dp)) {
                    ArtworkImage(backdrop,null,Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Ink,Ink.copy(alpha=0.55f),Color.Transparent))))
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent,Ink.copy(alpha=0.6f),Ink))))
                }
                Column(Modifier.fillMaxSize().padding(horizontal=40.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(28.dp)) {
                        PersonSide(person,page,photo,titles,Modifier.width(300.dp).fillMaxHeight())
                        Column(Modifier.weight(1f).fillMaxHeight(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            when {
                                choices.isNotEmpty() -> PersonChoices(person,choices,firstChoice) {selected=it}
                                page!=null -> PersonTabs(page!!,titles,repo,firstTab,open)
                                loading -> PosterGridPlaceholder()
                            }
                            message?.let {Text(it,color=Mute,fontSize=14.sp)}
                            if(canRetry)Chip("Try again",modifier=Modifier.focusRequester(retryFocus)) {attempt++}
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- left side

@Composable
private fun PersonSide(person:Person,page:ExploreRepository.PersonPage?,photo:String?,titles:List<ExploreRepository.PersonCredit>,modifier:Modifier) {
    var bioOpen by remember {mutableStateOf(false)}
    val locale=androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    // Fits the screen without scrolling: the biography takes the room that is left, and Read more opens all of it.
    Column(modifier,verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(96.dp).clip(RoundedCornerShape(22.dp)).background(PanelHi),contentAlignment=Alignment.Center) {
                if(photo!=null)ArtworkImage(photo,person.name,Modifier.fillMaxSize())
                else Text(initials(person.name),fontSize=30.sp,fontWeight=FontWeight.SemiBold,color=Mute)
            }
            Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(page?.name?.takeIf {it.isNotBlank()} ?: person.name,fontSize=24.sp,lineHeight=28.sp,fontWeight=FontWeight.Bold,maxLines=3,overflow=TextOverflow.Ellipsis)
                val roles=page?.roles.orEmpty()
                if(roles.isNotEmpty())Text(roles.joinToString(" • "),color=Mute,fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                // #685: a crew job already in the roles above isn't repeated.
                person.role?.takeIf {it.isNotBlank() && !(person.isCrew && roles.any {r->r.equals(it.trim(),ignoreCase=true)})}?.let {Text(if(person.isCrew)it else "as $it",color=Mute,fontSize=13.sp,maxLines=2,overflow=TextOverflow.Ellipsis)}
            }
        }
        if(page!=null) {
            val facts=buildList {
                page.born?.let {born->
                    val age=Period.between(born,page.died ?: LocalDate.now()).years
                    add(Triple(Icons.Outlined.Cake,"Born",born.format(DateTimeFormatter.ofPattern("MMM d, yyyy",locale))+
                        if(page.died==null)" ($age years)" else ""))
                }
                page.died?.let {add(Triple(Icons.Outlined.Cake,"Died",it.format(DateTimeFormatter.ofPattern("MMM d, yyyy",locale))+
                    page.born?.let {b->" (aged ${Period.between(b,it).years})"}.orEmpty()))}
                page.place?.let {add(Triple(Icons.Outlined.Place,"Birthplace",it))}
                if(titles.isNotEmpty())add(Triple(Icons.Outlined.Movie,"Credits","${titles.size} titles"+(page.since?.let {" • since $it"} ?: "")))
            }
            if(facts.isNotEmpty())PersonCard {
                facts.forEach {(icon,label,value)->FactRow(icon,label,value)}
            }
            page.biography?.let {bio->
                PersonCard(Modifier.weight(1f,fill=false)) {
                    Text("Biography",fontSize=17.sp,fontWeight=FontWeight.SemiBold)
                    var cut by remember(bio) {mutableStateOf(false)}
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f,fill=false)) {
                        val line=with(androidx.compose.ui.platform.LocalDensity.current) {20.sp.toDp()}
                        val lines=(maxHeight/line).toInt().coerceAtLeast(2)
                        Text(bio,fontSize=14.sp,lineHeight=20.sp,maxLines=lines,overflow=TextOverflow.Ellipsis,onTextLayout={cut=it.hasVisualOverflow})
                    }
                    if(cut)Chip("Read more") {bioOpen=true}
                }
                if(bioOpen)BiographyDialog(page.name.ifBlank {person.name},bio) {bioOpen=false}
            }
        } else Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(18.dp)).background(Panel.copy(alpha=0.7f)))
    }
}

/** The whole biography; Up and Down scroll it. */
@Composable
private fun BiographyDialog(name:String,bio:String,close:()->Unit) {
    val scroll=rememberScrollState()
    val scope=rememberCoroutineScope()
    val focus=remember {FocusRequester()}
    TvDialog(close,width=760.dp,height=560.dp) {
        DialogHeading(name)
        Box(Modifier.weight(1f,fill=false).focusRequester(focus).focusable()
            .onPreviewKeyEvent {e->
                if(e.type!=androidx.compose.ui.input.key.KeyEventType.KeyDown)return@onPreviewKeyEvent false
                val step=when(e.key) {
                    androidx.compose.ui.input.key.Key.DirectionDown->240f
                    androidx.compose.ui.input.key.Key.DirectionUp->-240f
                    else->return@onPreviewKeyEvent false
                }
                scope.launch {scroll.animateScrollBy(step)}
                true
            }.verticalScroll(scroll)) {
            Text(bio,fontSize=16.sp,lineHeight=24.sp)
        }
    }
    LaunchedEffect(Unit) {withFrameNanos { };runCatching {focus.requestFocus()}}
}

@Composable
private fun PersonCard(modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel.copy(alpha=0.82f))
        .border(1.dp,Color(0x1FFFFFFF),RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
}

@Composable
private fun FactRow(icon:ImageVector,label:String,value:String) {
    Row(verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Icon(icon,null,tint=Mute,modifier=Modifier.size(18.dp))
        Text(label,color=Mute,fontSize=13.sp,modifier=Modifier.width(78.dp))
        Text(value,fontSize=13.sp,fontWeight=FontWeight.Medium,maxLines=2,overflow=TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------- tabs

private enum class PersonTab(val label:String) {OVERVIEW("Overview"),FILMOGRAPHY("Filmography"),AWARDS("Awards"),PHOTOS("Photos")}

// #644: short labels on one line, so the sort chip fits beside the filters.
private enum class CreditSort(val label:String) {NEWEST("Newest"),OLDEST("Oldest"),RATING("Rating"),POPULAR("Popular")}

@Composable
private fun PersonTabs(page:ExploreRepository.PersonPage,titles:List<ExploreRepository.PersonCredit>,repo:ExploreRepository,
    firstTab:FocusRequester,open:(Meta)->Unit) {
    val tabs=remember(page) {PersonTab.entries.filter {
        when(it) {PersonTab.AWARDS->page.wikidata!=null;PersonTab.PHOTOS->page.photos.size>1;else->true}
    }}
    // Keyed on the page: another person's page can have fewer tabs (no Awards or Photos).
    var tab by rememberSaveable(page) {mutableIntStateOf(0)}
    Box(Modifier.focusRequester(firstTab)) {Segments(tabs.map {it.label},tab) {tab=it}}
    when(tabs.getOrNull(tab)) {
        PersonTab.OVERVIEW,null -> PersonOverview(page,titles,open)
        PersonTab.FILMOGRAPHY -> PersonFilmography(titles,open)
        PersonTab.AWARDS -> PersonAwards(page,repo)
        PersonTab.PHOTOS -> PersonPhotos(page)
    }
}

@Composable
private fun PersonOverview(page:ExploreRepository.PersonPage,titles:List<ExploreRepository.PersonCredit>,open:(Meta)->Unit) {
    // #614: their best known work, among the titles this profile may see.
    val known=remember(titles,page) {
        val allowed=titles.mapTo(HashSet()) {it.meta.mediaKey()}
        app.ember.tv.discover.KnownFor.pick(page.credits.filter {it.meta.mediaKey() in allowed},page.knownFor)
    }
    val today=LocalDate.now()
    val upcoming=remember(titles) {titles.filter {it.date==null || it.date.isAfter(today)}.sortedBy {it.date ?: LocalDate.MAX}.take(12)}
    val recent=remember(titles) {titles.filter {it.date!=null && !it.date.isAfter(today)}.sortedByDescending {it.date}.take(12)}
    // #615: Latest, then Known for, then Coming up.
    BoxWithConstraints {
    val w=personPosterWidth(maxWidth,maxHeight,108.dp)
    androidx.compose.runtime.CompositionLocalProvider(LocalCreditWidth provides w) {
    LazyColumn(verticalArrangement=Arrangement.spacedBy(14.dp),contentPadding=PaddingValues(bottom=24.dp)) {
        if(recent.isNotEmpty())item {CreditShelf("Latest",recent,open)}
        if(known.isNotEmpty())item {CreditShelf("Known for",known,open)}
        if(upcoming.isNotEmpty())item {CreditShelf("Coming up",upcoming,open)}
        if(known.isEmpty() && upcoming.isEmpty() && recent.isEmpty())item {Text("No other movies or shows to show.",color=Mute,fontSize=14.sp)}
        item {Text(stringResource(R.string.tx_filmography_from_tmdb),fontSize=TvTokens.Type.Caption.sp,color=Mute)}
    }
    }
    }
}

@Composable
private fun CreditShelf(title:String,items:List<ExploreRepository.PersonCredit>,open:(Meta)->Unit) {
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(title,fontSize=18.sp,fontWeight=FontWeight.SemiBold)
        LazyRow(horizontalArrangement=Arrangement.spacedBy(14.dp),contentPadding=PaddingValues(vertical=6.dp,horizontal=2.dp)) {
            items(items,key={"${title}:${it.meta.mediaKey()}"}) {CreditCard(it,open)}
        }
    }
}

@Composable
private fun PersonFilmography(titles:List<ExploreRepository.PersonCredit>,open:(Meta)->Unit) {
    var kind by rememberSaveable {mutableIntStateOf(0)}
    var sort by rememberSaveable {mutableIntStateOf(0)}
    val shown=remember(titles,kind,sort) {
        val filtered=when(kind) {1->titles.filter {it.meta.type=="movie"};2->titles.filter {it.meta.type!="movie"};else->titles}
        when(CreditSort.entries[sort]) {
            CreditSort.NEWEST->filtered.sortedByDescending {it.date ?: LocalDate.MAX}
            CreditSort.OLDEST->filtered.sortedBy {it.date ?: LocalDate.MAX}
            CreditSort.RATING->filtered.sortedByDescending {if(it.votes>=20)it.rating else 0.0}
            CreditSort.POPULAR->filtered.sortedByDescending {it.popularity}
        }
    }
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Filmography",fontSize=20.sp,fontWeight=FontWeight.SemiBold)
        Text("${shown.size}",color=Mute,fontSize=14.sp)
        Spacer(Modifier.weight(1f))
        val movies=titles.count {it.meta.type=="movie"}
        Segments(listOf("All","Movies $movies","Shows ${titles.size-movies}"),kind) {kind=it}
        Chip(CreditSort.entries[sort].label, maxLines=1) {sort=(sort+1)%CreditSort.entries.size}
    }
    // #613: the same poster size as the shelves, about 5.1 across.
    BoxWithConstraints {
        val w=personPosterWidth(maxWidth,maxHeight,72.dp)
        androidx.compose.runtime.CompositionLocalProvider(LocalCreditWidth provides w) {
            LazyVerticalGrid(GridCells.Adaptive(w+14.dp),horizontalArrangement=Arrangement.spacedBy(14.dp),
                verticalArrangement=Arrangement.spacedBy(14.dp),contentPadding=PaddingValues(top=4.dp,bottom=24.dp,start=2.dp,end=2.dp)) {
                items(shown,key={"grid:${it.meta.mediaKey()}"}) {CreditCard(it,open)}
            }
        }
    }
}

private val CARD_W=128.dp
private val CARD_H=192.dp

/** #613: poster size on the person page: about 5.1 across and two rows on screen. */
private val LocalCreditWidth=androidx.compose.runtime.compositionLocalOf {CARD_W}

/** Width for posters so 5.1 fit across [width] and two rows (each with [extraPerRow] of text) fit in [height]. */
internal fun personPosterWidth(width:androidx.compose.ui.unit.Dp,height:androidx.compose.ui.unit.Dp,extraPerRow:androidx.compose.ui.unit.Dp):androidx.compose.ui.unit.Dp {
    val across=(width-4.dp-14.dp*5)/5.1f
    val down=((height-extraPerRow*2-14.dp)/2)/1.5f
    return minOf(across,down).coerceIn(84.dp,160.dp)
}

/** A poster with its rating, then the title, year, type and role. */
@Composable
private fun CreditCard(credit:ExploreRepository.PersonCredit,open:(Meta)->Unit) {
    val meta=credit.meta
    val w=LocalCreditWidth.current
    Column(Modifier.width(w),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Focusable(onClick={open(meta)},card=true) {
            Box(Modifier.width(w).height(w*1.5f).background(PanelHi),contentAlignment=Alignment.Center) {
                if(meta.poster!=null)ArtworkImage(meta.poster,meta.name,Modifier.fillMaxSize())
                else Text(meta.name,fontSize=13.sp,color=Mute,maxLines=4,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(8.dp))
                if(credit.votes>=20)Text("★ %.1f".format(Locale.US,credit.rating),fontSize=12.sp,fontWeight=FontWeight.SemiBold,color=Color.White,
                    modifier=Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(8.dp)).background(Scrims.Strong).padding(horizontal=6.dp,vertical=2.dp))
            }
        }
        Text(meta.name,fontSize=13.sp,fontWeight=FontWeight.Medium,maxLines=1,overflow=TextOverflow.Ellipsis)
        Text(listOfNotNull(credit.date?.year?.toString() ?: "TBA",if(meta.type=="movie")"Movie" else "Show").joinToString(" • "),
            color=Mute,fontSize=12.sp,maxLines=1)
        credit.role?.let {Text(if(credit.crew)it else "as $it",color=Mute,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)}
    }
}

@Composable
private fun PersonAwards(page:ExploreRepository.PersonPage,repo:ExploreRepository) {
    val wikidata=page.wikidata ?: return
    var awards by remember(wikidata) {mutableStateOf<List<ExploreRepository.PersonAward>?>(null)}
    var failed by remember(wikidata) {mutableStateOf(false)}
    LaunchedEffect(wikidata) {
        try {awards=repo.personAwards(wikidata)} catch(e:CancellationException) {throw e} catch(_:Exception) {failed=true}
    }
    val list=awards
    when {
        failed -> Text("Award records are unavailable right now.",color=Mute,fontSize=14.sp)
        list==null -> Text("Loading awards…",color=Mute,fontSize=14.sp)
        list.isEmpty() -> Text("No awards or nominations on record.",color=Mute,fontSize=14.sp)
        else -> {
            val wins=list.count {it.won}
            Text("$wins wins • ${list.size-wins} nominations",color=Mute,fontSize=14.sp)
            LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=24.dp)) {
                items(list) {award->
                    Focusable(onClick={},outline=false,radius=TvTokens.Shape.Control) {
                        Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            Text(if(award.won)"Won" else "Nominated",fontSize=12.sp,fontWeight=FontWeight.SemiBold,
                                color=if(award.won)Color(0xFF1A1300) else Fg,
                                modifier=Modifier.clip(RoundedCornerShape(8.dp)).background(if(award.won)Color(0xFFF2C14E) else PanelHi)
                                    .padding(horizontal=8.dp,vertical=3.dp).width(72.dp))
                            Column(Modifier.weight(1f)) {
                                Text(award.award,fontSize=15.sp,fontWeight=FontWeight.Medium,maxLines=2,overflow=TextOverflow.Ellipsis)
                                award.work?.let {Text(it,color=Mute,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)}
                            }
                            award.year?.let {Text("$it",color=Mute,fontSize=14.sp)}
                        }
                    }
                }
                item {Text("Awards from Wikidata",fontSize=TvTokens.Type.Caption.sp,color=Mute)}
            }
        }
    }
}

@Composable
private fun PersonPhotos(page:ExploreRepository.PersonPage) {
    LazyVerticalGrid(GridCells.Adaptive(CARD_W+14.dp),horizontalArrangement=Arrangement.spacedBy(14.dp),
        verticalArrangement=Arrangement.spacedBy(14.dp),contentPadding=PaddingValues(top=4.dp,bottom=24.dp,start=2.dp,end=2.dp)) {
        items(page.photos,key={it}) {url->
            Focusable(onClick={},card=true) {
                Box(Modifier.width(CARD_W).height(CARD_H).background(PanelHi)) {ArtworkImage(url,page.name,Modifier.fillMaxSize())}
            }
        }
    }
}

// ---------------------------------------------------------------- loading and choosing

@Composable
private fun PosterGridPlaceholder() {
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        repeat(4) {Box(Modifier.width(110.dp).height(36.dp).clip(RoundedCornerShape(50)).background(PanelHi))}
    }
    Row(horizontalArrangement=Arrangement.spacedBy(14.dp),modifier=Modifier.padding(top=8.dp)) {
        repeat(5) {
            Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Box(Modifier.width(CARD_W).height(CARD_H).clip(RoundedCornerShape(TvTokens.Shape.Card.dp)).background(PanelHi))
                Box(Modifier.width(CARD_W*0.7f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(PanelHi))
            }
        }
    }
}

@Composable
private fun PersonChoices(person:Person,choices:List<ExploreRef>,first:FocusRequester,pick:(ExploreRef)->Unit) {
    Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Which ${person.name}?",fontSize=20.sp,fontWeight=FontWeight.SemiBold)
        Text("Several people share this name",color=Mute,fontSize=TvTokens.Type.Caption.sp)
    }
    LazyRow(horizontalArrangement=Arrangement.spacedBy(14.dp),contentPadding=PaddingValues(vertical=6.dp)) {
        items(choices,key={"person:${it.id}"}) {choice->
            Column(Modifier.width(CARD_W),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Focusable(onClick={pick(choice)},modifier=if(choice==choices.first())Modifier.focusRequester(first) else Modifier,card=true) {
                    Box(Modifier.width(CARD_W).height(CARD_H).background(PanelHi),contentAlignment=Alignment.Center) {
                        if(choice.image!=null)ArtworkImage(choice.image,choice.name,Modifier.fillMaxSize())
                        else Text(initials(choice.name),fontSize=28.sp,color=Mute)
                    }
                }
                Text(choice.name,fontSize=13.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
            }
        }
    }
}

private fun initials(name:String)=name.split(' ').mapNotNull {it.firstOrNull()?.uppercaseChar()}.take(2).joinToString("")
