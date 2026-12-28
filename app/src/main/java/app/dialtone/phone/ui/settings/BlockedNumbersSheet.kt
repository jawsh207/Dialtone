package app.dialtone.phone.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.dialtone.phone.data.Contact
import app.dialtone.phone.ui.components.segmentShape
import app.dialtone.phone.util.formatNumber
import app.dialtone.phone.util.numberKey

/**
 * The numbers on Android's block list, to add to or remove from. It's shown here rather than on
 * Android's own page because that page can also have switches for whole kinds of caller, which
 * look like a second copy of Call screening. The list itself is still Android's, so a number
 * blocked here is blocked for texts too, and shows on Android's page.
 */
@Composable
internal fun BlockedNumbersSheet(
    numbers: List<String>,
    contactIndex: Map<String, Contact>,
    onAdd: () -> Unit,
    onUnblock: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text("Blocked numbers", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Calls and texts are rejected, and the caller can't leave a voicemail.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
            val rows = numbers.size + 1
            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item(key = "add") {
                    Surface(
                        onClick = onAdd,
                        shape = segmentShape(0, rows),
                        color = scheme.surfaceBright,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Add, null, tint = scheme.onSurfaceVariant)
                            Spacer(Modifier.width(16.dp))
                            Text("Block a number", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                itemsIndexed(numbers, key = { _, n -> "blocked-$n" }) { i, number ->
                    // Android's list can hold email addresses too, which have no key to look up.
                    val name = numberKey(number).takeIf { it.isNotEmpty() }?.let { contactIndex[it]?.name }
                    Surface(shape = segmentShape(i + 1, rows), color = scheme.surfaceBright, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(name ?: formatNumber(number), style = MaterialTheme.typography.bodyLarge)
                                if (name != null) {
                                    Text(formatNumber(number), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                                }
                            }
                            IconButton(onClick = { onUnblock(number) }) {
                                Icon(Icons.Rounded.Close, "Unblock ${name ?: number}", tint = scheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
