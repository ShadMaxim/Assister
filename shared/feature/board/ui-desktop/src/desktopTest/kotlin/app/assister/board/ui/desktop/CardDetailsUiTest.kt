package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.board.api.*
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CardDetailsUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    @Test fun clickOpensPanelEscapeAndButtonCloseIt() {
        val details = CardDetailsItem("a", "Карточка A", "Проект", "Текущая", false)
        var state by mutableStateOf(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)),
            BoardItem("Проект", "0/1", persistentListOf(ColumnItem("one", "Текущая", "0/1", 0f,
                persistentListOf(CardItem("a", "Карточка A", false)))), "p")))
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                BoardScreen(state, { intent ->
                    intents += intent
                    when (intent) {
                        is BoardIntent.OpenCard -> state = state.copy(selectedCard = details)
                        BoardIntent.CloseCard -> state = state.copy(selectedCard = null)
                        else -> Unit
                    }
                }, Modifier.fillMaxSize())
            }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun text(label: String) = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == label } == true }
            fun clickCard() {
                val point = text("Карточка A").positionInRoot + Offset(20f, 8f)
                scene.sendPointerEvent(PointerEventType.Press, point, buttons = PointerButtons(isPrimaryPressed = true))
                scene.sendPointerEvent(PointerEventType.Release, point, buttons = PointerButtons())
                scene.render()
            }
            scene.render(); clickCard()
            assertEquals(BoardIntent.OpenCard("a"), intents.last())
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "ПРОЕКТ / ТЕКУЩАЯ" } == true })
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "открыта" } == true })
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "card-details.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyUp)); scene.render()
            assertEquals(BoardIntent.CloseCard, intents.last())
            assertEquals(null, state.selectedCard)
            clickCard()
            val close = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Закрыть карточку") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            requireNotNull(close.config[SemanticsActions.OnClick].action)(); scene.render()
            assertEquals(BoardIntent.CloseCard, intents.last())
            assertEquals(null, state.selectedCard)
        } finally { scene.close() }
    }
}
