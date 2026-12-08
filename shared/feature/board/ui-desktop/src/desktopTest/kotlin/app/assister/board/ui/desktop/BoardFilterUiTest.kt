package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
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

@OptIn(ExperimentalComposeUiApi::class)
class BoardFilterUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun togglesFilterKeepsCountersAndDragTargetsVisibleCards() {
        val shown = ColumnItem("one", "Текущая", "1/2", .5f, persistentListOf(CardItem("a", "Открытая A", false), CardItem("hidden", "Готовая", true)))
        val target = ColumnItem("two", "Следующая", "2", null, persistentListOf(CardItem("hidden2", "Готовая 2", true), CardItem("b", "Открытая B", false)))
        val board = BoardItem("Проект", "1/2", persistentListOf(shown, target, ColumnItem("empty", "Позже", "0", null, persistentListOf())), "p")
        val content = BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), board)
        val state = mutableStateOf(content)
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 900, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                BoardScreen(state.value, { intent ->
                    intents.add(intent)
                    if (intent is BoardIntent.SetHideCompleted) {
                        val columns = board.columns.map { col -> col.copy(cards = if (intent.value) col.cards.filterNot { it.isDone }.toPersistentList() else col.cards) }
                        state.value = content.copy(hideCompleted = intent.value, board = board.copy(columns = columns.toPersistentList()))
                    }
                }, Modifier.fillMaxSize())
            }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun has(label: String) = all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == label } == true }
            fun toggle(): SemanticsNode = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Скрыть выполненные" } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            fun render(name: String) {
                val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
                File(dir, name).writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            }
            render("board-filter-off.png")
            assertTrue(has("Готовая"))
            assertEquals(ToggleableState.Off, toggle().config[SemanticsProperties.ToggleableState])
            requireNotNull(toggle().config[SemanticsActions.OnClick].action)()
            render("board-filter-on.png")
            assertEquals(ToggleableState.On, toggle().config[SemanticsProperties.ToggleableState])
            assertFalse(has("Готовая")); assertFalse(has("Готовая 2")); assertTrue(has("1/2"))
            val collapsed = all().first { it.config.getOrNull(SemanticsProperties.StateDescription) == "Свернуто" && it.config.getOrNull(SemanticsActions.OnClick) != null }
            requireNotNull(collapsed.config[SemanticsActions.OnClick].action)(); scene.render()
            assertTrue(has("Готовая"))
            val expanded = all().first { it.config.getOrNull(SemanticsProperties.StateDescription) == "Развернуто" && it.config.getOrNull(SemanticsActions.OnClick) != null }
            requireNotNull(expanded.config[SemanticsActions.OnClick].action)(); scene.render()
            assertFalse(has("Готовая"))
            fun label(text: String) = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == text } == true }
            val from = label("Открытая A").positionInRoot + Offset(20f, 8f)
            val to = label("Открытая B").positionInRoot + Offset(15f, 1f)
            scene.sendPointerEvent(PointerEventType.Press, from, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, from + Offset(20f, 0f), buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, to, buttons = PointerButtons(isPrimaryPressed = true)); scene.render()
            scene.sendPointerEvent(PointerEventType.Release, to, buttons = PointerButtons()); scene.render()
            assertEquals(BoardIntent.MoveCard("a", "two", "b"), intents.last())
            requireNotNull(toggle().config[SemanticsActions.OnClick].action)()
            scene.render()
            assertTrue(has("Готовая")); assertTrue(has("Готовая 2"))
        } finally { scene.close() }
    }
    @Test fun fullyHiddenColumnStillAllowsAddingInNarrowWindow() {
        val board = BoardItem("Очень длинное название проекта для узкого окна", "1/1",
            persistentListOf(ColumnItem("one", "Текущая", "1/1", 1f, persistentListOf())), "p")
        val content = BoardUiState.Content("W48 · 23–29.11", persistentListOf(ProjectItem("p", "Проект", true)), board, hideCompleted = true)
        val scene = ImageComposeScene(width = 520, height = 350, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(content, {}, Modifier.fillMaxSize()) }
        }
        try {
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "board-filter-narrow.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            assertTrue(all.any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Добавить карточку в Текущая") == true })
            assertTrue(all.any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "1/1" } == true })
            assertTrue(all.any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Скрыть выполненные" } == true })
        } finally { scene.close() }
    }

}
