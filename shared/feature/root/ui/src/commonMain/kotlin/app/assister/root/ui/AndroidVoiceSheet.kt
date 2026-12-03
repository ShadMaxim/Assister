package app.assister.root.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.api.*

@Composable
internal fun AndroidVoiceSheet(component: VoiceComponent) {
    val state by component.uiState.collectAsState()
    Dialog(
        onDismissRequest = { component.onIntent(VoiceIntent.Dismiss) },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true),
    ) {
        AndroidVoiceSheetContent(state, component::onIntent)
    }
}

@Composable
internal fun AndroidVoiceSheetContent(state: VoiceUiState, onIntent: (VoiceIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val shape = RoundedCornerShape(topStart = AssisterSpacing.l, topEnd = AssisterSpacing.l)
    Box(Modifier.fillMaxSize().semantics { paneTitle = "Голосовая команда" }, contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().wrapContentHeight().clip(shape).background(colors.surfaceRaised)
                .border(AssisterSizes.Stroke.hairline, colors.borderStrong, shape).padding(AssisterSpacing.l),
            verticalArrangement = Arrangement.spacedBy(AssisterSpacing.m),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(state.title, Modifier.weight(1f), style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
                Text("Закрыть", Modifier.clickable(role = Role.Button) { onIntent(VoiceIntent.Dismiss) }, style = AssisterTheme.typography.caption, color = colors.textSecondary)
            }
            if (state.stage == VoiceStage.Listening || state.stage == VoiceStage.Requesting) AndroidVoiceMic(state.stage == VoiceStage.Listening)
            if (state.detail.isNotBlank()) Text(state.detail, style = AssisterTheme.typography.caption, color = colors.textSecondary)
            if (state.stage in setOf(VoiceStage.Listening, VoiceStage.Finishing, VoiceStage.Editing, VoiceStage.Candidates, VoiceStage.Result)) {
                BasicTextField(
                    value = state.text,
                    onValueChange = { onIntent(VoiceIntent.EditText(it)) },
                    readOnly = state.stage != VoiceStage.Editing,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Текст голосовой команды" },
                    textStyle = AssisterTheme.typography.body.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    decorationBox = { field -> Box(Modifier.fillMaxWidth().background(colors.bgBase, AssisterTheme.shapes.card).padding(AssisterSpacing.m)) { if (state.text.isEmpty()) Text("Скажите команду…", color = colors.textMuted); field() } },
                )
            }
            if (state.stage == VoiceStage.Candidates) state.candidates.forEach { candidate ->
                Column(
                    Modifier.fillMaxWidth().clip(AssisterTheme.shapes.card)
                        .background(if (state.selectedCandidateId == candidate.id) colors.surfaceSelected else colors.bgBase)
                        .selectable(state.selectedCandidateId == candidate.id, role = Role.RadioButton) { onIntent(VoiceIntent.SelectCandidate(candidate.id)) }
                        .padding(AssisterSpacing.m),
                ) {
                    Text(candidate.title, style = AssisterTheme.typography.bodyStrong, color = colors.textPrimary)
                    Text(candidate.place, style = AssisterTheme.typography.caption, color = colors.textSecondary)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                AndroidVoiceButton("Ввести текстом", false) { onIntent(VoiceIntent.TextInput) }
                Spacer(Modifier.weight(1f))
                if (state.stage == VoiceStage.Ready) AndroidVoiceButton("Начать", true) { onIntent(VoiceIntent.Begin) }
                if (state.stage == VoiceStage.Listening) AndroidVoiceButton("Остановить", true) { onIntent(VoiceIntent.Stop) }
                if (state.stage == VoiceStage.Editing) AndroidVoiceButton("Выполнить", true) { onIntent(VoiceIntent.Submit) }
                if (state.stage == VoiceStage.Candidates && state.selectedCandidateId != null) AndroidVoiceButton("Подтвердить", true) { onIntent(VoiceIntent.Confirm) }
            }
        }
    }
}

@Composable
private fun AndroidVoiceMic(recording: Boolean) {
    val colors = AssisterTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(AssisterSizes.Android.micButton).background(colors.accent, CircleShape), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(AssisterSizes.Android.micButton / 2)) { drawCircle(colors.onAccent, style = androidx.compose.ui.graphics.drawscope.Stroke(AssisterSizes.Stroke.progress.toPx())) }
        }
        if (recording) Canvas(Modifier.weight(1f).height(AssisterSizes.Desktop.voiceWaveHeight)) {
            repeat(18) { index ->
                val x = size.width * (index + 0.5f) / 18f
                val h = size.height * (0.25f + (index % 5) * 0.14f)
                drawLine(colors.accent, androidx.compose.ui.geometry.Offset(x, (size.height - h) / 2), androidx.compose.ui.geometry.Offset(x, (size.height + h) / 2), AssisterSizes.Stroke.progress.toPx())
            }
        }
    }
}

@Composable
private fun AndroidVoiceButton(label: String, primary: Boolean, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.control
    Text(label, Modifier.clip(shape).background(if (primary) colors.accent else colors.surfaceRaised).border(AssisterSizes.Stroke.hairline, colors.borderStrong, shape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = AssisterSpacing.m, vertical = AssisterSpacing.s), color = if (primary) colors.onAccent else colors.textPrimary, style = AssisterTheme.typography.bodyStrong)
}
