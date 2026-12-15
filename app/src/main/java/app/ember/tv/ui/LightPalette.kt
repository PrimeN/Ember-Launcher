package app.ember.tv.ui

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import app.ember.tv.data.TilePalette
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

internal val LocalLightTint=staticCompositionLocalOf {Color(0xFFBFD4FF)}
/** #761: colours are a few bytes each, so plenty are kept: going back along a row never works one out again. */
private const val KEEP=400
private val lightPalettes=object:LinkedHashMap<String,Color>(64,.75f,true) {
    override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Color>?)=size>KEEP
}
private val working=mutableSetOf<String>()
private val prefetchScope=kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob()+Dispatchers.Default)

internal fun cachedLightPalette(key:String?):Color?=key?.let { synchronized(lightPalettes){lightPalettes[it]} }

/** Works out [key]'s colour from a tiny copy of the picture and keeps it; null when the picture can't be read. */
private suspend fun computeLightPalette(context:android.content.Context,key:String):Color? {
    cachedLightPalette(key)?.let { return it }
    val source=if(key.startsWith("http"))cardArt(key,true,uhd=false) else key
    val image=(context.imageLoader.execute(ImageRequest.Builder(context).data(source).size(32,32)
        .allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()) as? SuccessResult)?.drawable ?: return null
    val result=withContext(Dispatchers.Default) {runCatching {
        val bitmap=image.toBitmap(32,32,android.graphics.Bitmap.Config.ARGB_8888)
        val pixels=IntArray(1024);bitmap.getPixels(pixels,0,32,0,0,32,32)
        TilePalette.color(pixels)?.let(::Color)
    }.getOrNull()}
    if(result!=null)synchronized(lightPalettes){lightPalettes[key]=result}
    return result
}

/**
 * #761: a card that has settled on screen works out its colour ahead, so the glow and background colour are
 * ready the moment focus lands on it, rather than after a picture is decoded.
 */
@Composable internal fun PrefetchLightPalette(key:String?,enabled:Boolean) {
    val context=LocalContext.current.applicationContext
    LaunchedEffect(key,enabled) {
        if(!enabled || key==null || cachedLightPalette(key)!=null || RuntimeBudgets.pressured)return@LaunchedEffect
        kotlinx.coroutines.delay(600) // only cards that stay on screen, not ones scrolled past
        if(!synchronized(working){working.add(key)})return@LaunchedEffect
        prefetchScope.launch { try { computeLightPalette(context,key) } finally { synchronized(working){working.remove(key)} } }
    }
}
/**
 * The wallpaper tint for a picture. It samples its own tiny software copy (usually from the disk
 * cache of the card-size picture) so the full-screen hero can stay a hardware bitmap.
 */
@Composable internal fun rememberLightPalette(key:String?,enabled:Boolean,base:Color):Color {
    val context=LocalContext.current
    var color by remember(key,base) {mutableStateOf(synchronized(lightPalettes){lightPalettes[key]} ?: base)}
    LaunchedEffect(key,enabled) {
        if(!enabled || key==null)return@LaunchedEffect
        cachedLightPalette(key)?.let {color=it;return@LaunchedEffect}
        val result=computeLightPalette(context,key)
        ensureActive()
        if(result!=null)color=result
    }
    return if(enabled)color else base
}
