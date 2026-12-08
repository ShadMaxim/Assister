package app.assister.board.ui.mobile

import app.assister.board.ui.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import app.assister.board.api.BoardIntent
import app.assister.board.ui.preview.previewCardDetails
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CardScreenTest {
    @Test fun actionsAndCommentRetryOnPhoneScreen() {
        var card by mutableStateOf(previewCardDetails)
        val intents = mutableListOf<BoardIntent>()
        val hapticEvents = mutableListOf<HapticFeedbackType>()
        val haptic = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { hapticEvents += hapticFeedbackType }
        }
        val scene = ImageComposeScene(width = 412, height = 915, density = Density(1f)) {
            CompositionLocalProvider(LocalHapticFeedback provides haptic) {
              AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                CardScreen(card, { intent ->
                    intents += intent
                    when (intent) {
                        is BoardIntent.SetCardDone -> card = card.copy(isDone = intent.isDone)
                        is BoardIntent.AddCardComment -> card = if (!card.commentError) card.copy(commentError = true)
                            else card.copy(commentError = false, commentVersion = card.commentVersion + 1)
                        else -> Unit
                    }
                })
              }
            }
        }
        try {
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            var frame = 0L
            fun render() { repeat(120) { frame += 16_000_000; scene.render(frame) } }
            fun described(label: String) = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            fun click(node: SemanticsNode) { requireNotNull(node.config[SemanticsActions.OnClick].action)(); render() }
            fun field() = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Новый комментарий") == true && it.config.getOrNull(SemanticsActions.SetText) != null }
            render()
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "android-card.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            fun hasComment() = all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Сборка готова к проверке." } == true }
            val journal = all().first { it.config.getOrNull(SemanticsProperties.StateDescription) == "Свернут" && it.config.getOrNull(SemanticsActions.OnClick) != null }
            assertTrue(!hasComment())
            click(journal)
            assertTrue(hasComment())
            val expandedJournal = all().first { it.config.getOrNull(SemanticsProperties.StateDescription) == "Развернут" && it.config.getOrNull(SemanticsActions.OnClick) != null }
            click(expandedJournal)
            assertTrue(!hasComment())
            val status = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Отметить выполненной" } == true }
            val statusButton = all().first { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(status.boundsInRoot.center) }
            click(statusButton)
            assertEquals(BoardIntent.SetCardDone(card.id, true), intents.last())
            assertEquals(listOf(HapticFeedbackType.Confirm), hapticEvents)
            val undoStatus = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Вернуть в работу" } == true }
            val undoButton = all().first { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(undoStatus.boundsInRoot.center) }
            click(undoButton)
            assertEquals(BoardIntent.SetCardDone(card.id, false), intents.last())
            assertEquals(listOf(HapticFeedbackType.Confirm), hapticEvents)
            click(all().first { it.config.getOrNull(SemanticsProperties.StateDescription) == "Свернут" && it.config.getOrNull(SemanticsActions.OnClick) != null })
            click(all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Добавить комментарий" } == true && it.config.getOrNull(SemanticsActions.OnClick) != null })
            requireNotNull(field().config[SemanticsActions.SetText].action)(AnnotatedString("Проверка")); render()
            click(described("Отправить комментарий"))
            assertEquals(BoardIntent.AddCardComment(card.id, "Проверка"), intents.last())
            assertEquals("Проверка", field().config[SemanticsProperties.EditableText].text)
            click(described("Отправить комментарий"))
            assertEquals("", field().config[SemanticsProperties.EditableText].text)
            click(described("Назад к доске")); assertEquals(BoardIntent.CloseCard, intents.last())
        } finally { scene.close() }
    }
}
