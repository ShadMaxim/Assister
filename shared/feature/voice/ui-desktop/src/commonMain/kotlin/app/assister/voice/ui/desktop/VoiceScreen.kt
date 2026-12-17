package app.assister.voice.ui.desktop

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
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
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.voice.api.*
import app.assister.voice.ui.preview.previewVoiceChecking
import app.assister.voice.ui.preview.previewVoiceReady
import app.assister.voice.ui.preview.previewVoiceRequesting
import app.assister.voice.ui.preview.previewVoiceListening
import app.assister.voice.ui.preview.previewVoiceFinishing
import app.assister.voice.ui.preview.previewVoiceEditing
import app.assister.voice.ui.preview.previewVoiceCandidates
import app.assister.voice.ui.preview.previewVoiceSubmitting
import app.assister.voice.ui.preview.previewVoiceResult
import app.assister.voice.ui.preview.previewVoiceUnavailable
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview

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
        modifier = Modifier.width(AssisterSizes.Desktop.voiceWidth).height(AssisterSizes.Desktop.voiceHeight)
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
        content = {
            Row(Modifier.fillMaxWidth().height(AssisterSizes.Desktop.searchHeader).padding(horizontal = AssisterSpacing.xl), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.toast)) {
                if (state.stage == VoiceStage.Listening) VoiceMicrophone()
                Text(state.title, Modifier.weight(1f), style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
                if (state.detail.isNotBlank() && state.stage == VoiceStage.Listening) Text(state.detail, style = AssisterTheme.typography.meta, color = colors.textMuted)
            }
            HorizontalDivider(thickness = AssisterSizes.Stroke.hairline, color = colors.borderStrong)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(AssisterSpacing.xl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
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
                        value = state.text,
                        onValueChange = { onIntent(VoiceIntent.EditText(it)) },
                        readOnly = state.stage != VoiceStage.Editing,
                        modifier = Modifier.fillMaxWidth()
                            .focusRequester(inputFocus)
                            .semantics { contentDescription = "Текст голосовой команды" },
                        textStyle = AssisterTheme.typography.searchInput.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.accent),
                        visualTransformation = transformation,
                        decorationBox = { field ->
                            Box {
                                if (state.text.isEmpty()) Text(
                                    text = if (state.namingProject) "Название проекта" else "Скажите команду…",
                                    color = colors.textMuted,
                                    style = AssisterTheme.typography.searchInput,
                                );
                                field()
                            }
                        },
                    )
                }
                if (state.batchRows.isNotEmpty() && state.stage == VoiceStage.Editing) {
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(AssisterTheme.shapes.tag).background(colors.bgBase)
                            .border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.tag)
                            .padding(AssisterSpacing.toast),
                        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
                        content = {
                            Text("Проверьте задачи (${state.batchRows.count { it.selected }} из ${state.batchRows.size})", style = AssisterTheme.typography.label, color = colors.textMuted)
                            state.batchRows.forEach { row ->
                                VoiceBatchRowEditor(row, onIntent, colors)
                            }
                        },
                    )
                }
                if (state.fields.isNotEmpty() && state.batchRows.isEmpty() && state.stage != VoiceStage.Candidates && state.stage != VoiceStage.Result) {
                    Column(Modifier.fillMaxWidth().clip(AssisterTheme.shapes.tag).background(colors.bgBase).border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.tag).padding(AssisterSpacing.toast), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                        state.fields.forEach { field -> Row(Modifier.fillMaxWidth()) {
                            Text(field.label, Modifier.width(AssisterSizes.Desktop.inboxRow + AssisterSizes.Desktop.searchHeader), style = AssisterTheme.typography.label, color = colors.textMuted)
                            Text(field.value, Modifier.weight(1f), style = AssisterTheme.typography.body, color = colors.textPrimary, maxLines = 1)
                        } }
                    }
                }
                if (state.target == VoiceInputTarget.Command && !state.namingProject &&
                    (state.stage == VoiceStage.Ready || state.stage == VoiceStage.Editing)) {
                    Text(VOICE_EXAMPLES, style = AssisterTheme.typography.caption, color = colors.textSecondary)
                }
                if (state.stage == VoiceStage.Candidates) state.candidates.forEach { candidate ->
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(AssisterTheme.shapes.card).background(if (state.selectedCandidateId == candidate.id) colors.surfaceSelected else colors.surfaceRaised)
                            .selectable(state.selectedCandidateId == candidate.id, role = Role.RadioButton) { onIntent(VoiceIntent.SelectCandidate(candidate.id)) }.padding(AssisterSpacing.s),
                        content = {
                        Text(candidate.title, style = AssisterTheme.typography.bodyStrong, color = colors.textPrimary)
                        Text(candidate.place, style = AssisterTheme.typography.caption, color = colors.textSecondary)
                    },
                    )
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
                    VoiceStage.Editing -> if (state.namingProject) VoiceButton("Сказать", false) { onIntent(VoiceIntent.Begin) } else VoiceButton("Быстрый ввод", false) { onIntent(VoiceIntent.TextInput) }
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
                    VoiceStage.Listening, VoiceStage.Editing -> VoiceButton(if (state.namingProject && state.stage == VoiceStage.Editing) "Создать ↵" else "Выполнить ↵", true) { onIntent(VoiceIntent.Submit) }
                    VoiceStage.ArchiveConfirmation -> VoiceButton("В архив", true) { onIntent(VoiceIntent.Confirm) }
                    VoiceStage.Candidates -> if (state.selectedCandidateId != null) VoiceButton("Подтвердить ↵", true) { onIntent(VoiceIntent.Confirm) }
                    else -> Unit
                }
            }
        },
    )
}

@Composable
private fun VoiceBatchRowEditor(
    row: VoiceBatchUiRow,
    onIntent: (VoiceIntent) -> Unit,
    colors: app.assister.core.ui.theme.AssisterColors,
) {
    val error = row.error
    Column(
        modifier = Modifier.fillMaxWidth().clip(AssisterTheme.shapes.card)
            .background(if (row.selected) colors.surfaceRaised else colors.surfaceSelected)
            .clickable { onIntent(VoiceIntent.ToggleBatchRow(row.id)) }
            .padding(AssisterSpacing.s),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs),
        content = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (row.selected) "☑" else "☐", color = colors.accentText)
                Spacer(Modifier.width(AssisterSpacing.s))
                BasicTextField(
                    value = row.title,
                    onValueChange = { onIntent(VoiceIntent.EditBatchRow(row.id, it, row.project, row.column)) },
                    modifier = Modifier.weight(1f),
                    textStyle = AssisterTheme.typography.body.copy(color = colors.textPrimary),
                    singleLine = true,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                BasicTextField(
                    value = row.project,
                    onValueChange = { onIntent(VoiceIntent.EditBatchRow(row.id, row.title, it, row.column)) },
                    modifier = Modifier.weight(1f),
                    textStyle = AssisterTheme.typography.caption.copy(color = colors.textSecondary),
                    singleLine = true,
                    decorationBox = { field -> if (row.project.isEmpty()) Text("Проект", style = AssisterTheme.typography.caption, color = colors.textMuted); field() },
                )
                BasicTextField(
                    value = row.column,
                    onValueChange = { onIntent(VoiceIntent.EditBatchRow(row.id, row.title, row.project, it)) },
                    modifier = Modifier.weight(1f),
                    textStyle = AssisterTheme.typography.caption.copy(color = colors.textSecondary),
                    singleLine = true,
                    decorationBox = { field -> if (row.column.isEmpty()) Text("Колонка", style = AssisterTheme.typography.caption, color = colors.textMuted); field() },
                )
            }
            error?.let { Text(it, style = AssisterTheme.typography.caption, color = colors.warning) }
        },
    )
}

@Composable
private fun VoiceScreenPreview(state: VoiceUiState) {
    AssisterPreview { VoiceScreen(state) {} }
}

@Composable
@Preview(name = "Проверка", widthDp = 640, heightDp = 420)
private fun VoiceScreen_CheckingPreview() = VoiceScreenPreview(previewVoiceChecking)

@Composable
@Preview(name = "Готово к записи", widthDp = 640, heightDp = 420)
private fun VoiceScreen_ReadyPreview() = VoiceScreenPreview(previewVoiceReady)

@Composable
@Preview(name = "Запрос доступа", widthDp = 640, heightDp = 420)
private fun VoiceScreen_RequestingPreview() = VoiceScreenPreview(previewVoiceRequesting)

@Composable
@Preview(name = "Запись", widthDp = 640, heightDp = 420)
private fun VoiceScreen_ListeningPreview() = VoiceScreenPreview(previewVoiceListening)

@Composable
@Preview(name = "Распознавание", widthDp = 640, heightDp = 420)
private fun VoiceScreen_FinishingPreview() = VoiceScreenPreview(previewVoiceFinishing)

@Composable
@Preview(name = "Правка текста", widthDp = 640, heightDp = 420)
private fun VoiceScreen_EditingPreview() = VoiceScreenPreview(previewVoiceEditing)

@Composable
@Preview(name = "Выбор карточки", widthDp = 640, heightDp = 420)
private fun VoiceScreen_CandidatesPreview() = VoiceScreenPreview(previewVoiceCandidates)

@Composable
@Preview(name = "Выполнение", widthDp = 640, heightDp = 420)
private fun VoiceScreen_SubmittingPreview() = VoiceScreenPreview(previewVoiceSubmitting)

@Composable
@Preview(name = "Результат", widthDp = 640, heightDp = 420)
private fun VoiceScreen_ResultPreview() = VoiceScreenPreview(previewVoiceResult)

@Composable
@Preview(name = "Недоступно", widthDp = 640, heightDp = 420)
private fun VoiceScreen_UnavailablePreview() = VoiceScreenPreview(previewVoiceUnavailable)
