package app.assister.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

@Composable
internal fun CardEditableField(
    cardId: String,
    label: String,
    value: String,
    multiline: Boolean,
    saving: Boolean,
    error: Boolean,
    onSave: (String) -> Unit,
    onReturnFocus: () -> Unit,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    var editing by rememberSaveable(cardId) { mutableStateOf(false) }
    var draft by rememberSaveable(cardId) { mutableStateOf("") }
    var submitted by rememberSaveable(cardId) { mutableStateOf<String?>(null) }
    var invalid by rememberSaveable(cardId) { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    LaunchedEffect(editing) { if (editing && !saving) fieldFocus.requestFocus() }
    LaunchedEffect(value, saving, error, submitted) {
        if (submitted != null && !saving && !error && submitted == value) {
            editing = false; submitted = null
        }
    }
    fun save() {
        if (saving) return
        val next = if (multiline) draft else draft.trim()
        if (!multiline && next.isEmpty()) { invalid = true; return }
        invalid = false
        submitted = next
        onSave(next)
    }
    fun cancel() { if (!saving) { editing = false; submitted = null; invalid = false; onReturnFocus() } }
    Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
        if (multiline) Text("описание", style = typography.caption, color = colors.textMuted)
        if (!editing) {
            Text(value.ifEmpty { "Добавить описание" }, Modifier.fillMaxWidth()
                .semantics { contentDescription = "Изменить $label" }
                .clickable(role = Role.Button) { draft = value; submitted = null; invalid = false; editing = true },
                style = if (multiline) typography.body else typography.panelTitle,
                color = if (value.isEmpty()) colors.textMuted else colors.textPrimary)
        } else {
            BasicTextField(value = draft, onValueChange = { draft = it; invalid = false; submitted = null }, enabled = !saving,
                singleLine = !multiline, textStyle = (if (multiline) typography.body else typography.panelTitle).copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth().then(if (multiline) Modifier.heightIn(min = AssisterSizes.Desktop.navItem * 3) else Modifier)
                    .focusRequester(fieldFocus).semantics { contentDescription = "Поле: $label" }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) false else when {
                            event.key == Key.Escape -> { cancel(); true }
                            event.key == Key.Enter && !multiline -> { save(); true }
                            else -> false
                        }
                    }.background(colors.surfaceRaised, AssisterTheme.shapes.control)
                    .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.control)
                    .padding(AssisterSpacing.m))
            if (invalid) Text("Введите непустой заголовок.", style = typography.caption, color = colors.danger)
            if (error && submitted != null) Text("Не удалось сохранить $label. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
            Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
                Text("Сохранить", Modifier.semantics { contentDescription = "Сохранить $label" }
                    .clickable(enabled = !saving, role = Role.Button, onClick = ::save).padding(AssisterSpacing.xs),
                    style = typography.caption, color = colors.textPrimary)
                Text("Отмена", Modifier.semantics { contentDescription = "Отменить $label" }
                    .clickable(enabled = !saving, role = Role.Button, onClick = ::cancel).padding(AssisterSpacing.xs),
                    style = typography.caption, color = colors.textMuted)
            }
        }
    }
}
