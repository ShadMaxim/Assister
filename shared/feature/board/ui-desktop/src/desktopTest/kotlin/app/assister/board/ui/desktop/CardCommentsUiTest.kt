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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import app.assister.board.api.*
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CardCommentsUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun shortcutFocusValidationRetryAndCount() {
        var card by mutableStateOf(CardDetailsItem("a", "Задача", "Проект", "Текущая", false, "one", timeline = persistentListOf(app.assister.board.api.CardTimelineItem("e", "Создана", "Вы", "28.11.2026 09:00", false))))
        var open by mutableStateOf(false)
        var fail = true
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 800, density = Density(1f)) {
            val board = BoardItem("Проект", "0/1", persistentListOf(ColumnItem("one", "Текущая", "0/1", 0f,
                persistentListOf(CardItem("a", "Задача", false, commentCount = card.comments.size)))), "p")
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                BoardScreen(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), board, selectedCard = if (open) card else null), { intent ->
                    intents += intent
                    when (intent) {
                        is BoardIntent.OpenCard -> open = true
                        BoardIntent.CloseCard -> open = false
                        is BoardIntent.AddCardComment -> if (fail) card = card.copy(commentError = true) else card = card.copy(
                            comments = (card.comments + CardCommentItem("id", intent.text, "Вы", "29.11.2026 12:00")).toPersistentList(),
                            timeline = (card.timeline + app.assister.board.api.CardTimelineItem("id", intent.text, "Вы", "29.11.2026 12:00", true)).toPersistentList(),
                            commentError = false, commentVersion = card.commentVersion + 1)
                        else -> Unit
                    }
                }, Modifier.fillMaxSize())
            }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun key(key: Key) { scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp)); repeat(5) { scene.render() } }
            fun field() = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Новый комментарий") == true && it.config.getOrNull(SemanticsActions.SetText) != null }
            fun enter(value: String) { requireNotNull(field().config[SemanticsActions.SetText].action)(AnnotatedString(value)); repeat(4) { scene.render() } }
            fun has(text: String) = all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { value -> value.text.contains(text) } == true }
            scene.render(); key(Key.J); key(Key.C)
            assertEquals(BoardIntent.OpenCard("a"), intents.last())
            assertEquals(true, field().config.getOrNull(SemanticsProperties.Focused))
            enter("  "); val before = intents.size; key(Key.Enter); assertEquals(before, intents.size)
            enter("Комментарий"); key(Key.Enter); assertEquals(BoardIntent.AddCardComment("a", "Комментарий"), intents.last())
            assertTrue(has("Не удалось отправить комментарий"))
            assertEquals("Комментарий", field().config[SemanticsProperties.EditableText].text)
            fail = false
            val button = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Отправить комментарий") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            requireNotNull(button.config[SemanticsActions.OnClick].action)(); repeat(5) { scene.render() }
            assertEquals("", field().config[SemanticsProperties.EditableText].text)
            assertTrue(has("ЖУРНАЛ")); assertTrue(has("1 комм")); assertFalse(has("Вы · 29.11.2026 12:00"))
            val journal = all().first { it.config.getOrNull(SemanticsProperties.StateDescription) == "Свернут" && it.config.getOrNull(SemanticsActions.OnClick) != null }
            requireNotNull(journal.config[SemanticsActions.OnClick].action)(); repeat(5) { scene.render() }
            assertTrue(has("Вы · 29.11.2026 12:00"))
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "card-comments.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            key(Key.Escape); key(Key.C)
            assertEquals(true, field().config.getOrNull(SemanticsProperties.Focused))
            val after = intents.size; key(Key.C); assertEquals(after, intents.size)
        } finally { scene.close() }
    }
}
