package app.assister.weekarchive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.weekarchive.api.WeekArchiveItem

/** Выбор из недель, в которых есть архивные карточки. */
@Composable
fun ArchiveWeekPicker(weeks: List<WeekArchiveItem>, selectedWeek: String?, onSelectWeek: (String) -> Unit, modifier: Modifier = Modifier) {
    if (weeks.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = AssisterTheme.colors
    val current = weeks.firstOrNull { it.start == selectedWeek }
    Box(modifier) {
        Text(
            text = "${current?.dates ?: "Выбрать неделю"} ▾",
            modifier = Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.item)
                .border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.item)
                .clickable(role = Role.Button) { expanded = true }.padding(AssisterSpacing.m),
            color = colors.textPrimary,
            style = AssisterTheme.typography.bodyStrong,
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, containerColor = colors.surfaceRaised) {
            weeks.forEach { week ->
                DropdownMenuItem(
                    text = { Text(week.dates, color = if (week.start == selectedWeek) colors.accent else colors.textPrimary, style = AssisterTheme.typography.body) },
                    onClick = { expanded = false; if (week.start != selectedWeek) onSelectWeek(week.start) },
                )
            }
        }
    }
}
