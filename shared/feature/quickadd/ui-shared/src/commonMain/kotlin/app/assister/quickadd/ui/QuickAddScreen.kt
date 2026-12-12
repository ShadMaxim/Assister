package app.assister.quickadd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.QuickAddChipKind
import app.assister.quickadd.api.QuickAddIntent
import app.assister.quickadd.api.QuickAddUiState
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.quickadd.api.QuickAddResult
import app.assister.quickadd.ui.preview.previewQuickAdd
import app.assister.quickadd.ui.preview.previewQuickAddCandidates
import app.assister.quickadd.ui.preview.previewQuickAddChips
import app.assister.quickadd.ui.preview.previewQuickAddEmpty
import app.assister.quickadd.ui.preview.previewQuickAddResult
import kotlinx.collections.immutable.toPersistentList

/** Быстро добавить по D-QuickAdd. Диктовка недоступна, пока не подключена речь (V01). */
@Composable
fun QuickAddScreen(state: QuickAddUiState, onIntent: (QuickAddIntent) -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val shape = AssisterTheme.shapes.dialog
    var field by remember { mutableStateOf(TextFieldValue(state.text)) }
    var deadlineFocused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val locked = state.submitting || state.result != null
    val tokens = if (field.text == state.text) state.tokens else emptyList()
    val expanded = state.chips.firstOrNull { it.expanded }
    Column(
        modifier = modifier.width(QuickAddScreenDimens.width).height(QuickAddScreenDimens.height)
            .clip(shape).background(colors.surfaceRaised).border(QuickAddScreenDimens.hairline, colors.borderDefault, shape)
            .semantics { paneTitle = "Быстро добавить" }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.key == Key.Escape -> onIntent(QuickAddIntent.Dismiss)
                    event.key == Key.Enter || event.key == Key.NumPadEnter -> when {
                        event.isShiftPressed -> return@onPreviewKeyEvent false
                        state.result != null -> onIntent(QuickAddIntent.Dismiss)
                        deadlineFocused -> onIntent(QuickAddIntent.ToggleChip(QuickAddChipKind.Deadline))
                        else -> onIntent(QuickAddIntent.Submit)
                    }
                    else -> return@onPreviewKeyEvent false
                }
                true
            },
        content = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(
                    start = QuickAddScreenDimens.spacingXl + QuickAddScreenDimens.spacingXs / 2,
                    end = QuickAddScreenDimens.spacingXl + QuickAddScreenDimens.spacingXs / 2,
                    top = QuickAddScreenDimens.spacingXl,
                    bottom = QuickAddScreenDimens.spacingToast,
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(QuickAddScreenDimens.spacingToast),
                content = {
                    Box(
                        modifier = Modifier.size(QuickAddScreenDimens.badge).background(colors.accent, AssisterTheme.shapes.item),
                        contentAlignment = Alignment.Center,
                        content = { Text("+", style = typography.meta, color = colors.onAccent) },
                    )
                    QuickAddInput(
                        value = field,
                        tokens = tokens,
                        onValueChange = { next -> field = next; onIntent(QuickAddIntent.EditText(next.text)) },
                        readOnly = locked,
                        modifier = Modifier.weight(1f).focusRequester(focus),
                    )
                    MicButton()
                },
            )
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = QuickAddScreenDimens.indent, end = QuickAddScreenDimens.spacingXl),
                verticalArrangement = Arrangement.spacedBy(QuickAddScreenDimens.spacingToast),
                content = {
                    if (state.chips.isNotEmpty()) QuickAddChips(state.chips, !locked, onIntent)
                    if (expanded != null && !locked) QuickAddChipEditor(expanded, onIntent, { deadlineFocused = it })
                    QuickAddNote(state, onIntent)
                },
            )
            HorizontalDivider(thickness = QuickAddScreenDimens.hairline, color = colors.borderDefault)
            Row(
                modifier = Modifier.fillMaxWidth().height(QuickAddScreenDimens.footer).padding(horizontal = QuickAddScreenDimens.spacingXl),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(QuickAddScreenDimens.spacingL),
                content = {
                    listOf("#проект", "«на следующую неделю»", "«до …»").forEach {
                        Text(it, style = typography.meta, color = colors.textSecondary, maxLines = 1)
                    }
                    Spacer(Modifier.weight(1f))
                    Text("Esc — закрыть", style = typography.meta, color = colors.textSecondary, maxLines = 1)
                    val canSubmit = !locked && field.text.isNotBlank()
                    Box(
                        modifier = Modifier.height(QuickAddScreenDimens.button).background(if (canSubmit) colors.accent else colors.controlOff, AssisterTheme.shapes.control)
                            .semantics { contentDescription = "Добавить" }
                            .clickable(enabled = canSubmit, role = Role.Button) { onIntent(QuickAddIntent.Submit) }
                            .padding(horizontal = QuickAddScreenDimens.spacingL),
                        contentAlignment = Alignment.Center,
                        content = { Text("Добавить ↵", style = typography.bodyStrong, color = if (canSubmit) colors.onAccent else colors.textMuted, maxLines = 1) },
                    )
                },
            )
        },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun QuickAddScreenPreview(state: QuickAddUiState) {
    AssisterPreview { QuickAddScreen(state, {}) }
}

@Composable
@Preview(name = "Пусто", widthDp = 720, heightDp = 360)
private fun QuickAddScreen_EmptyPreview() = QuickAddScreenPreview(previewQuickAddEmpty)

@Composable
@Preview(name = "Введён текст", widthDp = 720, heightDp = 360)
private fun QuickAddScreen_TypedPreview() = QuickAddScreenPreview(previewQuickAdd)

@Composable
@Preview(name = "Выбор проекта", widthDp = 720, heightDp = 360)
private fun QuickAddScreen_ProjectPreview() = QuickAddScreenPreview(previewQuickAdd.copy(chips = previewQuickAddChips.mapIndexed { i, c -> c.copy(expanded = i == 0) }.toPersistentList()))

@Composable
@Preview(name = "Ввод дедлайна", widthDp = 720, heightDp = 360)
private fun QuickAddScreen_DeadlinePreview() = QuickAddScreenPreview(previewQuickAdd.copy(chips = previewQuickAddChips.mapIndexed { i, c -> c.copy(expanded = i == 2) }.toPersistentList()))

@Composable
@Preview(name = "Ошибка разбора", widthDp = 720, heightDp = 360)
private fun QuickAddScreen_ErrorPreview() = QuickAddScreenPreview(previewQuickAdd.copy(message = "Не понял дату «до пятн». Укажите, например, «до 04.12».", isError = true))

@Composable
@Preview(name = "Выбор карточки", widthDp = 720, heightDp = 360)
private fun QuickAddScreen_CandidatesPreview() = QuickAddScreenPreview(previewQuickAddCandidates)

@Composable
@Preview(name = "Сохранение", widthDp = 720, heightDp = 360)
private fun QuickAddScreen_SubmittingPreview() = QuickAddScreenPreview(previewQuickAdd.copy(submitting = true))

@Composable
@Preview(name = "Добавлено", widthDp = 720, heightDp = 360)
private fun QuickAddScreen_ResultPreview() = QuickAddScreenPreview(previewQuickAdd.copy(result = previewQuickAddResult))

@Composable
@Preview(name = "Отменено", widthDp = 720, heightDp = 360)
private fun QuickAddScreen_UndonePreview() = QuickAddScreenPreview(previewQuickAdd.copy(result = QuickAddResult("Добавление отменено", null, 1, undone = true)))
