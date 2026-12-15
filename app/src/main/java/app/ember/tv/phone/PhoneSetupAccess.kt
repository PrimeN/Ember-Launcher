package app.ember.tv.phone

import java.security.SecureRandom

/** A revocable, fixed-duration lease. Traffic never extends the deadline. */
class PhoneSetupAccess internal constructor(
    durationMillis: Long = DURATION_MILLIS,
    private val nowMillis: () -> Long = { android.os.SystemClock.elapsedRealtime() },
) {
    private val started = nowMillis()
    private val duration = durationMillis.coerceAtLeast(1)
    @Volatile private var revoked = false
    internal val code = SecureRandom().let { random ->
        CharArray(5) { ALPHABET[random.nextInt(ALPHABET.length)] }.concatToString()
    }
    private class Budget(var failures: Int, val window: Long)
    /** Wrong links per source address, so one device guessing cannot lock out the phone with the right link. */
    private val budgets = LinkedHashMap<String, Budget>()

    val remainingMillis: Long get() = if (revoked) 0 else (duration - (nowMillis() - started).coerceAtLeast(0)).coerceAtLeast(0)
    val active: Boolean get() = remainingMillis > 0
    /**
     * Bound guesses per [source] (the client's address); a shorter, typeable link must not allow
     * unlimited guesses. Past [MAX_SOURCES] addresses, the rest share one budget, so many addresses
     * do not multiply the guesses either.
     */
    @Synchronized internal fun accepts(value: String?, source: String? = null): Boolean {
        if (!active) return false
        val budget = budget(source)
        if (budget.failures >= MAX_FAILURES) return false
        if (value == code) return true
        // Only a supplied key is a guess. Browsers fetch /favicon.ico and similar without one on
        // every page; counting those would lock out the phone that holds the right link.
        if (!value.isNullOrEmpty()) budget.failures++
        return false
    }
    internal val throttled: Boolean get() = throttled(null)
    @Synchronized internal fun throttled(source: String?): Boolean = budget(source).failures >= MAX_FAILURES

    private fun budget(source: String?): Budget {
        val now = nowMillis()
        budgets.values.removeAll { now - it.window >= FAILURE_WINDOW_MILLIS }
        val key = source.orEmpty().let { if (it in budgets || budgets.size < MAX_SOURCES) it else OTHERS }
        return budgets.getOrPut(key) { Budget(0, now) }
    }
    internal fun revoke() { revoked = true }
    fun requireActive() { check(active) { "Phone setup is off or its session has expired." } }

    companion object {
        /** #235: half an hour, so a longer edit (badges, collections) fits in one session. */
        const val DURATION_MILLIS = 30 * 60 * 1000L
        internal const val MAX_FAILURES = 10
        internal const val FAILURE_WINDOW_MILLIS = 30_000L
        internal const val MAX_SOURCES = 32
        private const val OTHERS = "\u0000others"
        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    }
}
