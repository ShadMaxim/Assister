package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.board.api.ProjectColor
import app.assister.board.api.WeekSummaryItem
import app.assister.board.api.WeekSummaryProjectItem
import app.assister.board.api.WeekSummaryCardItem
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.collections.immutable.persistentListOf
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

@OptIn(ExperimentalComposeUiApi::class)
class WeekSummaryRenderTest {
    @Test fun rendersDataAndFailureStates() {
        val summary = WeekSummaryItem("2026-11-23", "16–22 ноября", 11, 5, 6, projects = persistentListOf(WeekSummaryProjectItem("Android", ProjectColor.Green, 5, 2, 2, "android")), mostCarried = persistentListOf(WeekSummaryCardItem("Записаться к стоматологу", "Android", 3)))
        render(summary, "android-week-summary.png")
        render(summary.copy(dismissFailed = true), "android-week-summary-error.png")
        render(summary.copy(projects = persistentListOf(), mostCarried = persistentListOf(), dismissing = true), "android-week-summary-dismissing.png")
    }

    private fun render(summary: WeekSummaryItem, filename: String) {
        val scene = ImageComposeScene(width = 412, height = 915, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { WeekSummaryScreen(summary, {}, {}, {}, Modifier) }
        }
        try {
            val data = assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, filename).writeBytes(data.bytes)
            val labels = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
            assertTrue(labels.any { it.contains("Неделя") })
            if (summary.dismissFailed) assertTrue(labels.any { it.contains("Не удалось") })
        } finally { scene.close() }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
}
