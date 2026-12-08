package app.assister.core.ui.components

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.core.ui.theme.ShortcutLabels
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class UndoNoticeShortcutsTest {
    @Test fun labelsFollowFormFactorAndDesktopOs() {
        fun labels(formFactor: AssisterFormFactor, shortcuts: ShortcutLabels): List<String> {
            val scene = ImageComposeScene(width = 600, height = 150, density = Density(1f)) {
                AssisterTheme(formFactor = formFactor, shortcuts = shortcuts) {
                    AssisterUndoNotice("Выполнено", {})
                }
            }
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            return try {
                scene.render()
                scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
                    .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
            } finally { scene.close() }
        }
        assertTrue(labels(AssisterFormFactor.Mobile, ShortcutLabels.MacOs).contains("Отменить"))
        assertTrue(labels(AssisterFormFactor.Desktop, ShortcutLabels.MacOs).contains("Отменить ⌘Z"))
        assertTrue(labels(AssisterFormFactor.Desktop, ShortcutLabels.Windows).contains("Отменить"))
    }
}
