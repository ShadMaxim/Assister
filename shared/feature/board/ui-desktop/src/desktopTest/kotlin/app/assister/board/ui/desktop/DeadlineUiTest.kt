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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import app.assister.board.api.*
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DeadlineUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun validationSaveAndClear() {
        var card by mutableStateOf(CardDetailsItem("a", "Задача", "Проект", "Текущая", false, "one").copy(deadline = "2026-12-07", isOverdue = true))
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
            val state = BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)),
                BoardItem("Проект", "0/1", persistentListOf(ColumnItem("one", "Текущая", "0/1", 0f,
                    persistentListOf(CardItem("a", "Задача", false, card.deadline, card.isOverdue)))), "p"), selectedCard = card)
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state, { intent ->
                intents += intent
                if (intent is BoardIntent.SetCardDeadline) card = card.copy(deadline = intent.deadline, isOverdue = intent.deadline != null)
            }, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun click(label: String) {
                val node = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true }
                val target = if (node.config.getOrNull(SemanticsActions.OnClick) != null) node else all().filter { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(node.boundsInRoot.center) }.minBy { it.boundsInRoot.width * it.boundsInRoot.height }
                requireNotNull(target.config[SemanticsActions.OnClick].action)(); repeat(3) { scene.render() }
            }
            scene.render(); click("Изменить дату")
            val picker = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Дедлайн") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            assertTrue(picker.config.getOrNull(SemanticsActions.SetText) == null)
            requireNotNull(picker.config[SemanticsActions.OnClick].action)(); scene.render()
            click("Выбрать")
            click("Сохранить")
            assertEquals(BoardIntent.SetCardDeadline("a", "2026-12-07"), intents.last())
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text.contains("просрочено") } == true })
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "card-deadline.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            click("Изменить дату"); click("Снять дату")
            assertEquals(BoardIntent.SetCardDeadline("a", null), intents.last()); assertNull(card.deadline)
        } finally { scene.close() }
    }
}
