package app.assister.weekarchive.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.weekarchive.api.WeekArchiveCard
import app.assister.weekarchive.api.WeekArchiveItem
import app.assister.weekarchive.api.WeekArchiveState
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

@OptIn(ExperimentalComposeUiApi::class)
class AndroidWeekArchiveRenderTest {
    @Test fun rendersArchiveAndReturnPreview() {
        val state = WeekArchiveState(
            projectName = "Android",
            weeks = listOf(WeekArchiveItem("2026-11-23", "2026-11-23 — 2026-11-29", 2, 1, 0)),
            selectedWeek = "2026-11-23",
            cards = listOf(WeekArchiveCard("card", "Починить поворот экрана", "2026-11-27", 1)),
            loading = false,
            selectedCard = "card",
            returnEnabled = true,
            returnHint = "Карточка вернётся в текущую неделю. Прошлое выполнение останется в истории.",
        )
        val scene = ImageComposeScene(width = 412, height = 915, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                AndroidWeekArchiveScreen(state, {}, {}, {}, {}, Modifier)
            }
        }
        try {
            val data = assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "android-week-archive.png").writeBytes(data.bytes)
            val labels = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
            assertTrue(labels.any { it.contains("Архив · Android") })
            assertTrue(labels.contains("Починить поворот экрана"))
            assertTrue(labels.contains("Вернуть в работу"))
        } finally { scene.close() }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
}
