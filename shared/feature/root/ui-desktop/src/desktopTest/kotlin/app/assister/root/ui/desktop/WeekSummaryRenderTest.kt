package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.board.api.WeekSummaryItem
import app.assister.board.api.WeekSummaryProjectItem
import app.assister.board.api.WeekSummaryCardItem
import app.assister.board.api.ProjectColor
import kotlinx.collections.immutable.persistentListOf
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class WeekSummaryRenderTest {
    @Test
    fun rendersClosingTotalsAndAllowsDismissal() {
        var dismissals = 0
        var archivesOpened = 0
        val scene = ImageComposeScene(width = 640, height = 520, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    WeekSummaryContent(WeekSummaryItem(
                        "2026-11-23", "23–29.11", 2, 3, 4,
                        projects = persistentListOf(WeekSummaryProjectItem("Проект", ProjectColor.Green, 2, 3, 4)),
                        mostCarried = persistentListOf(WeekSummaryCardItem("Задача", "Проект", 3)),
                    ), onOpenArchive = { archivesOpened++ }) { dismissals++ }
                }
            }
        }
        try {
            val data = assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "week-summary.png").writeBytes(data.bytes)
            val nodes = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            val labels = nodes.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
            assertTrue(labels.containsAll(listOf("Неделя 23–29.11 закрыта", "Закрыто в архив", "Перенесено", "Поднято из плана", "2", "3", "4", "Проект", "Задача", "↻3 · Проект")))
            val dismiss = nodes.single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "К неделе" } == true
            }
            assertTrue(assertNotNull(dismiss.config.getOrNull(SemanticsActions.OnClick)?.action)())
            assertEquals(1, dismissals)
            val archive = nodes.single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Открыть архив" } == true
            }
            assertTrue(assertNotNull(archive.config.getOrNull(SemanticsActions.OnClick)?.action)())
            assertEquals(1, archivesOpened)
        } finally {
            scene.close()
        }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
}
