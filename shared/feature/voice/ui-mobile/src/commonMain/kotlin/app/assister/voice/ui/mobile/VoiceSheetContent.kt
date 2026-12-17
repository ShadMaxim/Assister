package app.assister.voice.ui.mobile

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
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
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun VoiceSheetContent(state: VoiceUiState, onIntent: (VoiceIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val shape = RoundedCornerShape(topStart = AssisterSpacing.l, topEnd = AssisterSpacing.l)
    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().semantics { paneTitle = "Голосовая команда" }, contentAlignment = Alignment.BottomCenter) {
        Column(
            modifier = Modifier.fillMaxWidth().wrapContentHeight().clip(shape).background(colors.surfaceRaised)
                .border(AssisterSizes.Stroke.hairline, colors.borderStrong, shape).padding(AssisterSpacing.l),
            verticalArrangement = Arrangement.spacedBy(AssisterSpacing.m),
            content = {
                Column(
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(AssisterSpacing.m),
                    content = {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(state.title, Modifier.weight(1f), style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
                            Text("Закрыть", Modifier.clickable(role = Role.Button) { onIntent(VoiceIntent.Dismiss) }, style = AssisterTheme.typography.caption, color = colors.textSecondary)
                        }
                        if (state.stage == VoiceStage.Listening || state.stage == VoiceStage.Requesting) VoiceMic(state.stage == VoiceStage.Listening)
                        if (state.detail.isNotBlank()) Text(state.detail, style = AssisterTheme.typography.caption, color = colors.textSecondary)
                        if (state.stage in setOf(VoiceStage.Listening, VoiceStage.Finishing, VoiceStage.Editing, VoiceStage.Candidates, VoiceStage.Result)) {
                            BasicTextField(
                                value = state.text,
                                onValueChange = { onIntent(VoiceIntent.EditText(it)) },
                                readOnly = state.stage != VoiceStage.Editing,
                                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Текст голосовой команды" },
                                textStyle = AssisterTheme.typography.body.copy(color = colors.textPrimary),
                                cursorBrush = SolidColor(colors.accent),
                                decorationBox = { field -> Box(Modifier.fillMaxWidth().background(colors.bgBase, AssisterTheme.shapes.card).padding(AssisterSpacing.m)) { if (state.text.isEmpty()) Text(if (state.namingProject) "Название проекта" else "Скажите команду…", color = colors.textMuted); field() } },
                            )
                        }
                        if (state.target == VoiceInputTarget.Command && !state.namingProject &&
                            (state.stage == VoiceStage.Ready || state.stage == VoiceStage.Editing)) {
                            Text(VOICE_EXAMPLES, style = AssisterTheme.typography.caption, color = colors.textSecondary)
                        }
                        if (state.stage == VoiceStage.Candidates) state.candidates.forEach { candidate ->
                            Column(
                                modifier = Modifier.fillMaxWidth().clip(AssisterTheme.shapes.card)
                                    .background(if (state.selectedCandidateId == candidate.id) colors.surfaceSelected else colors.bgBase)
                                    .selectable(state.selectedCandidateId == candidate.id, role = Role.RadioButton) { onIntent(VoiceIntent.SelectCandidate(candidate.id)) }
                                    .padding(AssisterSpacing.m),
                                content = {
                                    Text(candidate.title, style = AssisterTheme.typography.bodyStrong, color = colors.textPrimary)
                                    Text(candidate.place, style = AssisterTheme.typography.caption, color = colors.textSecondary)
                                },
                            )
                        }
                    },
                )
                if (state.stage == VoiceStage.Editing && !state.namingProject && state.target == VoiceInputTarget.Command) {
                    VoiceButton("Сказать заново", false) { onIntent(VoiceIntent.Begin) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    when {
                        state.stage == VoiceStage.Editing && state.namingProject -> VoiceButton("Сказать", false) { onIntent(VoiceIntent.Begin) }
                        state.stage == VoiceStage.ArchiveConfirmation -> VoiceButton("Отмена", false) { onIntent(VoiceIntent.Dismiss) }
                        state.stage == VoiceStage.Candidates -> VoiceButton("Изменить", false) { onIntent(VoiceIntent.Edit) }
                        state.stage == VoiceStage.Result -> VoiceButton("Готово", false) { onIntent(VoiceIntent.Dismiss) }
                        !state.namingProject -> VoiceButton("Ввести текстом", false) { onIntent(VoiceIntent.TextInput) }
                    }
                    Spacer(Modifier.weight(1f))
                    if (state.stage == VoiceStage.Result && state.target == VoiceInputTarget.Command) {
                        VoiceButton("Сказать заново", true) { onIntent(VoiceIntent.Begin) }
                    }
                    if (state.stage == VoiceStage.ArchiveConfirmation) VoiceButton("В архив", true) { onIntent(VoiceIntent.Confirm) }
                    if (state.stage == VoiceStage.Ready) VoiceButton("Начать", true) { onIntent(VoiceIntent.Begin) }
                    if (state.stage == VoiceStage.Listening) VoiceButton("Остановить", true) { onIntent(VoiceIntent.Stop) }
                    if (state.stage == VoiceStage.Editing) VoiceButton(if (state.namingProject) "Создать" else "Выполнить", true) { onIntent(VoiceIntent.Submit) }
                    if (state.stage == VoiceStage.Candidates && state.selectedCandidateId != null) VoiceButton("Подтвердить", true) { onIntent(VoiceIntent.Confirm) }
                }
            },
        )
    }
}

@Composable
private fun VoiceSheetContentPreview(state: VoiceUiState) {
    AssisterMobilePreview { VoiceSheetContent(state) {} }
}

@Composable
@Preview(name = "Проверка", widthDp = 412, heightDp = 915)
private fun VoiceSheetContent_CheckingPreview() = VoiceSheetContentPreview(previewVoiceChecking)

@Composable
@Preview(name = "Готово к записи", widthDp = 412, heightDp = 915)
private fun VoiceSheetContent_ReadyPreview() = VoiceSheetContentPreview(previewVoiceReady)

@Composable
@Preview(name = "Запрос доступа", widthDp = 412, heightDp = 915)
private fun VoiceSheetContent_RequestingPreview() = VoiceSheetContentPreview(previewVoiceRequesting)

@Composable
@Preview(name = "Запись", widthDp = 412, heightDp = 915)
private fun VoiceSheetContent_ListeningPreview() = VoiceSheetContentPreview(previewVoiceListening)

@Composable
@Preview(name = "Распознавание", widthDp = 412, heightDp = 915)
private fun VoiceSheetContent_FinishingPreview() = VoiceSheetContentPreview(previewVoiceFinishing)

@Composable
@Preview(name = "Правка текста", widthDp = 412, heightDp = 915)
private fun VoiceSheetContent_EditingPreview() = VoiceSheetContentPreview(previewVoiceEditing)

@Composable
@Preview(name = "Выбор карточки", widthDp = 412, heightDp = 915)
private fun VoiceSheetContent_CandidatesPreview() = VoiceSheetContentPreview(previewVoiceCandidates)

@Composable
@Preview(name = "Выполнение", widthDp = 412, heightDp = 915)
private fun VoiceSheetContent_SubmittingPreview() = VoiceSheetContentPreview(previewVoiceSubmitting)

@Composable
@Preview(name = "Результат", widthDp = 412, heightDp = 915)
private fun VoiceSheetContent_ResultPreview() = VoiceSheetContentPreview(previewVoiceResult)

@Composable
@Preview(name = "Недоступно", widthDp = 412, heightDp = 915)
private fun VoiceSheetContent_UnavailablePreview() = VoiceSheetContentPreview(previewVoiceUnavailable)
