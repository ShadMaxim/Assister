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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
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
class CardStatusUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun panelAndBoardUseSameActionAndRetryFailure() {
        var card by mutableStateOf(CardDetailsItem("a", "Задача", "Проект", "Текущая", false, "one"))
        var fail = true
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 700, density = Density(1f)) {
            val board = BoardItem("Проект", if (card.isDone) "1/1" else "0/1", persistentListOf(ColumnItem("one", "Текущая", "0/1", 0f,
                persistentListOf(CardItem("a", "Задача", card.isDone, statusSaving = card.statusSaving, statusError = card.statusError)))), "p")
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), board, selectedCard = card), { intent ->
                intents += intent
                if (intent is BoardIntent.SetCardDone) card = if (fail) card.copy(statusError = true) else card.copy(isDone = intent.isDone, statusError = false)
            }, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun click() { val node = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Изменить статус карточки") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }; requireNotNull(node.config[SemanticsActions.OnClick].action)(); repeat(4) { scene.render() } }
            fun key(key: Key) { scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp)); repeat(4) { scene.render() } }
            scene.render(); key(Key.X)
            assertEquals(BoardIntent.SetCardDone("a", true), intents.last()); assertEquals(false, card.isDone)
            assertTrue(all().count { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text.startsWith("Не удалось изменить статус") } == true } >= 2)
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "card-status-error.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            fail = false; click(); assertEquals(true, card.isDone)
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "выполнена" } == true })
            click(); assertEquals(BoardIntent.SetCardDone("a", false), intents.last()); assertEquals(false, card.isDone)
            card = card.copy(statusSaving = true); repeat(3) { scene.render() }
            val count = intents.size; key(Key.X); assertEquals(count, intents.size)
        } finally { scene.close() }
    }
}
