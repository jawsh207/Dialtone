package app.dialtone.phone.widget

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.dialtone.phone.R
import app.dialtone.phone.data.ContactsRepository
import app.dialtone.phone.data.VoicemailRepository
import app.dialtone.phone.util.formatDuration
import app.dialtone.phone.util.formatNumber
import app.dialtone.phone.util.formatShortDate
import app.dialtone.phone.util.hasPermission
import app.dialtone.phone.util.numberKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Voicemail widget: your voicemail inbox, the same messages as the Voicemail tab, newest first.
 * Each row shows the caller, when they called, how long the message is and the start of its
 * transcript; new ones are bold with a dot. Tapping a message opens it in the Voicemail tab;
 * tapping the header opens the tab.
 *
 * It reads the same voicemail store as the tab (so duplicates from a carrier app are merged the
 * same way) and shows whatever transcript the tab would. Shrunk to one row high, it shows just
 * the count and the newest caller.
 *
 * The widget picker shows a preview with made-up messages ([providePreview]).
 */
class VoicemailWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, LARGE))
    override val previewSizeMode = SizeMode.Responsive(setOf(SMALL, LARGE))

    class Message(
        val id: Long,
        val caller: String,
        val photo: Bitmap?,
        val detail: String,
        val transcript: String?,
        val unread: Boolean,
    )

    class State(val messages: List<Message>) {
        val unread get() = messages.count { it.unread }
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme {
                val tick by Widgets.tick.collectAsState()
                val state by produceState<State?>(null, tick) { value = load(context) }
                Body(state, preview = false)
            }
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideContent {
            GlanceTheme { Body(State(WidgetPreviews.voicemails()), preview = true) }
        }
    }

    /** [preview]: drawn for the widget picker, so nothing is tappable. */
    @Composable
    private fun Body(state: State?, preview: Boolean) {
        val context = LocalContext.current
        val roomy = LocalSize.current.height >= LARGE.height
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(24.dp)
                .background(GlanceTheme.colors.widgetBackground)
                .padding(horizontal = 12.dp, vertical = WidgetPadding),
            verticalAlignment = if (roomy) Alignment.Top else Alignment.CenterVertically,
        ) {
            val s = state ?: return@Column
            val openTab = if (preview) GlanceModifier else GlanceModifier.clickable(actionStartActivity(WidgetUi.openVoicemail(context)))
            Header(s.unread, openTab)
            when {
                s.messages.isEmpty() -> {
                    Spacer(GlanceModifier.height(8.dp))
                    Text(
                        "No voicemail",
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
                        modifier = GlanceModifier.padding(horizontal = 4.dp).then(openTab),
                    )
                }
                !roomy -> {
                    val newest = s.messages.first()
                    Text(
                        "${newest.caller} · ${newest.detail}",
                        maxLines = 1,
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
                        modifier = GlanceModifier.padding(start = 32.dp, top = 2.dp).then(openTab),
                    )
                }
                else -> {
                    Spacer(GlanceModifier.height(6.dp))
                    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                        items(s.messages, itemId = { it.id }) { m -> MessageRow(m, preview) }
                    }
                }
            }
        }
    }

    @Composable
    private fun Header(unread: Int, modifier: GlanceModifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Image(
                provider = ImageProvider(R.drawable.ic_stat_voicemail),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                modifier = GlanceModifier.size(20.dp),
            )
            Spacer(GlanceModifier.width(8.dp))
            Text(
                "Voicemail",
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                modifier = GlanceModifier.defaultWeight(),
            )
            if (unread > 0) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = GlanceModifier
                        .cornerRadius(12.dp)
                        .background(GlanceTheme.colors.primary)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        "$unread new",
                        style = TextStyle(color = GlanceTheme.colors.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    )
                }
            }
        }
    }

    @Composable
    private fun MessageRow(m: Message, preview: Boolean) {
        val context = LocalContext.current
        val tap = if (preview) GlanceModifier else GlanceModifier.clickable(actionStartActivity(WidgetUi.openVoicemail(context, m.id)))
        // A card per message, like the tab's list, with a small gap between them.
        Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .cornerRadius(16.dp)
                    .background(GlanceTheme.colors.surface)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .then(tap),
            ) {
                WidgetAvatar(m.caller, m.photo, AVATAR.dp)
                Spacer(GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        m.caller,
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 14.sp,
                            fontWeight = if (m.unread) FontWeight.Bold else FontWeight.Normal,
                        ),
                    )
                    Text(m.detail, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                    m.transcript?.let {
                        Text(it, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                    }
                }
                if (m.unread) {
                    Spacer(GlanceModifier.width(8.dp))
                    Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(GlanceTheme.colors.primary)) {}
                }
            }
        }
    }

    private suspend fun load(context: Context): State = withContext(Dispatchers.IO) {
        val all = VoicemailRepository(context).load().take(MAX_MESSAGES)
        // Names and photos as the tab shows them: from your contacts, by number.
        val contacts = if (context.hasPermission(Manifest.permission.READ_CONTACTS)) {
            ContactsRepository(context).load()
                .flatMap { c -> c.numbers.map { numberKey(it.number) to c } }
                .filter { it.first.isNotEmpty() }
                .toMap()
        } else {
            emptyMap()
        }
        val px = WidgetUi.dpToPx(context, AVATAR.dp)
        val photos = HashMap<String, Bitmap?>() // one bitmap per person, however many messages
        State(
            all.map { vm ->
                val contact = contacts[numberKey(vm.number)]
                Message(
                    id = vm.id,
                    caller = contact?.name ?: if (vm.number.isBlank()) "Unknown" else formatNumber(vm.number),
                    photo = contact?.photoUri?.let { uri -> photos.getOrPut(uri) { WidgetUi.loadPhoto(context, uri, px) } },
                    detail = "${formatShortDate(context, vm.date)} • ${formatDuration(vm.durationSec)}",
                    transcript = vm.transcription?.trim()?.takeIf { it.isNotEmpty() },
                    unread = !vm.isRead,
                )
            },
        )
    }

    private companion object {
        val SMALL = DpSize(180.dp, 48.dp)
        val LARGE = DpSize(180.dp, 110.dp)
        const val AVATAR = 36

        // Plenty for a home screen; keeps the widget's photos within what a launcher accepts.
        const val MAX_MESSAGES = 50
    }
}

/** Registers [VoicemailWidget] with the launcher's widget picker. */
class VoicemailWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = VoicemailWidget()
}
