package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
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
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CardDragUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    private fun state(long: Boolean = false) = BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)),
        BoardItem("Проект", "0", persistentListOf(
            ColumnItem("one", "Текущая", "0/2", 0f, persistentListOf(CardItem("a", "Карточка A", false), CardItem("b", "Карточка B", false))),
            ColumnItem("two", "Следующая", "2", null, (if (long) (0..35).map { CardItem("t$it", "Задача $it", false) } else listOf(CardItem("c", "Карточка C", false), CardItem("d", "Карточка D", false))).toPersistentList()),
            ColumnItem("empty", "Позже", "0", null, persistentListOf())), "p"))

    @Test fun movesToTopEndEmptyAndReordersAndCheckboxRemainsSeparate() {
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state(), intents::add, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun text(label: String) = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == label } == true }
            var time = 0L
            fun render() { time += 16_000_000; scene.render(time) }
            fun drag(from: Offset, to: Offset, capture: Boolean = false) {
                scene.sendPointerEvent(PointerEventType.Press, from, buttons = PointerButtons(isPrimaryPressed = true))
                scene.sendPointerEvent(PointerEventType.Move, from + Offset(20f, 0f), buttons = PointerButtons(isPrimaryPressed = true))
                scene.sendPointerEvent(PointerEventType.Move, to, buttons = PointerButtons(isPrimaryPressed = true))
                render()
                assertTrue(all().any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Место вставки карточки") == true })
                if (capture) {
                    val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
                    File(dir, "card-drag-insertion.png").writeBytes(requireNotNull(scene.render(time).encodeToData(EncodedImageFormat.PNG)).bytes)
                }
                scene.sendPointerEvent(PointerEventType.Release, to, buttons = PointerButtons())
                render()
            }
            render()
            fun start() = text("Карточка A").positionInRoot + Offset(25f, 8f)
            drag(start(), text("Карточка C").positionInRoot + Offset(15f, 1f), true)
            assertEquals(BoardIntent.MoveCard("a", "two", "c"), intents.removeLast())
            drag(start(), text("Карточка D").positionInRoot + Offset(15f, 20f))
            assertEquals(BoardIntent.MoveCard("a", "two", null), intents.removeLast())
            drag(start(), text("ПОЗЖЕ").positionInRoot + Offset(30f, 45f))
            assertEquals(BoardIntent.MoveCard("a", "empty", null), intents.removeLast())
            drag(start(), text("Карточка B").positionInRoot + Offset(15f, 20f))
            assertEquals(BoardIntent.MoveCard("a", "one", null), intents.removeLast())
            val toggle = all().filter { it.config.getOrNull(SemanticsActions.OnClick) != null && it.config.getOrNull(SemanticsProperties.ToggleableState) != null }[1]
            requireNotNull(toggle.config[SemanticsActions.OnClick].action)()
            assertEquals(BoardIntent.SetCardDone("a", true), intents.single())
        } finally { scene.close() }
    }

    @Test fun escapeAndOutsideCancelWithoutMove() {
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { focus.requestFocus() }
                BoardScreen(state(), intents::add, Modifier.fillMaxSize().focusRequester(focus).focusable())
            }
        }
        try {
            scene.render()
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            val source = all.first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Карточка A" } == true }.positionInRoot + Offset(25f, 8f)
            val target = all.first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Карточка C" } == true }.positionInRoot + Offset(20f, 4f)
            fun begin() {
                scene.sendPointerEvent(PointerEventType.Press, source, buttons = PointerButtons(isPrimaryPressed = true))
                scene.sendPointerEvent(PointerEventType.Move, source + Offset(20f, 0f), buttons = PointerButtons(isPrimaryPressed = true))
            }
            begin()
            scene.sendPointerEvent(PointerEventType.Move, target, buttons = PointerButtons(isPrimaryPressed = true)); scene.render()
            scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyUp))
            scene.sendPointerEvent(PointerEventType.Release, target, buttons = PointerButtons()); scene.render()
            assertTrue(intents.isEmpty())
            begin()
            scene.sendPointerEvent(PointerEventType.Move, Offset(5f, 590f), buttons = PointerButtons(isPrimaryPressed = true)); scene.render()
            scene.sendPointerEvent(PointerEventType.Release, Offset(5f, 590f), buttons = PointerButtons()); scene.render()
            assertTrue(intents.isEmpty())
        } finally { scene.close() }
    }

    @Test fun verticalEdgeScrollsTargetColumn() {
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 800, height = 300, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state(long = true), intents::add, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            scene.render()
            val source = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Карточка A" } == true }.positionInRoot + Offset(25f, 8f)
            val firstTarget = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Задача 0" } == true }
            val edge = Offset(firstTarget.positionInRoot.x + 30f, 282f)
            val ranges = all().filter { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
            val targetRange = ranges[1].config[SemanticsProperties.VerticalScrollAxisRange]
            scene.sendPointerEvent(PointerEventType.Press, source, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, source + Offset(20f, 0f), buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, edge, buttons = PointerButtons(isPrimaryPressed = true))
            repeat(35) { Thread.sleep(16); scene.render(it * 16_000_000L) }
            assertTrue(targetRange.value() > 0f, "Target column should scroll")
            scene.sendPointerEvent(PointerEventType.Release, edge, buttons = PointerButtons()); scene.render()
            val moved = intents.single() as BoardIntent.MoveCard
            assertEquals("two", moved.targetColumnId)
            assertTrue(moved.beforeCardId != null)
        } finally { scene.close() }
    }
    @Test fun horizontalEdgeScrollsBoardDuringCardDrag() {
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 520, height = 400, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state(), intents::add, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            scene.render()
            val source = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Карточка A" } == true }.positionInRoot + Offset(25f, 8f)
            val horizontal = all().first { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }.config[SemanticsProperties.HorizontalScrollAxisRange]
            val edge = Offset(500f, source.y)
            scene.sendPointerEvent(PointerEventType.Press, source, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, source + Offset(20f, 0f), buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, edge, buttons = PointerButtons(isPrimaryPressed = true))
            var frames = 0
            while (horizontal.value() < 100f && frames < 100) { Thread.sleep(16); scene.render(frames++ * 16_000_000L) }
            assertTrue(horizontal.value() >= 100f, "Board should scroll at the edge")
            scene.sendPointerEvent(PointerEventType.Release, edge, buttons = PointerButtons()); scene.render()
            assertEquals("empty", (intents.single() as BoardIntent.MoveCard).targetColumnId)
        } finally { scene.close() }
    }
    @Test fun failedMoveIsVisibleOnOriginalCard() {
        val failed = state().copy(moveFailedCardIds = kotlinx.collections.immutable.persistentSetOf("a"))
        val scene = ImageComposeScene(width = 800, height = 500, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(failed, {}, Modifier.fillMaxSize()) }
        }
        try {
            scene.render()
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            assertTrue(all.any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Не удалось переместить карточку. Попробуйте ещё раз." } == true })
            assertTrue(all.any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Карточка A" } == true })
        } finally { scene.close() }
    }

    @Test fun dragUsesExpectedInsertionPointAndKeepsSourceCardAvailableForNextMove() {
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1.25f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state(), intents::add, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun text(label: String) = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { item -> item.text == label } == true }
            scene.render()
            val source = text("Карточка A").positionInRoot + Offset(25f, 8f)
            val target = text("Карточка C").positionInRoot + Offset(15f, 1f)
            scene.sendPointerEvent(PointerEventType.Press, source, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, source + Offset(20f, 0f), buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, target, buttons = PointerButtons(isPrimaryPressed = true))
            scene.render()
            scene.sendPointerEvent(PointerEventType.Release, target, buttons = PointerButtons())
            scene.render()
            assertEquals(BoardIntent.MoveCard("a", "two", "c"), intents.single())
        } finally { scene.close() }
    }

}
