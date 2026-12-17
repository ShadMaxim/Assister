package app.assister.board.ui.mobile

import app.assister.board.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import app.assister.board.api.BoardIntent
import app.assister.board.api.CardItem
import app.assister.board.api.BoardItem
import app.assister.board.api.BoardUiState
import app.assister.board.api.ColumnItem
import kotlinx.collections.immutable.persistentListOf
import app.assister.board.ui.preview.previewBoardState
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import kotlinx.collections.immutable.toImmutableList

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class BoardScreenTest {
    @Test fun activeTabFollowsClicksAndPagerSwipesWithinScrollBounds() {
        val titles = listOf("Текущая неделя", "Следующая неделя", "Позже", "Для обсуждения", "Архив проекта", "Финал")
        val columns = titles.mapIndexed { i, title -> ColumnItem("c$i", title, "$i", null, persistentListOf()) }.toImmutableList()
        val board = BoardItem("Project", "0/0", columns, "p")
        val scene = ImageComposeScene(width = 320, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                BoardScreen(previewBoardState.copy(board = board), {}, {}, {}, {})
            }
        }
        try {
            var frame = 0L
            fun render(count: Int = 55) { repeat(count) { frame += 16_000_000; scene.render(frame).close() } }
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun tabs() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
                .filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
            fun click(index: Int) {
                requireNotNull(tabs()[index].config[SemanticsActions.OnClick].action)()
                render()
            }
            fun centered(index: Int) {
                val tab = tabs()[index]
                assertTrue(tab.config[SemanticsProperties.Selected])
                assertEquals(160f, tab.boundsInRoot.center.x, 1f)
            }
            fun touch(type: PointerEventType, x: Float) {
                scene.sendPointerEvent(type, Offset(x, 310f), timeMillis = frame / 1_000_000, type = PointerType.Touch)
                render(2)
            }
            render()
            val inset = tabs().first().boundsInRoot.left
            click(1)
            centered(1)
            touch(PointerEventType.Press, 285f)
            for (x in 265 downTo 45 step 20) touch(PointerEventType.Move, x.toFloat())
            touch(PointerEventType.Release, 45f)
            render()
            centered(2)
            click(3)
            centered(3)
            click(titles.lastIndex)
            assertEquals(320f - inset, tabs().last().boundsInRoot.right, 1f)
            click(0)
            assertEquals(inset, tabs().first().boundsInRoot.left, 1f)
        } finally { scene.close() }
    }

    @Test fun moveMenuSupportsReorderAndOtherColumns() {
        val cards = persistentListOf(CardItem("a", "First", false), CardItem("b", "Second", false), CardItem("c", "Third", false))
        val board = BoardItem("Project", "0/3", persistentListOf(
            ColumnItem("one", "Current", "3", null, cards), ColumnItem("two", "Later", "0", null, persistentListOf())), "p")
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 320, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                BoardScreen(previewBoardState.copy(board = board), intents::add, {}, {}, {})
            }
        }
        try {
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            var frame = 0L
            fun render() { repeat(30) { frame += 16_000_000; scene.render(frame) } }
            fun menu() {
                val node = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Переместить карточку Second") == true }
                requireNotNull(node.config[SemanticsActions.OnClick].action)(); render()
            }
            fun choose(label: String) {
                val node = all().first { it.config.getOrNull(SemanticsActions.OnClick) != null && it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == label } == true }
                requireNotNull(node.config[SemanticsActions.OnClick].action)(); render()
            }
            render(); menu(); choose("Вверх")
            assertEquals(BoardIntent.MoveCard("b", "one", "a"), intents.removeAt(0))
            menu(); choose("Вниз")
            assertEquals(BoardIntent.MoveCard("b", "one", null), intents.removeAt(0))
            menu(); choose("Later")
            assertEquals(BoardIntent.MoveCard("b", "two", null), intents.removeAt(0))
        } finally { scene.close() }
    }

    @Test fun returningFromCardKeepsSelectedColumn() {
        var state by androidx.compose.runtime.mutableStateOf(previewBoardState)
        val scene = ImageComposeScene(width = 320, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                BoardScreen(state, { intent ->
                    if (intent is BoardIntent.OpenCard) state = state.copy(selectedCard = app.assister.board.ui.preview.previewCardDetails)
                    if (intent == BoardIntent.CloseCard) state = state.copy(selectedCard = null)
                }, {}, {}, {})
            }
        }
        try {
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            var time = 0L
            fun render() { repeat(20) { time += 16_000_000; scene.render(time) } }
            fun clickText(text: String) {
                val node = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text.contains(text) } == true }
                val target = all().first { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(node.boundsInRoot.center) }
                requireNotNull(target.config[SemanticsActions.OnClick].action)(); render()
            }
            render(); clickText("Следующая неделя"); clickText("Записать демо")
            val back = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Назад к доске") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            requireNotNull(back.config[SemanticsActions.OnClick].action)(); render()
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Записать демо" } == true })
        } finally { scene.close() }
    }

    @Test fun scrollPositionSurvivesColumnAndProjectSwitch() {
        val initial = previewBoardState
        val board = requireNotNull(initial.board)
        val cards = (0 until 40).map { CardItem("item-$it", "Task $it", false) }.toImmutableList()
        val columns = board.columns.mapIndexed { index, column -> if (index == 0) column.copy(cards = cards, allCards = cards) else column }.toImmutableList()
        val project = mutableStateOf("first")
        val scene = ImageComposeScene(width = 320, height = 400, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                val holder = rememberSaveableStateHolder()
                holder.SaveableStateProvider(project.value) {
                    BoardScreen(initial.copy(board = board.copy(projectId = project.value, columns = columns)), {}, {}, {}, {})
                }
            }
        }
        try {
            var frame = 0L
            fun render() { repeat(40) { frame += 16_000_000; scene.render(frame) } }
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun list() = all().first { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
            fun click(text: String) {
                val node = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text.contains(text) } == true }
                val target = all().first { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(node.boundsInRoot.center) }
                requireNotNull(target.config[SemanticsActions.OnClick].action)()
                render()
            }
            render()
            requireNotNull(list().config[SemanticsActions.ScrollBy].action)(0f, 600f)
            render()
            val position = list().config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertTrue(position > 0f)
            click("Следующая неделя")
            click("Текущая неделя")
            assertEquals(position, list().config[SemanticsProperties.VerticalScrollAxisRange].value())
            project.value = "second"
            render()
            assertEquals(0f, list().config[SemanticsProperties.VerticalScrollAxisRange].value())
            project.value = "first"
            render()
            assertEquals(position, list().config[SemanticsProperties.VerticalScrollAxisRange].value())
        } finally { scene.close() }
    }

    @Test fun tabsAndCompletedCardsWorkOnNarrowScreen() {
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 320, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                BoardScreen(previewBoardState.copy(hideCompleted = true), intents::add, {}, {}, {})
            }
        }
        try {
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            var frame = 0L
            fun textNode(text: String) = all().first { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(text) } == true }
            fun clickText(text: String) {
                val node = textNode(text)
                val target = all().first { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(node.boundsInRoot.center) }
                requireNotNull(target.config[SemanticsActions.OnClick].action)()
                // Переключение таба листает пейджер с анимацией.
                repeat(40) { frame += 16_000_000; scene.render(frame) }
            }
            val directory = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(directory, "android-board.png").writeBytes(assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            assertTrue(all().none { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Прогнать UI-тесты" } == true })
            clickText("Выполнено")
            assertNotNull(textNode("Прогнать UI-тесты"))
            val checkbox = all().first { it.config.getOrNull(SemanticsProperties.ToggleableState) != null }
            assertTrue(checkbox.boundsInRoot.width >= 48f && checkbox.boundsInRoot.height >= 48f)
            requireNotNull(checkbox.config[SemanticsActions.OnClick].action)()
            assertEquals(BoardIntent.SetCardDone("release", true), intents.last())
            clickText("Следующая неделя")
            assertNotNull(textNode("Записать демо"))
            clickText("Текущая неделя")
            assertNotNull(textNode("Прогнать UI-тесты"))
            val tabs = all().first { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }
            requireNotNull(tabs.config[SemanticsActions.ScrollBy].action)(250f, 0f)
            repeat(40) { frame += 16_000_000; scene.render(frame) }
            assertTrue(tabs.config[SemanticsProperties.HorizontalScrollAxisRange].value() > 0f)
        } finally { scene.close() }
    }
    @Test fun changingCompletedPreferenceUpdatesTheVisibleGroup() {
        val hideCompleted = mutableStateOf(false)
        val scene = ImageComposeScene(width = 320, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                BoardScreen(previewBoardState.copy(hideCompleted = hideCompleted.value), {}, {}, {}, {})
            }
        }
        try {
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun hasDone() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
                .any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Прогнать UI-тесты" } == true }
            scene.render()
            assertTrue(hasDone())
            hideCompleted.value = true
            repeat(3) { scene.render() }
            assertTrue(!hasDone())
            hideCompleted.value = false
            repeat(3) { scene.render() }
            assertTrue(hasDone())
        } finally { scene.close() }
    }

}
