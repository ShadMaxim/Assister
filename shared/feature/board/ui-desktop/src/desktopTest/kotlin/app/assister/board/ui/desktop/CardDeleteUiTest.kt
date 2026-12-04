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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
class CardDeleteUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun confirmationCancelFailureAndSuccessfulRemoval() {
        var card by mutableStateOf<CardDetailsItem?>(CardDetailsItem("a", "Задача", "Проект", "Текущая", false, "one"))
        var fail = true
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 800, density = Density(1f)) {
            val board = BoardItem("Проект", "0/1", persistentListOf(ColumnItem("one", "Текущая", "0/1", 0f,
                if (card != null) persistentListOf(CardItem("a", "Задача", false)) else persistentListOf())), "p")
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                BoardScreen(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), board, selectedCard = card), { intent ->
                    intents += intent
                    if (intent is BoardIntent.DeleteCard) { if (fail) card = card?.copy(deleteError = true) else card = null }
                }, Modifier.fillMaxSize())
            }
        }
        try {
            var frame = 0L
            fun render() { repeat(30) { frame += 16_000_000; scene.render(frame) } }
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun text(label: String) = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            fun click(node: SemanticsNode) { requireNotNull(node.config[SemanticsActions.OnClick].action)(); render() }
            fun open() { click(text("Удалить карточку")) }
            fun confirm() = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Подтвердить удаление карточки") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            fun has(label: String) = all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text.contains(label) } == true }
            render(); open(); assertTrue(has("Удалить карточку?"))
            click(text("Отмена")); assertTrue(intents.isEmpty()); assertFalse(has("Удалить карточку?"))
            open(); click(confirm()); assertEquals(BoardIntent.DeleteCard("a"), intents.last())
            assertTrue(has("Не удалось удалить карточку")); assertTrue(card != null)
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "card-delete-error.png").writeBytes(requireNotNull(scene.render(frame).encodeToData(EncodedImageFormat.PNG)).bytes)
            fail = false; click(confirm()); assertEquals(null, card)
            assertFalse(has("Удалить карточку?")); assertFalse(has("Задача"))
        } finally { scene.close() }
    }
}
