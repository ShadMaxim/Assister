package app.assister.board.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import app.assister.board.api.CardDetailsItem
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

/** История действий и комментариев разворачивается отдельно от поля ввода. */
@Composable
fun CardTimelineSection(card: CardDetailsItem) {
    var expanded by rememberSaveable(card.id) { mutableStateOf(false) }
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
        Row(
            Modifier.fillMaxWidth()
                .semantics { stateDescription = if (expanded) "Развернут" else "Свернут" }
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(vertical = AssisterSpacing.s),
        ) {
            Text("ЖУРНАЛ · ${card.timeline.size}", Modifier.weight(1f), style = typography.meta, color = colors.textSecondary)
            Text(if (expanded) "скрыть" else "показать", style = typography.meta, color = colors.textSecondary)
        }
        if (expanded) {
            if (card.timeline.isEmpty()) Text("Пока нет записей", style = typography.caption, color = colors.textMuted)
            card.timeline.forEach { item ->
                key(item.id) {
                    Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                        Text("${item.source} · ${item.date}", style = typography.meta, color = colors.textMuted)
                        Text(item.text, style = if (item.isComment) typography.body else typography.caption,
                            color = if (item.isComment) colors.textPrimary else colors.textMuted)
                    }
                }
            }
        }
    }
}
