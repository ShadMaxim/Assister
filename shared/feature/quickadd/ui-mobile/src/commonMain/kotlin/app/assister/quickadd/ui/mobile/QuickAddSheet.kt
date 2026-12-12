package app.assister.quickadd.ui.mobile

import app.assister.quickadd.ui.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.quickadd.ui.preview.previewQuickAdd
import app.assister.quickadd.ui.preview.previewQuickAddCandidates
import app.assister.quickadd.ui.preview.previewQuickAddChips
import app.assister.quickadd.ui.preview.previewQuickAddEmpty
import app.assister.quickadd.ui.preview.previewQuickAddResult
import kotlinx.collections.immutable.toPersistentList

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickAddSheet(state: QuickAddUiState, onIntent: (QuickAddIntent) -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(state.text)) }
    var pendingText by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.text) {
        when {
            pendingText == state.text -> pendingText = null
            pendingText == null -> field = field.withText(state.text)
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val locked = state.submitting || state.result != null
    val canClose = !state.submitting && state.result?.busy != true
    val expanded = state.chips.firstOrNull { it.expanded }
    val tokens = if (field.text == state.text) state.tokens else emptyList()
    BoxWithConstraints(modifier.fillMaxSize().imePadding()) {
        Box(Modifier.fillMaxSize().semantics { contentDescription = "Закрыть быстрый ввод" }
            .clickable(enabled = canClose, role = Role.Button) { onIntent(QuickAddIntent.Dismiss) })
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = maxHeight)
                .clip(AssisterTheme.shapes.sheet).background(colors.surfaceRaised)
                .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.sheet)
                .navigationBarsPadding().padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.s)
                .semantics { paneTitle = "Быстро добавить" },
            verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
            content = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Быстро добавить", Modifier.weight(1f), style = typography.bodyStrong, color = colors.textPrimary)
                Box(
                    modifier = Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Закрыть быстрый ввод" }
                        .clickable(enabled = canClose, role = Role.Button) { onIntent(QuickAddIntent.Dismiss) },
                    contentAlignment = Alignment.Center,
                    content = {
                    Text("×", style = typography.screenTitle, color = colors.textSecondary)
                },
                )
            }
            QuickAddInput(
                value = field,
                tokens = tokens,
                onValueChange = { next ->
                    val textChanged = next.text != field.text
                    field = next
                    if (textChanged) { pendingText = next.text; onIntent(QuickAddIntent.EditText(next.text)) }
                },
                readOnly = locked,
                modifier = Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget)
                    .background(colors.bgBase, AssisterTheme.shapes.popover).border(AssisterSizes.Stroke.hairline, colors.accent, AssisterTheme.shapes.popover)
                    .padding(AssisterSpacing.m).focusRequester(focus),
                onSubmit = { if (!locked && field.text.isNotBlank()) onIntent(QuickAddIntent.Submit) },
            )
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset)) {
                    state.chips.forEach { chip -> QuickAddChip(chip, !locked) {
                        if (chip.kind == QuickAddChipKind.Deadline) { keyboard?.hide(); focusManager.clearFocus() }
                        onIntent(QuickAddIntent.ToggleChip(chip.kind))
                    } }
                }
                if (expanded != null && !locked) QuickAddChipEditor(expanded, onIntent)
                QuickAddNote(state, onIntent)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(AssisterSizes.Android.button).border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.dialog)
                        .semantics { contentDescription = "Надиктовать — скоро"; disabled() },
                    contentAlignment = Alignment.Center,
                    content = {
                    val iconColor = colors.textMuted
                    val strokeWidth = AssisterSizes.Stroke.progress
                    Canvas(Modifier.size(AssisterSizes.Desktop.quickAddBadge)) {
                        val stroke = strokeWidth.toPx()
                        drawRoundRect(
                            color = iconColor,
                            topLeft = Offset(size.width * .35f, size.height * .1f),
                            size = Size(size.width * .3f, size.height * .5f),
                            cornerRadius = CornerRadius(size.width * .15f),
                            style = Stroke(stroke),
                        )
                        drawArc(iconColor, 0f, 180f, false, Offset(size.width * .16f, size.height * .31f), Size(size.width * .68f, size.height * .5f), style = Stroke(stroke, cap = StrokeCap.Round))
                        drawLine(iconColor, Offset(size.width * .5f, size.height * .81f), Offset(size.width * .5f, size.height * .98f), stroke, StrokeCap.Round)
                    }
                },
                )
                val canSubmit = !locked && field.text.isNotBlank()
                Box(
                    modifier = Modifier.weight(1f).heightIn(min = AssisterSizes.Android.touchTarget)
                        .background(if (canSubmit) colors.accent else colors.controlOff, AssisterTheme.shapes.dialog)
                        .semantics { contentDescription = "Добавить" }.clickable(enabled = canSubmit, role = Role.Button) { onIntent(QuickAddIntent.Submit) },
                    contentAlignment = Alignment.Center,
                    content = {
                    Text(if (state.submitting) "Сохранение…" else "Добавить", style = typography.bodyStrong, color = if (canSubmit) colors.onAccent else colors.textMuted)
                },
                )
            }
        },
        )
    }
}

@Composable
private fun QuickAddSheetPreview(state: QuickAddUiState) {
    AssisterMobilePreview { QuickAddSheet(state, {}) }
}

@Composable
@Preview(name = "Пусто", widthDp = 412, heightDp = 915)
private fun QuickAddSheet_EmptyPreview() = QuickAddSheetPreview(previewQuickAddEmpty)

@Composable
@Preview(name = "Введён текст", widthDp = 412, heightDp = 915)
private fun QuickAddSheet_TypedPreview() = QuickAddSheetPreview(previewQuickAdd)

@Composable
@Preview(name = "Выбор проекта", widthDp = 412, heightDp = 915)
private fun QuickAddSheet_ProjectPreview() = QuickAddSheetPreview(previewQuickAdd.copy(chips = previewQuickAddChips.mapIndexed { i, c -> c.copy(expanded = i == 0) }.toPersistentList()))

@Composable
@Preview(name = "Ввод дедлайна", widthDp = 412, heightDp = 915)
private fun QuickAddSheet_DeadlinePreview() = QuickAddSheetPreview(previewQuickAdd.copy(chips = previewQuickAddChips.mapIndexed { i, c -> c.copy(expanded = i == 2) }.toPersistentList()))

@Composable
@Preview(name = "Ошибка разбора", widthDp = 412, heightDp = 915)
private fun QuickAddSheet_ErrorPreview() = QuickAddSheetPreview(previewQuickAdd.copy(message = "Проект «Дача» не найден.", isError = true))

@Composable
@Preview(name = "Выбор карточки", widthDp = 412, heightDp = 915)
private fun QuickAddSheet_CandidatesPreview() = QuickAddSheetPreview(previewQuickAddCandidates)

@Composable
@Preview(name = "Сохранение", widthDp = 412, heightDp = 915)
private fun QuickAddSheet_SubmittingPreview() = QuickAddSheetPreview(previewQuickAdd.copy(submitting = true))

@Composable
@Preview(name = "Добавлено", widthDp = 412, heightDp = 915)
private fun QuickAddSheet_ResultPreview() = QuickAddSheetPreview(previewQuickAdd.copy(result = previewQuickAddResult))
