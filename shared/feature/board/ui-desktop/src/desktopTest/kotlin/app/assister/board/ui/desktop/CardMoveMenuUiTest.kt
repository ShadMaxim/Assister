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
import kotlinx.collections.immutable.toPersistentList
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CardMoveMenuUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    private fun board() = BoardItem("Проект", "0/1", persistentListOf(
        ColumnItem("one", "Текущая", "0/1", 0f, persistentListOf(CardItem("a", "Карточка A", false))),
        ColumnItem("two", "Следующая", "0", null, persistentListOf()),
        ColumnItem("three", "Позже", "0", null, persistentListOf())), "p")
    private fun state(selected: CardDetailsItem? = null) = BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), board(), selectedCard = selected)

    @Test fun menuOffersOtherColumnsAndMovesToEnd() {
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state(), intents::add, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            scene.render()
            val menu = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Переместить карточку Карточка A") == true }
            requireNotNull(menu.config[SemanticsActions.OnClick].action)()
            repeat(30) { scene.render(it * 16_000_000L) }
            val targets = all().filter { it.config.getOrNull(SemanticsActions.OnClick) != null && it.config.getOrNull(SemanticsProperties.Text) != null }
            assertFalse(targets.any { it.config[SemanticsProperties.Text].any { text -> text.text == "Текущая" } })
            val target = targets.first { it.config[SemanticsProperties.Text].any { text -> text.text == "Позже" } }
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "card-move-menu.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            requireNotNull(target.config[SemanticsActions.OnClick].action)()
            assertEquals(BoardIntent.MoveCard("a", "three", null), intents.single())
        } finally { scene.close() }
    }

    @Test fun shortcutWorksInPanelOnlyAndStopsAtLastColumn() {
        val intents = mutableListOf<BoardIntent>()
        var state by mutableStateOf(state(CardDetailsItem("a", "Карточка A", "Проект", "Текущая", false, "one")))
        val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state, intents::add, Modifier.fillMaxSize()) }
        }
        try {
            fun key() { scene.sendKeyEvent(KeyEvent(Key.DirectionRight, KeyEventType.KeyDown, isShiftPressed = true)); scene.render() }
            scene.render(); key()
            assertEquals(BoardIntent.MoveCard("a", "two", null), intents.single())
            intents.clear()
            state = state.copy(selectedCard = state.selectedCard!!.copy(columnId = "three", columnName = "Позже"))
            scene.render(); key(); assertTrue(intents.isEmpty())
            // A completed card hidden from the board still uses its stable column ID.
            state = state.copy(board = board().copy(columns = board().columns.mapIndexed { index, column -> if (index == 0) column.copy(cards = persistentListOf()) else column }.toPersistentList()),
                selectedCard = state.selectedCard!!.copy(columnId = "one", isDone = true))
            scene.render(); key(); assertEquals(BoardIntent.MoveCard("a", "two", null), intents.single())
            intents.clear()
            val all = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            val add = all.first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Добавить карточку в Текущая") == true }
            requireNotNull(add.config[SemanticsActions.OnClick].action)(); scene.render()
            key(); assertTrue(intents.isEmpty())
        } finally { scene.close() }
    }
}
