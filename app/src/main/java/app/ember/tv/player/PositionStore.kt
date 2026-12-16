package app.ember.tv.player

import androidx.core.content.edit

import android.content.Context

/** Remembers where you stopped in the built-in player, per title or episode. */
class PositionStore(context: Context,scope:String=app.ember.tv.data.LocalActivity.SHARED) {
    private val prefix=app.ember.tv.data.LocalActivity.prefix(scope)
    private val sp = context.getSharedPreferences("positions", Context.MODE_PRIVATE)

    /** Position and duration in milliseconds, or null when nothing is saved. */
    fun get(key: String): Pair<Long, Long>? {
        val v = sp.getString(prefix+key, null) ?: return null
        val parts = v.split(',')
        val pos = parts.getOrNull(0)?.toLongOrNull() ?: return null
        val dur = parts.getOrNull(1)?.toLongOrNull() ?: return null
        return pos to dur
    }

    /** Also stamps when it was saved, so old positions can be let go of ([prune]). */
    fun put(key: String, positionMs: Long, durationMs: Long) =
        sp.edit { putString(prefix+key, "$positionMs,$durationMs,${System.currentTimeMillis()}") }

    fun clear(key: String) = sp.edit { remove(prefix+key) }

    companion object {
        /** Options for how long a resume position is kept, in days (0: until the title is finished). */
        val KEEP_OPTIONS = listOf("7" to "A week", "30" to "30 days", "90" to "3 months", "365" to "A year", "0" to "Until finished")

        /**
         * Removes positions (every profile's) not saved for [days] days. Positions from before saving
         * kept a date are dated now, so they get the full time. Call off the main thread.
         */
        fun prune(context: Context, days: Int, now: Long = System.currentTimeMillis()) {
            val sp = context.getSharedPreferences("positions", Context.MODE_PRIVATE)
            val limit = days * 86_400_000L
            sp.edit {
                for ((key, value) in sp.all) {
                    val parts = (value as? String)?.split(',') ?: continue
                    val saved = parts.getOrNull(2)?.toLongOrNull()
                    when {
                        saved == null -> if (parts.size == 2) putString(key, "${parts[0]},${parts[1]},$now")
                        days > 0 && now - saved > limit -> remove(key)
                    }
                }
            }
        }
    }
}
