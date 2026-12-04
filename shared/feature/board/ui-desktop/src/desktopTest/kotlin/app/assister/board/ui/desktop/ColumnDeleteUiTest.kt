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
import kotlinx.collections.immutable.persistentSetOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class ColumnDeleteUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun systemMenuOmitsDeleteAndCustomRequiresConfirmation() {
        val system = ColumnItem("sys", "Позже", "0", null, persistentListOf())
        val custom = ColumnItem("custom", "На проверке", "1", null, persistentListOf(CardItem("a", "Задача", false)), isCustom = true)
        val content = BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), BoardItem("Проект", "0", persistentListOf(system, custom), "p"))
        val state = mutableStateOf(content)
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 650, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state.value, { intent ->
                intents.add(intent)
                if (intent is BoardIntent.DeleteColumn) state.value = state.value.copy(deleteFailedColumnIds = persistentSetOf(intent.columnId))
            }, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun textExists(label: String) = all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == label } == true }
            fun click(label: String) {
                val target = all().last { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == label } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
                requireNotNull(target.config[SemanticsActions.OnClick].action)()
            }
            var frame = 0L
            fun render() { repeat(30) { frame += 16_000_000; scene.render(frame) } }
            fun menu(name: String) {
                val button = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Действия колонки $name") == true }
                requireNotNull(button.config[SemanticsActions.OnClick].action)()
                render()
            }
            render()
            menu("Позже")
            assertTrue(textExists("Переименовать"))
            assertFalse(textExists("Удалить"))
            // Close the menu by choosing its existing action; then cancel editing with focus-independent outside click is not needed.
            click("Переименовать")
            render()
            menu("На проверке")
            click("Удалить")
            render()
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text.contains("«На проверке»") && t.text.contains("«Позже»") } == true })
            assertTrue(intents.isEmpty())
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "column-delete-confirmation.png").writeBytes(requireNotNull(scene.render(frame).encodeToData(EncodedImageFormat.PNG)).bytes)
            click("Отмена")
            render()
            assertTrue(intents.isEmpty())
            menu("На проверке")
            click("Удалить")
            render()
            click("Удалить")
            render()
            assertEquals(BoardIntent.DeleteColumn("custom"), intents.single())
            assertTrue(textExists("Не удалось удалить колонку. Проверьте, доступна ли колонка «Позже», и попробуйте ещё раз."))
            click("Отмена")
        } finally { scene.close() }
    }
}
