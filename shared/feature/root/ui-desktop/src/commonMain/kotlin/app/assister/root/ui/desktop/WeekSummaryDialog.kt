package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import app.assister.sync.api.SyncComponent
import app.assister.sync.api.SyncIntent
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.board.api.WeekSummaryItem

@Composable
internal fun WeekSummaryDialog(summary: WeekSummaryItem, sync: SyncComponent?, onOpenArchive: (() -> Unit)? = null, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = { if (!summary.dismissing) onDismiss() },
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false),
        content = {
            WeekSummaryContent(
                summary = summary,
                onOpenArchive = onOpenArchive,
                syncState = sync?.uiState?.collectAsState()?.value,
                onSync = { sync?.onIntent(SyncIntent.Send()) },
                onDismiss = onDismiss,
            )
        },
    )
}
