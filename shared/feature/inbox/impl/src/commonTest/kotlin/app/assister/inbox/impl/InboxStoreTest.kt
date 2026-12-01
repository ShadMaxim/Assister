package app.assister.inbox.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.InboxCard
import app.assister.domain.api.model.InboxColumn
import app.assister.domain.api.model.InboxDeadlineChange
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.usecase.AddInboxCardUseCase
import app.assister.domain.api.usecase.ObserveInboxUseCase
import app.assister.domain.api.usecase.MoveInboxCardUseCase
import app.assister.domain.api.usecase.ObserveProjectsUseCase
import app.assister.domain.api.usecase.SetCardDoneUseCase
import app.assister.domain.api.usecase.UndoActionUseCase
import app.assister.inbox.impl.mapper.InboxUiStateMapper
import app.assister.inbox.impl.store.InboxStore.Intent
import app.assister.inbox.impl.store.InboxStoreFactory
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class InboxStoreTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val dispatchers = object : AppDispatchers {
        override val main = dispatcher
        override val mainImmediate = dispatcher
        override val io = dispatcher
        override val default = dispatcher
    }
    private val createdAt = Instant.parse("2026-11-26T21:15:00Z")
    private val doneAt = Instant.parse("2026-11-28T21:15:00Z")
    private val cards = MutableStateFlow<List<InboxCard>>(emptyList())
    private val work = Project(ProjectId("work"), "Работа")
    private val home = Project(ProjectId("home"), "Дом")
    private val current = InboxColumn(ColumnId("current"), "Текущая неделя", ColumnKind.CurrentWeek)
    private val next = InboxColumn(ColumnId("next"), "Следующая неделя", ColumnKind.NextWeek)
    private val custom = InboxColumn(ColumnId("custom"), "На проверке", ColumnKind.Custom)
    private val projects = MutableStateFlow(listOf(work, home))
    private val columns = MutableStateFlow(listOf(next, current, custom))
    private val mapper = InboxUiStateMapper(AccountTimeZoneProvider { TimeZone.of("Europe/Minsk") })

    @BeforeTest fun setUp() { isAssertOnMainThreadEnabled = false }
    @AfterTest fun tearDown() { isAssertOnMainThreadEnabled = true }

    @Test
    fun blankAndRepeatedSubmitDoNotWriteDuplicates() {
        val writes = mutableListOf<Pair<String, CardSource>>()
        val save = CompletableDeferred<Unit>()
        val store = createStore(add = { title, source ->
            writes += title to source
            save.await()
            val id = CardId("card")
            cards.value = listOf(InboxCard(id, title, false, createdAt, source = source))
            id
        })
        try {
            assertEquals(0, mapper.map(store.state).openCount)
            store.accept(Intent.EditDraft("   "))
            store.accept(Intent.Submit)
            assertTrue(writes.isEmpty())

            store.accept(Intent.EditDraft("  Продлить домен  "))
            store.accept(Intent.Submit)
            assertTrue(store.state.adding)
            store.accept(Intent.Submit)
            save.complete(Unit)
            store.accept(Intent.Submit)

            assertEquals(listOf("Продлить домен" to CardSource.Manual), writes)
            val ui = mapper.map(store.state)
            assertEquals("", ui.draft)
            assertFalse(ui.adding)
            assertEquals(1, ui.openCount)
            assertEquals("Продлить домен", ui.cards.single().title)
        } finally {
            store.dispose()
        }
    }

    @Test
    fun flagsDoneCardsAndKeepsThemAccessibleUntilArchived() {
        val voice = InboxCard(CardId("voice"), "Посмотреть доклад", false, createdAt, source = CardSource.Voice)
        val manual = InboxCard(CardId("manual"), "Вернуть книгу", true, createdAt, doneAt = doneAt)
        cards.value = listOf(manual, voice)
        val store = createStore()
        try {
            val initial = mapper.map(store.state)
            assertEquals(listOf("voice", "manual"), initial.cards.map { it.id })
            assertEquals(listOf("голос · 27.11", "быстрый ввод · 27.11 · выполнено 29.11"), initial.cards.map { it.metadata })
            assertEquals(1, initial.openCount)
            assertEquals(1, initial.doneCount)
            assertEquals(48, initial.weekNumber)

            store.accept(Intent.SetDone(voice.id, true))
            val completed = mapper.map(store.state)
            assertEquals(0, completed.openCount)
            assertEquals(2, completed.doneCount)
            assertTrue(completed.cards.all { it.isDone })

            store.accept(Intent.SetDone(manual.id, false))
            assertEquals(1, mapper.map(store.state).openCount)
            cards.value = cards.value.filterNot { it.isDone }
            val afterClosing = mapper.map(store.state)
            assertEquals("manual", afterClosing.cards.single().id)
            assertEquals(0, afterClosing.doneCount)
        } finally {
            store.dispose()
        }
    }

    @Test
    fun retryReloadsCardsAndFailedAddRetainsTitle() {
        var failLoad = true
        var failAdd = true
        val store = createStore(
            observe = { if (failLoad) flow { error("read failed") } else cards },
            add = { title, source ->
                check(!failAdd)
                val id = CardId("saved")
                cards.value = listOf(InboxCard(id, title, false, createdAt, source = source))
                id
            },
        )
        try {
            assertTrue(mapper.map(store.state).loadFailed)
            failLoad = false
            store.accept(Intent.Retry)
            assertFalse(mapper.map(store.state).loadFailed)
            assertEquals(0, mapper.map(store.state).openCount)
            store.accept(Intent.EditDraft("Купить книгу"))
            store.accept(Intent.Submit)
            assertTrue(mapper.map(store.state).addFailed)
            assertEquals("Купить книгу", mapper.map(store.state).draft)
            failAdd = false
            store.accept(Intent.Submit)
            assertFalse(mapper.map(store.state).addFailed)
            assertEquals("saved", mapper.map(store.state).cards.single().id)
        } finally {
            store.dispose()
        }
    }

    @Test
    fun keepsCardAndSavesDeadlineOnlyAfterConfirming() {
        val cardId = CardId("card")
        cards.value = listOf(InboxCard(cardId, "Купить книгу", false, createdAt))
        val store = createStore()
        try {
            store.accept(Intent.OpenTriage(cardId))
            store.accept(Intent.EditDeadline("31.11.2026"))
            store.accept(Intent.KeepInInbox)
            assertTrue(assertNotNull(mapper.map(store.state).triage).deadlineInvalid)
            assertNull(cards.value.single().deadline)

            store.accept(Intent.EditDeadline("04.12.2026"))
            store.accept(Intent.CancelTriage)
            assertNull(cards.value.single().deadline)
            store.accept(Intent.OpenTriage(cardId))
            store.accept(Intent.EditDeadline("04.12.2026"))
            store.accept(Intent.KeepInInbox)
            val ui = mapper.map(store.state)
            assertNull(ui.triage)
            assertEquals(1, ui.openCount)
            assertEquals("быстрый ввод · 27.11 · до 04.12", ui.cards.single().metadata)

            store.accept(Intent.OpenTriage(cardId))
            store.accept(Intent.EditDeadline(""))
            store.accept(Intent.KeepInInbox)
            assertNull(cards.value.single().deadline)
        } finally {
            store.dispose()
        }
    }

    @Test
    fun digitSelectsProjectAndMoveIsSingleFlightWithUndo() {
        val card = InboxCard(CardId("card"), "Купить книгу", false, createdAt)
        cards.value = listOf(card)
        val moves = mutableListOf<Triple<ProjectId, ColumnId, InboxDeadlineChange>>()
        val undoCalls = mutableListOf<Long>()
        val gate = CompletableDeferred<Unit>()
        val store = createStore(
            move = { id, project, column, deadline ->
                assertEquals(card.id, id)
                moves += Triple(project, column, deadline)
                gate.await()
                cards.value = emptyList()
                42L
            },
            undo = { id ->
                undoCalls += id
                cards.value = listOf(card)
                UndoResult.Applied
            },
        )
        try {
            store.accept(Intent.MoveSelection(1))
            store.accept(Intent.OpenTriage(null))
            assertNull(assertNotNull(store.state.triage).projectId)
            store.accept(Intent.ChooseProjectByNumber(2))
            assertEquals(home.id, store.state.triage?.projectId)
            assertEquals(current.id, store.state.triage?.columnId)

            store.accept(Intent.ChooseColumn(custom.id))
            columns.value = listOf(next, current)
            assertNull(store.state.triage?.columnId)
            store.accept(Intent.MoveToProject)
            assertTrue(moves.isEmpty())
            store.accept(Intent.ChooseColumn(next.id))
            store.accept(Intent.MoveToProject)
            store.accept(Intent.MoveToProject)
            val (project, column, deadline) = moves.single()
            assertEquals(home.id, project)
            assertEquals(next.id, column)
            assertEquals(InboxDeadlineChange.Keep, deadline)
            gate.complete(Unit)

            val moved = mapper.map(store.state)
            assertEquals(0, moved.openCount)
            assertNull(moved.triage)
            assertEquals("Дом · Следующая неделя", moved.undoNotice?.destination)
            store.accept(Intent.UndoMove(42L))
            store.accept(Intent.UndoMove(42L))
            assertEquals(listOf(42L), undoCalls)
            assertEquals(1, mapper.map(store.state).openCount)
            assertNull(store.state.undoNotice)
        } finally {
            store.dispose()
        }
    }

    private fun createStore(
        observe: ObserveInboxUseCase = ObserveInboxUseCase { cards },
        add: AddInboxCardUseCase = AddInboxCardUseCase { _, _ -> error("unexpected write") },
        move: MoveInboxCardUseCase = MoveInboxCardUseCase { _, _, _, _ -> error("unexpected move") },
        undo: suspend (Long) -> UndoResult = { error("unexpected undo") },
    ) = InboxStoreFactory(
        storeFactory = DefaultStoreFactory(),
        dispatchers = dispatchers,
        observeInbox = observe,
        observeWeek = {
            flowOf(WeekPeriod(48, LocalDate(2026, 11, 23), LocalDate(2026, 11, 29), Instant.parse("2026-11-29T21:00:00Z")))
        },
        addInboxCard = add,
        observeProjects = object : ObserveProjectsUseCase { override fun invoke() = projects },
        observeColumns = { columns },
        setInboxDeadline = { cardId, date ->
            cards.value = cards.value.map { card -> if (card.id == cardId) card.copy(deadline = date) else card }
            true
        },
        moveInboxCard = move,
        undoAction = object : UndoActionUseCase { override suspend fun invoke(id: Long) = undo(id) },
        setCardDone = object : SetCardDoneUseCase {
            override suspend fun invoke(cardId: CardId, isDone: Boolean): Boolean {
                cards.value = cards.value.map { card ->
                    if (card.id == cardId) card.copy(isDone = isDone, doneAt = doneAt.takeIf { isDone }) else card
                }
                return true
            }
        },
    ).create()
}
