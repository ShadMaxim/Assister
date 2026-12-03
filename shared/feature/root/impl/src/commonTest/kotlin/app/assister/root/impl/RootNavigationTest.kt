package app.assister.root.impl

import app.assister.board.api.ArchiveComponent
import app.assister.board.api.ArchiveUiState
import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.inbox.api.InboxComponent
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxUiState
import app.assister.root.api.RootComponent
import app.assister.root.api.SearchComponent
import app.assister.root.api.SearchIntent
import app.assister.root.api.SearchUiState
import app.assister.root.impl.search.SearchComponentFactory
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.SearchTarget
import kotlinx.datetime.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlinx.coroutines.flow.MutableStateFlow

class RootNavigationTest {
    private val unusedVoice = app.assister.root.impl.voice.VoiceComponentFactory { _, _, _, _, _, _ -> error("Voice is not used in this test") }
    private val unusedQuickAdd = app.assister.quickadd.api.QuickAddComponent.Factory { _, _, _ -> error("Quick add is not used in this test") }
    private val unusedSearch = SearchComponentFactory { _, _ -> error("Search is not used in this test") }

    private val inbox = object : InboxComponent {
        override val uiState = MutableStateFlow(InboxUiState())
        override fun onIntent(intent: InboxIntent) = Unit
    }

    @Test fun weeklyArchiveReceivesProjectAndReturnsToBoard() {
        val board = object : BoardComponent {
            override val uiState = MutableStateFlow<BoardUiState>(BoardUiState.Loading)
            override fun onIntent(intent: BoardIntent) = Unit
        }
        val archive = object : ArchiveComponent {
            override val uiState = MutableStateFlow(ArchiveUiState())
            override fun restore(projectId: String) = Unit
            override fun requestDelete(projectId: String) = Unit
            override fun cancelDelete() = Unit
            override fun confirmDelete() = Unit
        }
        val weekArchive = object : app.assister.root.api.WeekArchiveComponent {
            override val uiState = MutableStateFlow(app.assister.root.api.WeekArchiveState("Проект"))
            override fun selectWeek(start: String) = Unit
            override fun moveWeek(offset: Int) = Unit
            override fun selectCard(id: String) = Unit
            override fun moveCard(offset: Int) = Unit
            override fun returnCard() = Unit
        }
        var args: List<String?>? = null
        val root = DefaultRootComponent(app.assister.root.api.SettingsComponent.Factory { error("not used") },
            BoardComponent.Factory { board },
            ArchiveComponent.Factory { archive },
            app.assister.root.api.WeekArchiveComponent.Factory { _, project, name, week, _ ->
                args = listOf(project, name, week)
                weekArchive
            },
            app.assister.week.api.MyWeekComponent.Factory { _, _ -> error("not used") },
            InboxComponent.Factory { inbox },
            unusedSearch,
            unusedQuickAdd,
            unusedVoice,
            DefaultComponentContext(LifecycleRegistry()),
        )
        root.showWeekArchive("p1", "Проект", "2026-11-23")
        assertSame(weekArchive, assertIs<RootComponent.Child.WeekArchive>(root.stack.value.active.instance).component)
        kotlin.test.assertEquals(listOf("p1", "Проект", "2026-11-23"), args)
        root.showBoard()
        assertSame(board, assertIs<RootComponent.Child.Board>(root.stack.value.active.instance).component)
    }

    @Test fun archiveKeepsBoardAndReturnsToSameComponent() {
        val board = object : BoardComponent {
            override val uiState = MutableStateFlow<BoardUiState>(BoardUiState.Loading)
            override fun onIntent(intent: BoardIntent) = Unit
        }
        val archive = object : ArchiveComponent {
            override val uiState = MutableStateFlow(ArchiveUiState())
            override fun restore(projectId: String) = Unit
            override fun requestDelete(projectId: String) = Unit
            override fun cancelDelete() = Unit
            override fun confirmDelete() = Unit
        }
        val root = DefaultRootComponent(app.assister.root.api.SettingsComponent.Factory { error("not used") }, BoardComponent.Factory { board }, ArchiveComponent.Factory { archive },
            app.assister.root.api.WeekArchiveComponent.Factory { _, _, _, _, _ -> error("not used") },
            app.assister.week.api.MyWeekComponent.Factory { _, _ -> error("not used") },
            InboxComponent.Factory { inbox },
            unusedSearch,
            unusedQuickAdd,
            unusedVoice,
            DefaultComponentContext(LifecycleRegistry()))
        assertSame(board, assertIs<RootComponent.Child.Board>(root.stack.value.active.instance).component)
        root.showProjects()
        assertIs<RootComponent.Child.Projects>(root.stack.value.active.instance)
        root.showAndroidProject("project")
        assertIs<RootComponent.Child.AndroidBoard>(root.stack.value.active.instance)
        root.showProjects()
        assertIs<RootComponent.Child.Projects>(root.stack.value.active.instance)
        root.showBoard()
        root.showArchive()
        assertSame(archive, assertIs<RootComponent.Child.Archive>(root.stack.value.active.instance).component)
        assertSame(board, assertIs<RootComponent.Child.Board>(root.stack.value.backStack.single().instance).component)
        root.showArchive()
        kotlin.test.assertEquals(1, root.stack.value.backStack.size)
        root.showBoard()
        assertSame(board, assertIs<RootComponent.Child.Board>(root.stack.value.active.instance).component)
        root.showBoard()
        assertSame(board, assertIs<RootComponent.Child.Board>(root.stack.value.active.instance).component)

        root.showInbox()
        assertSame(root.inbox, assertIs<RootComponent.Child.Inbox>(root.stack.value.active.instance).component)
        inbox.uiState.value = InboxUiState(loading = false, openCount = 1)
        root.showArchive()
        root.showBoard()
        assertSame(board, assertIs<RootComponent.Child.Board>(root.stack.value.active.instance).component)
        kotlin.test.assertEquals(1, root.inbox.uiState.value.openCount)
        root.showInbox()
        assertSame(inbox, assertIs<RootComponent.Child.Inbox>(root.stack.value.active.instance).component)
    }

    @Test fun myWeekOpensSourceCardOnBoard() {
        val intents = mutableListOf<BoardIntent>()
        val board = object : BoardComponent {
            override val uiState = MutableStateFlow<BoardUiState>(BoardUiState.Loading)
            override fun onIntent(intent: BoardIntent) { intents += intent }
        }
        var open: ((String, String) -> Unit)? = null
        val myWeek = object : app.assister.week.api.MyWeekComponent {
            override val uiState = MutableStateFlow<app.assister.week.api.MyWeekUiState>(app.assister.week.api.MyWeekUiState.Loading)
            override fun onIntent(intent: app.assister.week.api.MyWeekIntent) = Unit
        }
        val archive = object : ArchiveComponent {
            override val uiState = MutableStateFlow(ArchiveUiState())
            override fun restore(projectId: String) = Unit
            override fun requestDelete(projectId: String) = Unit
            override fun cancelDelete() = Unit
            override fun confirmDelete() = Unit
        }
        val root = DefaultRootComponent(app.assister.root.api.SettingsComponent.Factory { error("not used") }, BoardComponent.Factory { board }, ArchiveComponent.Factory { archive },
            app.assister.root.api.WeekArchiveComponent.Factory { _, _, _, _, _ -> error("not used") },
            app.assister.week.api.MyWeekComponent.Factory { _, onOpen -> open = onOpen; myWeek },
            InboxComponent.Factory { inbox },
            unusedSearch,
            unusedQuickAdd,
            unusedVoice,
            DefaultComponentContext(LifecycleRegistry()))
        root.showArchive()
        root.showMyWeek()
        assertSame(myWeek, assertIs<RootComponent.Child.MyWeek>(root.stack.value.active.instance).component)
        kotlin.test.assertEquals(1, root.stack.value.backStack.size)
        requireNotNull(open)("p2", "c7")
        assertSame(board, assertIs<RootComponent.Child.Board>(root.stack.value.active.instance).component)
        kotlin.test.assertEquals(listOf<BoardIntent>(BoardIntent.OpenProjectCard("p2", "c7")), intents)
        root.showMyWeek()
        root.openAndroidWeekCard("p3", "c8")
        assertEquals("p3", assertIs<RootComponent.Child.AndroidBoard>(root.stack.value.active.instance).projectId)
        assertSame(myWeek, assertIs<RootComponent.Child.MyWeek>(root.stack.value.backStack.last().instance).component)
        assertEquals(BoardIntent.OpenProjectCard("p3", "c8"), intents.last())
    }

    @Test fun searchRoutesToTheMatchingScreenAndDismissesTheDialog() {
        val boardIntents = mutableListOf<BoardIntent>()
        val inboxIntents = mutableListOf<InboxIntent>()
        val board = object : BoardComponent {
            override val uiState = MutableStateFlow<BoardUiState>(BoardUiState.Loading)
            override fun onIntent(intent: BoardIntent) { boardIntents += intent }
        }
        val inbox = object : InboxComponent {
            override val uiState = MutableStateFlow(InboxUiState())
            override fun onIntent(intent: InboxIntent) { inboxIntents += intent }
        }
        val archive = object : ArchiveComponent {
            override val uiState = MutableStateFlow(ArchiveUiState())
            override fun restore(projectId: String) = Unit
            override fun requestDelete(projectId: String) = Unit
            override fun cancelDelete() = Unit
            override fun confirmDelete() = Unit
        }
        val search = object : SearchComponent {
            override val uiState = MutableStateFlow(SearchUiState())
            override fun onIntent(intent: SearchIntent) = Unit
        }
        var open: ((SearchTarget) -> Unit)? = null
        var archiveArguments: List<String?>? = null
        val root = DefaultRootComponent(app.assister.root.api.SettingsComponent.Factory { error("not used") },
            BoardComponent.Factory { board },
            ArchiveComponent.Factory { archive },
            app.assister.root.api.WeekArchiveComponent.Factory { _, project, name, week, card ->
                archiveArguments = listOf(project, name, week, card)
                object : app.assister.root.api.WeekArchiveComponent {
                    override val uiState = MutableStateFlow(app.assister.root.api.WeekArchiveState(name))
                    override fun selectWeek(start: String) = Unit
                    override fun moveWeek(offset: Int) = Unit
                    override fun selectCard(id: String) = Unit
                    override fun moveCard(offset: Int) = Unit
                    override fun returnCard() = Unit
                }
            },
            app.assister.week.api.MyWeekComponent.Factory { _, _ -> error("not used") },
            InboxComponent.Factory { inbox },
            SearchComponentFactory { _, onOpen -> open = onOpen; search },
            unusedQuickAdd,
            unusedVoice,
            DefaultComponentContext(LifecycleRegistry()),
        )
        fun select(target: SearchTarget): RootComponent.Child {
            root.showSearch()
            assertSame(search, root.search.value.child?.instance)
            requireNotNull(open)(target)
            assertNull(root.search.value.child)
            return root.stack.value.active.instance
        }
        val project = ProjectId("p")
        val card = CardId("card")
        val week = LocalDate(2026, 11, 23)
        assertIs<RootComponent.Child.Board>(select(SearchTarget.Board(project)))
        assertIs<RootComponent.Child.Board>(select(SearchTarget.Board(project, card)))
        assertEquals(listOf(BoardIntent.SelectProject("p"), BoardIntent.OpenProjectCard("p", "card")), boardIntents)
        assertIs<RootComponent.Child.Inbox>(select(SearchTarget.Inbox(card)))
        assertEquals(listOf<InboxIntent>(InboxIntent.SelectCard("card")), inboxIntents)
        assertIs<RootComponent.Child.WeekArchive>(select(SearchTarget.WeekArchive(project, "Проект", week, card)))
        assertEquals(listOf("p", "Проект", "2026-11-23", "card"), archiveArguments)
        assertIs<RootComponent.Child.WeekArchive>(select(SearchTarget.InboxArchive(week, card)))
        assertEquals(listOf("", "Входящие", "2026-11-23", "card"), archiveArguments)
        assertEquals("p", assertIs<RootComponent.Child.Archive>(select(SearchTarget.ArchivedProjects(project))).selectedProjectId)
    }
    @Test fun voiceTextFallbackPreservesProjectAndTranscript() {
        val board = object : BoardComponent {
            override val uiState = MutableStateFlow<BoardUiState>(BoardUiState.Loading)
            override fun onIntent(intent: BoardIntent) = Unit
        }
        val voice = object : app.assister.root.api.VoiceComponent {
            override val uiState = MutableStateFlow(app.assister.root.api.VoiceUiState())
            override fun onIntent(intent: app.assister.root.api.VoiceIntent) = Unit
        }
        val intents = mutableListOf<app.assister.quickadd.api.QuickAddIntent>()
        val quickAdd = object : app.assister.quickadd.api.QuickAddComponent {
            override val uiState = MutableStateFlow(app.assister.quickadd.api.QuickAddUiState())
            override fun onIntent(intent: app.assister.quickadd.api.QuickAddIntent) { intents += intent }
        }
        var textCallback: ((String) -> Unit)? = null
        var project: String? = null
        val root = DefaultRootComponent(app.assister.root.api.SettingsComponent.Factory { error("not used") },
            BoardComponent.Factory { board }, ArchiveComponent.Factory { error("not used") },
            app.assister.root.api.WeekArchiveComponent.Factory { _, _, _, _, _ -> error("not used") },
            app.assister.week.api.MyWeekComponent.Factory { _, _ -> error("not used") },
            InboxComponent.Factory { inbox }, unusedSearch,
            app.assister.quickadd.api.QuickAddComponent.Factory { _, id, _ -> project = id; quickAdd },
            app.assister.root.impl.voice.VoiceComponentFactory { _, _, _, _, _, onText -> textCallback = onText; voice },
            DefaultComponentContext(LifecycleRegistry()),
        )
        root.showVoice("project")
        assertSame(voice, root.voice.value.child?.instance)
        requireNotNull(textCallback)("Купить молоко")
        assertNull(root.voice.value.child)
        assertSame(quickAdd, root.quickAdd.value.child?.instance)
        assertEquals("project", project)
        assertEquals(listOf<app.assister.quickadd.api.QuickAddIntent>(app.assister.quickadd.api.QuickAddIntent.EditText("Купить молоко")), intents)
    }

}
