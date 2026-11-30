package app.dialtone.phone.widget

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.setWidgetPreviews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * What the launcher's widget picker shows for Dialtone's widgets: each widget drawn with made-up
 * people and messages, so you can see what you'd get before placing it.
 *
 * These "generated previews" exist on Android 15 and later. Android has no callback asking for
 * them, so Dialtone sends them itself, once per installed version, from app start. Android
 * limits how often an app may do that (about twice an hour); if it says no, the next start tries
 * again. On older Android the picker shows the app icon instead.
 *
 * The sample names are invented on purpose: real contacts would end up in the picker, which
 * other people see over your shoulder.
 */
object WidgetPreviews {
    private const val TAG = "DialtoneWidgets"
    private const val PREFS = "widget_previews"
    private const val KEY_VERSION = "published_version"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun favorites() = listOf("Alex Rivera", "Sam Patel", "Jordan Lee", "Riley Chen", "Casey Brooks", "Morgan Diaz")
        .mapIndexed { i, name -> FavoritesWidget.Favorite(i.toLong(), name, "", null) }

    fun voicemails() = listOf(
        VoicemailWidget.Message(1, "Alex Rivera", null, "10:42 AM • 0:34", "Hey, it's Alex. Are we still on for tonight?", unread = true),
        VoicemailWidget.Message(2, "(555) 014-2290", null, "9:15 AM • 0:58", "Hi, this is the pharmacy calling about your prescription.", unread = true),
        VoicemailWidget.Message(3, "Sam Patel", null, "Yesterday • 0:21", "Call me back when you get a chance.", unread = false),
        VoicemailWidget.Message(4, "Jordan Lee", null, "Mon • 1:05", null, unread = false),
    )

    fun speedDial() = SpeedDialWidget.Shown("Alex Rivera", "", null)

    /** Sends the previews if this version hasn't yet. Cheap to call on every app start. */
    fun publishAsync(context: Context) {
        if (Build.VERSION.SDK_INT < 35) return
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val version = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode }.getOrDefault(0L)
        if (prefs.getLong(KEY_VERSION, -1) == version) return
        scope.launch {
            if (Build.VERSION.SDK_INT < 35) return@launch // (checked above too; keeps lint sure)
            val ok = runCatching {
                val manager = GlanceAppWidgetManager(app)
                listOf(
                    manager.setWidgetPreviews<FavoritesWidgetReceiver>(),
                    manager.setWidgetPreviews<VoicemailWidgetReceiver>(),
                    manager.setWidgetPreviews<SpeedDialWidgetReceiver>(),
                ).all { it == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS }
            }.onFailure { Log.w(TAG, "couldn't publish widget previews", it) }.getOrDefault(false)
            if (ok) prefs.edit().putLong(KEY_VERSION, version).apply()
        }
    }
}
