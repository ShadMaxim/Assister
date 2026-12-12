package app.assister.inbox.ui.desktop

import app.assister.inbox.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.InboxColumnItem
import app.assister.inbox.ui.preview.previewInboxColumn

private object InboxColumnChoiceDimens {
    val inboxChoice = AssisterSizes.Desktop.inboxChoice
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingS = AssisterSpacing.s
    val spacingXxs = AssisterSpacing.xxs
}

@Composable
internal fun InboxColumnChoice(column: InboxColumnItem, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.item
    Box(
        modifier = modifier.heightIn(min = InboxColumnChoiceDimens.inboxChoice)
            .background(if (column.selected) colors.chipSelected else colors.surfaceSidebar, shape)
            .border(InboxColumnChoiceDimens.hairlineStroke, if (column.selected) colors.chipSelectedBorder else colors.borderStrong, shape)
            .selectable(selected = column.selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = InboxColumnChoiceDimens.spacingS, vertical = InboxColumnChoiceDimens.spacingXxs),
        contentAlignment = Alignment.Center,
        content = {
            Text(if (column.selected) "${column.title}  ✓" else column.title, style = AssisterTheme.typography.body, color = colors.textPrimary)
        },
    )
}

@Composable
@Preview(name = "Выбранная колонка", widthDp = 220)
private fun InboxColumnChoice_SelectedPreview() {
    AssisterPreview {
        InboxColumnChoice(previewInboxColumn, enabled = true, modifier = Modifier, onClick = {})
    }
}

@Composable
@Preview(name = "Недоступная колонка", widthDp = 220)
private fun InboxColumnChoice_DisabledPreview() {
    AssisterPreview {
        InboxColumnChoice(previewInboxColumn.copy(selected = false), enabled = false, modifier = Modifier, onClick = {})
    }
}

@Composable
@Preview(name = "Невыбранная колонка", widthDp = 220)
private fun InboxColumnChoice_UnselectedPreview() {
    AssisterPreview { InboxColumnChoice(previewInboxColumn.copy(selected = false), enabled = true, modifier = Modifier, onClick = {}) }
}
