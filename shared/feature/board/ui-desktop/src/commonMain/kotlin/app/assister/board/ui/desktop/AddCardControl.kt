package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object AddCardControlDimens {
    val navItem = AssisterSizes.Desktop.navItem
    val spacingS = AssisterSpacing.s
}

@Composable
internal fun AddCardControl(columnTitle: String, addRequest: Int, onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var requestFocus by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(addRequest) { if (addRequest != 0) { expanded = true; requestFocus = true } }
    if (expanded) {
        AssisterTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = "+ карточка",
            onSubmit = {
                if (text.isNotBlank()) {
                    onSubmit(text.trim())
                    text = ""
                    expanded = false
                    onDismiss()
                }
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onPreviewKeyEvent { event ->
                if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) { expanded = false; onDismiss(); true } else false
            },
        )
        LaunchedEffect(requestFocus) {
            if (requestFocus) { focusRequester.requestFocus(); requestFocus = false }
        }
    } else {
        Box(
            modifier = Modifier.fillMaxWidth().height(AddCardControlDimens.navItem)
                .semantics { contentDescription = "Добавить карточку в $columnTitle" }
                .clickable(role = Role.Button) { expanded = true; requestFocus = true }
                .padding(horizontal = AddCardControlDimens.spacingS),
            contentAlignment = Alignment.CenterStart,
            content = {
            Text("+ карточка", style = AssisterTheme.typography.body, color = AssisterTheme.colors.textMuted)
        },
        )
    }
}

@Composable
@Preview(name = "Кнопка добавления", widthDp = 270)
private fun AddCardControl_CollapsedPreview() {
    AssisterPreview {
        AddCardControl("Текущая неделя", addRequest = 0, onDismiss = {}, onSubmit = {})
    }
}

@Composable
@Preview(name = "Поле ввода", widthDp = 270)
private fun AddCardControl_ExpandedPreview() {
    AssisterPreview {
        AddCardControl("Текущая неделя", addRequest = 1, onDismiss = {}, onSubmit = {})
    }
}
