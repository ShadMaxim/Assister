package app.assister.quickadd.ui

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.*

@Composable
fun AndroidQuickAddDialog(component: QuickAddComponent) {
    val state by component.uiState.collectAsState()
    Dialog(onDismissRequest = { component.onIntent(QuickAddIntent.Dismiss) },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = !state.submitting && state.result?.busy != true, dismissOnClickOutside = false)) {
        AndroidQuickAddSheet(state, component::onIntent)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AndroidQuickAddSheet(state: QuickAddUiState, onIntent: (QuickAddIntent) -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val focus = remember { FocusRequester() }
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
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = maxHeight)
            .clip(AssisterTheme.shapes.sheet).background(colors.surfaceRaised)
            .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.sheet)
            .navigationBarsPadding().padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.s)
            .semantics { paneTitle = "Быстро добавить" }, verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Быстро добавить", Modifier.weight(1f), style = typography.bodyStrong, color = colors.textPrimary)
                Box(Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Закрыть быстрый ввод" }
                    .clickable(enabled = canClose, role = Role.Button) { onIntent(QuickAddIntent.Dismiss) }, contentAlignment = Alignment.Center) {
                    Text("×", style = typography.screenTitle, color = colors.textSecondary)
                }
            }
            QuickAddInput(field, tokens, { next ->
                val textChanged = next.text != field.text
                field = next
                if (textChanged) { pendingText = next.text; onIntent(QuickAddIntent.EditText(next.text)) }
            }, readOnly = locked,
                modifier = Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget)
                    .background(colors.bgBase, AssisterTheme.shapes.popover).border(AssisterSizes.Stroke.hairline, colors.accent, AssisterTheme.shapes.popover)
                    .padding(AssisterSpacing.m).focusRequester(focus),
                onSubmit = { if (!locked && field.text.isNotBlank()) onIntent(QuickAddIntent.Submit) })
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset)) {
                    state.chips.forEach { chip -> AndroidQuickAddChip(chip, !locked) { onIntent(QuickAddIntent.ToggleChip(chip.kind)) } }
                }
                if (expanded != null && !locked) AndroidQuickAddChipEditor(expanded, onIntent)
                QuickAddNote(state, onIntent)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(AssisterSizes.Android.button).border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.dialog)
                    .semantics { contentDescription = "Надиктовать — скоро"; disabled() }, contentAlignment = Alignment.Center) {
                    val iconColor = colors.textMuted
                    val strokeWidth = AssisterSizes.Stroke.progress
                    Canvas(Modifier.size(AssisterSizes.Desktop.quickAddBadge)) {
                        val stroke = strokeWidth.toPx()
                        drawRoundRect(iconColor, Offset(size.width * .35f, size.height * .1f), Size(size.width * .3f, size.height * .5f),
                            CornerRadius(size.width * .15f), style = Stroke(stroke))
                        drawArc(iconColor, 0f, 180f, false, Offset(size.width * .16f, size.height * .31f), Size(size.width * .68f, size.height * .5f), style = Stroke(stroke, cap = StrokeCap.Round))
                        drawLine(iconColor, Offset(size.width * .5f, size.height * .81f), Offset(size.width * .5f, size.height * .98f), stroke, StrokeCap.Round)
                    }
                }
                val canSubmit = !locked && field.text.isNotBlank()
                Box(Modifier.weight(1f).heightIn(min = AssisterSizes.Android.touchTarget)
                    .background(if (canSubmit) colors.accent else colors.controlOff, AssisterTheme.shapes.dialog)
                    .semantics { contentDescription = "Добавить" }.clickable(enabled = canSubmit, role = Role.Button) { onIntent(QuickAddIntent.Submit) }, contentAlignment = Alignment.Center) {
                    Text(if (state.submitting) "Сохранение…" else "Добавить", style = typography.bodyStrong, color = if (canSubmit) colors.onAccent else colors.textMuted)
                }
            }
        }
    }
}

@Composable
private fun AndroidQuickAddChip(chip: QuickAddChip, enabled: Boolean, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    Row(Modifier.heightIn(min = AssisterSizes.Android.touchTarget).background(colors.bgBase, AssisterTheme.shapes.chip)
        .border(AssisterSizes.Stroke.hairline, if (chip.expanded) colors.accent else colors.borderStrong, AssisterTheme.shapes.chip)
        .semantics { contentDescription = "${chip.key}: ${chip.value}" }
        .clickable(enabled = enabled && chip.enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = AssisterSpacing.toast), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s), verticalAlignment = Alignment.CenterVertically) {
        Text(chip.key, style = AssisterTheme.typography.meta, color = colors.textSecondary, maxLines = 1)
        Text(chip.value, style = AssisterTheme.typography.caption, color = if (chip.enabled) colors.textPrimary else colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AndroidQuickAddChipEditor(chip: QuickAddChip, onIntent: (QuickAddIntent) -> Unit) {
    val colors = AssisterTheme.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
        if (chip.kind == QuickAddChipKind.Deadline) {
            val focus = remember { FocusRequester() }
            AssisterTextField(chip.draft.orEmpty(), { onIntent(QuickAddIntent.EditDeadline(it)) }, "пятница, 5 декабря, 04.12",
                { onIntent(QuickAddIntent.ToggleChip(QuickAddChipKind.Deadline)) },
                Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Дедлайн" })
            LaunchedEffect(Unit) { focus.requestFocus() }
        } else {
            chip.options.forEach { option ->
                Text((if (option.selected) "✓ " else "   ") + option.label,
                    Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget).clickable(role = Role.Button) {
                        onIntent(if (chip.kind == QuickAddChipKind.Project) QuickAddIntent.ChooseProject(option.id) else QuickAddIntent.ChooseColumn(option.id.orEmpty()))
                    }.wrapContentHeight(Alignment.CenterVertically), style = AssisterTheme.typography.body,
                    color = if (option.selected) colors.accentText else colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
