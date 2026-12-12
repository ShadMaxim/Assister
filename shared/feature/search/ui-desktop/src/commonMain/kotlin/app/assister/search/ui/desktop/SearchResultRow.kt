package app.assister.search.ui.desktop

import app.assister.search.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.search.api.SearchItem
import app.assister.search.ui.preview.previewSearchItem

private object SearchResultRowDimens {
    val searchResult = AssisterSizes.Desktop.searchResult
    val spacingM = AssisterSpacing.m
    val projectDot = AssisterSizes.Desktop.projectDot
}

@Composable
internal fun SearchResultRow(item: SearchItem, selected: Boolean, enabled: Boolean, onOpen: () -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val title = buildAnnotatedString {
        append(item.title)
        val highlight = SpanStyle(background = colors.accentHighlight, color = colors.accentText)
        item.titleMatches.forEach { range -> addStyle(highlight, range.first, range.last + 1) }
    }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = SearchResultRowDimens.searchResult)
            .clip(AssisterTheme.shapes.control)
            .background(if (selected) colors.surfaceSelected else colors.surfaceRaised)
            .selectable(selected, enabled = enabled, role = Role.Button, onClick = onOpen).padding(horizontal = SearchResultRowDimens.spacingM),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SearchResultRowDimens.spacingM),
        content = {
            Box(Modifier.size(SearchResultRowDimens.projectDot).background(
                item.projectColor?.let { colors.projects.all[it.ordinal] } ?: colors.textMuted, AssisterTheme.shapes.tag,
            ))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = typography.body,
                    color = if (item.isDone) colors.textDone else colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(item.metadata, style = typography.meta, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (selected) Text("↵ открыть", style = typography.meta, color = colors.accent)
        },
    )
}

@Composable
@Preview(name = "Выбранный результат", widthDp = 680)
private fun SearchResultRow_SelectedPreview() {
    AssisterPreview {
        SearchResultRow(previewSearchItem, selected = true, enabled = true, onOpen = {})
    }
}

@Composable
@Preview(name = "Выполненная карточка", widthDp = 680)
private fun SearchResultRow_DonePreview() {
    AssisterPreview {
        SearchResultRow(previewSearchItem.copy(isDone = true), selected = false, enabled = true, onOpen = {})
    }
}

@Composable
@Preview(name = "Обычный результат", widthDp = 680)
private fun SearchResultRow_DefaultPreview() {
    AssisterPreview { SearchResultRow(previewSearchItem, selected = false, enabled = true, onOpen = {}) }
}

@Composable
@Preview(name = "Проект без цвета", widthDp = 680)
private fun SearchResultRow_ProjectPreview() {
    AssisterPreview { SearchResultRow(previewSearchItem.copy(title = "Android", titleMatches = kotlinx.collections.immutable.persistentListOf(), metadata = "Проект", isProject = true, projectColor = null), selected = false, enabled = true, onOpen = {}) }
}

@Composable
@Preview(name = "Недоступный", widthDp = 680)
private fun SearchResultRow_DisabledPreview() {
    AssisterPreview { SearchResultRow(previewSearchItem, selected = false, enabled = false, onOpen = {}) }
}
