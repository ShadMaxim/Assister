package app.assister.root.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.mapStateIn
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.model.ProjectId
import app.assister.root.api.WeekArchiveCard
import app.assister.root.api.WeekArchiveComponent
import app.assister.root.api.WeekArchiveItem
import app.assister.root.api.WeekArchiveState
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime

@ContributesBinding(AppScope::class)
@AssistedFactory
interface DefaultWeekArchiveComponentFactory : WeekArchiveComponent.Factory {
    override fun create(componentContext: ComponentContext, projectId: String, projectName: String, initialWeek: String?): DefaultWeekArchiveComponent
}

@AssistedInject
class DefaultWeekArchiveComponent(
    factory: WeekArchiveStoreFactory,
    dispatchers: AppDispatchers,
    zone: AccountTimeZoneProvider,
    @Assisted componentContext: ComponentContext,
    @Assisted projectId: String,
    @Assisted projectName: String,
    @Assisted initialWeek: String?,
) : WeekArchiveComponent, ComponentContext by componentContext {
    private val store = instanceKeeper.getStore { factory.create(ProjectId(projectId), initialWeek?.let(LocalDate::parse)) }
    override val uiState: StateFlow<WeekArchiveState> = store.mapStateIn(componentScope(dispatchers)) { state ->
        WeekArchiveState(
            projectName = projectName,
            weeks = state.weeks.map { week ->
                WeekArchiveItem(week.start.toString(), "${week.start} — ${week.end}", week.archived, week.carried, week.raised)
            },
            selectedWeek = state.selected?.toString(),
            cards = state.cards.map { card ->
                WeekArchiveCard(card.id.value, card.title, card.doneAt?.toLocalDateTime(zone.current())?.date?.toString(), card.carryCount)
            },
            loading = state.loading,
            error = state.error,
        )
    }
    override fun selectWeek(start: String) { store.accept(WeekArchiveStore.Intent.Select(LocalDate.parse(start))) }
    override fun moveWeek(offset: Int) { store.accept(WeekArchiveStore.Intent.Move(offset)) }
}
