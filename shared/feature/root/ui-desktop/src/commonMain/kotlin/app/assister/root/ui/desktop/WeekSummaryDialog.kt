package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.board.api.WeekSummaryItem

@Composable
internal fun WeekSummaryDialog(summary: WeekSummaryItem, onOpenArchive: (() -> Unit)? = null, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = { if (!summary.dismissing) onDismiss() },
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false),
        content = {
            WeekSummaryContent(summary, onOpenArchive, onDismiss)
        },
    )
}
