package app.ember.tv.ui

import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/**
 * #851: how much a card grows when focused. Its picture is decoded at that size, so the focus zoom
 * shows real pixels instead of stretching a picture decoded at the resting size.
 */
internal val LocalArtworkZoom=compositionLocalOf {1f}

/** The laid-out size times [zoom], once layout has measured it (as Coil does for its own size). */
private class ZoomedSizeResolver(private val zoom:Float):coil.size.SizeResolver {
    private val measured=kotlinx.coroutines.flow.MutableStateFlow<androidx.compose.ui.unit.IntSize?>(null)
    fun measured(size:androidx.compose.ui.unit.IntSize) { if(size.width>0 && size.height>0)measured.value=size }
    override suspend fun size():coil.size.Size {
        val size=measured.filterNotNull().first()
        return coil.size.Size(kotlin.math.round(size.width*zoom).toInt(),kotlin.math.round(size.height*zoom).toInt())
    }
}

internal enum class ArtworkPhase { LOADING, READY, MISSING }
internal fun artworkPhase(hasModel:Boolean,loaded:Boolean,failed:Boolean)=when {
    !hasModel || failed->ArtworkPhase.MISSING
    loaded->ArtworkPhase.READY
    else->ArtworkPhase.LOADING
}

/** Fixed geometry, quiet tonal fallback and no repeating shimmer or extra image download. */
@Composable internal fun ArtworkPlaceholder(title:String?,modifier:Modifier=Modifier) {
    val high=PanelHi; val low=Panel
    val fill=remember(high,low) {Brush.linearGradient(listOf(high,low))}
    Box(modifier.background(fill)
        .then(if(title.isNullOrBlank())Modifier else Modifier.semantics {contentDescription=title}),contentAlignment=Alignment.Center) {
        Icon(Icons.Outlined.Image,null,tint=Mute.copy(alpha=.7f),modifier=Modifier.padding(TvTokens.Space.S.dp).size(24.dp))
    }
}

@Composable internal fun ArtworkImage(model:Any?,description:String?,modifier:Modifier=Modifier,
    contentScale:ContentScale=ContentScale.Crop,fade:Boolean=true,iconCache:Boolean=false,onError:()->Unit={},onSuccess:(Drawable)->Unit={},
    alignment:androidx.compose.ui.Alignment=androidx.compose.ui.Alignment.Center) {
    var loaded by remember(model){mutableStateOf(false)}
    var failed by remember(model){mutableStateOf(false)}
    val phase=artworkPhase(model!=null,loaded,failed)
    val base=tileImageRequest(model,fade,iconCache)
    val context=androidx.compose.ui.platform.LocalContext.current
    val zoom=LocalArtworkZoom.current
    val zoomed=remember(zoom) {if(zoom>1.01f)ZoomedSizeResolver(zoom) else null}
    val request=remember(base,zoomed,context) {
        if(zoomed==null || base==null || base is coil.request.ImageRequest && base.defined.sizeResolver!=null)base
        else (if(base is coil.request.ImageRequest)base.newBuilder() else coil.request.ImageRequest.Builder(context).data(base)).size(zoomed).build()
    }
    val cached=request is coil.request.ImageRequest && IconArtworkCache.cached(request)
    val cacheReady=!cached || IconArtworkCache.epoch!="loading"
    val loader=if(cached && cacheReady)IconArtworkCache.loader(context)
        else coil.Coil.imageLoader(context)
    Box(modifier.then(if(description.isNullOrBlank())Modifier else Modifier.semantics {contentDescription=description})) {
        if(phase!=ArtworkPhase.READY)ArtworkPlaceholder(null,Modifier.matchParentSize())
        if(model!=null && cacheReady)key(request) {
            AsyncImage(request,null,imageLoader=loader,
                modifier=Modifier.matchParentSize().then(if(zoomed!=null)Modifier.onSizeChanged(zoomed::measured) else Modifier),
                contentScale=contentScale,alignment=alignment,
                onSuccess={loaded=true;failed=false;onSuccess(it.result.drawable)},
                onError={failed=true;onError()})
        }
    }
}
