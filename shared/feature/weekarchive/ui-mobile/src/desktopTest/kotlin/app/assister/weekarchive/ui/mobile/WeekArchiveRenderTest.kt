package app.assister.weekarchive.ui.mobile

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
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
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

@OptIn(ExperimentalComposeUiApi::class)
class WeekArchiveRenderTest {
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
                WeekArchiveScreen(state, {}, {}, {}, {}, Modifier)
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

    @Test fun inboxWeekPickerSelectsAnArchivedWeek() {
        val weeks = listOf(
            WeekArchiveItem("2026-11-23", "23–29 ноя", 2, 0, 0),
            WeekArchiveItem("2026-11-16", "16–22 ноя", 1, 0, 0),
        )
        val state = WeekArchiveState("Входящие", weeks, "2026-11-23", loading = false, isInbox = true)
        val selected = mutableListOf<String>()
        val scene = ImageComposeScene(width = 412, height = 915, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                WeekArchiveScreen(state, selected::add, {}, {}, {})
            }
        }
        try {
            var frame = 0L
            fun render() { repeat(20) { frame += 16_000_000; scene.render(frame) } }
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun click(label: String) {
                val text = all().first { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(label) } == true }
                val target = all().filter { node -> node.config.getOrNull(SemanticsActions.OnClick) != null && node.boundsInRoot.contains(text.boundsInRoot.center) }.minBy { it.boundsInRoot.width * it.boundsInRoot.height }
                requireNotNull(target.config[SemanticsActions.OnClick].action)()
                render()
            }
            render()
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "android-inbox-archive-picker.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            click("23–29 ноя")
            click("16–22 ноя")
            assertEquals(listOf("2026-11-16"), selected)
        } finally { scene.close() }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
}
