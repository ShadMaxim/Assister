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
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class ChecklistUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun createsEditsMarksDeletesAndShowsProgress() {
        var card by mutableStateOf(CardDetailsItem("card", "Задача", "Проект", "Текущая", false, "one"))
        var fail by mutableStateOf(true)
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 720, density = Density(1f)) {
            val board = BoardItem("Проект", "0/1", persistentListOf(ColumnItem("one", "Текущая", "0/1", 0f,
                persistentListOf(CardItem("card", "Задача", false, checklistDone = card.checklist.count { it.isDone }, checklistTotal = card.checklist.size)))), "p")
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                BoardScreen(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), board, selectedCard = card), { intent ->
                    intents += intent
                    when (intent) {
                        is BoardIntent.AddChecklistItem -> if (fail) card = card.copy(checklistAddError = true) else card = card.copy(
                            checklist = (card.checklist + ChecklistEntry("id${card.checklist.size}", intent.title, false)).toPersistentList(),
                            checklistAddError = false, checklistAddVersion = card.checklistAddVersion + 1)
                        is BoardIntent.RenameChecklistItem -> card = card.copy(checklist = card.checklist.map { if (it.id == intent.itemId) it.copy(title = intent.title) else it }.toPersistentList())
                        is BoardIntent.SetChecklistItemDone -> card = card.copy(checklist = card.checklist.map { if (it.id == intent.itemId) it.copy(isDone = intent.isDone) else it }.toPersistentList())
                        is BoardIntent.DeleteChecklistItem -> card = card.copy(checklist = card.checklist.filterNot { it.id == intent.itemId }.toPersistentList())
                        else -> Unit
                    }
                }, Modifier.fillMaxSize())
            }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun containsText(label: String) = all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true }
            fun click(label: String) {
                val node = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
                requireNotNull(node.config[SemanticsActions.OnClick].action)(); repeat(4) { scene.render() }
            }
            fun type(label: String, value: String) {
                val node = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true && it.config.getOrNull(SemanticsActions.SetText) != null }
                requireNotNull(node.config[SemanticsActions.SetText].action)(AnnotatedString(value)); repeat(3) { scene.render() }
            }
            fun key(key: Key) { scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp)); repeat(4) { scene.render() } }
            scene.render(); assertTrue(containsText("ЧЕК-ЛИСТ 0/0"))
            click("Добавить пункт чек-листа"); type("Новый пункт чек-листа", "   "); key(Key.Enter)
            assertTrue(intents.isEmpty())
            type("Новый пункт чек-листа", "Первый длинный пункт для проверки переноса текста в панели карточки"); key(Key.Enter)
            assertTrue(containsText("Не удалось добавить пункт. Попробуйте ещё раз."))
            fail = false; click("Сохранить новый пункт")
            assertEquals(1, card.checklist.size); assertTrue(containsText("ЧЕК-ЛИСТ 0/1")); assertTrue(containsText("[0/1]"))
            val longTitle = card.checklist.single().title
            click("Статус пункта $longTitle"); assertTrue(containsText("ЧЕК-ЛИСТ 1/1")); assertTrue(containsText("[1/1]")); assertEquals(false, card.isDone)
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "checklist-card.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            click("Изменить пункт $longTitle"); type("Редактировать пункт id0", "Переименован"); key(Key.Enter)
            assertEquals("Переименован", card.checklist.single().title)
            click("Добавить пункт чек-листа"); type("Новый пункт чек-листа", "Отменить"); val count = intents.size; key(Key.Escape)
            assertEquals(count, intents.size); assertEquals(1, card.checklist.size)
            click("Удалить пункт Переименован"); assertTrue(card.checklist.isEmpty()); assertTrue(containsText("ЧЕК-ЛИСТ 0/0"))
        } finally { scene.close() }
    }
}
