package app.assister.search.ui.mobile

import app.assister.search.ui.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import app.assister.board.api.ProjectColor
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.search.api.*
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class SearchScreenTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
    @Test fun phoneSearchSelectsCommandsFiltersArchiveAndOpens() {
        val first = SearchItem("card:1", "Проверить авторизацию", persistentListOf(10..14), "Android · Текущая", ProjectColor.Green, false, false)
        val second = first.copy(id = "card:2", title = "Проверить авторизацию на Windows")
        var state by mutableStateOf(SearchUiState(query = "автор", items = persistentListOf(first, second), selectedId = first.id,
            commands = persistentListOf(SearchCommandItem(SearchCommand.ToggleDone, "Отметить выполненной"), SearchCommandItem(SearchCommand.Open, "Открыть")),
            archiveHint = "В архиве ещё 1 совпадение. Нажмите ⌥A, чтобы показать."))
        val intents = mutableListOf<SearchIntent>()
        var closed = false
        val scene = ImageComposeScene(width = 320, height = 900, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                SearchScreen(state, { intent ->
                    intents += intent
                    when (intent) {
                        is SearchIntent.SelectItem -> state = state.copy(selectedId = intent.id)
                        SearchIntent.ToggleArchive -> state = state.copy(includeArchive = !state.includeArchive)
                        SearchIntent.ToggleActive -> state = state.copy(includeActive = !state.includeActive)
                        else -> Unit
                    }
                }, { closed = true })
            }
        }
        try {
            var frame = 0L
            fun render() { repeat(40) { frame += 16_000_000; scene.render(frame) } }
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun text(node: SemanticsNode) = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
            fun clickText(value: String) {
                val node = all().first { text(it) == value }
                val button = all().last { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(node.boundsInRoot.center) }
                requireNotNull(button.config[SemanticsActions.OnClick].action)(); render()
            }
            render()
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "android-search.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            val highlighted = all().first { text(it) == first.title }.config[SemanticsProperties.Text].first()
            assertTrue(highlighted.spanStyles.isNotEmpty())
            assertTrue(all().any { text(it).contains("Включите «Архив»") })
            clickText("Архив"); assertEquals(SearchIntent.ToggleArchive, intents.last())
            assertTrue(state.includeActive && state.includeArchive)
            clickText("Активные  ✓"); assertEquals(SearchIntent.ToggleActive, intents.last())
            assertTrue(!state.includeActive && state.includeArchive)
            val choose = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Команды для ${second.title}") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            requireNotNull(choose.config[SemanticsActions.OnClick].action)(); render()
            assertEquals(SearchIntent.SelectItem("card:2"), intents.last())
            File(dir, "android-search-sheet.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.PaneTitle) == "Команды результата" })
            clickText("Отметить выполненной"); assertEquals(SearchIntent.RunCommand("card:2", SearchCommand.ToggleDone), intents.last())
            clickText(first.title); assertEquals(SearchIntent.SelectItem("card:1"), intents.last())
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.PaneTitle) == "Команды результата" })
            clickText("Открыть"); assertEquals(SearchIntent.RunCommand("card:1", SearchCommand.Open), intents.last())
            val query = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Поиск проектов и карточек") == true && it.config.getOrNull(SemanticsActions.SetText) != null }
            requireNotNull(query.config[SemanticsActions.SetText].action)(AnnotatedString("новый")); render()
            assertEquals(SearchIntent.EditQuery("новый"), intents.last())
            val back = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Назад из поиска") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            requireNotNull(back.config[SemanticsActions.OnClick].action)(); assertTrue(closed)
        } finally { scene.close() }
    }

    @Test fun emptyProjectSearchShowsItsScopeAndHint() {
        val state = SearchUiState(projectScoped = true, projectName = "Доработки для ассистента")
        val scene = ImageComposeScene(width = 320, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { SearchScreen(state, {}, {}) }
        }
        try {
            repeat(10) { scene.render() }
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            val texts = all.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
            assertTrue(texts.contains("Доработки для ассистента"))
            assertTrue(texts.contains("Найдите нужную карточку"))
            assertTrue(all.any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Поиск в проекте") == true })
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "android-project-search-empty.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
        } finally { scene.close() }
    }

    @Test fun deadlineEditorRemainsInTheSheetAndCanBeCancelled() {
        val item = SearchItem("card:1", "Задача", persistentListOf(), "Проект", ProjectColor.Blue, false, false)
        var state by mutableStateOf(SearchUiState(query = "задача", items = persistentListOf(item), selectedId = item.id,
            commands = persistentListOf(SearchCommandItem(SearchCommand.EditDeadline, "Задать дедлайн"))))
        val scene = ImageComposeScene(width = 320, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { SearchScreen(state, { intent ->
                when (intent) {
                    is SearchIntent.RunCommand -> if (intent.command == SearchCommand.EditDeadline) state = state.copy(deadlineEditor = SearchDeadlineEditor("Задача", "", false, false))
                    SearchIntent.CancelDeadline -> state = state.copy(deadlineEditor = null)
                    else -> Unit
                }
            }, {}) }
        }
        try {
            var frame = 0L
            fun render() { repeat(40) { frame += 16_000_000; scene.render(frame) } }
            fun all() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            fun clickText(value: String) {
                val node = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == value } == true }
                val button = all().last { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(node.boundsInRoot.center) }
                requireNotNull(button.config[SemanticsActions.OnClick].action)(); render()
            }
            render(); clickText("Задача"); clickText("Задать дедлайн")
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.PaneTitle) == "Команды результата" })
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text.contains("Дедлайн · Задача") } == true })
            clickText("Отмена")
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Задать дедлайн" } == true })
        } finally { scene.close() }
    }

    @Test fun resultTapSelectsForCommands() {
        val first = SearchItem("project:p", "Проект", persistentListOf(), "Проект", ProjectColor.Blue, true, false)
        val intents = mutableListOf<SearchIntent>()
        val scene = ImageComposeScene(width = 320, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { SearchScreen(SearchUiState(query = "Про", items = persistentListOf(first)), intents::add, {}) }
        }
        try {
            scene.render()
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            val label = all.first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Проект" } == true }
            val target = all.first { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.contains(label.boundsInRoot.center) }
            requireNotNull(target.config[SemanticsActions.OnClick].action)()
            assertEquals(SearchIntent.SelectItem("project:p"), intents.last())
        } finally { scene.close() }
    }
}
