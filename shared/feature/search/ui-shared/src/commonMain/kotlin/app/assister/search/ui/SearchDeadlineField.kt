package app.assister.search.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.components.DeadlinePickerButton
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.search.api.SearchDeadlineEditor
import app.assister.search.api.SearchIntent
import app.assister.search.ui.preview.previewSearchDeadline

private object SearchDeadlineFieldDimens {
    val spacingS = AssisterSpacing.s
}

@Composable
fun SearchDeadlineField(editor: SearchDeadlineEditor, saving: Boolean, onIntent: (SearchIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val focus = remember { FocusRequester() }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = SearchDeadlineFieldDimens.spacingS),
        verticalArrangement = Arrangement.spacedBy(SearchDeadlineFieldDimens.spacingS),
        content = {
            Text(
                text = "Дедлайн · ${editor.cardTitle}",
                style = typography.bodyStrong,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            DeadlinePickerButton(
                value = editor.draft,
                onValueChange = { onIntent(SearchIntent.EditDeadline(it)) },
                enabled = !saving,
                modifier = Modifier.focusRequester(focus),
                label = "Дата дедлайна",
            )
            if (editor.invalid) {
                Text("Выберите дату в календаре.", style = typography.caption, color = colors.danger)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(SearchDeadlineFieldDimens.spacingS)) {
                val actions = buildList {
                    add("Сохранить" to SearchIntent.SaveDeadline())
                    if (editor.hasDeadline) add("Снять дату" to SearchIntent.SaveDeadline(clear = true))
                    add("Отмена" to SearchIntent.CancelDeadline)
                }
                actions.forEach { (text, intent) ->
                    Text(
                        text = text,
                        modifier = Modifier.clickable(enabled = !saving, role = Role.Button) { onIntent(intent) }.padding(SearchDeadlineFieldDimens.spacingS),
                        style = typography.body,
                        color = if (saving) colors.textMuted else colors.textPrimary,
                    )
                }
            }
        },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
@Preview(name = "Редактор даты", widthDp = 680)
private fun SearchDeadlineField_ValidPreview() {
    AssisterPreview {
        SearchDeadlineField(previewSearchDeadline, saving = false, onIntent = {})
    }
}

@Composable
@Preview(name = "Ошибка даты", widthDp = 680)
private fun SearchDeadlineField_InvalidPreview() {
    AssisterPreview {
        SearchDeadlineField(previewSearchDeadline.copy(draft = "31.02.2026", invalid = true), saving = false, onIntent = {})
    }
}

@Composable
@Preview(name = "Без дедлайна", widthDp = 680)
private fun SearchDeadlineField_NoDeadlinePreview() {
    AssisterPreview { SearchDeadlineField(previewSearchDeadline.copy(draft = "", hasDeadline = false), saving = false, onIntent = {}) }
}

@Composable
@Preview(name = "Сохранение", widthDp = 680)
private fun SearchDeadlineField_SavingPreview() {
    AssisterPreview { SearchDeadlineField(previewSearchDeadline, saving = true, onIntent = {}) }
}
