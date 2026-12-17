package app.ember.tv.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.tv.material3.Text
import app.ember.tv.data.Meta
import app.ember.tv.data.PosterConfig
import app.ember.tv.data.Posters
import app.ember.tv.data.mediaKey
import coil.compose.AsyncImage
import coil.request.ImageRequest

/** Text reserves the same space and remains the fallback and accessible title. */
@Composable
internal fun HeroTitle(meta: Meta, modifier: Modifier = Modifier, expanded: Boolean = false,
    details: Boolean = false, largeText: Boolean = false,
    /** The Cinematic carousel (#174) centres the logo or name; everywhere else it sits at the start. */
    centered: Boolean = false,
    /** #669: a larger logo (its height); the media page's glass view uses it. */
    logoHeight: androidx.compose.ui.unit.Dp? = null,
    top: Boolean = false) {
    // #694: top-aligned beside the ratings on the Ember page.
    val place = if (centered) Alignment.Center else if (top) Alignment.TopStart else Alignment.CenterStart
    // #681: a saved logo address can stop working (Continue watching keeps the one from when you played it);
    // try it, then TMDB/fanart's, then the public logo service, before showing the name.
    var storedFailed by remember(meta.mediaKey(), meta.logo) { mutableStateOf(false) }
    val decoration = rememberHeroDecoration(meta, force = storedFailed)
    val server = app.ember.tv.mediaserver.ServerRef.of(meta) != null
    val logos = remember(meta.logo, decoration.logo, meta.imdb, server) {
        listOfNotNull(meta.logo?.takeIf { it.isNotBlank() }, decoration.logo?.takeIf { it.isNotBlank() },
            if (server) null else Posters.logoUrl(meta.copy(logo = null), PosterConfig())).distinct()
    }
    // #684: a logo that has loaded stays (a later lookup doesn't swap it), and an address that failed isn't tried again.
    val title = meta.mediaKey()
    val broken = remember(title) { androidx.compose.runtime.mutableStateListOf<String>() }
    var shown by remember(title) { mutableStateOf<String?>(null) }
    val logo = shown?.takeIf { it in logos } ?: logos.firstOrNull { it !in broken }
    var loaded by remember(logo) { mutableStateOf(false) }
    val failed = logo == null && logos.isNotEmpty()
    val context = LocalContext.current
    val request = remember(context,logo) { logo?.let { ImageRequest.Builder(context).data(it).size(720,220).allowRgb565(false).build() } }
    val font = if(details) { if(largeText)TvTokens.Type.DetailsLarge else TvTokens.Type.Details } else if(expanded)TvTokens.Type.HeroExpanded else TvTokens.Type.Hero
    val line = if(details)42 else if(expanded)44 else 34
    // #680: a bigger logo box only while there is a logo to show; a name takes its own height.
    val height = if (logoHeight != null && (request == null || failed)) 0.dp else logoHeight ?: if(isEmberX && details)60.dp else if(details || expanded)78.dp else 64.dp
    Box(modifier.fillMaxWidth().heightIn(min=height).semantics { contentDescription=meta.name }, contentAlignment=place) {
        // #855: as on Google TV, a long name steps down in size (to four fifths) before it is cut off with "…".
        androidx.compose.foundation.text.BasicText(meta.name,
            style=TextStyle(fontFamily = EmberFont, color=Fg, lineHeight=(line.toFloat()/font).em, fontWeight=if(details)FontWeight.Bold else FontWeight.SemiBold,
                textAlign=if(centered)androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Unspecified,
                shadow=Shadow(if(Ui.isDay && !LocalNight.current)Color.White.copy(alpha=.6f) else Color.Black.copy(alpha=.8f),Offset(0f,1f),4f)),
            maxLines=if(details && largeText)3 else 2, overflow=TextOverflow.Ellipsis,
            autoSize=androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize=(font*.8f).sp, maxFontSize=font.sp, stepSize=2.sp),
            modifier=Modifier.alpha(if(loaded && !failed)0f else 1f).clearAndSetSemantics { })
        if(request!=null && !failed)Box(Modifier.matchParentSize(),contentAlignment=place) {
            AsyncImage(request,null,contentScale=ContentScale.Fit,alignment=place,
                modifier=Modifier.widthIn(max=if(logoHeight!=null)logoHeight*4.5f else if(expanded)400.dp else 360.dp).fillMaxSize().alpha(if(loaded)1f else 0f),
                onSuccess={loaded=true;shown=logo},onError={loaded=false;if(logo==meta.logo)storedFailed=true;if(logo!=null && logo !in broken)broken+=logo})
        }
    }
}

/** A portrait fallback should fit on the right instead of being magnified into a landscape. */
internal fun fitHeroPortrait(width: Int, height: Int): Boolean = width > 0 && height > 0 && width.toDouble()/height < 1.45
