package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardItem
import app.assister.board.api.BoardUiState
import app.assister.board.api.ColumnItem
import app.assister.board.api.ProjectItem
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class BoardStateRenderTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun rendersStatesAndRetriesWithoutLosingDraft() {
        val emptyBoard = BoardItem("Проект", "0/0", persistentListOf(
            ColumnItem("current", "Текущая неделя", "0/0", 0f, persistentListOf()),
            ColumnItem("next", "Следующая неделя", "0", null, persistentListOf()),
            ColumnItem("later", "Позже", "0", null, persistentListOf())), "p")
        val content = BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), emptyBoard)
        val state = mutableStateOf<BoardUiState>(BoardUiState.Loading)
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 650, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                BoardScreen(state.value, { intent ->
                    intents.add(intent)
                    if (intent == BoardIntent.RetryBoard) state.value = content
                    if (intent == BoardIntent.RetryProjects) state.value = content
                }, Modifier.fillMaxSize())
            }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun hasText(text: String) = all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == text } == true }
            fun render(name: String) {
                val data = requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
                val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
                File(dir, name).writeBytes(data.bytes)
            }
            fun retry() {
                val retry = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Повторить" } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
                assertTrue(requireNotNull(retry.config[SemanticsActions.RequestFocus].action)())
                scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
                scene.render()
            }
            render("board-loading.png")
            assertTrue(hasText("Загрузка проектов…"))
            state.value = BoardUiState.Content("", persistentListOf(), null)
            render("board-no-projects.png")
            assertTrue(hasText("Создайте первый проект в панели слева"))
            state.value = BoardUiState.ProjectsError
            render("board-projects-error.png")
            retry()
            assertEquals(BoardIntent.RetryProjects, intents.last())
            render("board-no-cards.png")
            assertTrue(hasText("ТЕКУЩАЯ НЕДЕЛЯ"))
            val addCard = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Добавить карточку в Текущая неделя") == true }
            requireNotNull(addCard.config[SemanticsActions.OnClick].action)()
            scene.render()
            val input = all().first { it.config.getOrNull(SemanticsActions.SetText) != null }
            requireNotNull(input.config[SemanticsActions.SetText].action)(AnnotatedString("Незавершённый черновик"))
            scene.render()
            state.value = content.copy(boardError = true)
            render("board-read-error.png")
            assertTrue(hasText("Не удалось обновить доску. Показаны последние данные."))
            assertEquals("Незавершённый черновик", all().first { it.config.getOrNull(SemanticsActions.SetText) != null }.config[SemanticsProperties.EditableText].text)
            retry()
            assertEquals(BoardIntent.RetryBoard, intents.last())
            assertEquals("Незавершённый черновик", all().first { it.config.getOrNull(SemanticsActions.SetText) != null }.config[SemanticsProperties.EditableText].text)
        } finally { scene.close() }
    }
}
