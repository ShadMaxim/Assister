package app.assister.search.ui.desktop

import app.assister.search.ui.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.board.api.ProjectColor
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.search.api.SearchCommand
import app.assister.search.api.SearchCommandItem
import app.assister.search.api.SearchDeadlineEditor
import app.assister.search.api.SearchIntent
import app.assister.search.api.SearchItem
import app.assister.search.api.SearchUiState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SearchScreenTest {
    @Test fun focusAndInputMatchTheVisibleResults() {
        val first = SearchItem(
            "card:1", "Проверить авторизацию", persistentListOf(10..14), "Android · Текущая · до 27.11 · [3/4]",
            ProjectColor.Green, isProject = false, isDone = false,
        )
        val second = first.copy(id = "card:2", title = "Проверить авторизацию на Windows", metadata = "Android · Позже")
        val archived = first.copy(
            id = "card:3", title = "Авторизация через Google", titleMatches = persistentListOf(0..4),
            metadata = "Android · Архив · W44", isDone = true,
        )
        val hint = "В архиве ещё 1 совпадение — «Авторизация через Google», W44. Нажмите ⌥A, чтобы показать."
        val open = SearchCommandItem(SearchCommand.Open, "Открыть")
        val state = mutableStateOf(SearchUiState(
            query = "автор", items = persistentListOf(first, second), selectedId = first.id,
            archiveHint = hint, commands = persistentListOf(open),
        ))
        val opened = mutableListOf<String>()
        val actions = mutableListOf<SearchIntent.RunCommand>()
        var closed = false
        val scene = ImageComposeScene(width = 720, height = 560, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                val current = state.value
                SearchScreen(current, onIntent = { intent ->
                    when (intent) {
                        is SearchIntent.MoveSelection -> state.value = current.copy(selectedId = second.id)
                        SearchIntent.OpenSelection -> opened += requireNotNull(current.selectedId)
                        is SearchIntent.OpenItem -> opened += intent.id
                        is SearchIntent.RunCommand -> {
                            actions += intent
                            if (intent.command == SearchCommand.EditDeadline) {
                                state.value = current.copy(deadlineEditor = SearchDeadlineEditor(second.title, "27.11.2026", true, false))
                            }
                        }
                        SearchIntent.CancelDeadline -> state.value = current.copy(deadlineEditor = null)
                        SearchIntent.ToggleArchive -> state.value = current.copy(
                            includeArchive = true, items = persistentListOf(first, second, archived), archiveHint = null,
                        )
                        else -> Unit
                    }
                }, onDismiss = { closed = true })
            }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun withText(text: String) = all().first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
            }
            fun input() = all().first {
                it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Поиск проектов и карточек")
            }
            fun key(key: Key, alt: Boolean = false, shift: Boolean = false) {
                assertTrue(scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, isAltPressed = alt, isShiftPressed = shift)), key.toString())
                scene.render()
            }
            fun render(filename: String) {
                val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
                File(dir, filename).writeBytes(assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            }

            render("desktop-search.png")
            assertEquals(true, input().config[SemanticsProperties.Focused])
            assertEquals(true, withText(first.title).config[SemanticsProperties.Selected])
            withText(hint)
            key(Key.DirectionDown)
            assertEquals(true, withText(second.title).config[SemanticsProperties.Selected])
            key(Key.Enter)
            requireNotNull(withText(second.title).config[SemanticsActions.OnClick].action)()
            assertEquals(listOf(second.id, second.id), opened)
            key(Key.Tab)
            assertEquals(true, withText("Открыть").config[SemanticsProperties.Focused])
            key(Key.Tab)
            assertEquals(true, withText("в архиве").config[SemanticsProperties.Focused])
            key(Key.Tab)
            assertEquals(true, input().config[SemanticsProperties.Focused])
            key(Key.A, alt = true)
            render("desktop-search-archive.png")
            withText(archived.metadata)

            val done = SearchCommandItem(SearchCommand.ToggleDone, "Отметить выполненной")
            val move = SearchCommandItem(SearchCommand.MoveNext, "Перенести в «Следующая неделя»")
            val deadline = SearchCommandItem(SearchCommand.EditDeadline, "Задать дедлайн")
            state.value = state.value.copy(commands = persistentListOf(done, move, deadline, open))
            render("desktop-search-commands.png")
            scene.sendKeyEvent(KeyEvent(Key.X, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(Key.D, KeyEventType.KeyDown))
            assertTrue(actions.isEmpty())

            key(Key.Tab)
            assertEquals(true, withText(done.label).config[SemanticsProperties.Focused])
            key(Key.X)
            key(Key.DirectionDown)
            assertEquals(true, withText(move.label).config[SemanticsProperties.Focused])
            key(Key.DirectionRight, shift = true)
            key(Key.Enter)
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            requireNotNull(withText(move.label).config[SemanticsActions.OnClick].action)()
            key(Key.D)
            render("desktop-search-deadline.png")
            val dateInput = all().first {
                it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Дата дедлайна")
            }
            assertEquals(true, dateInput.config[SemanticsProperties.Focused])
            key(Key.Escape)
            assertTrue(!closed)
            assertEquals(listOf(
                SearchIntent.RunCommand(second.id, SearchCommand.ToggleDone),
                SearchIntent.RunCommand(second.id, SearchCommand.MoveNext),
                SearchIntent.RunCommand(second.id, SearchCommand.MoveNext),
                SearchIntent.RunCommand(second.id, SearchCommand.MoveNext),
                SearchIntent.RunCommand(second.id, SearchCommand.EditDeadline),
            ), actions)
            key(Key.Escape)
            assertTrue(closed)
        } finally {
            scene.close()
        }
    }

    @Test fun textCommandShowsActionAndEnterStartsEditing() {
        val intents = mutableListOf<SearchIntent>()
        val scene = ImageComposeScene(width = 720, height = 560, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                SearchScreen(SearchUiState(query = "Добавь задачу", textCommand = "Добавить карточку"), intents::add, {})
            }
        }
        try {
            val image = scene.render()
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "desktop-search-text-command.png").writeBytes(assertNotNull(image.encodeToData(EncodedImageFormat.PNG)).bytes)
            val all = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            assertTrue(all.any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Добавить карточку" } == true })
            assertTrue(scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown)))
            assertEquals(listOf<SearchIntent>(SearchIntent.EditTextCommand), intents)
        } finally {
            scene.close()
        }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
}
