package app.assister.root.impl

import app.assister.board.api.ArchiveComponent
import app.assister.board.api.ArchiveUiState
import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.board.api.ProjectItem
import app.assister.inbox.api.InboxComponent
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxUiState
import app.assister.quickadd.api.QuickAddComponent
import app.assister.quickadd.api.QuickAddIntent
import app.assister.quickadd.api.QuickAddUiState
import app.assister.root.api.RootComponent
import app.assister.root.api.RootLayout
import app.assister.search.api.SearchComponent
import app.assister.search.api.SearchDestination
import app.assister.search.api.SearchIntent
import app.assister.search.api.SearchUiState
import app.assister.settings.api.SettingsComponent
import app.assister.settings.api.SettingsState
import app.assister.voice.api.VoiceComponent
import app.assister.voice.api.VoiceIntent
import app.assister.voice.api.VoiceUiState
import app.assister.week.api.MyWeekComponent
import app.assister.week.api.MyWeekIntent
import app.assister.week.api.MyWeekUiState
import app.assister.weekarchive.api.WeekArchiveComponent
import app.assister.weekarchive.api.WeekArchiveState
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow

class RootNavigationTest {
    @Test fun boardSearchUsesProjectAndGeneralSearchRemainsGlobal() {
        val h = Harness(RootLayout.Mobile)
        h.root.showProject("p2")
        h.boardNavigation.showSearch()
        assertEquals("p2", h.searchProject)
        assertEquals("Дом", h.searchProjectName)
        h.root.dismissSearch()
        h.root.showSearch()
        assertNull(h.searchProject)
    }

    @Test fun quickAddUsesOnlyTheVisibleProjectContext() {
        val h = Harness(RootLayout.Mobile)
        h.root.showProject("p2")
        h.root.showQuickAdd()
        assertEquals("p2", h.quickAddProject)
        h.root.dismissQuickAdd()
        h.root.showInbox()
        h.root.showQuickAdd()
        assertNull(h.quickAddProject)
        h.root.dismissQuickAdd()
        h.root.showMyWeek()
        h.root.showQuickAdd()
        assertNull(h.quickAddProject)
    }

    /** Корень с записывающими фейками детей. Доска выбрана на проекте `p1` «Проект». */
    private class Harness(layout: RootLayout, stateKeeper: StateKeeperDispatcher = StateKeeperDispatcher()) {
        val boardIntents = mutableListOf<BoardIntent>()
        val inboxIntents = mutableListOf<InboxIntent>()
        val quickAddIntents = mutableListOf<QuickAddIntent>()
        var quickAddProject: String? = "не открывали"
        var searchProject: String? = "не открывали"
        var searchProjectName: String? = null
        lateinit var boardNavigation: app.assister.board.api.BoardNavigation
        var voiceProject: String? = "не открывали"
        var voiceText: ((String) -> Unit)? = null
        var searchOpen: ((SearchDestination) -> Unit)? = null
        var weekArchiveArguments: List<String?>? = null
        var myWeekOpenCard: ((String, String) -> Unit)? = null

        val board = object : BoardComponent {
            override val uiState = MutableStateFlow<BoardUiState>(
                BoardUiState.Content("", persistentListOf(ProjectItem("p1", "Проект", true), ProjectItem("p2", "Дом", false)), null),
            )
            override fun onIntent(intent: BoardIntent) { boardIntents += intent }
        }
        val inbox = object : InboxComponent {
            override val uiState = MutableStateFlow(InboxUiState(openCount = 1))
            override fun onIntent(intent: InboxIntent) { inboxIntents += intent }
        }
        val archive = object : ArchiveComponent {
            override val uiState = MutableStateFlow(ArchiveUiState())
            override fun restore(projectId: String) = Unit
            override fun requestDelete(projectId: String) = Unit
            override fun cancelDelete() = Unit
            override fun confirmDelete() = Unit
            override fun close() = Unit
        }
        val search = object : SearchComponent {
            override val uiState = MutableStateFlow(SearchUiState())
            override fun onIntent(intent: SearchIntent) = Unit
        }
        val quickAdd = object : QuickAddComponent {
            override val uiState = MutableStateFlow(QuickAddUiState())
            override fun onIntent(intent: QuickAddIntent) { quickAddIntents += intent }
        }
        val voice = object : VoiceComponent {
            override val uiState = MutableStateFlow(VoiceUiState())
            override fun onIntent(intent: VoiceIntent) = Unit
        }
        val myWeek = object : MyWeekComponent {
            override val uiState = MutableStateFlow<MyWeekUiState>(MyWeekUiState.Loading)
            override fun onIntent(intent: MyWeekIntent) = Unit
        }
        val settings = object : SettingsComponent {
            override val uiState = MutableStateFlow(SettingsState())
            override fun setZone(value: String) = Unit
            override fun setHideCompleted(value: Boolean) = Unit
            override fun setWeeklyTarget(value: Int?) = Unit
            override fun setSpeechContextEnabled(value: Boolean) = Unit
            override fun setHotKeyEnabled(value: Boolean) = Unit
            override fun setBackgroundMode(value: Boolean) = Unit
            override fun setLaunchAtLogin(value: Boolean) = Unit
            override fun retry() = Unit
        }

        val root = DefaultRootComponent(
            settingsFactory = SettingsComponent.Factory { settings },
            boardFactory = BoardComponent.Factory { _, navigation -> boardNavigation = navigation; board },
            archiveFactory = ArchiveComponent.Factory { _, _ -> archive },
            weekArchiveFactory = WeekArchiveComponent.Factory { _, project, name, week, card, _ ->
                weekArchiveArguments = listOf(project, name, week, card)
                weekArchive(name)
            },
            myWeekFactory = MyWeekComponent.Factory { _, onOpenCard -> myWeekOpenCard = onOpenCard; myWeek },
            inboxFactory = InboxComponent.Factory { _, _ -> inbox },
            searchFactory = SearchComponent.Factory { _, projectId, projectName, onOpen, _, _ -> searchProject = projectId; searchProjectName = projectName; searchOpen = onOpen; search },
            quickAddFactory = QuickAddComponent.Factory { _, projectId, _ -> quickAddProject = projectId; quickAdd },
            syncFactory = app.assister.sync.api.SyncComponent.Factory { _, _ ->
                object : app.assister.sync.api.SyncComponent {
                    override val uiState = MutableStateFlow(app.assister.sync.api.SyncUiState())
                    override fun onIntent(intent: app.assister.sync.api.SyncIntent) = Unit
                }
            },
            voiceFactory = VoiceComponent.Factory { _, projectId, _, _, _, onText -> voiceProject = projectId; voiceText = onText; voice },
            componentContext = DefaultComponentContext(LifecycleRegistry(), stateKeeper),
            layout = layout,
        )

        val active get() = root.stack.value.active.instance
        val backStack get() = root.stack.value.backStack.map { it.instance }

        fun openFromSearch(destination: SearchDestination): RootComponent.Child {
            root.showSearch()
            assertSame(search, root.search.value.child?.instance)
            requireNotNull(searchOpen)(destination)
            assertNull(root.search.value.child)
            return active
        }

        private fun weekArchive(name: String) = object : WeekArchiveComponent {
            override val uiState = MutableStateFlow(WeekArchiveState(name))
            override fun selectWeek(start: String) = Unit
            override fun moveWeek(offset: Int) = Unit
            override fun selectCard(id: String) = Unit
            override fun moveCard(offset: Int) = Unit
            override fun returnCard() = Unit
            override fun close() = Unit
        }
    }

    @Test fun desktopStartsOnBoardAndExposesIt() {
        val h = Harness(RootLayout.Desktop)
        assertSame(h.board, assertIs<RootComponent.Child.Board>(h.active).component)
        assertSame(h.board, h.root.board)
        assertTrue(h.backStack.isEmpty())
        assertTrue(h.boardIntents.isEmpty())
    }

    @Test fun desktopWeekArchiveReceivesProjectAndClosesToBoard() {
        val h = Harness(RootLayout.Desktop)
        h.root.showWeekArchive("p1", "Проект", "2026-11-23")
        assertIs<RootComponent.Child.WeekArchive>(h.active)
        assertEquals(listOf("p1", "Проект", "2026-11-23", null), h.weekArchiveArguments)
        h.root.closeWeekArchive()
        assertSame(h.board, assertIs<RootComponent.Child.Board>(h.active).component)
    }

    @Test fun activeProjectWeekArchiveUsesSelectedProject() {
        val h = Harness(RootLayout.Desktop)
        h.root.showActiveProjectWeekArchive("2026-11-30")
        assertEquals(listOf("p1", "Проект", "2026-11-30", null), h.weekArchiveArguments)
    }

    @Test fun inboxArchiveClosesToInbox() {
        val h = Harness(RootLayout.Desktop)
        h.root.showInboxArchive()
        assertEquals(listOf("", "Входящие", null, null), h.weekArchiveArguments)
        h.root.closeWeekArchive()
        assertSame(h.inbox, assertIs<RootComponent.Child.Inbox>(h.active).component)
    }

    @Test fun archiveKeepsBoardAndReturnsToSameComponent() {
        val h = Harness(RootLayout.Desktop)
        h.root.showArchive()
        assertSame(h.archive, assertIs<RootComponent.Child.Archive>(h.active).component)
        h.root.showBoard()
        assertSame(h.board, assertIs<RootComponent.Child.Board>(h.active).component)
        assertEquals(1, h.root.inbox.uiState.value.openCount)
    }

    @Test fun desktopMyWeekOpensSourceCardOnBoard() {
        val h = Harness(RootLayout.Desktop)
        h.root.showMyWeek()
        assertSame(h.myWeek, assertIs<RootComponent.Child.MyWeek>(h.active).component)
        requireNotNull(h.myWeekOpenCard)("p2", "c7")
        assertIs<RootComponent.Child.Board>(h.active)
        assertEquals(listOf<BoardIntent>(BoardIntent.OpenProjectCard("p2", "c7")), h.boardIntents)
    }

    @Test fun sidebarProjectSelectionAndCreationReturnToBoard() {
        val h = Harness(RootLayout.Desktop)
        h.root.showSettings()
        assertIs<RootComponent.Child.Settings>(h.active)
        h.root.onBoardIntent(BoardIntent.SelectProject("p2"))
        assertIs<RootComponent.Child.Board>(h.active)
        h.root.showInbox()
        h.root.onBoardIntent(BoardIntent.OpenProjectDialog)
        assertIs<RootComponent.Child.Board>(h.active)
        h.root.showInbox()
        h.root.onBoardIntent(BoardIntent.ObserveProjectProgress)
        assertIs<RootComponent.Child.Inbox>(h.active)
        assertEquals(listOf(BoardIntent.SelectProject("p2"), BoardIntent.OpenProjectDialog, BoardIntent.ObserveProjectProgress), h.boardIntents)
    }

    @Test fun desktopSearchRoutesToTheMatchingScreenAndDismissesTheDialog() {
        val h = Harness(RootLayout.Desktop)
        assertIs<RootComponent.Child.Board>(h.openFromSearch(SearchDestination.Board("p")))
        assertIs<RootComponent.Child.Board>(h.openFromSearch(SearchDestination.Board("p", "card")))
        assertEquals(listOf(BoardIntent.SelectProject("p"), BoardIntent.OpenProjectCard("p", "card")), h.boardIntents)
        assertIs<RootComponent.Child.Inbox>(h.openFromSearch(SearchDestination.Inbox("card")))
        assertEquals(listOf<InboxIntent>(InboxIntent.SelectCard("card")), h.inboxIntents)
        assertIs<RootComponent.Child.WeekArchive>(h.openFromSearch(SearchDestination.WeekArchive("p", "Проект", "2026-11-23", "card")))
        assertEquals(listOf("p", "Проект", "2026-11-23", "card"), h.weekArchiveArguments)
        assertIs<RootComponent.Child.WeekArchive>(h.openFromSearch(SearchDestination.InboxArchive("2026-11-23", "card")))
        assertEquals(listOf("", "Входящие", "2026-11-23", "card"), h.weekArchiveArguments)
        assertEquals("p", assertIs<RootComponent.Child.Archive>(h.openFromSearch(SearchDestination.ArchivedProjects("p"))).selectedProjectId)
    }

    @Test fun voiceUsesActiveProjectAndPassesTranscriptToQuickAdd() {
        val h = Harness(RootLayout.Desktop)
        h.root.showVoice()
        assertSame(h.voice, h.root.voice.value.child?.instance)
        assertEquals("p1", h.voiceProject)
        requireNotNull(h.voiceText)("Купить молоко")
        assertNull(h.root.voice.value.child)
        assertSame(h.quickAdd, h.root.quickAdd.value.child?.instance)
        assertEquals("p1", h.quickAddProject)
        assertEquals(listOf<QuickAddIntent>(QuickAddIntent.EditText("Купить молоко")), h.quickAddIntents)
    }

    @Test fun globalVoiceAndQuickAddHaveNoProject() {
        val h = Harness(RootLayout.Desktop)
        h.root.showGlobalVoice()
        assertNull(h.voiceProject)
        h.root.dismissVoice()
        h.root.showGlobalQuickAdd()
        assertNull(h.quickAddProject)
        assertTrue(h.quickAddIntents.isEmpty())
    }

    @Test fun searchTextCommandOpensQuickAddInActiveProject() {
        val h = Harness(RootLayout.Desktop)
        h.root.showSearch()
        h.root.editSearchCommand("Позвонить завтра")
        assertNull(h.root.search.value.child)
        assertEquals("p1", h.quickAddProject)
        assertEquals(listOf<QuickAddIntent>(QuickAddIntent.EditText("Позвонить завтра")), h.quickAddIntents)
    }

    @Test fun mobileStartsWithProjectListOverBoardAndObservesProgress() {
        val h = Harness(RootLayout.Mobile)
        assertIs<RootComponent.Child.ProjectList>(h.active)
        assertSame(h.board, assertIs<RootComponent.Child.Board>(h.backStack.single()).component)
        assertEquals(listOf<BoardIntent>(BoardIntent.ObserveProjectProgress), h.boardIntents)
    }

    @Test fun mobileProjectOpensOverListAndSelectsItsProject() {
        val h = Harness(RootLayout.Mobile)
        h.root.showProject("p2")
        assertEquals("p2", assertIs<RootComponent.Child.ProjectBoard>(h.active).projectId)
        assertIs<RootComponent.Child.ProjectList>(h.backStack.last())
        assertEquals(BoardIntent.SelectProject("p2"), h.boardIntents.last())
        h.root.onBoardIntent(BoardIntent.SelectProject("p1"))
        assertEquals("p1", assertIs<RootComponent.Child.ProjectBoard>(h.active).projectId)
        h.root.showProjectList()
        assertIs<RootComponent.Child.ProjectList>(h.active)
    }

    @Test fun mobileCardFromMyWeekReturnsToMyWeek() {
        val h = Harness(RootLayout.Mobile)
        h.root.showMyWeek()
        requireNotNull(h.myWeekOpenCard)("p3", "c8")
        assertEquals("p3", assertIs<RootComponent.Child.ProjectBoard>(h.active).projectId)
        assertSame(h.myWeek, assertIs<RootComponent.Child.MyWeek>(h.backStack.last()).component)
        assertEquals(listOf(BoardIntent.SelectProject("p3"), BoardIntent.OpenProjectCard("p3", "c8")), h.boardIntents.takeLast(2))
    }

    @Test fun mobileSearchCardOpensProjectScreenOverList() {
        val h = Harness(RootLayout.Mobile)
        assertEquals("p", assertIs<RootComponent.Child.ProjectBoard>(h.openFromSearch(SearchDestination.Board("p", "card"))).projectId)
        assertIs<RootComponent.Child.ProjectList>(h.backStack.last())
        assertEquals(listOf(BoardIntent.SelectProject("p"), BoardIntent.OpenProjectCard("p", "card")), h.boardIntents.takeLast(2))
    }

    @Test fun mobileSettingsAndWeekArchiveReturnToProjectList() {
        val h = Harness(RootLayout.Mobile)
        h.root.showSettings()
        assertIs<RootComponent.Child.Settings>(h.active)
        assertIs<RootComponent.Child.ProjectList>(h.backStack.last())
        h.root.showWeekArchive("p1", "Проект")
        h.root.closeWeekArchive()
        assertIs<RootComponent.Child.ProjectList>(h.active)
    }

    @Test fun mobileProjectScreenSelectsItsProjectAfterRestore() {
        val stateKeeper = StateKeeperDispatcher()
        Harness(RootLayout.Mobile, stateKeeper).root.showProject("p2")
        val restored = Harness(RootLayout.Mobile, StateKeeperDispatcher(stateKeeper.save()))
        assertEquals("p2", assertIs<RootComponent.Child.ProjectBoard>(restored.active).projectId)
        assertTrue(BoardIntent.SelectProject("p2") in restored.boardIntents)
    }
}
