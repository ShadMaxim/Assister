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
class BoardKeyboardUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    private fun board() = BoardItem("Проект", "0/3", persistentListOf(
        ColumnItem("one", "Текущая", "0/2", 0f, persistentListOf(CardItem("a", "Карточка A", false), CardItem("b", "Карточка B", false))),
        ColumnItem("two", "Следующая", "0", null, persistentListOf()),
        ColumnItem("three", "Позже", "1", null, persistentListOf(CardItem("c", "Карточка C", false)))), "p")

    @Test fun navigationActionsFocusAndSelectionRecovery() {
        var board by mutableStateOf(board())
        var selected by mutableStateOf<CardDetailsItem?>(null)
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
            val state = BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), board, selectedCard = selected)
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state, { intent ->
                intents += intent
                when (intent) {
                    is BoardIntent.OpenCard -> {
                        val col = board.columns.first { it.cards.any { card -> card.id == intent.cardId } }
                        val card = col.cards.first { it.id == intent.cardId }
                        selected = CardDetailsItem(card.id, card.title, board.projectName, col.title, card.isDone, col.id)
                    }
                    BoardIntent.CloseCard -> selected = null
                    else -> Unit
                }
            }, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun key(key: Key, shift: Boolean = false) {
                scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, isShiftPressed = shift))
                scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp, isShiftPressed = shift)); repeat(4) { scene.render() }
            }
            fun selectedTitle(): String? = all().firstOrNull { it.config.getOrNull(SemanticsProperties.Selected) == true }
                ?.let { node -> nodes(node).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.firstOrNull()?.text }
            scene.render(); key(Key.J); assertEquals("Карточка A", selectedTitle())
            key(Key.J); assertEquals("Карточка B", selectedTitle())
            key(Key.J); assertEquals("Карточка C", selectedTitle())
            key(Key.K); assertEquals("Карточка B", selectedTitle())
            key(Key.X); assertEquals(BoardIntent.SetCardDone("b", true), intents.last())
            board = board.copy(columns = board.columns.map { col -> col.copy(cards = col.cards.filterNot { it.id == "b" }.toPersistentList(), allCards = col.allCards.filterNot { it.id == "b" }.toPersistentList()) }.toPersistentList())
            repeat(4) { scene.render() }; assertEquals("Карточка C", selectedTitle())
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "board-keyboard-selection.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            key(Key.E); assertEquals(BoardIntent.OpenCard("c"), intents.last())
            key(Key.Escape); assertEquals(BoardIntent.CloseCard, intents.last())
            key(Key.K); assertEquals("Карточка A", selectedTitle())
            key(Key.N)
            val field = all().last { it.config.getOrNull(SemanticsActions.SetText) != null }
            requireNotNull(field.config[SemanticsActions.SetText].action)(AnnotatedString("текст")); scene.render()
            val count = intents.size
            key(Key.X); assertEquals(count, intents.size)
            key(Key.Escape); key(Key.D)
            assertEquals(BoardIntent.OpenCard("a"), intents.last())
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Дедлайн") == true && it.config.getOrNull(SemanticsProperties.Focused) == true })
            val before = intents.size; key(Key.X); assertEquals(before, intents.size)
            key(Key.Escape); assertEquals(before, intents.size)
            key(Key.Escape); assertEquals(BoardIntent.CloseCard, intents.last())
            key(Key.Enter); assertEquals(BoardIntent.OpenCard("a"), intents.last())
        } finally { scene.close() }
    }

    @Test fun emptyBoardAndModifiersDoNotTriggerActions() {
        val intents = mutableListOf<BoardIntent>()
        val empty = board().copy(columns = board().columns.map { it.copy(cards = persistentListOf(), allCards = persistentListOf()) }.toPersistentList())
        val scene = ImageComposeScene(width = 800, height = 500, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), empty), intents::add, Modifier.fillMaxSize()) }
        }
        try {
            scene.render()
            listOf(Key.J, Key.K, Key.E, Key.Enter, Key.X, Key.D).forEach { scene.sendKeyEvent(KeyEvent(it, KeyEventType.KeyDown)); scene.render() }
            assertTrue(intents.isEmpty())
            scene.sendKeyEvent(KeyEvent(Key.N, KeyEventType.KeyDown, isShiftPressed = true)); scene.render()
            assertFalse(scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }.any { it.config.getOrNull(SemanticsProperties.Focused) == true && it.config.getOrNull(SemanticsActions.SetText) != null })
            scene.sendKeyEvent(KeyEvent(Key.N, KeyEventType.KeyDown)); repeat(4) { scene.render() }
            assertTrue(scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }.any { it.config.getOrNull(SemanticsProperties.Focused) == true && it.config.getOrNull(SemanticsActions.SetText) != null })
        } finally { scene.close() }
    }
    @Test fun selectionScrollsAndDialogDoesNotHandleBoardKeys() {
        val intents = mutableListOf<BoardIntent>()
        val source = board()
        val withCustom = source.copy(columns = source.columns.mapIndexed { index, col -> if (index == 0) col.copy(isCustom = true) else col }.toPersistentList())
        val scene = ImageComposeScene(width = 520, height = 400, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), withCustom), intents::add, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun key(key: Key) { scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp)); repeat(4) { scene.render() } }
            scene.render(); key(Key.J); key(Key.J); key(Key.J)
            val scroll = all().first { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }.config[SemanticsProperties.HorizontalScrollAxisRange]
            assertTrue(scroll.value() > 0f)
            key(Key.K); key(Key.K)
            val menu = all().firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Действия колонки Текущая") == true } ?: error("missing column menu")
            requireNotNull(menu.config[SemanticsActions.OnClick].action)(); repeat(30) { scene.render(it * 16_000_000L) }
            val delete = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }.firstOrNull { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Удалить" } == true && it.config.getOrNull(SemanticsActions.OnClick) != null } ?: error("missing delete action")
            requireNotNull(delete.config[SemanticsActions.OnClick].action)(); repeat(4) { scene.render() }
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Удалить колонку?" } == true })
            key(Key.X); assertTrue(intents.isEmpty())
        } finally { scene.close() }
    }

}
