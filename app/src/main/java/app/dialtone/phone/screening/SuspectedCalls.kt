package app.dialtone.phone.screening

import android.content.Context
import app.dialtone.phone.util.numberKey
import kotlin.math.abs

/**
 * Remembers which calls were labelled "Suspected spam", for the incoming call screen and the
 * call log. Android's call log has no place for this, so Dialtone keeps a short list of its own
 * and matches it to calls by number and time. The time matters: spammers fake other people's
 * numbers, so one bad call shouldn't label the number's real owner when they ring.
 */
object SuspectedCalls {
    private const val PREFS = "suspected_calls"
    private const val KEY_CALLS = "calls"

    /** The call log loads its newest 300 calls, so more than that would never be shown. */
    private const val MAX = 300

    private var cached: List<SuspectedCall>? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    private fun load(context: Context): List<SuspectedCall> =
        cached ?: decodeSuspected(prefs(context).getString(KEY_CALLS, null).orEmpty()).also { cached = it }

    @Synchronized
    fun record(context: Context, number: String, reason: SpamReason) {
        val key = numberKey(number)
        if (key.isEmpty()) return
        val calls = (listOf(SuspectedCall(System.currentTimeMillis(), key, reason)) + load(context)).take(MAX)
        cached = calls
        prefs(context).edit().putString(KEY_CALLS, encodeSuspected(calls)).apply()
    }

    /** Why the incoming call from [number] that began around [time] was suspected, or null if it wasn't. */
    fun reasonFor(context: Context, number: String, time: Long): SpamReason? =
        findSuspected(load(context), number, time)
}

internal data class SuspectedCall(val time: Long, val key: String, val reason: SpamReason)

/** Android notes a call's start just before screening it, so the two times differ by seconds. */
private const val SAME_CALL_MILLIS = 60_000L

internal fun findSuspected(calls: List<SuspectedCall>, number: String, time: Long): SpamReason? {
    val key = numberKey(number)
    if (key.isEmpty()) return null
    return calls.firstOrNull { it.key == key && abs(it.time - time) <= SAME_CALL_MILLIS }?.reason
}

/** One call per line: time, number, reason. */
internal fun encodeSuspected(calls: List<SuspectedCall>): String =
    calls.joinToString("\n") { "${it.time}|${it.key}|${it.reason.id}" }

/** Skips lines it can't read rather than losing the whole list. */
internal fun decodeSuspected(text: String): List<SuspectedCall> = text.lines().mapNotNull { line ->
    val parts = line.split("|")
    val time = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
    val key = parts.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
    val reason = SpamReason.entries.firstOrNull { it.id == parts.getOrNull(2) } ?: return@mapNotNull null
    SuspectedCall(time, key, reason)
}
