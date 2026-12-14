package app.assister.board.impl

import app.assister.board.api.BoardUiState
import app.assister.board.api.UndoNoticeItem
import app.assister.board.impl.mapper.BoardUiStateMapper
import app.assister.board.api.WeekSummaryStatus
import app.assister.domain.api.model.week.PendingWeekSummary
import app.assister.board.impl.store.BoardStore
import app.assister.board.impl.store.BoardStoreFactory
import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.BoardColumn
import app.assister.domain.api.model.Card
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.model.UndoAction
import app.assister.domain.api.model.UndoKind
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.usecase.ArchiveProjectUseCase
import app.assister.domain.api.usecase.ObserveHideCompletedUseCase
import app.assister.domain.api.usecase.SetHideCompletedUseCase
import app.assister.domain.api.usecase.MoveCardUseCase
import app.assister.domain.api.usecase.MoveCustomColumnUseCase
import app.assister.domain.api.usecase.DeleteCustomColumnUseCase
import app.assister.domain.api.usecase.RenameColumnUseCase
import app.assister.domain.api.usecase.AddCardUseCase
import app.assister.domain.api.usecase.AddColumnUseCase
import app.assister.domain.api.usecase.CreateProjectUseCase
import app.assister.domain.api.usecase.DismissWeekSummaryUseCase
import app.assister.domain.api.usecase.ObserveCurrentWeekUseCase
import app.assister.domain.api.model.CurrentWeekState
import app.assister.domain.api.usecase.ObservePendingWeekSummaryUseCase
import app.assister.domain.api.usecase.ObserveBoardUseCase
import app.assister.domain.api.usecase.ObserveProjectsUseCase
import app.assister.domain.api.usecase.SetCardDoneUseCase
import app.assister.domain.api.usecase.SetProjectColorUseCase
import app.assister.domain.api.usecase.SetProjectPinnedUseCase
import app.assister.domain.api.model.ProjectColor
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class BoardStoreTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private var now = Instant.parse("2026-11-29T20:59:50Z")
    private var zone = kotlinx.datetime.TimeZone.of("Europe/Minsk")
    private var deleteCardHandler: (suspend (CardId) -> Boolean)? = null
    private var statusHandler: (suspend (CardId, Boolean) -> Boolean)? = null
    private var addCommentHandler: (suspend (CardId, String) -> Boolean)? = null
    private var addLinkHandler: (suspend (CardId, String, String) -> Boolean)? = null
    private var labelHandler: (suspend (CardId, String) -> Boolean)? = null
    private var checklistAddHandler: (suspend (CardId, String) -> Boolean)? = null
    private var checklistDoneHandler: (suspend (app.assister.domain.api.model.ChecklistItemId, Boolean) -> Boolean)? = null
    private var deadlineHandler: (suspend (CardId, LocalDate?) -> Boolean)? = null
    private val repository = FakeBoard()
    private val mapper = BoardUiStateMapper(app.assister.core.time.AccountTimeZoneProvider { zone })
    private val hideCompleted = MutableStateFlow(false)
    private var filterSource: (() -> Flow<Boolean>)? = null
    private var filterSave: (suspend (Boolean) -> Unit)? = null
    private var projectsSource: (() -> Flow<List<Project>>)? = null
    private var boardSource: ((ProjectId) -> Flow<Board?>)? = null
    private var moveCardHandler: (suspend (CardId, ColumnId, CardId?) -> Boolean)? = null
    private var deleteHandler: (suspend (ColumnId) -> Boolean)? = null
    private var renameHandler: (suspend (ColumnId, String) -> Boolean)? = null
    private var creationGate: CompletableDeferred<Unit>? = null
    private var weekSource: Flow<CurrentWeekState>? = null
    private val summarySource = MutableStateFlow<PendingWeekSummary?>(null)
    private val latestUndo = MutableStateFlow<UndoAction?>(null)
    private var undoHandler: (suspend (Long) -> UndoResult)? = null

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
    }

    @AfterTest
    fun tearDown() {
        isAssertOnMainThreadEnabled = true
    }

    @Test
    fun summaryUpdatesInPlaceWhenServerConfirmsTheSameWeek() {
        val store = createStore()
        fun summary() = requireNotNull(assertIs<BoardUiState.Content>(mapper.map(store.state)).weekSummary)
        try {
            val local = PendingWeekSummary(LocalDate(2026, 11, 23), 2, 3, 4)
            summarySource.value = local
            assertEquals(WeekSummaryStatus.Local, summary().status)
            summarySource.value = local.copy(cloud = true, confirmed = false)
            assertEquals(WeekSummaryStatus.Pending, summary().status)
            summarySource.value = local.copy(cloud = true, archived = 5, carried = 1, raised = 0)
            assertEquals(WeekSummaryStatus.Confirmed, summary().status)
            assertEquals(listOf(5, 1, 0), summary().let { listOf(it.archived, it.carried, it.raised) })
        } finally {
            store.dispose()
        }
    }

    @Test
    fun weekIndicatorUpdatesAcrossBoundaryAndFormatsRemainingTime() {
        val before = WeekPeriod(
            53, LocalDate(2026, 12, 28), LocalDate(2027, 1, 3),
            Instant.parse("2027-01-03T21:00:00Z"),
        )
        val after = WeekPeriod(
            1, LocalDate(2027, 1, 4), LocalDate(2027, 1, 10),
            Instant.parse("2027-01-10T21:00:00Z"),
        )
        val source = MutableStateFlow(CurrentWeekState(before, kotlin.time.Duration.parse("1d 6h")))
        weekSource = source
        val store = createStore()
        fun content() = assertIs<BoardUiState.Content>(mapper.map(store.state))
        try {
            assertEquals("28 дек 2026 — 3 янв 2027", content().weekLabel)
            assertEquals("закрытие через 1д 6ч", content().timeUntilClose)
            source.value = CurrentWeekState(before, kotlin.time.Duration.parse("10s"))
            assertEquals("закрытие через 1м", content().timeUntilClose)
            source.value = CurrentWeekState(before, kotlin.time.Duration.ZERO)
            assertEquals("закрытие недели", content().timeUntilClose)
            source.value = CurrentWeekState(after, kotlin.time.Duration.parse("7d"))
            assertEquals("4 янв — 10 янв", content().weekLabel)
            assertEquals("закрытие через 7д 0ч", content().timeUntilClose)
        } finally {
            store.dispose()
        }
    }

    @Test
    fun selectedCardTracksBoardChangesAndClosesWhenMissingOrProjectChanges() {
        val store = createStore()
        fun selected() = assertIs<BoardUiState.Content>(mapper.map(store.state)).selectedCard
        store.accept(BoardStore.Intent.OpenCard(CardId("missing")))
        assertEquals(null, selected())
        store.accept(BoardStore.Intent.OpenCard(CardId("c1")))
        assertEquals("Android", selected()?.projectName)
        assertEquals("Текущая неделя", selected()?.columnName)
        assertEquals(true, selected()?.isDone)
        hideCompleted.value = true
        assertEquals("c1", selected()?.id)
        repository.boards.update { boards -> boards.map { board ->
            if (board.project.id.value != "android") board else {
                val card = board.columns.first().cards.first()
                board.copy(columns = listOf(board.columns.first().copy(cards = board.columns.first().cards.drop(1)),
                    board.columns.last().copy(cards = listOf(card.copy(isDone = false)))))
            }
        } }
        assertEquals("Позже", selected()?.columnName)
        assertEquals(false, selected()?.isDone)
        repository.boards.update { boards -> boards.map { board ->
            board.copy(columns = board.columns.map { column -> column.copy(cards = column.cards.filterNot { it.id.value == "c1" }) })
        } }
        assertEquals(null, selected())
        store.accept(BoardStore.Intent.OpenCard(CardId("c2")))
        assertEquals("c2", selected()?.id)
        store.accept(BoardStore.Intent.SelectProject(ProjectId("assister")))
        assertEquals(null, selected())
        store.dispose()
    }

    @Test
    fun deadlineChangesAtAccountMidnightAndDoneCardIsNotOverdue() {
        repository.boards.update { boards -> boards.map { board -> board.copy(columns = board.columns.map { col ->
            col.copy(cards = col.cards.map { card -> if (card.id.value == "c2") card.copy(deadline = LocalDate(2026, 11, 29)) else card })
        }) } }
        val store = createStore()
        fun card() = assertIs<BoardUiState.Content>(mapper.map(store.state)).board!!.columns.first().cards.last()
        assertEquals(false, card().isOverdue)
        now = Instant.parse("2026-11-29T21:00:01Z")
        dispatcher.scheduler.advanceTimeBy(30_001)
        assertEquals(true, card().isOverdue)
        repository.setDone(CardId("c2"), true)
        assertEquals(false, card().isOverdue)
        zone = kotlinx.datetime.TimeZone.UTC
        repository.setDone(CardId("c2"), false)
        dispatcher.scheduler.advanceTimeBy(30_001)
        assertEquals(false, card().isOverdue)
        store.dispose()
    }

    @Test
    fun deadlineTimeBecomesOverdueInAccountTimeZone() {
        now = Instant.parse("2026-11-29T10:29:30Z")
        repository.boards.update { boards -> boards.map { board -> board.copy(columns = board.columns.map { col ->
            col.copy(cards = col.cards.map { card -> if (card.id.value == "c2") card.copy(deadline = LocalDate(2026, 11, 29), deadlineTime = kotlinx.datetime.LocalTime(13, 30)) else card })
        }) } }
        val store = createStore()
        try {
            fun card() = assertIs<BoardUiState.Content>(mapper.map(store.state)).board!!.columns.first().cards.last()
            assertEquals("2026-11-29T13:30", card().deadline)
            assertEquals(false, card().isOverdue)
            now = Instant.parse("2026-11-29T10:30:01Z")
            dispatcher.scheduler.advanceTimeBy(30_001)
            assertEquals(true, card().isOverdue)
            repository.setDone(CardId("c2"), true)
            assertEquals(false, card().isOverdue)
        } finally { store.dispose() }
    }

    @Test
    fun deadlineFailureCanBeRetriedAndMalformedDateIsRejected() {
        var calls = 0
        deadlineHandler = { _, _ -> ++calls > 1 }
        val store = createStore()
        store.accept(BoardStore.Intent.OpenCard(CardId("c2")))
        store.accept(BoardStore.Intent.SetCardDeadline(CardId("c2"), "2026-02-31"))
        assertEquals(0, calls)
        assertEquals(true, assertIs<BoardUiState.Content>(mapper.map(store.state)).selectedCard?.deadlineError)
        store.accept(BoardStore.Intent.SetCardDeadline(CardId("c2"), "2026-12-07"))
        assertEquals(true, assertIs<BoardUiState.Content>(mapper.map(store.state)).selectedCard?.deadlineError)
        store.accept(BoardStore.Intent.SetCardDeadline(CardId("c2"), "2026-12-07"))
        assertEquals(false, assertIs<BoardUiState.Content>(mapper.map(store.state)).selectedCard?.deadlineError)
        assertEquals(2, calls)
        store.dispose()
    }

    @Test
    fun checklistProgressAndFailuresAreMappedIndependently() {
        val itemId = app.assister.domain.api.model.ChecklistItemId("item")
        repository.boards.update { boards -> boards.map { board -> board.copy(columns = board.columns.map { col ->
            col.copy(cards = col.cards.map { card -> if (card.id.value == "c2") card.copy(checklist = listOf(
                app.assister.domain.api.model.ChecklistItem(itemId, "Пункт", true))) else card })
        }) } }
        var attempts = 0
        checklistAddHandler = { _, _ -> ++attempts > 1 }
        checklistDoneHandler = { _, _ -> false }
        val store = createStore()
        store.accept(BoardStore.Intent.OpenCard(CardId("c2")))
        fun content() = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(1, content().board!!.columns.first().cards.last().checklistDone)
        assertEquals(1, content().selectedCard!!.checklist.size)
        assertEquals(false, content().selectedCard!!.isDone)
        store.accept(BoardStore.Intent.AddChecklistItem(CardId("c2"), "Новое"))
        assertEquals(true, content().selectedCard!!.checklistAddError)
        store.accept(BoardStore.Intent.AddChecklistItem(CardId("c2"), "Новое"))
        assertEquals(false, content().selectedCard!!.checklistAddError)
        assertEquals(1, content().selectedCard!!.checklistAddVersion)
        store.accept(BoardStore.Intent.SetChecklistItemDone(itemId, false))
        assertEquals(true, content().selectedCard!!.checklist.single().error)
        assertEquals(true, content().selectedCard!!.checklist.single().isDone)
        store.dispose()
    }

    @Test
    fun labelOptionsAndWriteFailuresAreMappedForSelectedCard() {
        val labelId = app.assister.domain.api.model.LabelId("label")
        repository.boards.update { boards -> boards.map { board -> board.copy(
            labels = listOf(app.assister.domain.api.model.Label(labelId, "Поиск")),
            columns = board.columns.map { col -> col.copy(cards = col.cards.map { card -> if (card.id.value == "c2") card.copy(labelIds = listOf(labelId)) else card }) })
        } }
        var calls = 0
        labelHandler = { _, _ -> ++calls > 1 }
        val store = createStore()
        store.accept(BoardStore.Intent.OpenCard(CardId("c2")))
        fun selected() = assertIs<BoardUiState.Content>(mapper.map(store.state)).selectedCard!!
        assertEquals("Поиск", selected().labels.single().name)
        assertEquals(true, selected().labels.single().assigned)
        store.accept(BoardStore.Intent.CreateAndAssignLabel(CardId("c2"), "Новая"))
        assertEquals(true, selected().labelsError)
        store.accept(BoardStore.Intent.CreateAndAssignLabel(CardId("c2"), "Новая"))
        assertEquals(false, selected().labelsError)
        assertEquals(1, selected().labelsVersion)
        store.dispose()
    }

    @Test
    fun linkErrorsAndRetryAreMappedForSelectedCard() {
        repository.boards.update { boards -> boards.map { board -> board.copy(columns = board.columns.map { col ->
            col.copy(cards = col.cards.map { card -> if (card.id.value == "c2") card.copy(links = listOf(
                app.assister.domain.api.model.CardLink(app.assister.domain.api.model.CardLinkId("link"), "Документы", "https://example.com"))) else card })
        }) } }
        var attempts = 0
        addLinkHandler = { _, _, _ -> ++attempts > 1 }
        val store = createStore()
        store.accept(BoardStore.Intent.OpenCard(CardId("c2")))
        fun selected() = assertIs<BoardUiState.Content>(mapper.map(store.state)).selectedCard!!
        assertEquals("Документы", selected().links.single().title)
        store.accept(BoardStore.Intent.AddCardLink(CardId("c2"), "Макет", "https://example.com"))
        assertEquals(true, selected().linkAddError)
        store.accept(BoardStore.Intent.AddCardLink(CardId("c2"), "Макет", "https://example.com"))
        assertEquals(false, selected().linkAddError)
        assertEquals(1, selected().linkAddVersion)
        store.dispose()
    }

    @Test
    fun commentCountTimeZoneAndRetryAreMapped() {
        repository.boards.update { boards -> boards.map { board -> board.copy(columns = board.columns.map { col ->
            col.copy(cards = col.cards.map { card -> if (card.id.value == "c2") card.copy(comments = listOf(
                app.assister.domain.api.model.CardComment(app.assister.domain.api.model.CardCommentId("comment"), "Текст", "local", Instant.parse("2026-11-29T21:05:00Z"))), carryCount = 3, history = listOf(
                app.assister.domain.api.model.CardHistoryEvent(
                    "h4", Instant.parse("2026-11-29T20:59:00Z"), app.assister.domain.api.model.CardHistoryKind.Changed,
                    weekStart = kotlinx.datetime.LocalDate(2026, 11, 30),
                    change = app.assister.domain.api.model.CardFieldChange("is_done", "false", "true", null),
                ),
                app.assister.domain.api.model.CardHistoryEvent(
                    "h3", Instant.parse("2026-11-29T21:06:00Z"), app.assister.domain.api.model.CardHistoryKind.Changed,
                    change = app.assister.domain.api.model.CardFieldChange("description", "Черновик", "Готово", null),
                ),
                app.assister.domain.api.model.CardHistoryEvent("h1", Instant.parse("2026-11-29T21:05:00Z"), app.assister.domain.api.model.CardHistoryKind.Done),
                app.assister.domain.api.model.CardHistoryEvent("h0", Instant.parse("2026-11-23T00:00:00Z"), app.assister.domain.api.model.CardHistoryKind.Carried, isSystem = true, carryCount = 2),
                app.assister.domain.api.model.CardHistoryEvent("h2", Instant.parse("2026-11-29T22:00:00Z"), app.assister.domain.api.model.CardHistoryKind.Archived, isSystem = true, weekStart = kotlinx.datetime.LocalDate(2026, 11, 23)))) else card })
        }) } }
        var attempts = 0
        addCommentHandler = { _, _ -> ++attempts > 1 }
        val store = createStore()
        store.accept(BoardStore.Intent.OpenCard(CardId("c2")))
        fun content() = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(1, content().board!!.columns.first().cards.last().commentCount)
        assertEquals(3, content().board!!.columns.first().cards.last().carryCount)
        assertEquals("Вы", content().selectedCard!!.comments.single().author)
        assertEquals("30.11.2026 00:05", content().selectedCard!!.comments.single().date)
        assertEquals(listOf("Система · Перенесена на следующую неделю (×2)",
            "Вы · Статус · В работе → Выполнено · Принято за неделю 30.11–06.12", "Вы · Выполнено", "Вы · Текст", "Вы · Описание · Черновик → Готово", "Система · В архиве недели 23–29.11"),
            content().selectedCard!!.timeline.map { "${it.source} · ${it.text}" })
        assertEquals("29.11.2026 23:59", content().selectedCard!!.timeline[1].date)
        assertEquals("23.11.2026 03:00", content().selectedCard!!.timeline.first().date)
        store.accept(BoardStore.Intent.AddCardComment(CardId("c2"), "   "))
        assertEquals(0, attempts)
        store.accept(BoardStore.Intent.AddCardComment(CardId("c2"), "Текст"))
        assertEquals(true, content().selectedCard!!.commentError)
        store.accept(BoardStore.Intent.AddCardComment(CardId("c2"), "Текст"))
        assertEquals(false, content().selectedCard!!.commentError)
        assertEquals(1, content().selectedCard!!.commentVersion)
        store.dispose()
    }

    @Test
    fun undoNoticeIgnoresStartupActionAndShowsNewActionsWithText() {
        latestUndo.value = UndoAction(1, CardId("c1"), UndoKind.Status, "Старое", done = true)
        val store = createStore()
        fun notice() = assertIs<BoardUiState.Content>(mapper.map(store.state)).undoNotice
        assertNull(notice()) // Действие до запуска не восстанавливается.
        latestUndo.value = UndoAction(2, CardId("c2"), UndoKind.Move, "Длинное название", "Android", "Следующая неделя")
        assertEquals(UndoNoticeItem(2, "Перемещено «Длинное название»", "Android · Следующая неделя"), notice())
        latestUndo.value = UndoAction(3, CardId("c2"), UndoKind.Status, "Задача", "Android", "Текущая", done = false)
        assertEquals(UndoNoticeItem(3, "Снова в работе «Задача»"), notice())
        latestUndo.value = UndoAction(4, CardId("c2"), UndoKind.Status, "Задача", done = true)
        assertEquals("Выполнено «Задача»", notice()?.message)
        latestUndo.value = UndoAction(5, CardId("c2"), UndoKind.Delete, "Задача", "Android", "Текущая")
        assertEquals(UndoNoticeItem(5, "Удалено «Задача»"), notice())
        latestUndo.value = UndoAction(6, CardId("c3"), UndoKind.VoiceCreate, "Голосом", "Android", "Позже")
        assertEquals("Android · Позже", notice()?.destination)
        latestUndo.value = UndoAction(5, CardId("c2"), UndoKind.Delete, "Задача") // Более старое действие после отмены не показывается.
        assertEquals(6L, notice()?.id)
        store.accept(BoardStore.Intent.DismissUndo(6))
        assertNull(notice())
        store.dispose()
    }

    @Test
    fun undoRunsOnceShowsErrorAndCanRetry() {
        val gate = CompletableDeferred<UndoResult>()
        val calls = mutableListOf<Long>()
        undoHandler = { id -> calls += id; gate.await() }
        val store = createStore()
        fun notice() = assertIs<BoardUiState.Content>(mapper.map(store.state)).undoNotice
        latestUndo.value = UndoAction(7, CardId("c2"), UndoKind.Status, "Задача", done = true)
        store.accept(BoardStore.Intent.Undo(99)) // Чужой идентификатор не отменяется.
        store.accept(BoardStore.Intent.Undo(7))
        store.accept(BoardStore.Intent.Undo(7))
        store.accept(BoardStore.Intent.DismissUndo(7)) // Во время отмены уведомление не скрывается.
        assertEquals(listOf(7L), calls)
        assertEquals(true, notice()?.busy)
        gate.complete(UndoResult.Conflict("Карточку уже изменили"))
        assertEquals(UndoNoticeItem(7, "Выполнено «Задача»", busy = false, error = "Карточку уже изменили"), notice())
        undoHandler = { id -> calls += id; error("сбой") }
        store.accept(BoardStore.Intent.Undo(7))
        assertEquals("Не удалось отменить действие. Попробуйте ещё раз.", notice()?.error)
        undoHandler = { id -> calls += id; UndoResult.Applied }
        store.accept(BoardStore.Intent.Undo(7))
        assertNull(notice())
        assertEquals(listOf(7L, 7L, 7L), calls)
        store.dispose()
    }

    @Test
    fun statusBlocksRepeatedRequestsShowsErrorAndCanRetry() {
        val gate = CompletableDeferred<Boolean>()
        var calls = 0
        statusHandler = { _, _ -> calls++; gate.await() }
        val store = createStore()
        store.accept(BoardStore.Intent.OpenCard(CardId("c2")))
        fun content() = assertIs<BoardUiState.Content>(mapper.map(store.state))
        store.accept(BoardStore.Intent.SetCardDone(CardId("c2"), true))
        store.accept(BoardStore.Intent.SetCardDone(CardId("c2"), true))
        assertEquals(1, calls)
        assertEquals(true, content().selectedCard!!.statusSaving)
        assertEquals(true, content().board!!.columns.first().cards.last().statusSaving)
        gate.complete(false)
        assertEquals(true, content().selectedCard!!.statusError)
        assertEquals(false, content().selectedCard!!.isDone)
        statusHandler = { id, done -> repository.setDone(id, done); true }
        store.accept(BoardStore.Intent.SetCardDone(CardId("c2"), true))
        assertEquals(false, content().selectedCard!!.statusError)
        assertEquals(true, content().selectedCard!!.isDone)
        assertEquals(true, content().board!!.columns.first().cards.last().isDone)
        store.dispose()
    }

    @Test
    fun cardDeletionBlocksDuplicatesReportsFailureAndClosesWhenRemoved() {
        val gate = CompletableDeferred<Boolean>()
        var calls = 0
        deleteCardHandler = { _ -> calls++; gate.await() }
        val store = createStore()
        store.accept(BoardStore.Intent.OpenCard(CardId("c2")))
        fun content() = assertIs<BoardUiState.Content>(mapper.map(store.state))
        store.accept(BoardStore.Intent.DeleteCard(CardId("c2")))
        store.accept(BoardStore.Intent.DeleteCard(CardId("c2")))
        assertEquals(1, calls)
        assertEquals(true, content().selectedCard!!.deleting)
        gate.complete(false)
        assertEquals(true, content().selectedCard!!.deleteError)
        deleteCardHandler = { id -> repository.boards.update { boards -> boards.map { board -> board.copy(columns = board.columns.map { col -> col.copy(cards = col.cards.filterNot { it.id == id }) }) } }; true }
        store.accept(BoardStore.Intent.DeleteCard(CardId("c2")))
        assertEquals(null, content().selectedCard)
        assertEquals(listOf("c1"), content().board!!.columns.first().cards.map { it.id })
        store.dispose()
    }

    @Test
    fun selectsFirstProjectAndShowsItsBoard() {
        val store = createStore()

        val content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals("23 ноя — 29 ноя", content.weekLabel)
        assertEquals(listOf("Android", "Assister"), content.projects.map { it.name })
        assertEquals(listOf(true, false), content.projects.map { it.isSelected })
        val board = requireNotNull(content.board)
        assertEquals("1/2", board.progressLabel)
        assertEquals(listOf("1/2", "0"), board.columns.map { it.counter })
        assertEquals(0.5f, board.columns.first().progress)
    }

    @Test
    fun columnCountsAndProgressFollowCurrentAndCustomCards() {
        val store = createStore()
        val original = requireNotNull(store.state.board)
        val current = BoardColumn(ColumnId("current"), "Текущая", ColumnKind.CurrentWeek, emptyList())
        val custom = BoardColumn(ColumnId("custom"), "На проверке", ColumnKind.Custom,
            listOf(Card(CardId("a"), "Открыта", false), Card(CardId("b"), "Готова", true)))
        val content = assertIs<BoardUiState.Content>(mapper.map(store.state.copy(board = original.copy(columns = listOf(current, custom)))))
        val columns = requireNotNull(content.board).columns
        assertEquals("0/0", content.board?.progressLabel)
        assertEquals(listOf("0/0", "2"), columns.map { it.counter })
        assertEquals(0f, columns.first().progress)
        assertEquals(null, columns.last().progress)
        assertEquals(listOf(false, true), columns.map { it.isCustom })
        store.dispose()
    }

    @Test
    fun togglingCardUpdatesBoard() {
        val store = createStore()

        store.accept(BoardStore.Intent.SetCardDone(CardId("c2"), isDone = true))

        val board = requireNotNull(assertIs<BoardUiState.Content>(mapper.map(store.state)).board)
        assertEquals("2/2", board.progressLabel)
    }

    @Test
    fun projectPropertiesAreSentThroughStoreAndMapped() {
        val store = createStore()
        store.accept(BoardStore.Intent.SetProjectPinned(ProjectId("assister"), true))
        store.accept(BoardStore.Intent.SetProjectColor(ProjectId("assister"), ProjectColor.Blue))

        val project = assertIs<BoardUiState.Content>(mapper.map(store.state)).projects.single { it.id == "assister" }
        assertEquals(true, project.isPinned)
        assertEquals(app.assister.board.api.ProjectColor.Blue, project.color)
    }

    @Test
    fun creatingProjectSelectsIt() {
        val store = createStore()

        store.accept(BoardStore.Intent.CreateProject("Дом"))

        val content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals("Дом", content.projects.single { it.isSelected }.name)
        assertEquals("Дом", content.board?.projectName)
    }

    @Test
    fun duplicateSubmissionsWhileSavingCreateOnlyOneSelectedProject() {
        creationGate = CompletableDeferred()
        val store = createStore()
        store.accept(BoardStore.Intent.OpenProjectDialog)
        store.accept(BoardStore.Intent.CreateProject(" "))
        assertEquals(2, repository.boards.value.size)
        store.accept(BoardStore.Intent.CreateProject("Книги", ProjectColor.Blue, true))
        store.accept(BoardStore.Intent.CreateProject("Книги", ProjectColor.Blue, true))
        assertEquals(true, store.state.isCreatingProject)
        store.accept(BoardStore.Intent.CloseProjectDialog)
        assertEquals(true, store.state.projectDialogOpen)
        creationGate?.complete(Unit)
        val content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        val created = content.projects.single { it.name == "Книги" }
        assertEquals(true, created.isSelected)
        assertEquals(true, created.isPinned)
        assertEquals(app.assister.board.api.ProjectColor.Blue, created.color)
        assertEquals(false, content.projectDialogOpen)
        assertEquals("23–29.11", content.currentWeekDates)
        assertEquals("30.11–06.12", content.nextWeekDates)
    }

    @Test
    fun archivingSelectedProjectSelectsRemainingProject() {
        val store = createStore()
        store.accept(BoardStore.Intent.ArchiveProject(ProjectId("android")))
        val content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(listOf("Assister"), content.projects.map { it.name })
        assertEquals(true, content.projects.single().isSelected)
        assertEquals("Assister", content.board?.projectName)
        store.accept(BoardStore.Intent.ArchiveProject(ProjectId("assister")))
        val empty = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(emptyList(), empty.projects)
        assertEquals(null, empty.board)
    }

    @Test
    fun initialProjectReadFailureCanBeRetried() {
        var fail = true
        projectsSource = { if (fail) flow { throw IllegalStateException("read") } else repository.boards.map { boards -> boards.map { it.project } } }
        val store = createStore()
        assertIs<BoardUiState.ProjectsError>(mapper.map(store.state))
        fail = false
        store.accept(BoardStore.Intent.RetryProjects)
        val content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(listOf("Android", "Assister"), content.projects.map { it.name })
        assertEquals("Android", content.board?.projectName)
        store.dispose()
    }

    @Test
    fun errorsAfterLoadingRetainDataAndRetryOnlyFailedStream() {
        var projectAttempts = 0
        var boardAttempts = 0
        projectsSource = {
            projectAttempts++
            if (projectAttempts == 1) flow { emit(repository.boards.value.map { it.project }); throw IllegalStateException("projects") }
            else repository.boards.map { boards -> boards.map { it.project } }
        }
        boardSource = { id ->
            boardAttempts++
            if (boardAttempts == 1) flow { emit(repository.boards.value.first { it.project.id == id }); throw IllegalStateException("board") }
            else repository.boards.map { boards -> boards.firstOrNull { it.project.id == id } }
        }
        val store = createStore()
        var content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(true, content.projectsError)
        assertEquals(true, content.boardError)
        assertEquals("Android", content.board?.projectName)
        store.accept(BoardStore.Intent.RetryProjects)
        content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(false, content.projectsError)
        assertEquals(true, content.boardError)
        assertEquals(1, boardAttempts)
        store.accept(BoardStore.Intent.RetryBoard)
        content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(false, content.boardError)
        assertEquals("Android", content.board?.projectName)
        assertEquals(2, projectAttempts)
        assertEquals(2, boardAttempts)
        store.dispose()
    }

    @Test
    fun boardFailureOnFirstReadCanBeRetried() {
        var fail = true
        boardSource = { id -> if (fail) flow { throw IllegalStateException("board") } else repository.boards.map { boards -> boards.firstOrNull { it.project.id == id } } }
        val store = createStore()
        var content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(true, content.boardError)
        assertEquals(null, content.board)
        fail = false
        store.accept(BoardStore.Intent.RetryBoard)
        content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(false, content.boardError)
        assertEquals("Android", content.board?.projectName)
        store.dispose()
    }

    @Test
    fun selectingAnotherProjectAfterReadFailureClearsError() {
        boardSource = { id ->
            if (id == ProjectId("android")) flow { throw IllegalStateException("read") }
            else repository.boards.map { boards -> boards.firstOrNull { it.project.id == id } }
        }
        val store = createStore()
        assertEquals(true, assertIs<BoardUiState.Content>(mapper.map(store.state)).boardError)
        store.accept(BoardStore.Intent.SelectProject(ProjectId("assister")))
        val content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(false, content.boardError)
        assertEquals("Assister", content.board?.projectName)
        store.dispose()
    }

    @Test
    fun renameAvoidsDuplicatesAndExposesFailureForRetry() {
        val gate = CompletableDeferred<Boolean>()
        var calls = 0
        renameHandler = { _, _ -> calls++; gate.await() }
        val store = createStore()
        val id = ColumnId("current")
        store.accept(BoardStore.Intent.RenameColumn(id, "   "))
        assertEquals(0, calls)
        store.accept(BoardStore.Intent.RenameColumn(id, "План"))
        store.accept(BoardStore.Intent.RenameColumn(id, "План"))
        assertEquals(1, calls)
        assertEquals(true, id in store.state.renamingColumns)
        gate.complete(false)
        assertEquals(true, id in store.state.renameFailures)
        renameHandler = { _, _ -> calls++; true }
        store.accept(BoardStore.Intent.RenameColumn(id, "План"))
        assertEquals(2, calls)
        assertEquals(false, id in store.state.renameFailures)
        store.dispose()
    }

    @Test
    fun deleteDoesNotRepeatWhilePendingAndCanRetryFailure() {
        val gate = CompletableDeferred<Boolean>()
        var calls = 0
        deleteHandler = { calls++; gate.await() }
        val store = createStore()
        val id = ColumnId("custom")
        store.accept(BoardStore.Intent.DeleteColumn(id))
        store.accept(BoardStore.Intent.DeleteColumn(id))
        assertEquals(1, calls)
        assertEquals(true, id in store.state.deletingColumns)
        gate.complete(false)
        assertEquals(true, id in store.state.deleteFailures)
        deleteHandler = { calls++; true }
        store.accept(BoardStore.Intent.DeleteColumn(id))
        assertEquals(2, calls)
        assertEquals(false, id in store.state.deleteFailures)
        store.dispose()
    }

    @Test
    fun cardMoveDoesNotRepeatWhilePendingAndReportsFailure() {
        val gate = CompletableDeferred<Boolean>()
        var calls = 0
        moveCardHandler = { _, _, _ -> calls++; gate.await() }
        val store = createStore()
        val id = CardId("c1")
        store.accept(BoardStore.Intent.MoveCard(id, ColumnId("later"), null))
        store.accept(BoardStore.Intent.MoveCard(id, ColumnId("later"), null))
        assertEquals(1, calls)
        assertEquals(true, id in store.state.movingCards)
        gate.complete(false)
        val failed = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(true, "c1" in failed.moveFailedCardIds)
        moveCardHandler = { _, _, _ -> calls++; true }
        store.accept(BoardStore.Intent.MoveCard(id, ColumnId("later"), null))
        assertEquals(2, calls)
        assertEquals(false, "c1" in assertIs<BoardUiState.Content>(mapper.map(store.state)).moveFailedCardIds)
        store.dispose()
    }

    @Test
    fun filterHidesOnlyPresentationAndKeepsProgressAcrossProjects() {
        val store = createStore()
        val initial = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(listOf("c1", "c2"), requireNotNull(initial.board).columns.first().cards.map { it.id })
        store.accept(BoardStore.Intent.SetHideCompleted(true))
        var filtered = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(true, filtered.hideCompleted)
        assertEquals("1/2", requireNotNull(filtered.board).progressLabel)
        assertEquals("1/2", filtered.board!!.columns.first().counter)
        assertEquals(0.5f, filtered.board!!.columns.first().progress)
        assertEquals(listOf("c2"), filtered.board!!.columns.first().cards.map { it.id })
        assertEquals(listOf("c1", "c2"), filtered.board!!.columns.first().allCards.map { it.id })
        assertEquals(2, repository.boards.value.first().columns.first().cards.size)
        store.accept(BoardStore.Intent.SelectProject(ProjectId("assister")))
        assertEquals(true, assertIs<BoardUiState.Content>(mapper.map(store.state)).hideCompleted)
        store.accept(BoardStore.Intent.SelectProject(ProjectId("android")))
        store.accept(BoardStore.Intent.SetHideCompleted(false))
        filtered = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals(listOf("c1", "c2"), requireNotNull(filtered.board).columns.first().cards.map { it.id })
        store.dispose()
    }

    @Test
    fun filterHandlesEmptyAndFullyCompletedColumnsWithoutChangingCounts() {
        val store = createStore()
        val original = requireNotNull(store.state.board)
        val completed = BoardColumn(ColumnId("current"), "Текущая", ColumnKind.CurrentWeek,
            listOf(Card(CardId("a"), "Готова", true)))
        val empty = BoardColumn(ColumnId("empty"), "Позже", ColumnKind.Later, emptyList())
        val content = assertIs<BoardUiState.Content>(mapper.map(store.state.copy(board = original.copy(columns = listOf(completed, empty)), hideCompleted = true)))
        val board = requireNotNull(content.board)
        assertEquals("1/1", board.progressLabel)
        assertEquals(listOf("1/1", "0"), board.columns.map { it.counter })
        assertEquals(1f, board.columns.first().progress)
        assertEquals(listOf(0, 0), board.columns.map { it.cards.size })
        store.dispose()
    }

    @Test
    fun filterHandlesReadAndSaveFailuresAndRetries() {
        var failRead = true
        filterSource = { if (failRead) flow { throw IllegalStateException("read") } else hideCompleted }
        val store = createStore()
        assertEquals(true, store.state.filterError)
        assertEquals(true, assertIs<BoardUiState.Content>(mapper.map(store.state)).filterBusy)
        failRead = false
        store.accept(BoardStore.Intent.RetryFilter)
        assertEquals(false, store.state.filterError)
        assertEquals(false, assertIs<BoardUiState.Content>(mapper.map(store.state)).filterBusy)
        filterSave = { throw IllegalStateException("save") }
        store.accept(BoardStore.Intent.SetHideCompleted(true))
        assertEquals(true, store.state.filterError)
        assertEquals(false, store.state.hideCompleted)
        filterSave = null
        store.accept(BoardStore.Intent.SetHideCompleted(true))
        assertEquals(false, store.state.filterError)
        assertEquals(true, store.state.hideCompleted)
        store.dispose()
    }

    @Test
    fun openProjectCardSelectsProjectAndOpensCardAfterLoading() {
        repository.boards.update { boards -> boards.map { board ->
            if (board.project.id.value != "assister") board else board.copy(columns = listOf(
                BoardColumn(ColumnId("a-current"), "Текущая неделя", ColumnKind.CurrentWeek, listOf(Card(CardId("a1"), "Из моей недели", isDone = false)))))
        } }
        val store = createStore()
        fun content() = assertIs<BoardUiState.Content>(mapper.map(store.state))
        try {
            store.accept(BoardStore.Intent.OpenProjectCard(ProjectId("assister"), CardId("a1")))
            assertEquals("Assister", content().selectedCard?.projectName)
            assertEquals("a1", content().selectedCard?.id)
            // Тот же проект: открывается сразу; несуществующая карточка не открывается и не ждёт.
            store.accept(BoardStore.Intent.OpenProjectCard(ProjectId("assister"), CardId("missing")))
            assertEquals("a1", content().selectedCard?.id)
            store.accept(BoardStore.Intent.CloseCard)
            store.accept(BoardStore.Intent.OpenProjectCard(ProjectId("android"), CardId("missing")))
            assertEquals(null, content().selectedCard)
            repository.boards.update { it.toList() }
            assertEquals(null, content().selectedCard)
        } finally {
            store.dispose()
        }
    }

    @Test
    fun projectProgressObservesAllProjectsAndUpdates() {
        val store = createStore()
        try {
            store.accept(BoardStore.Intent.ObserveProjectProgress)
            fun projects() = assertIs<BoardUiState.Content>(mapper.map(store.state)).projects
            assertEquals(1, projects().first { it.id == "android" }.progressDone)
            assertEquals(2, projects().first { it.id == "android" }.progressTotal)
            repository.setDone(CardId("c2"), true)
            assertEquals(2, projects().first { it.id == "android" }.progressDone)
            store.accept(BoardStore.Intent.CreateProject("New", ProjectColor.Blue, false))
            assertEquals(0, projects().first { it.name == "New" }.progressTotal)
            val archived = repository.boards.value.first { it.project.id == ProjectId("android") }
            store.accept(BoardStore.Intent.ArchiveProject(ProjectId("android")))
            assertEquals(false, projects().any { it.id == "android" })
            repository.boards.update { it + archived }
            assertEquals(2, projects().first { it.id == "android" }.progressDone)
        } finally { store.dispose() }
    }

    private fun createStore(): BoardStore = BoardStoreFactory(
        clock = object : kotlin.time.Clock { override fun now() = this@BoardStoreTest.now },
        timeZoneProvider = app.assister.core.time.AccountTimeZoneProvider { zone },
        addCardComment = object : app.assister.domain.api.usecase.AddCardCommentUseCase { override suspend fun invoke(cardId: CardId, text: String) = addCommentHandler?.invoke(cardId, text) ?: true },
        addCardLink = object : app.assister.domain.api.usecase.AddCardLinkUseCase { override suspend fun invoke(cardId: CardId, title: String, url: String) = addLinkHandler?.invoke(cardId, title, url) ?: true },
        editCardLink = object : app.assister.domain.api.usecase.EditCardLinkUseCase { override suspend fun invoke(id: app.assister.domain.api.model.CardLinkId, title: String, url: String) = true },
        deleteCardLink = object : app.assister.domain.api.usecase.DeleteCardLinkUseCase { override suspend fun invoke(id: app.assister.domain.api.model.CardLinkId) = true },
        createAndAssignLabel = object : app.assister.domain.api.usecase.CreateAndAssignLabelUseCase { override suspend fun invoke(cardId: CardId, name: String) = labelHandler?.invoke(cardId, name) ?: true },
        setLabelAssigned = object : app.assister.domain.api.usecase.SetLabelAssignedUseCase { override suspend fun invoke(cardId: CardId, labelId: app.assister.domain.api.model.LabelId, assigned: Boolean) = true },
        addChecklistItem = object : app.assister.domain.api.usecase.AddChecklistItemUseCase { override suspend fun invoke(cardId: CardId, title: String) = checklistAddHandler?.invoke(cardId, title) ?: true },
        renameChecklistItem = object : app.assister.domain.api.usecase.RenameChecklistItemUseCase { override suspend fun invoke(id: app.assister.domain.api.model.ChecklistItemId, title: String) = true },
        setChecklistItemDone = object : app.assister.domain.api.usecase.SetChecklistItemDoneUseCase { override suspend fun invoke(id: app.assister.domain.api.model.ChecklistItemId, isDone: Boolean) = checklistDoneHandler?.invoke(id, isDone) ?: true },
        deleteChecklistItem = object : app.assister.domain.api.usecase.DeleteChecklistItemUseCase { override suspend fun invoke(id: app.assister.domain.api.model.ChecklistItemId) = true },
        setCardTitle = object : app.assister.domain.api.usecase.SetCardTitleUseCase { override suspend fun invoke(cardId: CardId, title: String) = true },
        setCardDescription = object : app.assister.domain.api.usecase.SetCardDescriptionUseCase { override suspend fun invoke(cardId: CardId, description: String) = true },
        setCardDeadline = object : app.assister.domain.api.usecase.SetCardDeadlineUseCase { override suspend fun invoke(cardId: CardId, deadline: LocalDate?) = deadlineHandler?.invoke(cardId, deadline) ?: true },
        storeFactory = DefaultStoreFactory(),
        dispatchers = TestDispatchers(dispatcher),
        observePendingWeekSummary = ObservePendingWeekSummaryUseCase { summarySource },
        dismissWeekSummary = DismissWeekSummaryUseCase {},
        observeCurrentWeek = ObserveCurrentWeekUseCase {
            weekSource ?: flowOf(
                CurrentWeekState(
                    WeekPeriod(
                        number = 48,
                        start = LocalDate(2026, 11, 23),
                        end = LocalDate(2026, 11, 29),
                        closesAt = Instant.parse("2026-11-29T21:00:00Z"),
                    ),
                    kotlin.time.Duration.parse("10s"),
                )
            )
        },
        observeHideCompleted = object : ObserveHideCompletedUseCase { override fun invoke() = filterSource?.invoke() ?: hideCompleted },
        setHideCompleted = object : SetHideCompletedUseCase { override suspend fun invoke(value: Boolean) { filterSave?.invoke(value) ?: run { hideCompleted.value = value } } },
        observeProjects = object : ObserveProjectsUseCase {
            override fun invoke(): Flow<List<Project>> = projectsSource?.invoke() ?: repository.boards.map { boards -> boards.map { it.project } }
        },
        observeBoard = object : ObserveBoardUseCase {
            override fun invoke(projectId: ProjectId): Flow<Board?> =
                boardSource?.invoke(projectId) ?: repository.boards.map { boards -> boards.firstOrNull { it.project.id == projectId } }
        },
        createProject = object : CreateProjectUseCase {
            override suspend fun invoke(name: String, color: ProjectColor, isPinned: Boolean): ProjectId {
                creationGate?.await()
                return repository.create(name, color, isPinned)
            }
        },
        archiveProject = object : ArchiveProjectUseCase {
            override suspend fun invoke(projectId: ProjectId) { repository.boards.update { boards -> boards.filterNot { it.project.id == projectId } } }
        },
        moveCard = object : MoveCardUseCase { override suspend fun invoke(cardId: CardId, targetColumnId: ColumnId, beforeCardId: CardId?, requireNextColumn: Boolean) = moveCardHandler?.invoke(cardId, targetColumnId, beforeCardId) ?: true },
        moveColumn = object : MoveCustomColumnUseCase { override suspend fun invoke(columnId: ColumnId, beforeColumnId: ColumnId?) = true },
        deleteColumn = object : DeleteCustomColumnUseCase { override suspend fun invoke(columnId: ColumnId) = deleteHandler?.invoke(columnId) ?: true },
        renameColumn = object : RenameColumnUseCase { override suspend fun invoke(columnId: ColumnId, title: String) = renameHandler?.invoke(columnId, title) ?: true },
        addColumn = object : AddColumnUseCase {
            override suspend fun invoke(projectId: ProjectId, title: String) = Unit
        },
        addCard = object : AddCardUseCase {
            override suspend fun invoke(columnId: ColumnId, title: String) = Unit
        },
        setProjectColor = object : SetProjectColorUseCase {
            override suspend fun invoke(projectId: ProjectId, color: ProjectColor) = repository.setColor(projectId, color)
        },
        setProjectPinned = object : SetProjectPinnedUseCase {
            override suspend fun invoke(projectId: ProjectId, isPinned: Boolean) = repository.setPinned(projectId, isPinned)
        },
        observeLatestUndo = object : app.assister.domain.api.usecase.ObserveLatestUndoUseCase { override fun invoke(): Flow<UndoAction?> = latestUndo },
        undoAction = object : app.assister.domain.api.usecase.UndoActionUseCase { override suspend fun invoke(id: Long) = undoHandler?.invoke(id) ?: UndoResult.Applied },
        deleteCard = object : app.assister.domain.api.usecase.DeleteCardUseCase { override suspend fun invoke(cardId: CardId) = deleteCardHandler?.invoke(cardId) ?: true },
        setCardDone = object : SetCardDoneUseCase {
            override suspend fun invoke(cardId: CardId, isDone: Boolean): Boolean = statusHandler?.invoke(cardId, isDone) ?: run { repository.setDone(cardId, isDone); true }
        },
    ).create()

    private class FakeBoard {
        val boards = MutableStateFlow(
            listOf(
                board(
                    "android",
                    "Android",
                    BoardColumn(
                        ColumnId("current"),
                        "Текущая неделя",
                        ColumnKind.CurrentWeek,
                        listOf(Card(CardId("c1"), "Обновить экран поиска", isDone = true), Card(CardId("c2"), "Проверить авторизацию", isDone = false)),
                    ),
                    BoardColumn(ColumnId("later"), "Позже", ColumnKind.Later, emptyList()),
                ),
                board("assister", "Assister"),
            ),
        )

        fun create(name: String, color: ProjectColor, isPinned: Boolean): ProjectId {
            val id = ProjectId(name.lowercase())
            boards.update { it + board(id.value, name).let { created -> created.copy(project = created.project.copy(color = color, isPinned = isPinned)) } }
            return id
        }

        fun setColor(id: ProjectId, color: ProjectColor) {
            boards.update { items -> items.map { if (it.project.id == id) it.copy(project = it.project.copy(color = color)) else it } }
        }

        fun setPinned(id: ProjectId, isPinned: Boolean) {
            boards.update { items -> items.map { if (it.project.id == id) it.copy(project = it.project.copy(isPinned = isPinned)) else it } }
        }

        fun setDone(cardId: CardId, isDone: Boolean) {
            boards.update { boards ->
                boards.map { board ->
                    board.copy(
                        columns = board.columns.map { column ->
                            column.copy(cards = column.cards.map { if (it.id == cardId) it.copy(isDone = isDone) else it })
                        },
                    )
                }
            }
        }

        private fun board(id: String, name: String, vararg columns: BoardColumn) =
            Board(Project(ProjectId(id), name), columns.toList())
    }

    private class TestDispatchers(dispatcher: CoroutineDispatcher) : AppDispatchers {
        override val main = dispatcher
        override val mainImmediate = dispatcher
        override val io = dispatcher
        override val default = dispatcher
    }
}
