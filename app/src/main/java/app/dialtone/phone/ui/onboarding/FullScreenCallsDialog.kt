package app.dialtone.phone.ui.onboarding

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/**
 * The last step of setup, shown once and only if Android has full-screen incoming calls switched
 * off for Dialtone. It explains the switch before opening Android's page for it, because that page
 * doesn't say what it means for calls. See [app.dialtone.phone.telecom.FullScreenCalls].
 */
@Composable
fun FullScreenCallsDialog(onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Show calls full screen") },
        text = {
            Text(
                "Android has full-screen notifications turned off for Dialtone, so a call on a " +
                    "locked phone only shows as a notification. Turn them on, on the next screen, " +
                    "to see who's calling and answer from the lock screen.",
            )
        },
        confirmButton = { TextButton(onClick = onOpenSettings) { Text("Open settings") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } },
    )
}
