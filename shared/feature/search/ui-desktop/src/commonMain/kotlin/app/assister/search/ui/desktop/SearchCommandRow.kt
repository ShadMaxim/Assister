package app.assister.search.ui.desktop

import app.assister.search.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.search.api.SearchCommand
import app.assister.search.api.SearchCommandItem
import app.assister.search.ui.preview.previewSearch

private object SearchCommandRowDimens {
    val searchFooter = AssisterSizes.Desktop.searchFooter
    val spacingM = AssisterSpacing.m
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingColumnInset = AssisterSpacing.columnInset
}

@Composable
internal fun SearchCommandRow(
    item: SearchCommandItem,
    focused: Boolean,
    saving: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val shortcut = when (item.command) {
        SearchCommand.ToggleDone -> "X"
        SearchCommand.MoveNext -> "⇧→"
        SearchCommand.EditDeadline -> "D"
        SearchCommand.Open -> "↵"
    }
    Row(
        modifier = modifier.fillMaxWidth().height(SearchCommandRowDimens.searchFooter)
            .clip(AssisterTheme.shapes.control)
            .background(if (focused) colors.surfaceSelected else colors.surfaceRaised)
            .semantics { if (saving) disabled() }
            .clickable(role = Role.Button) { if (!saving) onClick() }
            .padding(horizontal = SearchCommandRowDimens.spacingM),
        verticalAlignment = Alignment.CenterVertically,
        content = {
            Text(
                text = item.label,
                modifier = Modifier.weight(1f),
                style = typography.body,
                color = if (saving) colors.textMuted else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = shortcut,
                modifier = Modifier.border(SearchCommandRowDimens.hairlineStroke, colors.borderDefault, AssisterTheme.shapes.tag)
                    .padding(horizontal = SearchCommandRowDimens.spacingColumnInset),
                style = typography.meta,
                color = colors.textMuted,
            )
        },
    )
}

@Composable
@Preview(name = "Команда в фокусе", widthDp = 680)
private fun SearchCommandRow_FocusedPreview() {
    AssisterPreview {
        SearchCommandRow(previewSearch.commands[0], focused = true, saving = false, modifier = Modifier, onClick = {})
    }
}

@Composable
@Preview(name = "Команда выполняется", widthDp = 680)
private fun SearchCommandRow_SavingPreview() {
    AssisterPreview {
        SearchCommandRow(previewSearch.commands[1], focused = false, saving = true, modifier = Modifier, onClick = {})
    }
}

@Composable
@Preview(name = "Обычная команда", widthDp = 680)
private fun SearchCommandRow_DefaultPreview() {
    AssisterPreview { SearchCommandRow(previewSearch.commands[2], focused = false, saving = false, modifier = Modifier, onClick = {}) }
}
