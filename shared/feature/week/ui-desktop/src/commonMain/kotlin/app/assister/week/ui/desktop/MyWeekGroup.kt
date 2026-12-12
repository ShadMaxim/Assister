package app.assister.week.ui.desktop

import app.assister.week.ui.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.MyWeekGroupItem
import app.assister.week.api.MyWeekIntent
import app.assister.week.ui.preview.previewWeekCard
import app.assister.week.ui.FridayReviewActions
import app.assister.week.ui.preview.previewWeekGroup
import kotlinx.collections.immutable.persistentListOf

private object MyWeekGroupDimens {
    val spacingXs = AssisterSpacing.xs
    val spacingS = AssisterSpacing.s
    val projectDot = AssisterSizes.Desktop.projectDot
}

@Composable
internal fun MyWeekGroup(group: MyWeekGroupItem, selectedCardId: String?, onIntent: (MyWeekIntent) -> Unit, showReview: Boolean = false) {
    val colors = AssisterTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(MyWeekGroupDimens.spacingXs)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MyWeekGroupDimens.spacingS),
            modifier = Modifier.fillMaxWidth().semantics { stateDescription = if (group.projectExpanded) "Развернут" else "Свернут" }.clickable(role = Role.Button) { onIntent(MyWeekIntent.ToggleProject(group.projectId)) }.padding(bottom = MyWeekGroupDimens.spacingXs),
            content = {
            Box(Modifier.size(MyWeekGroupDimens.projectDot).background(projectColor(group.color), CircleShape))
            Text(group.name, Modifier.weight(1f), style = AssisterTheme.typography.columnTitle, color = colors.textPrimary)
            Text(group.progress, style = AssisterTheme.typography.meta, color = colors.textMuted)
            Text(if (group.projectExpanded) "⌃" else "⌄", style = AssisterTheme.typography.body, color = colors.textSecondary)
        },
        )
        AnimatedVisibility(visible = group.projectExpanded, enter = expandVertically(), exit = shrinkVertically()) {
        Column(verticalArrangement = Arrangement.spacedBy(MyWeekGroupDimens.spacingXs)) {
        group.cards.forEach { card -> androidx.compose.runtime.key(card.id) { Column { MyWeekCardRow(card, card.id == selectedCardId, onIntent); if (showReview) FridayReviewActions(card, onIntent) } } }
        if (group.hiddenDone > 0) {
            Text(
                text = if (group.expanded) "Свернуть выполненные" else "+ ${group.hiddenDone} выполнено",
                modifier = Modifier.clickable(role = Role.Button) { onIntent(MyWeekIntent.ToggleDone(group.projectId)) }.padding(MyWeekGroupDimens.spacingS),
                style = AssisterTheme.typography.caption,
                color = colors.textMuted,
            )
        }
        }
        }
    }
}

@Composable
@Preview(name = "Выполненные свёрнуты", widthDp = 640)
private fun MyWeekGroup_CollapsedPreview() {
    AssisterPreview {
        MyWeekGroup(previewWeekGroup, previewWeekCard.id, {})
    }
}

@Composable
@Preview(name = "Выполненные раскрыты", widthDp = 640)
private fun MyWeekGroup_ExpandedPreview() {
    AssisterPreview {
        MyWeekGroup(
            group = previewWeekGroup.copy(expanded = true, cards = persistentListOf(previewWeekCard, previewWeekCard.copy(
                id = "test", title = "Прогнать тесты", isDone = true,
            ))),
            selectedCardId = null,
            onIntent = {},
        )
    }
}

@Composable
@Preview(name = "Без выполненных", widthDp = 640)
private fun MyWeekGroup_NoDonePreview() {
    AssisterPreview { MyWeekGroup(previewWeekGroup.copy(hiddenDone = 0), null, {}) }
}
