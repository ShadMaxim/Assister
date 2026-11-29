package app.assister.root.ui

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
import app.assister.core.ui.theme.AssisterPlatform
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
        val scene = ImageComposeScene(width = 640, height = 320, density = Density(1f)) {
            AssisterTheme(platform = AssisterPlatform.Desktop) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    WeekSummaryContent(WeekSummaryItem("2026-11-23", "23–29.11", 2, 3, 4)) { dismissals++ }
                }
            }
        }
        try {
            val data = assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "week-summary.png").writeBytes(data.bytes)
            val nodes = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            val labels = nodes.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
            assertTrue(labels.containsAll(listOf("Неделя 23–29.11 закрыта", "Закрыто в архив", "Перенесено", "Поднято из плана", "2", "3", "4")))
            val dismiss = nodes.single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Продолжить" } == true
            }
            assertTrue(assertNotNull(dismiss.config.getOrNull(SemanticsActions.OnClick)?.action)())
            assertEquals(1, dismissals)
        } finally {
            scene.close()
        }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
}
