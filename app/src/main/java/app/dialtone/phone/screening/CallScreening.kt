package app.dialtone.phone.screening

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Saves the user's call screening choices ([ScreeningSettings]) and hands them to the settings
 * screen and to [DialtoneScreeningService]. Anything never set keeps its default.
 */
object CallScreening {
    private const val PREFS = "call_screening"

    private val state = MutableStateFlow<ScreeningSettings?>(null)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun current(context: Context): ScreeningSettings = state.value ?: load(context).also { state.value = it }

    fun settings(context: Context): StateFlow<ScreeningSettings?> {
        current(context)
        return state.asStateFlow()
    }

    private fun load(context: Context): ScreeningSettings {
        val p = prefs(context)
        val defaults = ScreeningSettings()
        fun action(key: String, default: ScreeningAction): ScreeningAction {
            val saved = p.getString(key, null)
            return ScreeningAction.entries.firstOrNull { it.name == saved } ?: default
        }
        return ScreeningSettings(
            detectSpam = p.getBoolean("detect_spam", defaults.detectSpam),
            flagLookalikes = p.getBoolean("flag_lookalikes", defaults.flagLookalikes),
            spamAction = action("spam_action", defaults.spamAction),
            unknownAction = action("unknown_action", defaults.unknownAction),
            hiddenAction = action("hidden_action", defaults.hiddenAction),
        )
    }

    fun change(context: Context, edit: (ScreeningSettings) -> ScreeningSettings) {
        current(context)
        state.update { edit(it ?: ScreeningSettings()) }
        val s = current(context)
        prefs(context).edit()
            .putBoolean("detect_spam", s.detectSpam)
            .putBoolean("flag_lookalikes", s.flagLookalikes)
            .putString("spam_action", s.spamAction.name)
            .putString("unknown_action", s.unknownAction.name)
            .putString("hidden_action", s.hiddenAction.name)
            .apply()
    }
}
