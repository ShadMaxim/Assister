package app.assister.root.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.week.ArchivedWeek
import app.assister.domain.api.usecase.ObserveArchivedWeekCardsUseCase
import app.assister.domain.api.usecase.ObserveArchivedWeeksUseCase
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
}
