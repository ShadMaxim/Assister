package app.assister.root.ui.desktop

import app.assister.root.ui.preview.previewRootComponent
import app.assister.root.ui.preview.previewRootBoard
import app.assister.settings.ui.preview.previewSettingsComponent
import app.assister.settings.ui.preview.previewSettings
import app.assister.sync.api.*
import app.assister.sync.ui.desktop.DesktopSyncUi

import app.assister.root.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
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
import app.assister.board.ui.DefaultArchiveUi
import app.assister.board.ui.desktop.BoardContent
import app.assister.board.ui.desktop.DesktopBoardUi
import app.assister.inbox.ui.desktop.DesktopInboxUi
import app.assister.search.ui.desktop.DesktopSearchUi
import app.assister.settings.ui.desktop.DesktopSettingsUi
import app.assister.voice.ui.desktop.DesktopVoiceUi
import app.assister.week.ui.desktop.DesktopMyWeekUi
import app.assister.weekarchive.ui.desktop.DesktopWeekArchiveUi
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.InboxCardItem
import app.assister.inbox.api.InboxComponent
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxUiState
import app.assister.root.api.RootComponent
import app.assister.root.ui.preview.PreviewRootComponent
import app.assister.search.api.SearchComponent
import com.arkivanov.decompose.router.slot.ChildSlot
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class ShellRenderTest {
    @Test fun settingsAndStatusUseSameSyncComponent() {
        val actions = mutableListOf<SyncIntent>()
        val component = object : SyncComponent {
            override val uiState = MutableStateFlow(SyncUiState("В очереди 3", SyncTone.Waiting,
                "Запустите обмен вручную.", "test@example.org", sendLabel = "Синхронизировать"))
            override fun onIntent(intent: SyncIntent) { actions.add(intent) }
        }
        val preview = previewRootComponent(previewRootBoard)
        val root = object : PreviewRootComponent(preview.board, preview.inbox) {
            override val sync = component
            override val stack = MutableValue(ChildStack(active = Child.Created<String, RootComponent.Child>(
                "settings", RootComponent.Child.Settings(previewSettingsComponent(previewSettings.copy(accountEmail = "test@example.org"))))))
        }
        val scene = ImageComposeScene(width = 1440, height = 960, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { RootContent(root, testRootUi, Modifier.fillMaxSize()) }
        }
        try {
            repeat(4) { scene.render() }
            fun matching(label: String) = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                .filter { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true }
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "sync-settings.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            assertEquals(2, matching("В очереди 3").size)
            requireNotNull(matching("Синхронизировать").single().config[SemanticsActions.OnClick].action)()
            val badge = matching("В очереди 3").single { it.config.getOrNull(SemanticsActions.OnClick) != null }
            requireNotNull(badge.config[SemanticsActions.OnClick].action)()
            assertEquals(listOf<SyncIntent>(SyncIntent.Send(), SyncIntent.Open), actions)
        } finally { scene.close() }
    }

    private val testRootUi = DesktopRootUi(
        DesktopBoardUi(), DefaultArchiveUi(), DesktopMyWeekUi(), DesktopInboxUi(),
        DesktopSearchUi(), DesktopSettingsUi(), DesktopVoiceUi(), DesktopWeekArchiveUi(), DesktopSyncUi(),
    )

    @Test
    fun rendersDesktopShell() = render("desktop-shell", 3)

    @Test
    fun rendersLongProjectList() = render("desktop-shell-long", 40)

    @Test
    fun inboxNavigationDisplaysLatestOpenCount() {
        val board = object : BoardComponent {
            override val uiState = MutableStateFlow<BoardUiState>(
                BoardUiState.Content("", persistentListOf(ProjectItem("one", "Проект", true)), null),
            )
            override fun onIntent(intent: BoardIntent) = Unit
        }
        val cards = persistentListOf(
            InboxCardItem("talk", "Посмотреть доклад про Compose Hot Reload", "голос · 26.11", isDone = false),
            InboxCardItem("domain", "Продлить домен", "быстрый ввод · 28.11", isDone = false),
            InboxCardItem("book", "Вернуть книгу", "быстрый ввод · 25.11 · выполнено 25.11", isDone = true),
        )
        val inboxComponent = object : InboxComponent {
            override val uiState = MutableStateFlow(InboxUiState(loading = false, openCount = 1))
            override fun onIntent(intent: InboxIntent) = Unit
        }
        val boardChild = Child.Created<String, RootComponent.Child>("board", RootComponent.Child.Board(board))
        var searches = 0
        val root = object : PreviewRootComponent(board, inboxComponent) {
            override val stack = MutableValue(ChildStack(active = boardChild))
            override fun showSearch() { searches++ }
            override fun showInbox() {
                stack.value = ChildStack(
                    active = Child.Created("inbox", RootComponent.Child.Inbox(inbox)),
                    backStack = listOf(boardChild),
                )
            }
            override fun showBoard() { stack.value = ChildStack(active = boardChild) }
        }
        val scene = ImageComposeScene(width = 1440, height = 960, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { RootContent(root, testRootUi, Modifier.fillMaxSize()) }
        }
        try {
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun inboxItem(): SemanticsNode = all().first { item ->
                item.config.getOrNull(SemanticsActions.OnClick) != null &&
                    item.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Входящие" } == true
            }
            fun labels() = inboxItem().config[SemanticsProperties.Text].map { it.text }
            scene.render()
            assertEquals(listOf("Входящие", "1"), labels())
            val searchButton = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Поиск и команды") }
            requireNotNull(searchButton.config[SemanticsActions.OnClick].action)()
            assertTrue(scene.sendKeyEvent(KeyEvent(Key.K, KeyEventType.KeyDown, isMetaPressed = true)))
            assertEquals(2, searches)
            assertEquals(false, inboxItem().config[SemanticsProperties.Selected])

            inboxComponent.uiState.value = InboxUiState(
                loading = false, cards = cards, openCount = 2, doneCount = 1, weekNumber = 48,
            )
            scene.render()
            assertEquals(listOf("Входящие", "2"), labels())
            requireNotNull(inboxItem().config[SemanticsActions.OnClick].action)()
            scene.render()
            assertEquals(true, inboxItem().config[SemanticsProperties.Selected])
            assertTrue(all().any { row ->
                row.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "2 открыто · 1 выполнено · в архив входящих при закрытии недели" } == true
            })
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "desktop-inbox.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)

            root.showBoard()
            inboxComponent.uiState.value = InboxUiState(loading = false, openCount = 0)
            scene.render()
            assertEquals(listOf("Входящие", "0"), labels())
            assertEquals(false, inboxItem().config[SemanticsProperties.Selected])
        } finally {
            scene.close()
        }
    }

    @Test
    fun commandCommaOpensSettings() {
        var opened = 0
        val scene = ImageComposeScene(width = 1000, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                Shell(BoardUiState.Loading, {}, Modifier.fillMaxSize(), onShowSettings = { opened++ }) { }
            }
        }
        try {
            scene.render()
            assertTrue(scene.sendKeyEvent(KeyEvent(Key.Comma, KeyEventType.KeyDown, isMetaPressed = true)))
            assertEquals(1, opened)
        } finally { scene.close() }
    }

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
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                Shell(state, intents::add, Modifier.fillMaxSize()) { }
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
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { Shell(state, intents::add, Modifier.fillMaxSize()) {} }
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
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { Shell(state, intents::add, Modifier.fillMaxSize()) {} }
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
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                Shell(state, intents::add, Modifier.fillMaxSize()) {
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
