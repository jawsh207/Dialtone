package app.dialtone.phone.screening

import android.content.Context
import app.dialtone.phone.util.numberKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Numbers the user marked "Not spam": they always ring and are never labelled, without having
 * to be saved as contacts. Matched by [numberKey], like the [SendToVoicemail] list. Marking a
 * number also hides the label on its past calls.
 */
object NotSpam {
    private const val PREFS = "not_spam"
    private const val KEY_NUMBERS = "numbers"

    private val state = MutableStateFlow<List<String>?>(null)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(context: Context): List<String> =
        state.value ?: (prefs(context).getStringSet(KEY_NUMBERS, emptySet()) ?: emptySet())
            .sortedBy { numberKey(it) }
            .also { state.value = it }

    /** The list, kept current as numbers are added and removed. */
    fun numbers(context: Context): StateFlow<List<String>?> {
        load(context)
        return state.asStateFlow()
    }

    fun contains(context: Context, number: String): Boolean {
        val key = numberKey(number)
        return key.isNotEmpty() && load(context).any { numberKey(it) == key }
    }

    fun add(context: Context, number: String) {
        if (numberKey(number).isEmpty() || contains(context, number)) return
        save(context, load(context) + number)
    }

    fun remove(context: Context, number: String) {
        val key = numberKey(number)
        save(context, load(context).filterNot { numberKey(it) == key })
    }

    private fun save(context: Context, numbers: List<String>) {
        val sorted = numbers.sortedBy { numberKey(it) }
        prefs(context).edit().putStringSet(KEY_NUMBERS, sorted.toSet()).apply()
        state.value = sorted
    }
}
