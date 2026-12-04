package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import app.assister.board.api.*
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList

@OptIn(ExperimentalComposeUiApi::class)
class BoardProjectStateTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    @Test
    fun restoresScrollAndDraftsForEachProjectAfterLoading() {
        fun content(id: String): BoardUiState.Content = BoardUiState.Content(
            "", persistentListOf(), BoardItem(id, "", (0..7).map { col ->
                ColumnItem("$id-$col", "Колонка $col", "", null,
                    (0..39).map { CardItem("$id-$col-$it", "Карточка $it", false) }.toPersistentList())
            }.toPersistentList(), projectId = id),
        )
        val state = mutableStateOf<BoardUiState>(content("a"))
        val scene = ImageComposeScene(width = 680, height = 420, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state.value, {}, Modifier.fillMaxSize()) }
        }
        try {
            var frame = 0L
            fun render() { repeat(60) { frame += 16_000_000L; scene.render(frame) } }
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            render()
            val addCard = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Добавить карточку в Колонка 0") == true }
            requireNotNull(addCard.config[SemanticsActions.OnClick].action)()
            render()
            val cardInput = all().first { it.config.getOrNull(SemanticsActions.SetText) != null }
            requireNotNull(cardInput.config[SemanticsActions.SetText].action)(AnnotatedString("Черновик карточки"))
            render()
            val horizontal = all().first { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }
            val vertical = all().first { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
            requireNotNull(vertical.config[SemanticsActions.ScrollBy].action)(0f, 250f)
            render()
            val expectedY = vertical.config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertTrue(expectedY > 0)
            requireNotNull(horizontal.config[SemanticsActions.ScrollBy].action)(320f, 0f)
            render()
            val expectedX = horizontal.config[SemanticsProperties.HorizontalScrollAxisRange].value()
            assertTrue(expectedX > 0)
            // The add-column field is at the far end of the horizontal list.
            requireNotNull(horizontal.config[SemanticsActions.ScrollBy].action)(10000f, 0f)
            render()
            val input = all().last { it.config.getOrNull(SemanticsActions.SetText) != null }
            requireNotNull(input.config[SemanticsActions.SetText].action)(AnnotatedString("Черновик A"))
            render()
            val finalX = horizontal.config[SemanticsProperties.HorizontalScrollAxisRange].value()
            state.value = BoardUiState.Content("", persistentListOf(), null)
            render()
            state.value = content("b")
            render()
            assertEquals(0f, all().first { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }.config[SemanticsProperties.HorizontalScrollAxisRange].value())
            state.value = BoardUiState.Content("", persistentListOf(), null)
            render()
            state.value = content("a")
            render()
            assertEquals(finalX, all().first { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }.config[SemanticsProperties.HorizontalScrollAxisRange].value())
            val restoredInput = all().last { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertEquals("Черновик A", restoredInput.config[SemanticsProperties.EditableText].text)
            assertEquals("Черновик карточки", all().first { it.config.getOrNull(SemanticsActions.SetText) != null }.config[SemanticsProperties.EditableText].text)
            val restoredVertical = all().first { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
            assertEquals(expectedY, restoredVertical.config[SemanticsProperties.VerticalScrollAxisRange].value())
        } finally { scene.close() }
    }
}
