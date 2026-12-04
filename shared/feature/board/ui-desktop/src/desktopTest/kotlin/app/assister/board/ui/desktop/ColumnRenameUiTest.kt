package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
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
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class ColumnRenameUiTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun renameRejectsBlankCancelsAndSubmits() {
        val column = ColumnItem("c", "Текущая неделя", "0/0", 0f, persistentListOf())
        val state = mutableStateOf(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)),
            BoardItem("Проект", "0/0", persistentListOf(column), "p")))
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 900, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                BoardScreen(state.value, { intent ->
                    intents.add(intent)
                    if (intent is BoardIntent.RenameColumn) {
                        val board = requireNotNull(state.value.board)
                        state.value = state.value.copy(board = board.copy(columns = persistentListOf(column.copy(title = intent.title))))
                    }
                }, Modifier.fillMaxSize())
            }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            var frame = 0L
            fun render() { repeat(30) { frame += 16_000_000; scene.render(frame) } }
            fun openEditor(name: String) {
                val menu = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Действия колонки $name") == true }
                requireNotNull(menu.config[SemanticsActions.OnClick].action)()
                render()
                val rename = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }.first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Переименовать" } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
                requireNotNull(rename.config[SemanticsActions.OnClick].action)()
                render()
            }
            fun field() = all().first { it.config.getOrNull(SemanticsActions.SetText) != null }
            fun type(value: String) { requireNotNull(field().config[SemanticsActions.SetText].action)(AnnotatedString(value)); render() }
            fun key(key: Key) { scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp)); render() }
            render()
            openEditor("Текущая неделя")
            assertEquals(true, field().config.getOrNull(SemanticsProperties.Focused))
            assertEquals("Текущая неделя", field().config[SemanticsProperties.EditableText].text)
            type("   ")
            key(Key.Enter)
            assertTrue(intents.isEmpty())
            type("Черновик")
            key(Key.Escape)
            assertTrue(intents.isEmpty())
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "ТЕКУЩАЯ НЕДЕЛЯ" } == true })
            openEditor("Текущая неделя")
            type("  План  ")
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "column-rename.png").writeBytes(requireNotNull(scene.render(frame).encodeToData(EncodedImageFormat.PNG)).bytes)
            key(Key.Enter)
            assertEquals(BoardIntent.RenameColumn("c", "План"), intents.single())
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "ПЛАН" } == true })
            openEditor("План")
            key(Key.Enter)
            assertEquals(1, intents.size)
        } finally { scene.close() }
    }
    @Test fun failedRenameKeepsTextAndCanRetry() {
        val column = ColumnItem("c", "Текущая", "0/0", 0f, persistentListOf())
        val state = mutableStateOf(BoardUiState.Content("", persistentListOf(ProjectItem("p", "Проект", true)),
            BoardItem("Проект", "0/0", persistentListOf(column), "p")))
        var attempts = 0
        val scene = ImageComposeScene(width = 900, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                BoardScreen(state.value, { intent ->
                    if (intent is BoardIntent.RenameColumn) {
                        attempts++
                        if (attempts == 1) state.value = state.value.copy(renameFailedColumnIds = kotlinx.collections.immutable.persistentSetOf("c"))
                        else state.value = state.value.copy(renameFailedColumnIds = kotlinx.collections.immutable.persistentSetOf(),
                            board = requireNotNull(state.value.board).copy(columns = persistentListOf(column.copy(title = intent.title))))
                    }
                }, Modifier.fillMaxSize())
            }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            var frame = 0L
            fun render() { repeat(30) { frame += 16_000_000; scene.render(frame) } }
            fun key() { scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp)); render() }
            render()
            requireNotNull(all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Действия колонки Текущая") == true }.config[SemanticsActions.OnClick].action)()
            render()
            val menu = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }.first {
                it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Переименовать" } == true && it.config.getOrNull(SemanticsActions.OnClick) != null
            }
            requireNotNull(menu.config[SemanticsActions.OnClick].action)()
            render()
            val field = all().first { it.config.getOrNull(SemanticsActions.SetText) != null }
            requireNotNull(field.config[SemanticsActions.SetText].action)(AnnotatedString("План"))
            render()
            key()
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Не удалось переименовать. Попробуйте ещё раз." } == true })
            assertEquals("План", all().first { it.config.getOrNull(SemanticsActions.SetText) != null }.config[SemanticsProperties.EditableText].text)
            key()
            assertEquals(2, attempts)
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "ПЛАН" } == true })
        } finally { scene.close() }
    }

}
