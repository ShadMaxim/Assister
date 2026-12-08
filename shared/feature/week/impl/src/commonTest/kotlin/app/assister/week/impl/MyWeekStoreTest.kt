package app.assister.week.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.BoardColumn
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.CurrentWeekState
import app.assister.domain.api.model.MyWeekCard
import app.assister.domain.api.model.MyWeekGroup
import app.assister.domain.api.model.ProjectColor
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.usecase.ObserveHideCompletedUseCase
import app.assister.domain.api.usecase.ObserveBoardUseCase
import app.assister.domain.api.usecase.AddCardUseCase
import app.assister.domain.api.usecase.MoveCardUseCase
import app.assister.domain.api.usecase.SetCardDoneUseCase
import app.assister.domain.api.usecase.SetHideCompletedUseCase
import app.assister.domain.api.usecase.ObserveWeeklyTargetUseCase
import app.assister.domain.api.model.WeekPlan
import app.assister.domain.api.model.WeekPlanProject
import app.assister.domain.api.usecase.CalculateWeekPlanUseCase
import app.assister.week.api.MyWeekUiState
import app.assister.week.impl.mapper.MyWeekUiStateMapper
import app.assister.week.impl.store.MyWeekStore
import app.assister.week.impl.store.MyWeekStoreFactory
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class MyWeekStoreTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val dispatchers = object : AppDispatchers {
        override val main: CoroutineDispatcher = dispatcher
        override val mainImmediate: CoroutineDispatcher = dispatcher
        override val io: CoroutineDispatcher = dispatcher
        override val default: CoroutineDispatcher = dispatcher
    }
    private val home = ProjectId("home")
    private val work = ProjectId("work")
    private val currentColumnId = ColumnId("current")
    private val laterColumnId = ColumnId("later")
    private val addedCards = mutableListOf<Pair<ColumnId, String>>()
    private val movedCards = mutableListOf<Triple<CardId, ColumnId, CardId?>>()
    private val workBoard = Board(Project(work, "Работа"), listOf(
        BoardColumn(currentColumnId, "Текущая неделя", ColumnKind.CurrentWeek, emptyList()),
        BoardColumn(laterColumnId, "Позже", ColumnKind.Later, emptyList()),
    ))
    private fun card(id: String, project: ProjectId, done: Boolean = false, deadline: LocalDate? = null) =
        MyWeekCard(CardId(id), project, id.uppercase(), done, deadline)
    private val groups = MutableStateFlow(listOf(
        MyWeekGroup(home, "Дом", ProjectColor.Pink, listOf(card("h1", home), card("h2", home, done = true))),
        MyWeekGroup(work, "Работа", ProjectColor.Blue, listOf(card("w1", work, deadline = LocalDate(2026, 12, 1)), card("w2", work, done = true), card("w3", work))),
    ))
    private val hide = MutableStateFlow(false)
    private val forecast by lazy { MutableStateFlow(app.assister.domain.api.model.week.WeekForecast(CurrentWeekState(period, 4.days + 6.hours),
        app.assister.domain.api.model.week.WeekClosingSummary(archived = 1, carried = 2, raised = 5, inboxArchived = 0, byProject = emptyList(), mostCarried = emptyList()))) }
    private var gate = CompletableDeferred(true)
    private val period = WeekPeriod(49, LocalDate(2026, 11, 30), LocalDate(2026, 12, 6), Instant.parse("2026-12-06T21:00:00Z"))
    private val calculatePlan = CalculateWeekPlanUseCase { source, target -> WeekPlan(target, source.sumOf { group -> group.cards.count { !it.isDone } }, source.mapNotNull { group ->
        val open = group.cards.count { !it.isDone }
        open.takeIf { it > 0 }?.let { WeekPlanProject(group.projectId, group.projectName, group.projectColor, it) }
    }) }
    private val mapper = MyWeekUiStateMapper(object : Clock { override fun now() = Instant.parse("2026-12-02T10:00:00Z") }, AccountTimeZoneProvider { TimeZone.of("Europe/Minsk") }, calculatePlan)

    @BeforeTest fun setUp() { isAssertOnMainThreadEnabled = false }
    @AfterTest fun tearDown() { isAssertOnMainThreadEnabled = true }

    private fun createStore() = MyWeekStoreFactory(
        DefaultStoreFactory(), dispatchers,
        { groups },
        { flowOf(CurrentWeekState(period, 4.days)) },
        { forecast },
        object : ObserveHideCompletedUseCase { override fun invoke() = hide },
        object : ObserveWeeklyTargetUseCase { override fun invoke() = MutableStateFlow<Int?>(null) },
        object : SetHideCompletedUseCase { override suspend fun invoke(value: Boolean) { hide.value = value } },
        object : SetCardDoneUseCase { override suspend fun invoke(cardId: CardId, isDone: Boolean) = gate.await() },
        object : ObserveBoardUseCase {
            override fun invoke(projectId: ProjectId) = flowOf(workBoard.takeIf { it.project.id == projectId })
        },
        object : AddCardUseCase {
            override suspend fun invoke(columnId: ColumnId, title: String) { addedCards += columnId to title }
        },
        object : MoveCardUseCase {
            override suspend fun invoke(cardId: CardId, targetColumnId: ColumnId, beforeCardId: CardId?, requireNextColumn: Boolean): Boolean {
                movedCards += Triple(cardId, targetColumnId, beforeCardId)
                return true
            }
        },
    ).create()

    @Test fun mapsGroupsHeaderSummaryAndOverdue() {
        val store = createStore()
        try {
            val content = assertIs<MyWeekUiState.Content>(mapper.map(store.state))
            assertEquals("30 ноя — 6 дек · все проекты · 3 открыто", content.header)
            assertEquals(listOf("Дом", "Работа"), content.groups.map { it.name })
            assertEquals(listOf("1/2", "1/3"), content.groups.map { it.progress })
            assertEquals(listOf("h1", "h2"), content.groups[0].cards.map { it.id })
            assertEquals(true, content.groups[1].cards[0].isOverdue)
            assertEquals("01.12.2026", content.groups[1].cards[0].deadline)
            assertEquals(1, content.overdueCount)
            assertEquals("ТЕКУЩАЯ НЕДЕЛЯ", content.summary.weekTitle)
            assertEquals("30 ноября – 6 декабря", content.summary.dates)
            assertEquals(listOf("3", "2", "0"), content.summary.stats.map { it.value })
            groups.value = listOf(MyWeekGroup(work, "Работа", ProjectColor.Blue, listOf(
                card("done", work, done = true, deadline = LocalDate(2026, 12, 1)),
                card("today", work, deadline = LocalDate(2026, 12, 2)),
                card("late", work, deadline = LocalDate(2026, 12, 1)),
            )))
            assertEquals(1, assertIs<MyWeekUiState.Content>(mapper.map(store.state)).overdueCount)
            groups.value = emptyList()
            assertEquals(0, assertIs<MyWeekUiState.Content>(mapper.map(store.state)).groups.size)
        } finally { store.dispose() }
    }

    @Test fun weeklyTargetBuildsPlanByOpenCardsAndLeavesUnsetStateEmpty() {
        val state = MyWeekStore.State(groups = groups.value, loading = false, weeklyTarget = 4)
        val content = assertIs<MyWeekUiState.Content>(mapper.map(state))
        assertEquals(4, content.summary.weeklyPlan?.target)
        assertEquals(3, content.summary.weeklyPlan?.open)
        assertEquals(listOf("Дом", "Работа"), content.summary.weeklyPlan?.projects?.map { it.name })
        assertEquals(null, (mapper.map(state.copy(weeklyTarget = null)) as MyWeekUiState.Content).summary.weeklyPlan)
    }

    @Test fun hiddenDoneCollapseAndExpandPerGroup() {
        val store = createStore()
        try {
            fun content() = assertIs<MyWeekUiState.Content>(mapper.map(store.state))
            store.accept(MyWeekStore.Intent.SetHideCompleted(true))
            assertEquals(listOf("h1"), content().groups[0].cards.map { it.id })
            assertEquals(1, content().groups[0].hiddenDone)
            store.accept(MyWeekStore.Intent.ToggleDone(home))
            assertEquals(listOf("h1", "h2"), content().groups[0].cards.map { it.id })
            assertEquals(listOf("w1", "w3"), content().groups[1].cards.map { it.id })
            store.accept(MyWeekStore.Intent.SetHideCompleted(false))
            store.accept(MyWeekStore.Intent.SetHideCompleted(true))
            assertEquals(listOf("h1"), content().groups[0].cards.map { it.id })
            assertEquals(false, content().groups[0].expanded)
        } finally { store.dispose() }
    }

    @Test fun collapsedProjectsAreSkippedByKeyboardAndCanBeReopened() {
        val store = createStore()
        try {
            store.accept(MyWeekStore.Intent.SelectCard(CardId("h1")))
            store.accept(MyWeekStore.Intent.ToggleProject(home))
            assertEquals(null, store.state.selectedCardId)
            val collapsed = assertIs<MyWeekUiState.Content>(mapper.map(store.state))
            assertEquals(false, collapsed.groups[0].projectExpanded)
            assertEquals(true, collapsed.groups[1].projectExpanded)
            store.accept(MyWeekStore.Intent.MoveSelection(1))
            assertEquals(CardId("w1"), store.state.selectedCardId)
            store.accept(MyWeekStore.Intent.ToggleProject(home))
            assertEquals(true, assertIs<MyWeekUiState.Content>(mapper.map(store.state)).groups[0].projectExpanded)
            assertEquals(true, store.state.visibleCards.any { it.id == CardId("h1") })
        } finally { store.dispose() }
    }

    @Test fun selectionCrossesGroupsAndOpensSourceCard() {
        val store = createStore()
        val opened = mutableListOf<MyWeekStore.Label>()
        val scope = TestScope(dispatcher)
        scope.launch { store.labels.collect { opened += it } }
        try {
            store.accept(MyWeekStore.Intent.SetHideCompleted(true))
            store.accept(MyWeekStore.Intent.MoveSelection(1)); assertEquals(CardId("h1"), store.state.selectedCardId)
            store.accept(MyWeekStore.Intent.MoveSelection(1)); assertEquals(CardId("w1"), store.state.selectedCardId)
            store.accept(MyWeekStore.Intent.MoveSelection(5)); assertEquals(CardId("w3"), store.state.selectedCardId)
            store.accept(MyWeekStore.Intent.MoveSelection(-1)); assertEquals(CardId("w1"), store.state.selectedCardId)
            store.accept(MyWeekStore.Intent.OpenCard(null))
            store.accept(MyWeekStore.Intent.OpenCard(CardId("h2")))
            store.accept(MyWeekStore.Intent.OpenCard(CardId("missing")))
            assertEquals(listOf<MyWeekStore.Label>(MyWeekStore.Label.OpenCard(work, CardId("w1")), MyWeekStore.Label.OpenCard(home, CardId("h2"))), opened)
        } finally { store.dispose(); scope.cancel() }
    }

    @Test fun statusChangeBlocksRepeatAndShowsFailure() {
        val store = createStore()
        try {
            gate = CompletableDeferred()
            store.accept(MyWeekStore.Intent.SetCardDone(CardId("h1"), true))
            store.accept(MyWeekStore.Intent.SetCardDone(CardId("h1"), true))
            fun row() = assertIs<MyWeekUiState.Content>(mapper.map(store.state)).groups[0].cards[0]
            assertEquals(true, row().statusSaving)
            gate.complete(false)
            assertEquals(false, row().statusSaving); assertEquals(true, row().statusError)
            gate = CompletableDeferred(true)
            store.accept(MyWeekStore.Intent.SetCardDone(CardId("h1"), true))
            assertEquals(false, row().statusError)
        } finally { store.dispose() }
    }

    @Test fun forecastShowsBoundaryZoneRemainingTimeAndPlurals() {
        val store = createStore()
        try {
            fun block() = requireNotNull(assertIs<MyWeekUiState.Content>(mapper.map(store.state)).summary.forecast)
            assertEquals("ЗАКРЫТИЕ · ПН 07.12 00:00 · EUROPE/MINSK", block().title)
            assertEquals("Через 4 д 6 ч. Если ничего не менять:", block().lead)
            assertEquals(listOf("1 выполненная → архив 30 ноя — 6 дек", "2 открытые → 7 дек — 13 дек, ↻+1", "5 из «Следующей» → 7 дек — 13 дек"), block().lines)
            forecast.value = forecast.value.copy(week = CurrentWeekState(period, kotlin.time.Duration.ZERO),
                summary = forecast.value.summary.copy(archived = 0, carried = 11, raised = 0))
            assertEquals("Закрытие недели… Если ничего не менять:", block().lead)
            assertEquals(listOf("0 выполненных → архив 30 ноя — 6 дек", "11 открытых → 7 дек — 13 дек, ↻+1", "0 из «Следующей» → 7 дек — 13 дек"), block().lines)
        } finally { store.dispose() }
    }

    @Test fun fridayReviewListsCompletedAndTransitioningCardsOnlyOnFriday() {
        val source = listOf(MyWeekGroup(work, "Работа", ProjectColor.Blue, listOf(
            card("done", work, done = true).copy(carryCount = 3),
            card("repeat", work).copy(carryCount = 2),
            card("once", work).copy(carryCount = 1),
        )))
        val weekState = MyWeekStore.State(groups = source, loading = false)
        val fridayMapper = MyWeekUiStateMapper(
            object : Clock { override fun now() = Instant.parse("2026-12-04T10:00:00Z") },
            AccountTimeZoneProvider { TimeZone.of("Europe/Minsk") }, calculatePlan,
        )
        val friday = assertIs<MyWeekUiState.Content>(fridayMapper.map(weekState)).fridayReview
        assertNotNull(friday)
        assertEquals(listOf("done", "repeat", "once"), friday.groups.single().cards.map { it.id })
        assertEquals(listOf("repeat"), friday.groups.single().cards.filter { !it.isDone && it.carryCount >= 2 }.map { it.id })

        val nearUtcBoundaryMapper = MyWeekUiStateMapper(
            object : Clock { override fun now() = Instant.parse("2026-12-03T22:30:00Z") },
            AccountTimeZoneProvider { TimeZone.of("Europe/Minsk") }, calculatePlan,
        )
        assertNotNull(assertIs<MyWeekUiState.Content>(nearUtcBoundaryMapper.map(weekState)).fridayReview)
        val utcMapper = MyWeekUiStateMapper(
            object : Clock { override fun now() = Instant.parse("2026-12-03T22:30:00Z") },
            AccountTimeZoneProvider { TimeZone.UTC }, calculatePlan,
        )
        assertEquals(null, assertIs<MyWeekUiState.Content>(utcMapper.map(weekState)).fridayReview)

        val wednesdayMapper = MyWeekUiStateMapper(
            object : Clock { override fun now() = Instant.parse("2026-12-02T10:00:00Z") },
            AccountTimeZoneProvider { TimeZone.of("Europe/Minsk") }, calculatePlan,
        )
        assertEquals(null, assertIs<MyWeekUiState.Content>(wednesdayMapper.map(weekState)).fridayReview)
    }

    @Test fun fridayReviewActionsCreateFollowUpDeferAndKeepOnlyRepeatedOpenCards() {
        groups.value = listOf(MyWeekGroup(work, "Работа", ProjectColor.Blue, listOf(
            card("repeat", work).copy(carryCount = 2),
            card("once", work).copy(carryCount = 1),
            card("done", work, done = true).copy(carryCount = 3),
        )))
        val store = createStore()
        try {
            store.accept(MyWeekStore.Intent.SplitReviewCard(CardId("repeat"), "Продолжить проверку"))
            assertEquals(listOf(currentColumnId to "Продолжить проверку"), addedCards)
            assertEquals(listOf(CardId("repeat"), CardId("once"), CardId("done")), groups.value.single().cards.map { it.id })

            store.accept(MyWeekStore.Intent.DeferReviewCard(CardId("repeat")))
            assertEquals(listOf(Triple<CardId, ColumnId, CardId?>(CardId("repeat"), laterColumnId, null)), movedCards)

            store.accept(MyWeekStore.Intent.KeepReviewCard(CardId("once")))
            store.accept(MyWeekStore.Intent.KeepReviewCard(CardId("done")))
            assertEquals(emptySet(), store.state.reviewKeptCardIds)
            store.accept(MyWeekStore.Intent.KeepReviewCard(CardId("repeat")))
            assertEquals(setOf(CardId("repeat")), store.state.reviewKeptCardIds)
        } finally { store.dispose() }
    }

    private fun TestScope.cancel() = this.coroutineContext[kotlinx.coroutines.Job]?.cancel()
}
