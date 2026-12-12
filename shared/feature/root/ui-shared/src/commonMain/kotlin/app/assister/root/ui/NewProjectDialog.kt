package app.assister.root.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState

@Composable
fun NewProjectDialog(state: BoardUiState.Content, onIntent: (BoardIntent) -> Unit) {
    Dialog(
        onDismissRequest = { if (!state.isCreatingProject) onIntent(BoardIntent.CloseProjectDialog) },
        properties = DialogProperties(
            dismissOnBackPress = !state.isCreatingProject,
            dismissOnClickOutside = !state.isCreatingProject,
            usePlatformDefaultWidth = false
        ),
        content = {
            NewProjectDialogContent(state, onIntent)
        },
    )
}
