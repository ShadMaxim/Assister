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
import app.assister.core.ui.components.UndoNoticeButtonTag
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class UndoNoticeUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    private fun board() = BoardItem("Android", "0/1", persistentListOf(
        ColumnItem("one", "Текущая неделя", "0/1", 0f, persistentListOf(CardItem("a", "Карточка A", false))),
        ColumnItem("two", "Следующая неделя", "0", null, persistentListOf()),
        ColumnItem("three", "Позже", "0", null, persistentListOf())), "p")
    private fun ImageComposeScene.all() = semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
    private fun ImageComposeScene.cmdZ() {
        sendKeyEvent(KeyEvent(Key.Z, KeyEventType.KeyDown, isMetaPressed = true))
        sendKeyEvent(KeyEvent(Key.Z, KeyEventType.KeyUp, isMetaPressed = true)); repeat(4) { render() }
    }
    private fun ImageComposeScene.key(key: Key) {
        sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown)); sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp)); repeat(4) { render() }
    }
    private fun ImageComposeScene.undoButton() = all().first { it.config.getOrNull(SemanticsProperties.TestTag) == UndoNoticeButtonTag }
    private fun ImageComposeScene.texts() = all().flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }

    @Test fun buttonAndShortcutUndoSameActionButNotInsideTextField() {
        var notice by mutableStateOf<UndoNoticeItem?>(UndoNoticeItem(7, "Перемещено «Карточка A»", "Android · Следующая неделя"))
        var selected by mutableStateOf<CardDetailsItem?>(null)
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1200, height = 700, density = Density(1f)) {
            val state = BoardUiState.Content("", persistentListOf(ProjectItem("p", "Android", true)), board(), selectedCard = selected, undoNotice = notice)
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                BoardScreen(state, { intent ->
                    intents += intent
                    if (intent is BoardIntent.OpenCard) selected = CardDetailsItem("a", "Карточка A", "Android", "Текущая неделя", false, "one")
                    if (intent == BoardIntent.CloseCard) selected = null
                }, Modifier.fillMaxSize())
            }
        }
        try {
            scene.render()
            assertTrue("Перемещено «Карточка A»" in scene.texts() && " → Android · Следующая неделя" in scene.texts())
            requireNotNull(scene.undoButton().config[SemanticsActions.OnClick].action)()
            assertEquals(BoardIntent.Undo(7), intents.last())
            scene.cmdZ()
            assertEquals(listOf(BoardIntent.Undo(7), BoardIntent.Undo(7)), intents.filterIsInstance<BoardIntent.Undo>())

            // ⌘Z в поле ввода остаётся штатной отменой текста.
            scene.key(Key.N)
            val field = scene.all().last { it.config.getOrNull(SemanticsActions.SetText) != null }
            requireNotNull(field.config[SemanticsActions.SetText].action)(AnnotatedString("черновик")); scene.render()
            assertTrue(scene.all().any { it.config.getOrNull(SemanticsActions.SetText) != null && it.config.getOrNull(SemanticsProperties.Focused) == true })
            scene.cmdZ()
            assertEquals(2, intents.count { it is BoardIntent.Undo })
            scene.key(Key.Escape)

            // В панели карточки ⌘Z отменяет то же действие.
            scene.key(Key.J); scene.key(Key.E)
            assertEquals(BoardIntent.OpenCard("a"), intents.last())
            scene.cmdZ()
            assertEquals(BoardIntent.Undo(7), intents.last())

            // Во время отмены кнопка и клавиша не отправляют повтор.
            notice = notice!!.copy(busy = true); repeat(2) { scene.render() }
            val count = intents.size
            scene.cmdZ()
            assertTrue(scene.undoButton().config.contains(SemanticsProperties.Disabled))
            assertEquals(count, intents.size)
            notice = null; repeat(2) { scene.render() }
            scene.cmdZ()
            assertEquals(count, intents.size)
        } finally { scene.close() }
    }

    @Test fun noticeHidesAfterEightSecondsExceptWhileBusy() {
        val scheduler = TestCoroutineScheduler()
        var notice by mutableStateOf<UndoNoticeItem?>(UndoNoticeItem(3, "Выполнено «Карточка A»"))
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1f), coroutineContext = UnconfinedTestDispatcher(scheduler)) {
            val state = BoardUiState.Content("", persistentListOf(ProjectItem("p", "Android", true)), board(), undoNotice = notice)
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state, intents::add, Modifier.fillMaxSize()) }
        }
        try {
            scene.render()
            scheduler.advanceTimeBy(7_999); scene.render()
            assertTrue(intents.none { it is BoardIntent.DismissUndo })
            scheduler.advanceTimeBy(2); scene.render()
            assertEquals(listOf(BoardIntent.DismissUndo(3)), intents.filterIsInstance<BoardIntent.DismissUndo>())
            intents.clear()
            notice = UndoNoticeItem(4, "Удалено «Карточка A»", busy = true); scene.render()
            scheduler.advanceTimeBy(20_000); scene.render()
            assertTrue(intents.isEmpty())
            notice = notice!!.copy(busy = false, error = "Карточку уже изменили"); scene.render()
            scheduler.advanceTimeBy(8_001); scene.render()
            assertEquals(listOf<BoardIntent>(BoardIntent.DismissUndo(4)), intents)
        } finally { scene.close() }
    }

    @Test fun longTitleFitsAndRenders() {
        val long = "Очень длинное название карточки, которое не помещается в одну строку уведомления и должно аккуратно сокращаться многоточием"
        listOf(
            "undo-notice.png" to UndoNoticeItem(1, "Добавлено «Подготовить демо голосовых команд»", "Android · Следующая неделя"),
            "undo-notice-long.png" to UndoNoticeItem(2, "Перемещено «$long»", "Android · Следующая неделя", error = "Карточку уже изменили — отмена недоступна"),
        ).forEach { (file, notice) ->
            val scene = ImageComposeScene(width = 1440, height = 960, density = Density(1f)) {
                val state = BoardUiState.Content("Неделя 48", persistentListOf(ProjectItem("p", "Android", true)), board(), undoNotice = notice)
                AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(state, {}, Modifier.fillMaxSize()) }
            }
            try {
                val image = scene.render()
                val button = scene.undoButton().boundsInRoot
                assertTrue(button.right <= 1440 && button.width > 0, "Кнопка «Отменить» видна целиком")
                val destination = scene.all().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == " → Android · Следующая неделя" } }
                assertTrue(destination.layoutInfo.width > 0 && destination.boundsInRoot.right <= button.left, "Место назначения не перекрыто кнопкой")
                val message = scene.all().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == notice.message } }
                assertTrue(message.boundsInRoot.height < destination.boundsInRoot.height * 2.5f, "Название занимает не больше двух строк: ${message.boundsInRoot} / ${destination.boundsInRoot}")
                val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
                File(dir, file).writeBytes(requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).bytes)
            } finally { scene.close() }
        }
    }
}
