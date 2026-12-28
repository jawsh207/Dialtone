package app.dialtone.phone.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.telecom.TelecomManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.automirrored.outlined.PhoneForwarded
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SimCard
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Voicemail
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.dialtone.phone.data.Contact
import app.dialtone.phone.data.TranscriptionUi
import app.dialtone.phone.data.VvmAccount
import app.dialtone.phone.data.VvmHealth
import app.dialtone.phone.screening.Blocking
import app.dialtone.phone.screening.CallScreening
import app.dialtone.phone.screening.KnownCallers
import app.dialtone.phone.screening.NotSpam
import app.dialtone.phone.screening.ScreeningAction
import app.dialtone.phone.screening.ScreeningSettings
import app.dialtone.phone.screening.SendToVoicemail
import app.dialtone.phone.telecom.FullScreenCalls
import app.dialtone.phone.telecom.QuickResponses
import app.dialtone.phone.ui.components.ContactPickerSheet
import app.dialtone.phone.ui.components.SectionHeader
import app.dialtone.phone.ui.components.segmentShape
import app.dialtone.phone.ui.voicemail.VoicemailActions
import app.dialtone.phone.util.formatNumber
import app.dialtone.phone.util.numberKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings, as a full page laid out like the Contacts, Zino and Twill apps: a back bar, then
 * sections with a primary-coloured header and rows grouped into rounded cards (icon, title,
 * summary, switch or action), and the version at the bottom.
 */
@Composable
fun SettingsScreen(
    accounts: List<VvmAccount>,
    health: VvmHealth,
    transcription: TranscriptionUi,
    contactIndex: Map<String, Contact>,
    actions: VoicemailActions,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val numbers by SendToVoicemail.numbers(context).collectAsState()
    val savedScreening by CallScreening.settings(context).collectAsState()
    val screening = savedScreening ?: ScreeningSettings()
    val notSpam by NotSpam.numbers(context).collectAsState()
    val telecom = remember { context.getSystemService(TelecomManager::class.java) }
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    }
    var typingNumber by rememberSaveable { mutableStateOf(false) }
    var pickingContact by rememberSaveable { mutableStateOf(false) }
    var editingResponses by rememberSaveable { mutableStateOf(false) }
    var viewingLog by rememberSaveable { mutableStateOf(false) }
    var viewingBlocked by rememberSaveable { mutableStateOf(false) }
    var blockingNumber by rememberSaveable { mutableStateOf(false) }
    var changingPinFor by rememberSaveable { mutableStateOf<String?>(null) }

    // Android's block list, read again after each change here and on every return, since Android's
    // page and other apps can change it too. Null until read, or if Android won't share it.
    val scope = rememberCoroutineScope()
    var blockedVersion by remember { mutableIntStateOf(0) }
    val blocked by produceState<List<String>?>(null, blockedVersion) {
        value = withContext(Dispatchers.IO) { Blocking.numbers(context) }
    }
    fun changeBlocked(change: () -> Unit) {
        scope.launch {
            withContext(Dispatchers.IO) { change() }
            blockedVersion++
        }
    }

    // Checked again on every return, so the row goes away after it's switched on in Android's settings.
    var fullScreenCalls by remember { mutableStateOf(FullScreenCalls.allowed(context)) }
    LifecycleResumeEffect(Unit) {
        fullScreenCalls = FullScreenCalls.allowed(context)
        blockedVersion++
        onPauseOrDispose { }
    }

    fun open(intent: Intent?) {
        if (intent == null) return
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    fun openAndroidBlocking() = open(runCatching { telecom?.createManageBlockedNumbersIntent() }.getOrNull())

    // A Surface (not just a background) so text and icons get the theme's on-background colour.
    Surface(color = scheme.background, contentColor = scheme.onBackground, modifier = Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        // Opaque in the background colour (status bar included), so the list scrolls behind it.
        Row(
            Modifier.fillMaxWidth().background(scheme.background).statusBarsPadding().height(64.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text("Settings", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // ---- Visual voicemail
            item(key = "vvm-header") { SectionHeader("Visual voicemail") }
            // SIMs whose mailbox Dialtone itself runs: those get a PIN row.
            val pinAccounts = accounts.filter { it.supported && it.enabled && it.activated && !it.carrierAppInstalled }
            val vvmRows = accounts.size + pinAccounts.size + 1
            if (accounts.isEmpty()) {
                item(key = "vvm-none") {
                    SettingsRow(Icons.Outlined.Voicemail, "No SIM found", segmentShape(0, vvmRows), summary = "Visual voicemail needs a SIM from a supported carrier")
                }
            }
            itemsIndexed(accounts, key = { _, a -> "vvm-${a.label}" }) { i, account ->
                SettingsRow(
                    icon = Icons.Outlined.Voicemail,
                    title = account.label,
                    summary = when {
                        !account.supported -> "Not supported for this carrier"
                        account.carrierAppInstalled -> "Handled by your carrier's voicemail app"
                        !account.enabled -> "Off · ${protocolName(account.protocol)}"
                        account.activated -> "On · ${protocolName(account.protocol)}" + mailboxSpace(account)
                        else -> "Setting up · ${protocolName(account.protocol)}"
                    },
                    shape = segmentShape(i, vvmRows),
                    onClick = if (account.supported) ({ actions.onToggleVisualVoicemail(account, !account.enabled) }) else null,
                    trailing = {
                        Switch(
                            checked = account.enabled,
                            enabled = account.supported,
                            onCheckedChange = { actions.onToggleVisualVoicemail(account, it) },
                        )
                    },
                )
            }
            itemsIndexed(pinAccounts, key = { _, a -> "vvm-pin-${a.id}" }) { i, account ->
                SettingsRow(
                    icon = Icons.Outlined.Password,
                    title = if (accounts.size > 1) "Change voicemail PIN · ${account.label}" else "Change voicemail PIN",
                    summary = "The PIN for calling in to your voicemail",
                    shape = segmentShape(accounts.size + i, vvmRows),
                    onClick = { changingPinFor = account.id },
                )
            }
            item(key = "vvm-sync") {
                val canSync = accounts.any { it.supported && it.enabled }
                SettingsRow(
                    icon = Icons.Outlined.Sync,
                    title = "Check for new voicemail",
                    summary = "Downloads messages and transcripts from your carrier over mobile data",
                    shape = segmentShape(vvmRows - 1, vvmRows),
                    onClick = if (canSync) ({
                        actions.onSyncNow()
                        Toast.makeText(context, "Checking for new voicemail…", Toast.LENGTH_SHORT).show()
                    }) else null,
                )
            }

            // ---- Transcription
            if (transcription.supported) {
                item(key = "tx-header") { SectionHeader("Transcription") }
                item(key = "tx-switch") {
                    val name = transcription.recognizerName
                    SettingsRow(
                        icon = Icons.Outlined.Subtitles,
                        title = "Transcribe voicemail",
                        summary = if (!transcription.available) {
                            "No speech-to-text app is set up. Install one that can transcribe recordings and choose it as your voice input"
                        } else {
                            "Tries to transcribe voicemails without a carrier transcript using your speech-to-text app" +
                                (name?.let { " ($it)" } ?: "") +
                                ". Whether it works depends on that app; some send audio off the phone"
                        },
                        shape = segmentShape(0, 2),
                        onClick = if (transcription.available) ({ actions.onToggleTranscription(!transcription.enabled) }) else null,
                        trailing = {
                            Switch(
                                checked = transcription.enabled,
                                enabled = transcription.available,
                                onCheckedChange = actions.onToggleTranscription,
                            )
                        },
                    )
                }
                item(key = "tx-voice-input") {
                    SettingsRow(
                        icon = Icons.Outlined.Language,
                        title = "Change voice input",
                        summary = "Language & region settings, where the speech-to-text app is chosen",
                        shape = segmentShape(1, 2),
                        onClick = { open(Intent(Settings.ACTION_LOCALE_SETTINGS)) },
                    )
                }
            }

            // ---- Call screening
            item(key = "cs-header") { SectionHeader("Call screening") }
            val trusted = notSpam.orEmpty()
            val screeningRows = 6 + trusted.size
            item(key = "cs-detect") {
                val toggle = { on: Boolean -> CallScreening.change(context) { it.copy(detectSpam = on) } }
                SettingsRow(
                    Icons.Outlined.Shield, "Detect suspected spam", segmentShape(0, screeningRows),
                    summary = if (Build.VERSION.SDK_INT >= 30) {
                        "Labels calls whose number the network couldn't verify, if your carrier reports it. Contacts and numbers you've called are never labelled"
                    } else {
                        "Checking numbers with the network needs Android 11; lookalike numbers can still be labelled"
                    },
                    onClick = { toggle(!screening.detectSpam) },
                    trailing = { Switch(checked = screening.detectSpam, onCheckedChange = toggle) },
                )
            }
            item(key = "cs-lookalike") {
                val toggle = { on: Boolean -> CallScreening.change(context) { it.copy(flagLookalikes = on) } }
                SettingsRow(
                    Icons.Outlined.ContentCopy, "Numbers that resemble yours", segmentShape(1, screeningRows),
                    summary = "Also suspect callers sharing your area code and next three digits (US and Canada). Real local callers can match",
                    onClick = if (screening.detectSpam) ({ toggle(!screening.flagLookalikes) }) else null,
                    trailing = {
                        Switch(checked = screening.flagLookalikes, enabled = screening.detectSpam, onCheckedChange = toggle)
                    },
                )
            }
            item(key = "cs-spam") {
                SettingsRow(
                    Icons.Outlined.Report, "Suspected spam calls", segmentShape(2, screeningRows),
                    summary = if (screening.detectSpam) "Always labelled, whichever you choose" else "Detection is off",
                    below = {
                        ScreeningActionButtons(screening.spamAction, enabled = screening.detectSpam) { action ->
                            CallScreening.change(context) { it.copy(spamAction = action) }
                        }
                    },
                )
            }
            item(key = "cs-unknown") {
                SettingsRow(
                    Icons.Outlined.PersonOff, "Unknown callers", segmentShape(3, screeningRows),
                    summary = "Not in your contacts, and you've never called them. Can include doctors, deliveries and schools",
                    below = {
                        ScreeningActionButtons(screening.unknownAction) { action ->
                            CallScreening.change(context) { it.copy(unknownAction = action) }
                        }
                    },
                )
            }
            item(key = "cs-hidden") {
                SettingsRow(
                    Icons.Outlined.VisibilityOff, "Hidden numbers", segmentShape(4, screeningRows),
                    summary = "Callers who withhold their number. Some hospitals and offices do",
                    below = {
                        ScreeningActionButtons(screening.hiddenAction) { action ->
                            CallScreening.change(context) { it.copy(hiddenAction = action) }
                        }
                    },
                )
            }
            item(key = "cs-android") {
                // Android rejects these calls itself, whatever is chosen above, and doesn't let
                // apps see which of its switches are on. So the page stays within reach.
                SettingsRow(
                    Icons.Outlined.Block, "Android's blocking options", segmentShape(5, screeningRows),
                    summary = "Some phones can also block unknown callers there. That overrides the choices above, and those callers can't leave a voicemail",
                    onClick = { openAndroidBlocking() },
                )
            }
            itemsIndexed(trusted, key = { _, n -> "cs-ok-$n" }) { i, number ->
                SettingsRow(
                    Icons.Outlined.VerifiedUser, formatNumber(number), segmentShape(6 + i, screeningRows),
                    summary = "Not spam: always rings",
                    trailing = {
                        IconButton(onClick = { NotSpam.remove(context, number) }) {
                            Icon(Icons.Rounded.Close, "Remove $number from Not spam", tint = scheme.onSurfaceVariant)
                        }
                    },
                )
            }

            // ---- Specific numbers
            // Dialtone's own list and Android's block list (shown in BlockedNumbersSheet) sit together because they're easily
            // confused: each summary says whether the caller can still leave a voicemail.
            item(key = "stv-header") { SectionHeader("Specific numbers") }
            val list = numbers.orEmpty()
            val numberRows = list.size + 3
            itemsIndexed(list, key = { _, n -> "stv-$n" }) { i, number ->
                val name = contactIndex[numberKey(number)]?.name
                SettingsRow(
                    icon = Icons.AutoMirrored.Outlined.PhoneForwarded,
                    title = name ?: formatNumber(number),
                    summary = if (name != null) "${formatNumber(number)} · Goes to voicemail" else "Goes to voicemail",
                    shape = segmentShape(i, numberRows),
                    trailing = {
                        IconButton(onClick = { SendToVoicemail.remove(context, number) }) {
                            Icon(Icons.Rounded.Close, "Stop sending ${name ?: number} to voicemail", tint = scheme.onSurfaceVariant)
                        }
                    },
                )
            }
            item(key = "stv-add") {
                SettingsRow(
                    icon = Icons.Rounded.Add,
                    title = "Send a number to voicemail",
                    summary = "Calls don't ring, but the caller can leave a voicemail",
                    shape = segmentShape(numberRows - 3, numberRows),
                    onClick = { typingNumber = true },
                )
            }
            item(key = "stv-contacts") {
                SettingsRow(
                    icon = Icons.Outlined.PersonAdd,
                    title = "Send a contact to voicemail",
                    shape = segmentShape(numberRows - 2, numberRows),
                    onClick = { pickingContact = true },
                )
            }
            item(key = "numbers-blocked") {
                SettingsRow(
                    Icons.Outlined.Block, "Blocked numbers", segmentShape(numberRows - 1, numberRows),
                    summary = (blocked?.size?.takeIf { it > 0 }?.let { "$it blocked. " } ?: "") +
                        "Calls and texts are rejected, and the caller can't leave a voicemail",
                    onClick = { if (blocked != null) viewingBlocked = true else openAndroidBlocking() },
                )
            }

            // ---- Calls
            item(key = "calls-header") { SectionHeader("Calls") }
            // Only a problem to fix, so there's no row when Android already allows it.
            val fixRows = if (fullScreenCalls) 0 else 1
            val callRows = fixRows + 2
            if (!fullScreenCalls) {
                item(key = "calls-full-screen") {
                    SettingsRow(
                        Icons.Outlined.Fullscreen, "Full-screen incoming calls", segmentShape(0, callRows),
                        summary = "Off in Android's settings, so calls on a locked phone only show as a notification. Tap to turn on",
                        onClick = { FullScreenCalls.openSettings(context) },
                    )
                }
            }
            item(key = "calls-accounts") {
                SettingsRow(
                    Icons.Outlined.SimCard, "Calling accounts", segmentShape(fixRows + 0, callRows),
                    summary = "SIMs, call forwarding, call waiting and caller ID",
                    onClick = { open(Intent(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS)) },
                )
            }
            item(key = "calls-responses") {
                SettingsRow(
                    Icons.Outlined.ChatBubbleOutline, "Quick responses", segmentShape(fixRows + 1, callRows),
                    summary = "Texts you can send when declining a call",
                    onClick = { editingResponses = true },
                )
            }

            // ---- Troubleshooting
            item(key = "log-header") { SectionHeader("Troubleshooting") }
            item(key = "log-view") {
                SettingsRow(
                    Icons.Outlined.Description, "View voicemail log", segmentShape(0, 3),
                    summary = "Status: ${health.name}. Sync, transcription and call screening; stays on this phone",
                    onClick = { viewingLog = true },
                )
            }
            item(key = "log-copy") {
                SettingsRow(
                    Icons.Outlined.ContentCopy, "Copy voicemail log", segmentShape(1, 3),
                    summary = "Passwords are removed",
                    onClick = {
                        val text = actions.readLog()
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("Dialtone voicemail log", text))
                        Toast.makeText(context, "Log copied", Toast.LENGTH_SHORT).show()
                    },
                )
            }
            item(key = "log-clear") {
                SettingsRow(
                    Icons.Outlined.DeleteSweep, "Clear voicemail log", segmentShape(2, 3),
                    onClick = {
                        actions.clearLog()
                        Toast.makeText(context, "Log cleared", Toast.LENGTH_SHORT).show()
                    },
                )
            }

            item(key = "version") {
                Text(
                    listOfNotNull("Dialtone", version).joinToString(" "),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding(),
                )
            }
        }
    }

    }
    if (typingNumber) {
        AddNumberDialog("Send to voicemail", "Add", onAdd = { SendToVoicemail.add(context, it) }, onDismiss = { typingNumber = false })
    }
    if (viewingBlocked) {
        BlockedNumbersSheet(
            numbers = blocked.orEmpty(),
            contactIndex = contactIndex,
            onAdd = { blockingNumber = true },
            onUnblock = { number -> changeBlocked { Blocking.unblock(context, number) } },
            onDismiss = { viewingBlocked = false },
        )
    }
    if (blockingNumber) {
        AddNumberDialog(
            title = "Block a number",
            confirm = "Block",
            // Android's own page refuses emergency numbers too.
            error = { if (KnownCallers.isEmergency(context, it)) "Emergency numbers can't be blocked" else null },
            onAdd = { number -> changeBlocked { Blocking.block(context, number) } },
            onDismiss = { blockingNumber = false },
        )
    }
    if (pickingContact) {
        val keys = numbers.orEmpty().map(::numberKey).toSet()
        val contacts = remember(contactIndex, keys) {
            contactIndex.values.distinctBy { it.id }
                .filter { c -> c.numbers.any { numberKey(it.number) !in keys } }
                .sortedBy { it.name.lowercase() }
        }
        ContactPickerSheet(
            title = "Send to voicemail",
            contacts = contacts,
            emptyText = "All your contacts are already sent to voicemail.",
            onPick = { contact ->
                SendToVoicemail.add(context, contact.numbers.map { it.number })
                pickingContact = false
            },
            onDismiss = { pickingContact = false },
        )
    }
    if (editingResponses) QuickResponsesEditor(onDismiss = { editingResponses = false })
    if (viewingLog) LogDialog(health, actions, onDismiss = { viewingLog = false })
    changingPinFor?.let { id ->
        val account = accounts.firstOrNull { it.id == id }
        if (account == null) changingPinFor = null
        else ChangePinDialog(account, actions, onDismiss = { changingPinFor = null })
    }
}

/** A settings row in a grouped card, as in the Contacts app: icon, title, summary, trailing, and full-width controls [below]. */
@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    shape: Shape,
    summary: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val content: @Composable () -> Unit = {
        Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = scheme.onSurfaceVariant)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    if (summary != null) {
                        Text(summary, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    }
                }
                if (trailing != null) {
                    Spacer(Modifier.width(8.dp))
                    trailing()
                }
            }
            if (below != null) {
                Spacer(Modifier.height(8.dp))
                below()
            }
        }
    }
    val modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()
    if (onClick != null) {
        Surface(onClick = onClick, shape = shape, color = scheme.surfaceBright, modifier = modifier) { content() }
    } else {
        Surface(shape = shape, color = scheme.surfaceBright, modifier = modifier) { content() }
    }
}

/**
 * Ring, show without ringing, or send to voicemail, for one kind of call. All three are on the
 * row itself, so it's plain that voicemail is a choice without opening anything.
 */
@Composable
private fun ScreeningActionButtons(selected: ScreeningAction, enabled: Boolean = true, onChoose: (ScreeningAction) -> Unit) {
    val choices = ScreeningAction.entries
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        choices.forEachIndexed { i, action ->
            SegmentedButton(
                selected = action == selected,
                onClick = { onChoose(action) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(i, choices.size),
                // No tick: "Voicemail" needs the room, and the fill already shows the choice.
                icon = {},
                // Screen readers get the full wording.
                modifier = Modifier.semantics { contentDescription = action.label },
            ) { Text(action.shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** " · 4 of 20 messages in mailbox", from the carrier's last report; empty when it gave none. */
private fun mailboxSpace(account: VvmAccount): String {
    val used = account.quotaUsed ?: return ""
    val total = account.quotaTotal ?: return ""
    return " · $used of $total messages in mailbox"
}

private fun protocolName(protocol: String?): String = when (protocol) {
    "vvm_type_omtp" -> "OMTP"
    "vvm_type_cvvm" -> "CVVM"
    "vvm_type_vvm3" -> "VVM3"
    "vvm_type_advvm" -> "AdvVVM"
    null -> "none"
    else -> protocol.removePrefix("vvm_type_")
}

/** Types in one number for a list. [error] says why a number can't be added, or null if it can. */
@Composable
private fun AddNumberDialog(
    title: String,
    confirm: String,
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit,
    error: (String) -> String? = { null },
) {
    var entry by rememberSaveable { mutableStateOf("") }
    val problem = remember(entry) { if (entry.isBlank()) null else error(entry) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = entry,
                onValueChange = { v -> entry = v.filter { it.isDigit() || it in "+()- " } },
                label = { Text("Phone number") },
                isError = problem != null,
                supportingText = problem?.let { { Text(it) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            )
        },
        confirmButton = {
            TextButton(
                enabled = numberKey(entry).length >= 3 && problem == null,
                onClick = {
                    onAdd(entry.trim())
                    onDismiss()
                },
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The four quick responses: tap one to edit it; blank restores its default. */
@Composable
private fun QuickResponsesEditor(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val responses by QuickResponses.responses(context).collectAsState()
    var editIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Quick responses", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Offered by \"Reply with message\" on an incoming call. Tap one to edit it.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
            val list = responses.orEmpty()
            list.forEachIndexed { i, text ->
                Surface(
                    onClick = { editIndex = i },
                    shape = segmentShape(i, list.size),
                    color = scheme.surfaceBright,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Icon(Icons.Outlined.Edit, "Edit", tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                }
            }
            TextButton(onClick = { QuickResponses.resetAll(context) }, modifier = Modifier.padding(top = 8.dp)) {
                Text("Reset to defaults")
            }
        }
    }

    editIndex?.let { i ->
        var entry by rememberSaveable(i) { mutableStateOf(responses.orEmpty().getOrElse(i) { "" }) }
        AlertDialog(
            onDismissRequest = { editIndex = null },
            title = { Text("Quick response") },
            text = { OutlinedTextField(value = entry, onValueChange = { entry = it }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = {
                    QuickResponses.set(context, i, entry)
                    editIndex = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editIndex = null }) { Text("Cancel") } },
        )
    }
}

/** The voicemail log, read on open, with Copy. */
@Composable
private fun LogDialog(health: VvmHealth, actions: VoicemailActions, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(version) { text = withContext(Dispatchers.IO) { actions.readLog() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Voicemail log") },
        text = {
            Column {
                Text(
                    "Status: ${health.name}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                ) {
                    Text(
                        text.ifBlank { "No log entries yet." },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Dialtone voicemail log", text))
                Toast.makeText(context, "Log copied", Toast.LENGTH_SHORT).show()
            }) { Text("Copy") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
