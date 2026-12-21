package app.dialtone.phone.screening

import android.content.Context

/**
 * Remembers when an emergency number was last called. Emergency services often ring back from
 * an ordinary or hidden number that screening would silence, so for two days (the time Android
 * itself pauses its block list for) no call is screened. Only the "Send to voicemail" list,
 * where the user named the number, still applies.
 *
 * Dialtone keeps the time itself because many carriers leave emergency calls out of the call log.
 */
object EmergencyCalls {
    private const val PREFS = "emergency_calls"
    private const val KEY_LAST = "last"
    private const val PAUSE_MILLIS = 48 * 60 * 60 * 1000L

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Called for each outgoing call; does nothing unless [number] is an emergency number. */
    fun noteOutgoing(context: Context, number: String) {
        if (number.isBlank() || !KnownCallers.isEmergency(context, number)) return
        prefs(context).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
    }

    fun recent(context: Context): Boolean {
        val last = prefs(context).getLong(KEY_LAST, 0L)
        return last > 0 && System.currentTimeMillis() - last < PAUSE_MILLIS
    }
}
