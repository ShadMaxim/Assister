package app.assister.board.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.board.ui.preview.previewCardDetails
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CardTimelineSectionTest {
    @Test fun journalStartsCollapsedAndCommentsRemainAccessible() {
        val scene = ImageComposeScene(width = 500, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                CardCommentsSection(previewCardDetails, {}, {}, autoFocus = false, focusRequest = 0)
            }
        }
        fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
        fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
        fun texts() = all().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
        fun journal() = all().first { node -> node.config.getOrNull(SemanticsActions.OnClick) != null && node.config.getOrNull(SemanticsProperties.StateDescription) != null }
        var frame = 0L
        fun render() { repeat(30) { frame += 16_000_000; scene.render(frame) } }
        try {
            render()
            assertFalse(texts().contains("Сборка готова к проверке."))
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Новый комментарий") == true })
            assertTrue(texts().contains("Комментарии сохраняются в журнале карточки"))
            requireNotNull(journal().config[SemanticsActions.OnClick].action)(); render()
            assertTrue(texts().contains("Сборка готова к проверке."))
            requireNotNull(journal().config[SemanticsActions.OnClick].action)(); render()
            assertFalse(texts().contains("Сборка готова к проверке."))
        } finally { scene.close() }
    }
}
