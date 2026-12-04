package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.focusable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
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
class ColumnMoveUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    private fun state() = BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)),
        BoardItem("Проект", "0", persistentListOf(
            ColumnItem("sys", "Текущая", "0/0", 0f, persistentListOf()),
            ColumnItem("a", "Дизайн", "0", null, persistentListOf(), isCustom = true),
            ColumnItem("end", "Позже", "0", null, persistentListOf())), "p"))

    @Test fun menuMovesOneStepAndSystemColumnsHaveNoMoveAction() {
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state(), intents::add, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun menu(name: String) {
                val node = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Действия колонки $name") == true }
                requireNotNull(node.config[SemanticsActions.OnClick].action)()
                repeat(30) { scene.render(it * 16_000_000L) }
            }
            scene.render(); menu("Текущая")
            assertFalse(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Влево" } == true })
            // Open the system editor to close its menu.
            requireNotNull(all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Переименовать" } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }.config[SemanticsActions.OnClick].action)()
            scene.render(); menu("Дизайн")
            val left = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Влево" } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            requireNotNull(left.config[SemanticsActions.OnClick].action)()
            assertEquals(BoardIntent.MoveColumn("a", "sys"), intents.single())
        } finally { scene.close() }
    }

    @Test fun draggingCommitsInsideAndCancelsOutside() {
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state(), intents::add, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            scene.render()
            val header = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "ДИЗАЙН" } == true }
            val start = header.positionInRoot + Offset(40f, 10f)
            fun drag(to: Offset) {
                scene.sendPointerEvent(PointerEventType.Press, start, buttons = PointerButtons(isPrimaryPressed = true))
                scene.sendPointerEvent(PointerEventType.Move, start + Offset(-25f, 0f), buttons = PointerButtons(isPrimaryPressed = true))
                scene.sendPointerEvent(PointerEventType.Move, to, buttons = PointerButtons(isPrimaryPressed = true))
                scene.render()
                if (to.x > 0 && to.y < 500) {
                    val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
                    File(dir, "column-move-active.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
                }
                scene.sendPointerEvent(PointerEventType.Release, to, buttons = PointerButtons())
                scene.render()
            }
            drag(start + Offset(-250f, 0f))
            assertEquals(BoardIntent.MoveColumn("a", "sys"), intents.single())
            intents.clear()
            drag(Offset(10f, 590f))
            assertTrue(intents.isEmpty())
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "column-move.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
        } finally { scene.close() }
    }
    @Test fun escapeCancelsDragWithoutAction() {
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                BoardScreen(state(), intents::add, Modifier.fillMaxSize().focusRequester(focus).focusable())
            }
        }
        try {
            scene.render()
            val header = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }.first {
                it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "ДИЗАЙН" } == true
            }
            val start = header.positionInRoot + Offset(40f, 10f)
            val target = start + Offset(-250f, 0f)
            scene.sendPointerEvent(PointerEventType.Press, start, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, start + Offset(-25f, 0f), buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, target, buttons = PointerButtons(isPrimaryPressed = true))
            scene.render()
            scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyUp))
            scene.sendPointerEvent(PointerEventType.Release, target, buttons = PointerButtons())
            scene.render()
            assertTrue(intents.isEmpty())
        } finally { scene.close() }
    }
    @Test fun dragCanMoveAfterHorizontalScrollInNarrowWindow() {
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 520, height = 400, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state(), intents::add, Modifier.fillMaxSize()) }
        }
        try {
            var frame = 0L
            fun render() { repeat(60) { frame += 16_000_000; scene.render(frame) } }
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            render()
            val scroll = all().first { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }
            requireNotNull(scroll.config[SemanticsActions.ScrollBy].action)(240f, 0f)
            render()
            assertTrue(scroll.config[SemanticsProperties.HorizontalScrollAxisRange].value() > 0f)
            val header = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "ДИЗАЙН" } == true }
            val start = header.positionInRoot + Offset(40f, 10f)
            val target = start + Offset(260f, 0f)
            scene.sendPointerEvent(PointerEventType.Press, start, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, start + Offset(25f, 0f), buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, target, buttons = PointerButtons(isPrimaryPressed = true))
            render()
            scene.sendPointerEvent(PointerEventType.Release, target, buttons = PointerButtons())
            render()
            assertEquals(BoardIntent.MoveColumn("a", null), intents.single())
        } finally { scene.close() }
    }

    @Test fun holdingDragAtRightEdgeScrollsNarrowBoard() {
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 520, height = 400, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state(), intents::add, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            scene.render()
            val scroll = all().first { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }
            val range = scroll.config[SemanticsProperties.HorizontalScrollAxisRange]
            val header = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "ДИЗАЙН" } == true }
            val start = header.positionInRoot + Offset(40f, 10f)
            val edge = Offset(500f, start.y)
            scene.sendPointerEvent(PointerEventType.Press, start, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, start + Offset(25f, 0f), buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Move, edge, buttons = PointerButtons(isPrimaryPressed = true))
            repeat(30) { Thread.sleep(16); scene.render(it * 16_000_000L) }
            assertTrue(range.value() > 0f, "Drag at the edge should scroll the board")
            scene.sendPointerEvent(PointerEventType.Release, edge, buttons = PointerButtons())
            scene.render()
            assertEquals(BoardIntent.MoveColumn("a", null), intents.single())
        } finally { scene.close() }
    }

}
