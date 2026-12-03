package app.assister.quickadd.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.text.style.TextOverflow
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.QuickAddChipKind
import app.assister.quickadd.api.QuickAddIntent
import app.assister.quickadd.api.QuickAddUiState

private object QuickAddScreenDimens {
    val width = AssisterSizes.Desktop.quickAddWidth
    val height = AssisterSizes.Desktop.quickAddHeight
    val footer = AssisterSizes.Desktop.quickAddFooter
    val badge = AssisterSizes.Desktop.quickAddBadge
    val mic = AssisterSizes.Desktop.quickAddMic
    val button = AssisterSizes.Desktop.quickAddButton
    val indent = AssisterSizes.Desktop.quickAddIndent
    val hairline = AssisterSizes.Stroke.hairline
    val progressStroke = AssisterSizes.Stroke.progress
    val spacingS = AssisterSpacing.s
    val spacingL = AssisterSpacing.l
    val spacingXl = AssisterSpacing.xl
    val spacingXs = AssisterSpacing.xs
    val spacingToast = AssisterSpacing.toast
    val spacingXxl = AssisterSpacing.xxl
    val micIcon = AssisterSizes.Desktop.checkbox
}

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
        modifier.width(QuickAddScreenDimens.width).height(QuickAddScreenDimens.height)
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
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = QuickAddScreenDimens.spacingXl + QuickAddScreenDimens.spacingXs / 2,
                end = QuickAddScreenDimens.spacingXl + QuickAddScreenDimens.spacingXs / 2, top = QuickAddScreenDimens.spacingXl,
                bottom = QuickAddScreenDimens.spacingToast),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(QuickAddScreenDimens.spacingToast),
        ) {
            Box(
                Modifier.size(QuickAddScreenDimens.badge).background(colors.accent, AssisterTheme.shapes.item),
                contentAlignment = Alignment.Center,
            ) { Text("+", style = typography.meta, color = colors.onAccent) }
            QuickAddInput(
                field, tokens, { next -> field = next; onIntent(QuickAddIntent.EditText(next.text)) }, readOnly = locked,
                Modifier.weight(1f).focusRequester(focus),
            )
            MicButton()
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = QuickAddScreenDimens.indent, end = QuickAddScreenDimens.spacingXl),
            verticalArrangement = Arrangement.spacedBy(QuickAddScreenDimens.spacingToast),
        ) {
            if (state.chips.isNotEmpty()) QuickAddChips(state.chips, !locked, onIntent)
            if (expanded != null && !locked) QuickAddChipEditor(expanded, onIntent, { deadlineFocused = it })
            QuickAddNote(state, onIntent)
        }
        HorizontalDivider(thickness = QuickAddScreenDimens.hairline, color = colors.borderDefault)
        Row(
            Modifier.fillMaxWidth().height(QuickAddScreenDimens.footer).padding(horizontal = QuickAddScreenDimens.spacingXl),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(QuickAddScreenDimens.spacingL),
        ) {
            listOf("#проект", "«на следующую неделю»", "«до …»").forEach {
                Text(it, style = typography.meta, color = colors.textSecondary, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            Text("Esc — закрыть", style = typography.meta, color = colors.textSecondary, maxLines = 1)
            val canSubmit = !locked && field.text.isNotBlank()
            Box(
                Modifier.height(QuickAddScreenDimens.button).background(if (canSubmit) colors.accent else colors.controlOff, AssisterTheme.shapes.control)
                    .semantics { contentDescription = "Добавить" }
                    .clickable(enabled = canSubmit, role = Role.Button) { onIntent(QuickAddIntent.Submit) }
                    .padding(horizontal = QuickAddScreenDimens.spacingL),
                contentAlignment = Alignment.Center,
            ) { Text("Добавить ↵", style = typography.bodyStrong, color = if (canSubmit) colors.onAccent else colors.textMuted, maxLines = 1) }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
internal fun QuickAddNote(state: QuickAddUiState, onIntent: (QuickAddIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val result = state.result
    when {
        result != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(QuickAddScreenDimens.spacingL)) {
            Column(Modifier.weight(1f)) {
                Text(result.message, style = typography.bodyStrong, color = colors.accentText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                result.destination?.let { Text(it, style = typography.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            val undoId = result.undoId
            if (undoId != null && !result.undone) {
                Text(
                    "Отменить", Modifier.clickable(enabled = !result.busy, role = Role.Button) { onIntent(QuickAddIntent.Undo(undoId)) }
                        .padding(QuickAddScreenDimens.spacingS),
                    style = typography.bodyStrong, color = if (result.busy) colors.textMuted else colors.textPrimary,
                )
            }
        }
        state.candidates.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(QuickAddScreenDimens.spacingXs)) {
            Text("Какую карточку отметить выполненной?", style = typography.caption, color = colors.textSecondary)
            state.candidates.forEach { card ->
                Column(
                    Modifier.fillMaxWidth().clickable(enabled = !state.submitting, role = Role.Button) { onIntent(QuickAddIntent.ConfirmCompletion(card.id)) }
                        .padding(vertical = QuickAddScreenDimens.spacingXs),
                ) {
                    Text(card.title, style = typography.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(card.place, style = typography.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            state.message?.takeIf { state.isError }?.let { Text(it, style = typography.caption, color = colors.danger) }
        }
        state.message != null -> Text(
            state.message!!, style = typography.caption,
            color = if (state.isError) colors.danger else colors.textSecondary,
        )
    }
}

@Composable
private fun MicButton() {
    val colors = AssisterTheme.colors
    val iconColor = colors.textMuted
    Box(
        Modifier.size(QuickAddScreenDimens.mic).border(QuickAddScreenDimens.hairline, colors.borderStrong, AssisterTheme.shapes.control)
            .semantics { contentDescription = "Надиктовать — скоро" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(QuickAddScreenDimens.micIcon)) {
            val stroke = QuickAddScreenDimens.progressStroke.toPx()
            drawRoundRect(iconColor, Offset(size.width * .35f, size.height * .1f), Size(size.width * .3f, size.height * .5f),
                CornerRadius(size.width * .15f), style = Stroke(stroke))
            drawArc(iconColor, 0f, 180f, false, Offset(size.width * .16f, size.height * .31f), Size(size.width * .68f, size.height * .5f),
                style = Stroke(stroke, cap = StrokeCap.Round))
            drawLine(iconColor, Offset(size.width * .5f, size.height * .81f), Offset(size.width * .5f, size.height * .98f), stroke, StrokeCap.Round)
        }
    }
}
