package app.assister.weekarchive.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.week.ArchivedWeek
import app.assister.domain.api.usecase.ObserveArchivedWeekCardsUseCase
import app.assister.domain.api.usecase.ObserveArchivedWeeksUseCase
import app.assister.domain.api.usecase.ObserveArchivedProjectsUseCase
import app.assister.domain.api.usecase.ReturnArchivedCardUseCase
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.week.ArchivedWeekCard
import app.assister.domain.api.model.week.ReturnArchivedCardResult
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class WeekArchiveStoreTest {
    @Test fun selectionAndNavigationStayWithinAvailableWeeks() {
        val previous = isAssertOnMainThreadEnabled
        isAssertOnMainThreadEnabled = false
        val dispatcher = UnconfinedTestDispatcher()
        val dispatchers = object : AppDispatchers {
            override val main: CoroutineDispatcher = dispatcher
            override val mainImmediate: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }
        val recent = LocalDate(2026, 11, 30)
        val older = LocalDate(2026, 11, 23)
        val weeks = MutableStateFlow(listOf(
            ArchivedWeek(recent, LocalDate(2026, 12, 6), 1, 2, 3),
            ArchivedWeek(older, LocalDate(2026, 11, 29), 4, 5, 6),
        ))
        val store = WeekArchiveStoreFactory(
            DefaultStoreFactory(), dispatchers,
            ObserveArchivedWeeksUseCase { weeks },
            ObserveArchivedWeekCardsUseCase { _, _ -> flowOf(emptyList()) },
            object : ObserveArchivedProjectsUseCase { override fun invoke() = flowOf(emptyList<Project>()) },
            ReturnArchivedCardUseCase { ReturnArchivedCardResult.Returned },
            { flowOf(emptyList()) }, { flowOf(emptyList()) },
        ).create(ProjectId("p"), recent)
        try {
            assertEquals(recent, store.state.selected)
            store.accept(WeekArchiveStore.Intent.Move(-1))
            assertEquals(recent, store.state.selected)
            store.accept(WeekArchiveStore.Intent.Move(1))
            assertEquals(older, store.state.selected)
            store.accept(WeekArchiveStore.Intent.Move(1))
            assertEquals(older, store.state.selected)
            weeks.value = listOf(weeks.value.first())
            assertEquals(recent, store.state.selected)
            weeks.value = emptyList()
            assertEquals(null, store.state.selected)
        } finally {
            store.dispose()
            isAssertOnMainThreadEnabled = previous
        }
    }

    @Test fun cardSelectionReturnMessagesAndBlockedRepeat() {
        val previous = isAssertOnMainThreadEnabled
        isAssertOnMainThreadEnabled = false
        val dispatcher = UnconfinedTestDispatcher()
        val dispatchers = object : AppDispatchers {
            override val main: CoroutineDispatcher = dispatcher
            override val mainImmediate: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }
        val week = LocalDate(2026, 11, 23)
        fun card(id: String) = ArchivedWeekCard(CardId(id), id, "", null, 0, null)
        val cards = MutableStateFlow(listOf(card("a"), card("b"), card("c")))
        val archivedProjects = MutableStateFlow(emptyList<Project>())
        var gate = CompletableDeferred<ReturnArchivedCardResult>()
        val calls = mutableListOf<CardId>()
        val store = WeekArchiveStoreFactory(
            DefaultStoreFactory(), dispatchers,
            ObserveArchivedWeeksUseCase { flowOf(listOf(ArchivedWeek(week, LocalDate(2026, 11, 29), 3, 0, 0))) },
            ObserveArchivedWeekCardsUseCase { _, _ -> cards },
            object : ObserveArchivedProjectsUseCase { override fun invoke() = archivedProjects },
            ReturnArchivedCardUseCase { id -> calls += id; gate.await() },
            { flowOf(emptyList()) }, { flowOf(emptyList()) },
        ).create(ProjectId("p"), week, CardId("c"))
        try {
            assertEquals(CardId("c"), store.state.selectedCard)
            store.accept(WeekArchiveStore.Intent.SelectCard(CardId("a")))
            assertEquals(CardId("a"), store.state.selectedCard)
            store.accept(WeekArchiveStore.Intent.MoveCard(-1)); assertEquals(CardId("a"), store.state.selectedCard)
            store.accept(WeekArchiveStore.Intent.MoveCard(1)); assertEquals(CardId("b"), store.state.selectedCard)
            store.accept(WeekArchiveStore.Intent.SelectCard(CardId("c"))); store.accept(WeekArchiveStore.Intent.MoveCard(1))
            assertEquals(CardId("c"), store.state.selectedCard)
            store.accept(WeekArchiveStore.Intent.SelectCard(CardId("b")))

            store.accept(WeekArchiveStore.Intent.ReturnCard)
            store.accept(WeekArchiveStore.Intent.ReturnCard)
            assertEquals(listOf(CardId("b")), calls)
            gate.complete(ReturnArchivedCardResult.Returned)
            cards.value = listOf(card("a"), card("c"))
            assertEquals(CardId("c"), store.state.selectedCard)
            assertNull(store.state.returnProblem)

            gate = CompletableDeferred(ReturnArchivedCardResult.AlreadyReturned)
            store.accept(WeekArchiveStore.Intent.ReturnCard)
            assertEquals(WeekArchiveStore.ReturnProblem.AlreadyReturned, store.state.returnProblem)
            gate = CompletableDeferred<ReturnArchivedCardResult>().apply { completeExceptionally(IllegalStateException()) }
            store.accept(WeekArchiveStore.Intent.ReturnCard)
            assertEquals(WeekArchiveStore.ReturnProblem.Failed, store.state.returnProblem)

            archivedProjects.value = listOf(Project(ProjectId("p"), "Проект"))
            calls.clear(); store.accept(WeekArchiveStore.Intent.ReturnCard)
            assertEquals(emptyList(), calls)
            assertEquals(WeekArchiveStore.ReturnProblem.ProjectArchived, store.state.returnProblem)
        } finally {
            store.dispose()
            isAssertOnMainThreadEnabled = previous
        }
    }
}
