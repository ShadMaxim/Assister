package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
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
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class BoardColumnsTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun emptyBoardHasFixedWidthColumnsAndCreatesCardWithEnter() {
        val board = BoardItem("Проект", "0/0", persistentListOf(
            ColumnItem("current", "Текущая неделя", "0/0", 0f, persistentListOf()),
            ColumnItem("next", "Следующая неделя", "0", null, persistentListOf()),
            ColumnItem("later", "Позже", "0", null, persistentListOf()),
            ColumnItem("custom", "На проверке", "0", null, persistentListOf())), "p")
        val state = mutableStateOf<BoardUiState>(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), board))
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 520, height = 400, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state.value, intents::add, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun add(name: String) = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Добавить карточку в $name") == true }
            scene.render()
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "board-columns-narrow.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            assertEquals(236, add("Текущая неделя").size.width)
            assertEquals(28, add("Текущая неделя").size.height)
            assertEquals(236, add("На проверке").size.width)
            val scroll = all().first { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }
            assertTrue(scroll.config[SemanticsProperties.HorizontalScrollAxisRange].maxValue() > 0f)
            val progress = all().single { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null }
            assertEquals(0f, progress.config[SemanticsProperties.ProgressBarRangeInfo].current)
            assertEquals(2, progress.size.height)
            requireNotNull(add("Текущая неделя").config[SemanticsActions.OnClick].action)()
            scene.render()
            val input = all().first { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertEquals(true, input.config.getOrNull(SemanticsProperties.Focused))
            requireNotNull(input.config[SemanticsActions.SetText].action)(AnnotatedString("   "))
            scene.render()
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            assertTrue(intents.isEmpty())
            val updated = all().first { it.config.getOrNull(SemanticsActions.SetText) != null }
            requireNotNull(updated.config[SemanticsActions.SetText].action)(AnnotatedString("  Купить книгу  "))
            scene.render()
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            scene.render()
            assertEquals(BoardIntent.AddCard("current", "Купить книгу"), intents.single())
            assertEquals(236, add("Текущая неделя").size.width)
        } finally { scene.close() }
    }
}
