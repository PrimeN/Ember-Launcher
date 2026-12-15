package app.ember.tv.ui

/** Small external badges never need original-resolution decoding or unbounded layout width. */
internal object BadgeArtwork {
    const val MAX_WIDTH=512
    const val MAX_HEIGHT=128
    fun ratio(width:Float,height:Float):Float =
        if(!width.isFinite() || !height.isFinite() || width<=0 || height<=0)3f else (width/height).coerceIn(.25f,12f)
}

/** A byte-bounded cache drops references only: visible Compose images may still own a bitmap. */
internal class WeightedArtworkCache<K:Any,V:Any>(private val maxBytes:Int,private val weight:(V)->Int) {
    private val entries=LinkedHashMap<K,V>(16,.75f,true)
    var bytes:Int=0;private set
    @Synchronized fun get(key:K):V?=entries[key]
    @Synchronized fun put(key:K,value:V) {
        entries.remove(key)?.let {bytes-=weight(it).coerceAtLeast(0)}
        val size=weight(value).coerceAtLeast(0)
        if(size>maxBytes.coerceAtLeast(0))return
        entries[key]=value;bytes+=size
        while(bytes>maxBytes && entries.isNotEmpty()) {
            val first=entries.keys.first();bytes-=weight(entries.remove(first)!!).coerceAtLeast(0)
        }
    }
    @Synchronized fun clear(){entries.clear();bytes=0}
}

internal object ArtworkStorageBudget {
    private const val MIB=1024L*1024
    fun disk(available:Long)=if(available<=0)128*MIB else (available/20).coerceIn(16*MIB,512*MIB)
    // #765 (after NuvioTVLauncher): 12 MB held about 13 banners, so with a couple of dozen apps the row, the Apps page
    // and the menu pushed each other's pictures out and every visit drew them again. Now up to 24 MB, and banners at
    // the size tiles show them (480 px), which holds about 45.
    fun apps(heapMb:Int,lowRam:Boolean)=if(lowRam)6*1024*1024 else (heapMb.toLong()*1024*1024/16).coerceIn(6*MIB,24*MIB).toInt()
    fun banner(width: Int, height: Int): Pair<Int, Int> = appRaster(width, height, 480, scalable = false, square = false)

    fun appRasterLimit(pixels: Int, circle: Boolean, constrained: Boolean): Int = when {
        circle && (constrained || pixels <= 192) -> 192
        circle && pixels <= 320 -> 320
        circle -> 480
        constrained || pixels <= 480 -> 480
        // #791: no larger than 640 px, so the cache still holds about 35 banners even on big tiles.
        else -> 640
    }

    fun appRaster(width: Int, height: Int, limit: Int, scalable: Boolean, square: Boolean): Pair<Int, Int> {
        val w=width.takeIf {it>0} ?: 320;val h=height.takeIf {it>0} ?: 180
        if (square) {
            val side = if (scalable) limit else minOf(limit, w, h)
            return side to side
        }
        val scale = (limit.toDouble() / maxOf(w, h)).let { if (scalable) it else it.coerceAtMost(1.0) }
        return (w * scale).toInt().coerceAtLeast(1) to (h * scale).toInt().coerceAtLeast(1)
    }
}
