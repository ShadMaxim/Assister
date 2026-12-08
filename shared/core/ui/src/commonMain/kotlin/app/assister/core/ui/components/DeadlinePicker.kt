package app.assister.core.ui.components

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
fun DeadlinePickerButton(value: String, onValueChange: (String) -> Unit, enabled: Boolean = true) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = true }, enabled = enabled) { Text("Выбрать дату и время") }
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
            dismissButton = { TextButton(onClick = { choosingTime = false }) { Text("Отмена") } },
        )
    } else {
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(enabled = dateState.selectedDateMillis != null, onClick = {
                    val millis = dateState.selectedDateMillis ?: return@TextButton
                    val date = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.UTC).date
                    onValueChange(formatCardDeadlineInput(CardDeadlineInput(date, chosenTime)))
                    open = false
                }) { Text("Выбрать") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Отмена") } },
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row {
                    TextButton(onClick = { choosingTime = true }) { Text(chosenTime?.let { "Время: ${it.toString().take(5)}" } ?: "Добавить время") }
                    if (chosenTime != null) TextButton(onClick = { chosenTime = null }) { Text("Без времени") }
                }
                Text("Время указано в часовом поясе аккаунта", Modifier.padding(horizontal = AssisterSpacing.l), style = AssisterTheme.typography.caption)
                DatePicker(state = dateState, title = { Text("Дата дедлайна", Modifier.padding(horizontal = AssisterSpacing.l, vertical = AssisterSpacing.s), style = AssisterTheme.typography.screenTitle) })
            }
        }
    }
}
