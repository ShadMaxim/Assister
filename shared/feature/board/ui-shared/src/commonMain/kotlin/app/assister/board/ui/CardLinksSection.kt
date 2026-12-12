package app.assister.board.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.BoardIntent
import app.assister.board.api.CardDetailsItem
import app.assister.board.ui.preview.previewCardDetails
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.domain.api.link.isValidWebAddress
import kotlinx.collections.immutable.persistentListOf

private object CardLinksSectionDimens {
    val spacingS = AssisterSpacing.s
    val spacingXs = AssisterSpacing.xs
    val spacingM = AssisterSpacing.m
}

@Composable
fun CardLinksSection(card: CardDetailsItem, onIntent: (BoardIntent) -> Unit, returnFocus: () -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val uriHandler = LocalUriHandler.current
    var editing by rememberSaveable(card.id) { mutableStateOf<String?>(null) }
    var title by rememberSaveable(card.id) { mutableStateOf("") }
    var url by rememberSaveable(card.id) { mutableStateOf("") }
    var invalidTitle by rememberSaveable(card.id) { mutableStateOf(false) }
    var invalidUrl by rememberSaveable(card.id) { mutableStateOf(false) }
    var submittedTitle by rememberSaveable(card.id) { mutableStateOf<String?>(null) }
    var submittedUrl by rememberSaveable(card.id) { mutableStateOf<String?>(null) }
    var submittedVersion by rememberSaveable(card.id) { mutableStateOf<Int?>(null) }
    var openError by rememberSaveable(card.id) { mutableStateOf<String?>(null) }
    val titleFocus = remember { FocusRequester() }
    val selected = card.links.firstOrNull { it.id == editing }
    val busy = if (editing == NEW_LINK) card.linkAdding else selected?.busy == true
    val saveError = if (editing == NEW_LINK) card.linkAddError else selected?.error == true
    LaunchedEffect(editing) { if (editing != null && !busy) titleFocus.requestFocus() }
    LaunchedEffect(card.linkAddVersion, card.links, card.linkAdding, submittedVersion, submittedTitle, submittedUrl) {
        if (editing == NEW_LINK && submittedVersion != null && card.linkAddVersion > submittedVersion!!) {
            editing = null; submittedVersion = null
        } else if (editing != null && editing != NEW_LINK && submittedTitle != null && selected != null && !selected.busy && !selected.error &&
            selected.title == submittedTitle && selected.url == submittedUrl) {
            editing = null; submittedTitle = null; submittedUrl = null
        }
    }
    fun start(id: String, initialTitle: String, initialUrl: String) {
        title = initialTitle; url = initialUrl; invalidTitle = false; invalidUrl = false
        submittedTitle = null; submittedUrl = null; submittedVersion = null; editing = id
    }
    fun cancel() { if (!busy) { editing = null; submittedTitle = null; submittedUrl = null; submittedVersion = null; returnFocus() } }
    fun save() {
        if (busy) return
        val cleanTitle = title.trim(); val cleanUrl = url.trim()
        invalidTitle = cleanTitle.isEmpty(); invalidUrl = !isValidWebAddress(cleanUrl)
        if (invalidTitle || invalidUrl) return
        if (editing == NEW_LINK) { submittedVersion = card.linkAddVersion; onIntent(BoardIntent.AddCardLink(card.id, cleanTitle, cleanUrl)) }
        else editing?.let { id -> submittedTitle = cleanTitle; submittedUrl = cleanUrl; onIntent(BoardIntent.EditCardLink(id, cleanTitle, cleanUrl)) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(CardLinksSectionDimens.spacingS)) {
        Text("ССЫЛКИ", style = typography.meta, color = colors.textMuted)
        card.links.forEach { link ->
            androidx.compose.runtime.key(link.id) {
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CardLinksSectionDimens.spacingS)) {
                        Text(
                            text = link.title,
                            modifier = Modifier.weight(1f).semantics { contentDescription = "Открыть ссылку ${link.title}" }
                                .clickable(role = Role.Button) {
                                    openError = try {
                                        if (!isValidWebAddress(link.url)) "Некорректный адрес ссылки." else { uriHandler.openUri(link.url); null }
                                    } catch (_: Exception) { "Не удалось открыть ссылку." }
                                }.padding(vertical = CardLinksSectionDimens.spacingXs),
                            style = typography.body,
                            color = colors.accent,
                        )
                        Text(
                            text = "Изменить",
                            modifier = Modifier.semantics { contentDescription = "Изменить ссылку ${link.title}" }
                                .clickable(enabled = !link.busy, role = Role.Button) { start(link.id, link.title, link.url) }.padding(CardLinksSectionDimens.spacingXs),
                            style = typography.caption,
                            color = colors.textMuted,
                        )
                        Text(
                            text = "×",
                            modifier = Modifier.semantics { contentDescription = "Удалить ссылку ${link.title}" }
                                .clickable(enabled = !link.busy, role = Role.Button) { onIntent(BoardIntent.DeleteCardLink(link.id)) }.padding(CardLinksSectionDimens.spacingXs),
                            style = typography.body,
                            color = colors.textMuted,
                        )
                    }
                    if (link.error && editing != link.id) Text("Не удалось изменить ссылку. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
                }
            }
        }
        openError?.let { Text(it, style = typography.caption, color = colors.danger) }
        if (editing == null) {
            Text("+ ссылка", Modifier.clickable(role = Role.Button) { start(NEW_LINK, "", "") }.padding(CardLinksSectionDimens.spacingXs), style = typography.caption, color = colors.textMuted)
        } else {
            AssisterTextField(
                value = title,
                onValueChange = { if (!busy) { title = it; invalidTitle = false; submittedTitle = null; submittedVersion = null } },
                placeholder = "Название ссылки",
                onSubmit = ::save,
                modifier = Modifier.fillMaxWidth().focusRequester(titleFocus).semantics { contentDescription = "Название ссылки" }.onPreviewKeyEvent { event ->
                    if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) { cancel(); true } else false
                },
            )
            if (invalidTitle) Text("Введите название ссылки.", style = typography.caption, color = colors.danger)
            AssisterTextField(
                value = url,
                onValueChange = { if (!busy) { url = it; invalidUrl = false; submittedUrl = null; submittedVersion = null } },
                placeholder = "https://…",
                onSubmit = ::save,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Адрес ссылки" }.onPreviewKeyEvent { event ->
                    if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) { cancel(); true } else false
                },
            )
            if (invalidUrl) Text("Введите полный адрес HTTP или HTTPS.", style = typography.caption, color = colors.danger)
            if (saveError && (submittedTitle != null || submittedVersion != null)) Text("Не удалось сохранить ссылку. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
            Row(horizontalArrangement = Arrangement.spacedBy(CardLinksSectionDimens.spacingM)) {
                Text("Сохранить", Modifier.semantics { contentDescription = "Сохранить ссылку" }.clickable(enabled = !busy, role = Role.Button, onClick = ::save).padding(CardLinksSectionDimens.spacingXs), style = typography.caption, color = colors.textPrimary)
                Text("Отмена", Modifier.clickable(enabled = !busy, role = Role.Button, onClick = ::cancel).padding(CardLinksSectionDimens.spacingXs), style = typography.caption, color = colors.textMuted)
            }
        }
    }
}

private const val NEW_LINK = "__new_link__"

@Composable
@Preview(name = "Ссылки", widthDp = 355)
private fun CardLinksSection_LinksPreview() {
    AssisterPreview {
        CardLinksSection(previewCardDetails, {}, {})
    }
}

@Composable
@Preview(name = "Без ссылок", widthDp = 355)
private fun CardLinksSection_EmptyPreview() {
    AssisterPreview {
        CardLinksSection(previewCardDetails.copy(links = persistentListOf()), {}, {})
    }
}

@Composable
@Preview(name = "Ошибка", widthDp = 355)
private fun CardLinksSection_ErrorPreview() {
    AssisterPreview {
        CardLinksSection(previewCardDetails.copy(links = persistentListOf(previewCardDetails.links.first().copy(error = true))), {}, {})
    }
}

@Composable
@Preview(name = "Добавление ссылки", widthDp = 355)
private fun CardLinksSection_AddingPreview() {
    AssisterPreview { CardLinksSection(previewCardDetails.copy(linkAdding = true), {}, {}) }
}

@Composable
@Preview(name = "Ошибка добавления", widthDp = 355)
private fun CardLinksSection_AddErrorPreview() {
    AssisterPreview { CardLinksSection(previewCardDetails.copy(linkAddError = true), {}, {}) }
}

@Composable
@Preview(name = "Ссылка сохраняется", widthDp = 355)
private fun CardLinksSection_BusyPreview() {
    AssisterPreview { CardLinksSection(previewCardDetails.copy(links = persistentListOf(previewCardDetails.links.first().copy(busy = true))), {}, {}) }
}
