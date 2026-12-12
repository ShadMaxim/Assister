package app.assister.week.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.FridayReviewGroupItem
import app.assister.week.api.MyWeekCardItem
import app.assister.week.api.MyWeekIntent
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.week.ui.preview.previewFridayReviewGroup
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun ReviewProject(group: FridayReviewGroupItem, onIntent: (MyWeekIntent) -> Unit, compact: Boolean, onSplit: (MyWeekCardItem) -> Unit) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingS)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingS)) {
            Box(Modifier.size(FridayReviewDimens.projectDot).background(projectColor(group.color), CircleShape))
            Text(group.name, style = type.bodyStrong, color = colors.textPrimary)
        }
        val done = group.cards.filter { it.isDone }
        val transitioning = group.cards.filterNot { it.isDone }
        if (done.isNotEmpty()) {
            Text("ГОТОВЫ К АРХИВУ · ${done.size}", style = type.meta, color = colors.textMuted)
            done.forEach { ReviewCard(it, onIntent, compact, onSplit = onSplit) }
        }
        if (transitioning.isNotEmpty()) {
            Text("ПЕРЕХОДЯТ · ${transitioning.size}", style = type.meta, color = colors.textMuted)
            transitioning.forEach { ReviewCard(it, onIntent, compact, onSplit = onSplit) }
        }
        HorizontalDivider(thickness = FridayReviewDimens.hairline, color = colors.borderDefault)
    }
}

@Composable
@Preview(name = "Готовые и переходящие", widthDp = 720)
private fun ReviewProject_ContentPreview() {
    AssisterPreview { ReviewProject(previewFridayReviewGroup, {}, compact = false) {} }
}

@Composable
@Preview(name = "Только готовые", widthDp = 720)
private fun ReviewProject_DonePreview() {
    AssisterPreview { ReviewProject(previewFridayReviewGroup.copy(cards = persistentListOf(previewFridayReviewGroup.cards.first())), {}, compact = false) {} }
}
