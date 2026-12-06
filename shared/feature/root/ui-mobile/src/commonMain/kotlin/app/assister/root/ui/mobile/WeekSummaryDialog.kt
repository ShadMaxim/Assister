package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.board.api.WeekSummaryItem

@Composable
internal fun WeekSummaryDialog(summary: WeekSummaryItem, onWeek: () -> Unit, onArchive: (() -> Unit)?, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = { if (!summary.dismissing) onDismiss() }, properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        WeekSummaryScreen(summary, onWeek, onArchive, onDismiss, Modifier.fillMaxSize())
    }
}
