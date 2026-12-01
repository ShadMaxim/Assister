package app.assister.root.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.api.*

@Composable
internal fun VoiceDialog(component: VoiceComponent) {
    val state by component.uiState.collectAsState()
    Dialog(onDismissRequest = { component.onIntent(VoiceIntent.Dismiss) }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false)) {
        VoiceScreen(state, component::onIntent)
    }
}

@Composable
internal fun VoiceScreen(state: VoiceUiState, onIntent: (VoiceIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.dialog
    val interactive = state.stage != VoiceStage.Submitting
    val rootFocus = remember { FocusRequester() }
    val inputFocus = remember { FocusRequester() }
    LaunchedEffect(state.stage) {
        if (state.stage == VoiceStage.Editing) inputFocus.requestFocus() else rootFocus.requestFocus()
    }
    Column(
        Modifier.width(AssisterSizes.Desktop.voiceWidth).height(AssisterSizes.Desktop.voiceHeight)
            .clip(shape).background(colors.surfaceRaised).border(AssisterSizes.Stroke.hairline, colors.borderStrong, shape)
            .semantics { paneTitle = "Голосовая команда" }.focusRequester(rootFocus).focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.key == Key.Escape -> { if (interactive) onIntent(VoiceIntent.Dismiss); true }
                    event.isMetaPressed && event.key == Key.Z && state.canUndo -> { onIntent(VoiceIntent.Undo); true }
                    event.key == Key.Tab && !event.isShiftPressed && state.stage in listOf(VoiceStage.Listening, VoiceStage.Finishing, VoiceStage.Candidates) -> { onIntent(VoiceIntent.Edit); true }
                    event.key in listOf(Key.DirectionDown, Key.DirectionUp) && state.stage == VoiceStage.Candidates && state.candidates.isNotEmpty() -> {
                        val index = state.candidates.indexOfFirst { it.id == state.selectedCandidateId }
                        val next = if (event.key == Key.DirectionDown) (index + 1).coerceAtMost(state.candidates.lastIndex) else (if (index < 0) state.candidates.lastIndex else index - 1).coerceAtLeast(0)
                        onIntent(VoiceIntent.SelectCandidate(state.candidates[next].id)); true
                    }
                    event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                        when (state.stage) {
                            VoiceStage.Ready -> onIntent(VoiceIntent.Begin)
                            VoiceStage.Listening, VoiceStage.Editing, VoiceStage.Candidates -> onIntent(VoiceIntent.Submit)
                            VoiceStage.Result -> onIntent(VoiceIntent.Dismiss)
                            else -> Unit
                        }; true
                    }
                    else -> false
                }
            },
    ) {
        Row(Modifier.fillMaxWidth().height(AssisterSizes.Desktop.searchHeader).padding(horizontal = AssisterSpacing.xl), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.toast)) {
            if (state.stage == VoiceStage.Listening) VoiceMicrophone()
            Text(state.title, Modifier.weight(1f), style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
            if (state.detail.isNotBlank() && state.stage == VoiceStage.Listening) Text(state.detail, style = AssisterTheme.typography.meta, color = colors.textMuted)
        }
        HorizontalDivider(thickness = AssisterSizes.Stroke.hairline, color = colors.borderStrong)
        Column(Modifier.weight(1f).fillMaxWidth().padding(AssisterSpacing.xl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
            if (state.stage == VoiceStage.Listening) VoiceWave()
            if (state.stage in listOf(VoiceStage.Listening, VoiceStage.Finishing, VoiceStage.Editing, VoiceStage.Candidates, VoiceStage.Submitting, VoiceStage.Result)) {
                val project = SpanStyle(color = colors.accentText, background = colors.accentSoft)
                val date = SpanStyle(color = colors.warning, background = colors.warningSoft)
                val transformation = VisualTransformation { value ->
                    val text = buildAnnotatedString {
                        append(value.text)
                        state.tokens.forEach { token -> if (token.start >= 0 && token.end <= value.length && token.start < token.end) addStyle(if (token.kind == VoiceTokenKind.Project) project else date, token.start, token.end) }
                    }
                    TransformedText(text, OffsetMapping.Identity)
                }
                BasicTextField(
                    value = state.text, onValueChange = { onIntent(VoiceIntent.EditText(it)) }, readOnly = state.stage != VoiceStage.Editing,
                    modifier = Modifier.fillMaxWidth().focusRequester(inputFocus).semantics { contentDescription = "Текст голосовой команды" },
                    textStyle = AssisterTheme.typography.searchInput.copy(color = colors.textPrimary), cursorBrush = SolidColor(colors.accent),
                    visualTransformation = transformation,
                    decorationBox = { field -> Box { if (state.text.isEmpty()) Text("Скажите команду…", color = colors.textMuted, style = AssisterTheme.typography.searchInput); field() } },
                )
            }
            if (state.fields.isNotEmpty() && state.stage != VoiceStage.Candidates && state.stage != VoiceStage.Result) {
                Column(Modifier.fillMaxWidth().clip(AssisterTheme.shapes.tag).background(colors.bgBase).border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.tag).padding(AssisterSpacing.toast), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                    state.fields.forEach { field -> Row(Modifier.fillMaxWidth()) {
                        Text(field.label, Modifier.width(AssisterSizes.Desktop.inboxRow + AssisterSizes.Desktop.searchHeader), style = AssisterTheme.typography.label, color = colors.textMuted)
                        Text(field.value, Modifier.weight(1f), style = AssisterTheme.typography.body, color = colors.textPrimary, maxLines = 1)
                    } }
                }
            }
            if (state.stage == VoiceStage.Candidates) state.candidates.forEach { candidate ->
                Column(Modifier.fillMaxWidth().clip(AssisterTheme.shapes.card).background(if (state.selectedCandidateId == candidate.id) colors.surfaceSelected else colors.surfaceRaised)
                    .selectable(state.selectedCandidateId == candidate.id, role = Role.RadioButton) { onIntent(VoiceIntent.SelectCandidate(candidate.id)) }.padding(AssisterSpacing.s)) {
                    Text(candidate.title, style = AssisterTheme.typography.bodyStrong, color = colors.textPrimary)
                    Text(candidate.place, style = AssisterTheme.typography.caption, color = colors.textSecondary)
                }
            }
            if (state.detail.isNotBlank() && state.stage != VoiceStage.Listening) Text(state.detail, style = AssisterTheme.typography.caption, color = colors.textSecondary)
        }
        HorizontalDivider(thickness = AssisterSizes.Stroke.hairline, color = colors.borderStrong)
        Row(Modifier.fillMaxWidth().height(AssisterSizes.Desktop.quickAddFooter).padding(horizontal = AssisterSpacing.xl), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
            if (state.stage == VoiceStage.Listening) {
                val adding = state.fields.any { it.label == "действие" && it.value == "Добавить карточку" }
                Text(if (adding) "Добавится после паузы · ⌘Z — отменить" else "Пауза завершит запись", style = AssisterTheme.typography.caption, color = colors.textMuted)
            }
            when (state.stage) {
                VoiceStage.Ready, VoiceStage.Unavailable -> VoiceButton("Ввести текстом", false) { onIntent(VoiceIntent.TextInput) }
                VoiceStage.Editing -> VoiceButton("Быстрый ввод", false) { onIntent(VoiceIntent.TextInput) }
                VoiceStage.Result -> if (state.canUndo) VoiceButton("Отменить ⌘Z", false) { onIntent(VoiceIntent.Undo) }
                else -> Unit
            }
            Spacer(Modifier.weight(1f))
            if (interactive && state.stage != VoiceStage.Result) VoiceButton("Отмена", false) { onIntent(VoiceIntent.Dismiss) }
            when (state.stage) {
                VoiceStage.Ready -> VoiceButton("Начать", true) { onIntent(VoiceIntent.Begin) }
                VoiceStage.Listening, VoiceStage.Finishing, VoiceStage.Candidates -> VoiceButton("Изменить ⇥", false) { onIntent(VoiceIntent.Edit) }
                VoiceStage.Result -> VoiceButton("Готово", true) { onIntent(VoiceIntent.Dismiss) }
                else -> Unit
            }
            when (state.stage) {
                VoiceStage.Listening, VoiceStage.Editing -> VoiceButton("Выполнить ↵", true) { onIntent(VoiceIntent.Submit) }
                VoiceStage.Candidates -> if (state.selectedCandidateId != null) VoiceButton("Подтвердить ↵", true) { onIntent(VoiceIntent.Confirm) }
                else -> Unit
            }
        }
    }
}

@Composable
private fun VoiceMicrophone() {
    val colors = AssisterTheme.colors
    Box(Modifier.size(AssisterSizes.Desktop.statusBar).background(colors.accent, CircleShape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(AssisterSizes.Desktop.toastIcon)) {
            val stroke = AssisterSizes.Stroke.progress.toPx()
            drawRoundRect(colors.onAccent, Offset(size.width * .35f, size.height * .1f), Size(size.width * .3f, size.height * .5f),
                CornerRadius(size.width * .15f), style = Stroke(stroke))
            drawArc(colors.onAccent, 0f, 180f, false, Offset(size.width * .16f, size.height * .31f), Size(size.width * .68f, size.height * .5f), style = Stroke(stroke, cap = StrokeCap.Round))
            drawLine(colors.onAccent, Offset(size.width * .5f, size.height * .81f), Offset(size.width * .5f, size.height * .98f), stroke, StrokeCap.Round)
        }
    }
}

@Composable
private fun VoiceWave() {
    val color = AssisterTheme.colors.accent
    val line = AssisterSizes.Stroke.progress
    Canvas(Modifier.fillMaxWidth().height(AssisterSizes.Desktop.voiceWaveHeight)) {
        val heights = listOf(.25f,.42f,.7f,.5f,.85f,.55f,.34f,.72f,.9f,.5f,.38f,.68f,.84f,.46f,.3f,.6f,.8f,.95f,.56f,.38f,.63f,.75f,.42f,.25f)
        val step = size.width / (heights.size * 2)
        repeat(heights.size * 2) { i ->
            val height = size.height * heights[i % heights.size]
            val x = step * (i + .5f)
            drawLine(color, Offset(x, (size.height-height)/2), Offset(x, (size.height+height)/2), line.toPx())
        }
    }
}

@Composable
private fun VoiceButton(label: String, primary: Boolean, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.control
    Row(Modifier.height(AssisterSizes.Desktop.projectButtonHeight).clip(shape).background(if (primary) colors.accent else colors.surfaceRaised)
        .border(AssisterSizes.Stroke.hairline, if (primary) colors.accent else colors.borderStrong, shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = AssisterSpacing.l), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = AssisterTheme.typography.body, color = if (primary) colors.onAccent else colors.textPrimary)
    }
}
