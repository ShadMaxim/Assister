package app.assister.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.assister.core.ui.theme.AssisterSizes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import app.assister.core.ui.theme.AssisterSpacing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.assister.core.resources.Res
import app.assister.core.resources.common_cancel
import org.jetbrains.compose.resources.stringResource
import app.assister.core.time.CardDeadlineInput
import app.assister.core.time.formatCardDeadlineInput
import app.assister.core.time.parseCardDeadlineInput
import app.assister.core.ui.theme.AssisterTheme
import kotlin.time.Instant
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime

/** Выбор одной даты и необязательного времени; формат значения совпадает с ручным вводом. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeadlinePickerButton(value: String, onValueChange: (String) -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier, label: String = "Дедлайн") {
    var open by rememberSaveable { mutableStateOf(false) }
    val colors = AssisterTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.control)
            .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.control)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button) { open = true }
            .padding(horizontal = AssisterSpacing.m, vertical = AssisterSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        content = {
            Text(
                text = value.ifBlank { "ДД.ММ.ГГГГ" },
                modifier = Modifier.weight(1f),
                style = AssisterTheme.typography.body,
                color = if (value.isBlank()) colors.textMuted else colors.textPrimary,
            )
            Canvas(Modifier.size(AssisterSizes.Android.checkbox)) {
                val stroke = size.minDimension * .09f
                drawRoundRect(
                    color = colors.accent,
                    topLeft = Offset(stroke, size.height * .18f),
                    size = Size(size.width - 2 * stroke, size.height * .75f),
                    style = Stroke(stroke),
                )
                drawLine(colors.accent, Offset(stroke, size.height * .4f), Offset(size.width - stroke, size.height * .4f), stroke)
                drawLine(colors.accent, Offset(size.width * .3f, 0f), Offset(size.width * .3f, size.height * .28f), stroke)
                drawLine(colors.accent, Offset(size.width * .7f, 0f), Offset(size.width * .7f, size.height * .28f), stroke)
            }
        },
    )
    if (!open) return
    val initial = remember { parseCardDeadlineInput(value) }
    val dateState = rememberDatePickerState(initialSelectedDateMillis = initial?.date?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds())
    var chosenTime by remember { mutableStateOf(initial?.time) }
    var choosingTime by rememberSaveable { mutableStateOf(false) }
    if (choosingTime) {
        val timeState = rememberTimePickerState(initialHour = chosenTime?.hour ?: 12, initialMinute = chosenTime?.minute ?: 0, is24Hour = true)
        AlertDialog(
            onDismissRequest = { choosingTime = false },
            title = { Text("Время дедлайна") },
            text = { TimePicker(state = timeState) },
            confirmButton = { TextButton(onClick = { chosenTime = LocalTime(timeState.hour, timeState.minute); choosingTime = false }) { Text("Готово") } },
            dismissButton = { TextButton(onClick = { choosingTime = false }) { Text(stringResource(Res.string.common_cancel)) } },
        )
    } else {
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(
                    enabled = dateState.selectedDateMillis != null,
                    onClick = {
                        val millis = dateState.selectedDateMillis ?: return@TextButton
                        val date = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.UTC).date
                        onValueChange(formatCardDeadlineInput(CardDeadlineInput(date, chosenTime)))
                        open = false
                    },
                    content = { Text("Выбрать") },
                )
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(Res.string.common_cancel)) } },
            content = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row {
                        TextButton(onClick = { choosingTime = true }) { Text(chosenTime?.let { "Время: ${it.toString().take(5)}" } ?: "Добавить время") }
                        if (chosenTime != null) TextButton(onClick = { chosenTime = null }) { Text("Без времени") }
                    }
                    Text("Время указано в часовом поясе аккаунта", Modifier.padding(horizontal = AssisterSpacing.l), style = AssisterTheme.typography.caption)
                    DatePicker(state = dateState, showModeToggle = false, title = { Text("Дата дедлайна", Modifier.padding(horizontal = AssisterSpacing.l, vertical = AssisterSpacing.s), style = AssisterTheme.typography.screenTitle) })
                }
            },
        )
    }
}
