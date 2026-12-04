package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.board.api.ProjectItem
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.ui.preview.previewRootBoard
import java.io.File
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class ProjectsScreenTest {
    @Test fun rendersPinnedProjectsBeforeOthersAndProgress() {
        val state = previewRootBoard.copy(projects = persistentListOf(
            ProjectItem("other", "Дом", false, progressDone = 1, progressTotal = 3),
            ProjectItem("pinned", "Assister", false, isPinned = true, progressDone = 2, progressTotal = 5),
        ))
        val scene = ImageComposeScene(width = 412, height = 800, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { ProjectsScreen(state, 1, {}, {}, {}, {}) }
        }
        try {
            val image = scene.render()
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "android-projects.png").writeBytes(assertNotNull(image.encodeToData(EncodedImageFormat.PNG)).bytes)
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            val all = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun node(text: String) = all.first { it.config.getOrNull(SemanticsProperties.Text)?.any { value -> value.text == text } == true }
            assertTrue(node("Assister").boundsInRoot.top < node("Дом").boundsInRoot.top)
            assertTrue(all.any { it.config.getOrNull(SemanticsProperties.Text)?.any { value -> value.text.startsWith("2/5") } == true })
        } finally { scene.close() }
    }
}
