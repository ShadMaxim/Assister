package app.assister.core.ui.components

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DeadlinePickerTest {
    @Test fun phoneCanKeepOrRemoveOptionalTime() = render(AssisterFormFactor.Mobile, 412, 915, "mobile")

    @Test fun desktopCanKeepOrRemoveOptionalTime() = render(AssisterFormFactor.Desktop, 1100, 800, "desktop")

    private fun render(formFactor: AssisterFormFactor, width: Int, height: Int, name: String) {
        var selected: String? = null
        val scene = ImageComposeScene(width = width, height = height, density = Density(1f)) {
            AssisterTheme(formFactor = formFactor) {
                DeadlinePickerButton("07.12.2026 14:30", { selected = it })
            }
        }
        fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
        fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
        fun click(label: String) {
            val node = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true }
            val target = all().first { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(node.boundsInRoot.center) }
            requireNotNull(target.config[SemanticsActions.OnClick].action)()
            repeat(3) { scene.render() }
        }
        try {
            scene.render()
            val field = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Дедлайн") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            assertNull(field.config.getOrNull(SemanticsActions.SetText))
            click("07.12.2026 14:30")
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Время: 14:30" } == true })
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "deadline-date-picker-$name.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            click("Время: 14:30")
            File(dir, "deadline-time-picker-$name.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            click("Готово")
            click("Выбрать")
            assertEquals("07.12.2026 14:30", selected)
            click("07.12.2026 14:30")
            click("Без времени")
            click("Выбрать")
            assertEquals("07.12.2026", selected)
        } finally { scene.close() }
    }
}
