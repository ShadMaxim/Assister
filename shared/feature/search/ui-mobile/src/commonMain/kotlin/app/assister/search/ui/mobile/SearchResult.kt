package app.assister.search.ui.mobile

import app.assister.search.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.search.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.search.ui.preview.previewArchivedSearchItem
import app.assister.search.ui.preview.previewSearchItem

@Composable
internal fun SearchResult(item: SearchItem, selected: Boolean, enabled: Boolean, onIntent: (SearchIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val title = buildAnnotatedString {
        append(item.title)
        val style = SpanStyle(background = colors.accentHighlight, color = colors.accentText)
        item.titleMatches.forEach { range -> addStyle(style, range.first, range.last + 1) }
    }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.micButton)
            .background(if (selected) colors.surfaceSelected else colors.bgBase),
        verticalAlignment = Alignment.CenterVertically,
        content = {
        Row(
            modifier = Modifier.weight(1f).heightIn(min = AssisterSizes.Android.micButton).clickable(enabled = enabled, role = Role.Button) { onIntent(SearchIntent.SelectItem(item.id)) }
                .padding(start = AssisterSpacing.xl, end = AssisterSpacing.s),
            horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.l),
            verticalAlignment = Alignment.CenterVertically,
            content = {
            Box(Modifier.size(AssisterSizes.Desktop.projectDot).background(item.projectColor?.let { colors.projects.all[it.ordinal] } ?: colors.textMuted, AssisterTheme.shapes.tag))
            Column(Modifier.weight(1f).padding(vertical = AssisterSpacing.s)) {
                Text(title, style = AssisterTheme.typography.body, color = if (item.isDone) colors.textDone else colors.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(item.metadata, style = AssisterTheme.typography.meta, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        )
        Box(
            modifier = Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Команды для ${item.title}" }
                .clickable(enabled = enabled, role = Role.Button) { onIntent(SearchIntent.SelectItem(item.id)) },
            contentAlignment = Alignment.Center,
            content = {
            Text("⋮", style = AssisterTheme.typography.bodyStrong, color = colors.textSecondary)
        },
        )
    },
    )
}

@Composable
private fun SearchResultPreview(item: SearchItem = previewSearchItem, selected: Boolean = false, enabled: Boolean = true) {
    AssisterMobilePreview { SearchResult(item, selected, enabled) {} }
}

@Composable
@Preview(name = "Карточка", widthDp = 412)
private fun SearchResult_CardPreview() = SearchResultPreview()

@Composable
@Preview(name = "Выбранная", widthDp = 412)
private fun SearchResult_SelectedPreview() = SearchResultPreview(selected = true)

@Composable
@Preview(name = "Выполненная в архиве", widthDp = 412)
private fun SearchResult_DonePreview() = SearchResultPreview(previewArchivedSearchItem)

@Composable
@Preview(name = "Проект без цвета", widthDp = 412)
private fun SearchResult_ProjectPreview() = SearchResultPreview(previewSearchItem.copy(id = "android", title = "Android", metadata = "Проект · 12 карточек", isProject = true, projectColor = null))

@Composable
@Preview(name = "Недоступна", widthDp = 412)
private fun SearchResult_DisabledPreview() = SearchResultPreview(enabled = false)
