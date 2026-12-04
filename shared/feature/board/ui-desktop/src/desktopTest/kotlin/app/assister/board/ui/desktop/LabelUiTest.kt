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
class LabelUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun assignRemoveCreateAndRetry() {
        var card by mutableStateOf(CardDetailsItem("card", "Задача", "Проект", "Текущая", false, "one", labels = persistentListOf(LabelOption("id", "Поиск", false))))
        var fail = true
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 720, density = Density(1f)) {
            val board = BoardItem("Проект", "0/1", persistentListOf(ColumnItem("one", "Текущая", "0/1", 0f, persistentListOf(CardItem("card", "Задача", false)))), "p")
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { BoardScreen(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)), board, selectedCard = card), { intent ->
                intents += intent
                when (intent) {
                    is BoardIntent.SetLabelAssigned -> card = card.copy(labels = card.labels.map { if (it.id == intent.labelId) it.copy(assigned = intent.assigned) else it }.toPersistentList(), labelsError = false, labelsVersion = card.labelsVersion + 1)
                    is BoardIntent.CreateAndAssignLabel -> if (fail) card = card.copy(labelsError = true) else card = card.copy(labels = (card.labels + LabelOption("new", intent.name, true)).toPersistentList(), labelsError = false, labelsVersion = card.labelsVersion + 1)
                    else -> Unit
                }
            }, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun clickDesc(label: String) {
                val node = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
                requireNotNull(node.config[SemanticsActions.OnClick].action)(); repeat(4) { scene.render() }
            }
            fun clickText(label: String) {
                val node = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
                requireNotNull(node.config[SemanticsActions.OnClick].action)(); repeat(4) { scene.render() }
            }
            fun text(value: String) {
                val node = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Название новой метки") == true && it.config.getOrNull(SemanticsActions.SetText) != null }
                requireNotNull(node.config[SemanticsActions.SetText].action)(AnnotatedString(value)); repeat(3) { scene.render() }
            }
            fun key(key: Key) { scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp)); repeat(4) { scene.render() } }
            scene.render(); clickText("+ метка"); clickDesc("Назначить метку Поиск")
            assertEquals(BoardIntent.SetLabelAssigned("card", "id", true), intents.last())
            assertTrue(card.labels.single().assigned)
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "card-labels.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            clickDesc("Снять метку Поиск"); assertEquals(BoardIntent.SetLabelAssigned("card", "id", false), intents.last())
            clickText("Создать метку"); text("   "); val count = intents.size; key(Key.Enter); assertEquals(count, intents.size)
            text("Новая"); key(Key.Enter); assertTrue(card.labelsError)
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text.contains("Не удалось изменить метки") } == true })
            val field = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Название новой метки") == true && it.config.getOrNull(SemanticsActions.SetText) != null }
            assertEquals("Новая", field.config[SemanticsProperties.EditableText].text)
            fail = false; clickDesc("Сохранить новую метку")
            assertTrue(card.labels.last().assigned); assertEquals("Новая", card.labels.last().name)
        } finally { scene.close() }
    }
}
