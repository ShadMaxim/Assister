package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import app.assister.board.api.*
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.domain.api.link.isValidWebAddress
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CardLinksUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun validatesAddresses() {
        listOf("https://example.com/path?q=1", "http://localhost:8080", "https://[::1]/").forEach { assertTrue(isValidWebAddress(it), it) }
        listOf("", "example.com", "javascript:alert(1)", "file:///tmp/a", "https://", "https://user@example.com/", "https://example.com:99999", "https://exa mple.com").forEach { assertFalse(isValidWebAddress(it), it) }
    }
    @Test fun createEditOpenAndFailureAreHandled() {
        var card by mutableStateOf(CardDetailsItem("card", "Задача", "Проект", "Текущая", false, "one"))
        var failSave = true
        var failOpen = false
        var opened: String? = null
        val intents = mutableListOf<BoardIntent>()
        val handler = object : UriHandler { override fun openUri(uri: String) { if (failOpen) error("failed"); opened = uri } }
        val scene = ImageComposeScene(width = 1000, height = 720, density = Density(1f)) {
            val board = BoardItem("Проект", "0/1", persistentListOf(ColumnItem("one", "Текущая", "0/1", 0f, persistentListOf(CardItem("card", "Задача", false)))), "p")
            CompositionLocalProvider(LocalUriHandler provides handler) {
                AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), board, selectedCard = card), { intent ->
                    intents += intent
                    when (intent) {
                        is BoardIntent.AddCardLink -> if (failSave) card = card.copy(linkAddError = true) else card = card.copy(links = (card.links + CardLinkEntry("link", intent.title, intent.url)).toPersistentList(), linkAddError = false, linkAddVersion = card.linkAddVersion + 1)
                        is BoardIntent.EditCardLink -> card = card.copy(links = card.links.map { if (it.id == intent.id) it.copy(title = intent.title, url = intent.url) else it }.toPersistentList())
                        is BoardIntent.DeleteCardLink -> card = card.copy(links = card.links.filterNot { it.id == intent.id }.toPersistentList())
                        else -> Unit
                    }
                }, Modifier.fillMaxSize()) }
            }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun clickDesc(label: String) { val n = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true && it.config.getOrNull(SemanticsActions.OnClick) != null }; requireNotNull(n.config[SemanticsActions.OnClick].action)(); repeat(4) { scene.render() } }
            fun clickText(label: String) { val n = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }; requireNotNull(n.config[SemanticsActions.OnClick].action)(); repeat(4) { scene.render() } }
            fun enter(label: String, value: String) { val n = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true && it.config.getOrNull(SemanticsActions.SetText) != null }; requireNotNull(n.config[SemanticsActions.SetText].action)(AnnotatedString(value)); repeat(3) { scene.render() } }
            fun hasText(text: String) = all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { item -> item.text.contains(text) } == true }
            scene.render(); clickText("+ ссылка"); enter("Название ссылки", "Документы"); enter("Адрес ссылки", "javascript:alert(1)"); clickDesc("Сохранить ссылку")
            assertTrue(intents.isEmpty()); assertTrue(hasText("Введите полный адрес"))
            enter("Адрес ссылки", "https://example.com"); clickDesc("Сохранить ссылку")
            assertEquals(BoardIntent.AddCardLink("card", "Документы", "https://example.com"), intents.last()); assertTrue(hasText("Не удалось сохранить ссылку"))
            failSave = false; clickDesc("Сохранить ссылку"); assertEquals(1, card.links.size)
            clickDesc("Открыть ссылку Документы"); assertEquals("https://example.com", opened)
            failOpen = true; clickDesc("Открыть ссылку Документы"); assertTrue(hasText("Не удалось открыть ссылку"))
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "card-links.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            clickDesc("Изменить ссылку Документы"); enter("Название ссылки", "Макет"); enter("Адрес ссылки", "https://example.org/path"); clickDesc("Сохранить ссылку")
            assertEquals(BoardIntent.EditCardLink("link", "Макет", "https://example.org/path"), intents.last())
            clickDesc("Удалить ссылку Макет"); assertEquals(BoardIntent.DeleteCardLink("link"), intents.last()); assertTrue(card.links.isEmpty())
        } finally { scene.close() }
    }
}
