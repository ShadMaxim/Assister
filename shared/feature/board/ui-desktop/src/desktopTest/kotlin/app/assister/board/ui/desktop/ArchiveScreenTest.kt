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
import app.assister.board.api.ArchiveUiState
import app.assister.board.api.ArchivedProjectItem
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class ArchiveScreenTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun rendersAndRestoresAndShowsEmptyState() {
        val state = mutableStateOf(ArchiveUiState(listOf(ArchivedProjectItem("p", "Книги", "28.11.2026"))))
        val restored = mutableListOf<String>()
        var backs = 0
        val scene = ImageComposeScene(width = 1000, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { ArchiveScreen(state.value, restored::add, { backs++ }, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun click(label: String) {
                val node = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == label } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
                requireNotNull(node.config[SemanticsActions.OnClick].action)()
            }
            fun screenshot(name: String) {
                val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
                File(dir, name).writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            }
            scene.render()
            screenshot("archive-projects.png")
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "В архиве с 28.11.2026" } == true })
            click("Восстановить")
            assertEquals(listOf("p"), restored)
            state.value = ArchiveUiState(emptyList())
            scene.render()
            screenshot("archive-empty.png")
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "В архиве пока нет проектов" } == true })
            click("Вернуться к доске")
            assertEquals(1, backs)
        } finally { scene.close() }
    }
    @Test fun deletionRequiresConfirmationAndCancelDoesNotDelete() {
        val project = ArchivedProjectItem("p", "Книги", "28.11.2026")
        val state = mutableStateOf(ArchiveUiState(listOf(project)))
        val requested = mutableListOf<String>()
        var deletes = 0
        val scene = ImageComposeScene(width = 1000, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                ArchiveScreen(state.value, {}, {}, Modifier.fillMaxSize(),
                    { requested.add(it); state.value = state.value.copy(deleteTarget = project) },
                    { state.value = state.value.copy(deleteTarget = null) }, { deletes++ })
            }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun click(label: String) {
                val node = all().last { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == label } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
                requireNotNull(node.config[SemanticsActions.OnClick].action)()
            }
            var frame = 0L
            fun render() { repeat(30) { frame += 16_000_000; scene.render(frame) } }
            render()
            click("Удалить")
            render()
            assertEquals(listOf("p"), requested)
            assertEquals(0, deletes)
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text.contains("«Книги»") } == true })
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "archive-delete-confirmation.png").writeBytes(requireNotNull(scene.render(frame).encodeToData(EncodedImageFormat.PNG)).bytes)
            click("Отмена")
            render()
            assertEquals(0, deletes)
            click("Удалить")
            render()
            click("Удалить")
            assertEquals(1, deletes)
        } finally { scene.close() }
    }

}
