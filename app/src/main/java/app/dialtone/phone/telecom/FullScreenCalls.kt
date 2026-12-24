package app.dialtone.phone.telecom

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * Whether Android lets Dialtone's incoming calls fill the screen while the phone is locked, and
 * the way to the Android page where that is switched on.
 *
 * It's a special permission: declaring it in the manifest isn't always enough, because the app
 * store or phone maker may leave it off. An app can't switch it on itself, or ask with the usual
 * permission pop-up; it can only check and open the page. Without it a call on a locked phone
 * is just a notification, with nothing to say why. So Dialtone offers once, after setup
 * (`FullScreenCallsDialog`), and Settings keeps a row for as long as it's off.
 */
object FullScreenCalls {

    private const val PREFS = "full_screen_calls"
    private const val KEY_OFFERED = "offered"

    /** Read fresh every time: it can be changed in Android's settings at any moment. */
    fun allowed(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() ?: true

    /** True until the one-time offer has been answered, if it's needed at all. */
    fun shouldOffer(context: Context): Boolean =
        !allowed(context) && !prefs(context).getBoolean(KEY_OFFERED, false)

    /** Saved once answered rather than when shown, so rotating the phone doesn't lose the offer. */
    fun markOffered(context: Context) = prefs(context).edit().putBoolean(KEY_OFFERED, true).apply()

    /** Opens Dialtone's own switch, or its app info page on phones that lack the special page. */
    fun openSettings(context: Context) {
        val app = Uri.fromParts("package", context.packageName, null)
        listOf(
            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        ).any { action ->
            runCatching {
                context.startActivity(Intent(action, app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
