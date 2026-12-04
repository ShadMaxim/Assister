package app.assister.weekarchive.ui.desktop

import androidx.compose.foundation.layout.fillMaxSize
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
import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class WeekArchiveRenderTest {
    @Test fun rendersWeeksAndEmptyArchive() {
        fun render(state: WeekArchiveState, filename: String) {
            val scene = ImageComposeScene(width = 900, height = 600, density = Density(1f)) {
                AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                    WeekArchiveScreen(state, {}, {}, Modifier.fillMaxSize())
                }
            }
            try {
                val data = assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
                val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
                File(dir, filename).writeBytes(data.bytes)
                val labels = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
                    .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
                if (state.weeks.isEmpty()) assertTrue(labels.any { it.contains("пока нет") })
                else assertTrue(labels.containsAll(listOf("Архив · ${state.projectName}", "Задача", "2026-11-23 — 2026-11-29")))
            } finally { scene.close() }
        }
        render(WeekArchiveState("Проект", loading = false), "week-archive-empty.png")
        render(
            WeekArchiveState("Входящие", listOf(WeekArchiveItem("2026-11-23", "2026-11-23 — 2026-11-29", 1, 0, 0)),
                "2026-11-23", listOf(WeekArchiveCard("1", "Задача", "2026-11-27", 0)), loading = false,
                selectedCard = "1", returnEnabled = true, returnHint = "«Задача» → Входящие, статус «Открыта».", isInbox = true),
            "inbox-archive.png",
        )
        render(
            WeekArchiveState("Проект", listOf(WeekArchiveItem("2026-11-23", "2026-11-23 — 2026-11-29", 1, 2, 3)),
                "2026-11-23", listOf(WeekArchiveCard("1", "Задача", "2026-11-27", 2)), loading = false),
            "week-archive.png",
        )
        render(
            WeekArchiveState("Проект", listOf(WeekArchiveItem("2026-11-23", "2026-11-23 — 2026-11-29", 2, 2, 3)),
                "2026-11-23", listOf(WeekArchiveCard("1", "Задача", "2026-11-27", 2), WeekArchiveCard("2", "Добавить аналитику экрана поиска с длинным названием", "2026-11-26", 0)),
                loading = false, selectedCard = "2", returnEnabled = true,
                returnHint = "«Добавить аналитику экрана поиска с длинным названием» → Проект · Текущая неделя, статус «Открыта». В истории карточки останется, что она была выполнена 26.11 и закрыта с неделей 23.11."),
            "week-archive-return.png",
        )
        render(
            WeekArchiveState("Проект", listOf(WeekArchiveItem("2026-11-23", "2026-11-23 — 2026-11-29", 1, 2, 3)),
                "2026-11-23", listOf(WeekArchiveCard("1", "Задача", "2026-11-27", 2)), loading = false, selectedCard = "1",
                returnMessage = "Проект в архиве — сначала восстановите его."),
            "week-archive-project-archived.png",
        )
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
}
