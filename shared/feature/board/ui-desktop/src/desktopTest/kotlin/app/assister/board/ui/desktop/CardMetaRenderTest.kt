package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.board.api.BoardItem
import app.assister.board.api.BoardUiState
import app.assister.board.api.CardItem
import app.assister.board.api.ColumnItem
import app.assister.board.api.ProjectItem
import app.assister.core.ui.components.cardMetaParts
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class CardMetaRenderTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    @Test fun partsKeepOrderAndSkipMissingData() {
        fun text(vararg args: Any?) = cardMetaParts(args[0] as String?, args[1] as Boolean, args[2] as Boolean,
            args[3] as Int, args[4] as Int, args[5] as Int, args[6] as Int).joinToString(" · ") { it.text }
        assertEquals("", text(null, false, false, 0, 0, 0, 0))
        assertEquals("до 30.11", text("30.11", false, false, 0, 0, 0, 0))
        assertEquals("до 30.11 · просрочено", text("30.11", true, false, 0, 0, 0, 0))
        assertEquals("до 30.11", text("30.11", true, true, 0, 0, 0, 0))
        assertEquals("[2/5] · 3 комм", text(null, false, false, 2, 5, 3, 0))
        assertEquals("↻2", text(null, false, false, 0, 0, 0, 2))
        assertEquals("до 30.11 · просрочено · [2/5] · 3 комм · ↻2", text("30.11", true, false, 2, 5, 3, 2))
        assertEquals("перенесена 2 раза", cardMetaParts(null, false, false, 0, 0, 0, 2).single().description)
        assertEquals("перенесена 11 раз", cardMetaParts(null, false, false, 0, 0, 0, 11).single().description)
    }

    @Test fun rendersCombinationsInNarrowColumn() {
        val cards = persistentListOf(
            CardItem("empty", "Без метаданных", false),
            CardItem("deadline", "Только дедлайн", false, deadline = "2026-12-04"),
            CardItem("overdue", "Просрочена", false, deadline = "2026-11-27", isOverdue = true),
            CardItem("list", "Чек-лист и комментарии", false, checklistDone = 2, checklistTotal = 5, commentCount = 3),
            CardItem("all", "Всё сразу", false, deadline = "2026-11-27", isOverdue = true, checklistDone = 2, checklistTotal = 5, commentCount = 12, carryCount = 2),
            CardItem("done", "Выполнена с переносом", true, deadline = "2026-11-27", isOverdue = true, checklistDone = 5, checklistTotal = 5, carryCount = 1),
            CardItem("long", "Очень длинный заголовок карточки, который не должен ломать колонку и обрезается после трёх строк текста многоточием в конце", false, carryCount = 4),
        )
        val state = BoardUiState.Content("W49 · 30.11–06.12", persistentListOf(ProjectItem("p", "Проект", true)),
            BoardItem("Проект", "0/7", persistentListOf(ColumnItem("c", "Текущая неделя", "0/7", 0f, cards)), "p"))
        val scene = ImageComposeScene(width = 900, height = 900, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state, {}, Modifier.fillMaxSize()) }
        }
        try {
            val data = requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "card-meta.png").writeBytes(data.bytes)
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            val texts = all.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }
            val descriptions = all.flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            assertTrue(texts.any { it.contains("просрочено") })
            assertTrue("↻2" in texts && "↻4" in texts)
            assertTrue("перенесена 2 раза" in descriptions)
            // Разделители не попадают в дерево семантики и не входят в тексты элементов.
            assertFalse(texts.any { it.trim() == "·" })
        } finally {
            scene.close()
        }
    }
}
