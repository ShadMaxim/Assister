package app.assister.root.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardItem
import app.assister.board.api.BoardUiState
import app.assister.board.api.CardItem
import app.assister.board.api.ColumnItem
import app.assister.board.api.ProjectItem
import app.assister.board.api.ProjectColor
import app.assister.board.ui.BoardContent
import app.assister.core.ui.theme.AssisterPlatform
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class DesktopShellRenderTest {
    @Test
    fun rendersDesktopShell() = render("desktop-shell", 3)

    @Test
    fun rendersLongProjectList() = render("desktop-shell-long", 40)

    @Test
    fun projectMenuDispatchesPinAndColor() {
        val state = BoardUiState.Content(
            weekLabel = "",
            projects = persistentListOf(
                ProjectItem("one", "Один", true),
                ProjectItem("two", "Два", false, ProjectColor.Blue, true),
            ),
            board = null,
        )
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1440, height = 960, density = Density(1f)) {
            AssisterTheme(platform = AssisterPlatform.Desktop) {
                DesktopShell(state, intents::add, Modifier.fillMaxSize()) { }
            }
        }
        try {
            val initialImage = requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "desktop-project-groups.png").writeBytes(initialImage.bytes)
            fun allNodes() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            val labels = allNodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
            assertTrue(labels.indexOf("ЗАКРЕПЛЁННЫЕ") < labels.indexOf("Два"))
            assertTrue(labels.indexOf("Два") < labels.indexOf("ПРОЕКТЫ"))
            assertTrue(labels.indexOf("ПРОЕКТЫ") < labels.indexOf("Один"))
            fun openMenu() {
                val project = allNodes().first { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Один" } == true
                }
                val position = project.positionInRoot + Offset(20f, 10f)
                scene.sendPointerEvent(PointerEventType.Press, position, buttons = PointerButtons(isSecondaryPressed = true))
                scene.sendPointerEvent(PointerEventType.Release, position, buttons = PointerButtons())
                scene.render()
            }
            fun selectMenuItem(title: String) {
                val item = allNodes().first { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
                }
                requireNotNull(item.config[SemanticsActions.OnClick].action)()
                scene.render()
            }
            openMenu()
            repeat(30) { frame -> scene.render(frame * 16_000_000L) }
            val menuImage = requireNotNull(scene.render(500_000_000L).encodeToData(EncodedImageFormat.PNG))
            File(dir, "desktop-project-menu.png").writeBytes(menuImage.bytes)
            selectMenuItem("Закрепить")
            assertEquals(BoardIntent.SetProjectPinned("one", true), intents.last())
            openMenu()
            selectMenuItem("Архивировать")
            assertEquals(BoardIntent.ArchiveProject("one"), intents.last())
            openMenu()
            selectMenuItem("Синий")
            assertEquals(BoardIntent.SetProjectColor("one", ProjectColor.Blue), intents.last())
        } finally {
            scene.close()
        }
    }

    @Test
    fun projectDialogAcceptsChoicesAndRejectsBlankName() {
        val state = BoardUiState.Content("", persistentListOf(), null, projectDialogOpen = true,
            currentWeekDates = "23–29.11", nextWeekDates = "30.11–06.12")
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1440, height = 960, density = Density(1f)) {
            AssisterTheme(platform = AssisterPlatform.Desktop) { DesktopShell(state, intents::add, Modifier.fillMaxSize()) {} }
        }
        try {
            scene.render()
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            repeat(30) { frame -> scene.render(frame * 16_000_000L) }
            File(dir, "new-project-dialog.png").writeBytes(requireNotNull(scene.render(500_000_000L).encodeToData(EncodedImageFormat.PNG)).bytes)
            fun nodesNow() = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            val input = nodesNow().first { it.config.getOrNull(SemanticsActions.SetText) != null }
            requireNotNull(input.config[SemanticsActions.SetText].action)(AnnotatedString("   "))
            scene.render()
            requireNotNull(nodesNow().first { it.config.getOrNull(SemanticsActions.OnImeAction) != null }.config[SemanticsActions.OnImeAction].action)()
            assertTrue(intents.isEmpty())
            requireNotNull(nodesNow().first { it.config.getOrNull(SemanticsActions.SetText) != null }.config[SemanticsActions.SetText].action)(AnnotatedString("  Книги  "))
            scene.render()
            val blue = nodesNow().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Синий") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            requireNotNull(blue.config[SemanticsActions.OnClick].action)()
            val pin = nodesNow().first { it.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Switch }
            requireNotNull(pin.config[SemanticsActions.OnClick].action)()
            scene.render()
            requireNotNull(nodesNow().first { it.config.getOrNull(SemanticsActions.OnImeAction) != null }.config[SemanticsActions.OnImeAction].action)()
            assertEquals(BoardIntent.CreateProject("Книги", ProjectColor.Blue, true), intents.single())
        } finally { scene.close() }
    }

    @Test
    fun projectReadErrorKeepsListAndOffersRetry() {
        val state = BoardUiState.Content("", persistentListOf(ProjectItem("one", "Один", true)), null, projectsError = true)
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1000, height = 700, density = Density(1f)) {
            AssisterTheme(platform = AssisterPlatform.Desktop) { DesktopShell(state, intents::add, Modifier.fillMaxSize()) {} }
        }
        try {
            scene.render()
            val all = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            assertTrue(all.any { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Один" } == true })
            val retry = all.first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Повторить" } == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
            assertTrue(requireNotNull(retry.config[SemanticsActions.RequestFocus].action)())
            requireNotNull(retry.config[SemanticsActions.OnClick].action)()
            assertEquals(BoardIntent.RetryProjects, intents.single())
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "desktop-projects-error.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
        } finally { scene.close() }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    private fun render(name: String, projectCount: Int) {
        val projects = (1..projectCount).map { index ->
            ProjectItem("project-$index", if (index == 1) "Android" else "Проект $index", index == 1)
        }.toPersistentList()
        val state = BoardUiState.Content(
            weekLabel = "W48 · 23–29.11",
            projects = projects,
            board = BoardItem(
                projectName = "Android",
                progressLabel = "1/3",
                columns = persistentListOf(
                    ColumnItem(
                        id = "current",
                        title = "Текущая неделя",
                        counter = "1/3",
                        progress = 1f / 3,
                        cards = persistentListOf(
                            CardItem("one", "Обновить экран поиска", false),
                            CardItem("two", "Сравнить Room и SQLDelight", false),
                            CardItem("three", "Ревью MR по аналитике", true),
                        ),
                    ),
                    ColumnItem("next", "Следующая неделя", "0", null, persistentListOf()),
                    ColumnItem("later", "Позже", "0", null, persistentListOf()),
                ),
            ),
        )
        val component = object : BoardComponent {
            override val uiState = MutableStateFlow<BoardUiState>(state)
            override fun onIntent(intent: BoardIntent) = Unit
        }
        val intents = mutableListOf<BoardIntent>()
        val scene = ImageComposeScene(width = 1440, height = 960, density = Density(1f)) {
            AssisterTheme(platform = AssisterPlatform.Desktop) {
                DesktopShell(state, intents::add, Modifier.fillMaxSize()) {
                    BoardContent(component, Modifier.fillMaxSize())
                }
            }
        }
        try {
            val data = requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            val file = File(dir, "$name.png").apply { writeBytes(data.bytes) }
            assertTrue(file.length() > 0)
            scene.sendPointerEvent(PointerEventType.Press, Offset(60f, 180f))
            scene.sendPointerEvent(PointerEventType.Release, Offset(60f, 180f))
            assertEquals(BoardIntent.SelectProject("project-2"), intents.single())
            if (projectCount == 3) {
                val button = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                    .first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "+ Новый проект" } == true }
                requireNotNull(button.config[SemanticsActions.OnClick].action)()
                assertEquals(BoardIntent.OpenProjectDialog, intents.last())
            }
            if (projectCount > 3) {
                val scrollNode = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
                    .first { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
                val scrollRange = scrollNode.config[SemanticsProperties.VerticalScrollAxisRange]
                val before = scrollRange.value()
                scene.sendPointerEvent(PointerEventType.Scroll, Offset(80f, 400f), scrollDelta = Offset(0f, 600f))
                val scrolled = requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes
                assertFalse(data.bytes.contentEquals(scrolled), "Project list should scroll")
                assertTrue(scrollRange.value() > before, "Project scroll position should advance")
                requireNotNull(scrollNode.config[SemanticsActions.ScrollBy].action)(0f, 5000f)
                repeat(100) { frame -> scene.render(frame * 16_000_000L) }
                assertTrue(scrollRange.value() >= scrollRange.maxValue() - 1f, "The end of the project list should be reachable")
                val bottom = requireNotNull(scene.render(1_700_000_000L).encodeToData(EncodedImageFormat.PNG)).bytes
                File(dir, "$name-scrolled.png").writeBytes(bottom)
            }
        } finally {
            scene.close()
        }
    }
}
