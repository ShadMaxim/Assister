package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import app.assister.board.api.*
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CardEditingUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun independentEditorsValidateRetryAndPreserveMultiline() {
        var card by mutableStateOf(CardDetailsItem("a", "Старая", "Проект", "Текущая", false, "one"))
        val intents = mutableListOf<BoardIntent>()
        var reject = true
        val scene = ImageComposeScene(width = 1000, height = 650, density = Density(1f)) {
            val state = BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)),
                BoardItem("Проект", "0/1", persistentListOf(ColumnItem("one", "Текущая", "0/1", 0f, persistentListOf(CardItem("a", card.title, false)))), "p"), selectedCard = card)
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state, { intent ->
                intents += intent
                when (intent) {
                    is BoardIntent.SetCardTitle -> if (reject) card = card.copy(titleError = true) else card = card.copy(title = intent.title, titleError = false)
                    is BoardIntent.SetCardDescription -> card = card.copy(description = intent.description, descriptionError = false)
                    else -> Unit
                }
            }, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun byDescription(label: String) = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            fun click(label: String) { requireNotNull(byDescription(label).config[SemanticsActions.OnClick].action)(); repeat(4) { scene.render() } }
            fun field(label: String) = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Поле: $label") == true && it.config.getOrNull(SemanticsActions.SetText) != null }
            fun text(label: String, value: String) { requireNotNull(field(label).config[SemanticsActions.SetText].action)(AnnotatedString(value)); repeat(3) { scene.render() } }
            fun key(key: Key) { scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp)); repeat(4) { scene.render() } }
            scene.render(); click("Изменить заголовок"); text("заголовок", "   "); key(Key.Enter)
            assertTrue(intents.isEmpty()); assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Введите непустой заголовок." } == true })
            text("заголовок", "  Новая  "); key(Key.Enter)
            assertEquals(BoardIntent.SetCardTitle("a", "Новая"), intents.last())
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text.contains("Не удалось сохранить заголовок") } == true })
            assertEquals("  Новая  ", field("заголовок").config[SemanticsProperties.EditableText].text)
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "card-edit-error.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            reject = false; click("Сохранить заголовок"); assertEquals("Новая", card.title)
            click("Изменить описание"); text("описание", "Первая\nВторая")
            key(Key.Enter)
            assertFalse(intents.last() is BoardIntent.SetCardDescription)
            val written = field("описание").config[SemanticsProperties.EditableText].text
            assertTrue(written.contains('\n'))
            click("Сохранить описание"); assertEquals(BoardIntent.SetCardDescription("a", written), intents.last())
            click("Изменить описание"); text("описание", "черновик"); key(Key.Escape)
            assertEquals(written, card.description)
            assertFalse(intents.last() is BoardIntent.CloseCard)
        } finally { scene.close() }
    }
    @Test fun pendingDraftSurvivesSwitchAndFailure() {
        val first = CardDetailsItem("a", "Первая", "Проект", "Текущая", false, "one")
        val second = CardDetailsItem("b", "Вторая", "Проект", "Текущая", false, "one")
        var current by mutableStateOf(first)
        val scene = ImageComposeScene(width = 1000, height = 650, density = Density(1f)) {
            val board = BoardItem("Проект", "0/2", persistentListOf(ColumnItem("one", "Текущая", "0/2", 0f,
                persistentListOf(CardItem("a", "Первая", false), CardItem("b", "Вторая", false)))), "p")
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                BoardScreen(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), board, selectedCard = current), { intent ->
                    if (intent is BoardIntent.SetCardTitle) current = current.copy(titleSaving = true)
                }, Modifier.fillMaxSize())
            }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun find(description: String, action: androidx.compose.ui.semantics.SemanticsPropertyKey<*> ) = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true && it.config.contains(action) }
            scene.render()
            requireNotNull(find("Изменить заголовок", SemanticsActions.OnClick).config[SemanticsActions.OnClick].action)()
            repeat(4) { scene.render() }
            requireNotNull(find("Поле: заголовок", SemanticsActions.SetText).config[SemanticsActions.SetText].action)(AnnotatedString("Черновик"))
            repeat(3) { scene.render() }
            requireNotNull(find("Сохранить заголовок", SemanticsActions.OnClick).config[SemanticsActions.OnClick].action)()
            repeat(3) { scene.render() }
            current = second; repeat(4) { scene.render() }
            current = first.copy(titleError = true); repeat(4) { scene.render() }
            val field = find("Поле: заголовок", SemanticsActions.SetText)
            assertEquals("Черновик", field.config[SemanticsProperties.EditableText].text)
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text.contains("Не удалось сохранить заголовок") } == true })
        } finally { scene.close() }
    }

}
