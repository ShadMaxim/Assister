package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.board.api.BoardItem
import app.assister.board.api.BoardUiState
import app.assister.board.api.ProjectItem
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
class StatusTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun hintsFollowNavigationAndAvailableProjects() {
        val board = BoardUiState.Content("", persistentListOf(ProjectItem("a", "Один", true), ProjectItem("b", "Два", false)),
            BoardItem("Один", "0", persistentListOf(), "a"))
        val state = mutableStateOf<BoardUiState>(board)
        val archive = mutableStateOf(false)
        val scene = ImageComposeScene(width = 800, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                Shell(state.value, {}, Modifier.fillMaxSize(), archiveSelected = archive.value) { }
            }
        }
        try {
            fun texts() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }
            scene.render()
            assertTrue("Локальный режим" in texts())
            assertTrue("↵ — добавить в поле · ⌘1…2 — проекты" in texts())
            archive.value = true
            scene.render()
            assertTrue("Tab — переход между действиями · ⌘1…2 — проекты" in texts())
            assertFalse("↵ — добавить в поле · ⌘1…2 — проекты" in texts())
            state.value = BoardUiState.Content("", persistentListOf(), null)
            scene.render()
            assertTrue("Tab — переход между действиями" in texts())
            assertFalse(texts().any { it.contains("⌘1") })
            archive.value = false
            scene.render()
            assertEquals("", statusHints(state.value, false))
        } finally { scene.close() }
    }
    @Test fun narrowStatusKeepsLocalModeVisible() {
        val scene = ImageComposeScene(width = 260, height = 30, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                Status("Tab — переход между действиями · ⌘1…5 — проекты", Modifier.fillMaxWidth())
            }
        }
        try {
            val data = requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "status-narrow.png").writeBytes(data.bytes)
            val local = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }.first {
                it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Локальный режим" } == true
            }
            assertTrue(local.positionInRoot.x + local.size.width <= 260)
        } finally { scene.close() }
    }
}
