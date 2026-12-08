package app.assister.weekarchive.impl

import app.assister.core.time.formatWeekDates

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.mapStateIn
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ProjectId
import kotlinx.datetime.number
import app.assister.weekarchive.api.WeekArchiveCard
import app.assister.weekarchive.api.WeekArchiveComponent
import app.assister.weekarchive.api.WeekArchiveItem
import app.assister.weekarchive.api.WeekArchiveState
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
    override fun create(
        componentContext: ComponentContext,
        projectId: String,
        projectName: String,
        initialWeek: String?,
        initialCardId: String?,
        onClose: () -> Unit,
    ): DefaultWeekArchiveComponent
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
    @Assisted initialCardId: String?,
    @Assisted private val onClose: () -> Unit,
) : WeekArchiveComponent, ComponentContext by componentContext {
    private val store = instanceKeeper.getStore {
        factory.create(ProjectId(projectId), initialWeek?.let(LocalDate::parse), initialCardId?.let(::CardId))
    }
    override val uiState: StateFlow<WeekArchiveState> = store.mapStateIn(componentScope(dispatchers)) { state ->
        WeekArchiveState(
            projectName = projectName,
            isInbox = projectId.isEmpty(),
            weeks = state.weeks.map { week ->
                WeekArchiveItem(week.start.toString(), formatWeekDates(week.start, week.end, includeYear = true), week.archived, week.carried, week.raised)
            },
            selectedWeek = state.selected?.toString(),
            cards = state.cards.map { card ->
                WeekArchiveCard(card.id.value, card.title, card.doneAt?.toLocalDateTime(zone.current())?.date?.toString(), card.carryCount)
            },
            loading = state.loading,
            error = state.error,
            selectedCard = state.selectedCard?.value,
            returnHint = state.cards.firstOrNull { it.id == state.selectedCard }?.let { card ->
                val done = card.doneAt?.toLocalDateTime(zone.current())?.date
                val week = state.selected
                buildString {
                    append(if (projectId.isEmpty()) "«${card.title}» → Входящие, статус «Открыта»." else "«${card.title}» → $projectName · Текущая неделя, статус «Открыта».")
                    if (done != null && week != null) append(" В истории карточки останется, что она была выполнена ${done.day.pad()}.${done.month.number.pad()} и закрыта с неделей ${week.day.pad()}.${week.month.number.pad()}.")
                }
            },
            returnEnabled = state.selectedCard != null && !state.returning && !state.projectArchived,
            returning = state.returning,
            returnMessage = when {
                state.projectArchived -> "Проект в архиве — сначала восстановите его."
                else -> when (state.returnProblem) {
                    null -> null
                    WeekArchiveStore.ReturnProblem.AlreadyReturned -> "Карточка уже вернулась в работу."
                    WeekArchiveStore.ReturnProblem.ProjectArchived -> "Проект в архиве — сначала восстановите его."
                    WeekArchiveStore.ReturnProblem.Unavailable -> "Карточка недоступна."
                    WeekArchiveStore.ReturnProblem.Failed -> "Не удалось вернуть карточку. Попробуйте ещё раз."
                }
            },
        )
    }
    override fun selectWeek(start: String) { store.accept(WeekArchiveStore.Intent.Select(LocalDate.parse(start))) }
    override fun moveWeek(offset: Int) { store.accept(WeekArchiveStore.Intent.Move(offset)) }
    override fun selectCard(id: String) { store.accept(WeekArchiveStore.Intent.SelectCard(CardId(id))) }
    override fun moveCard(offset: Int) { store.accept(WeekArchiveStore.Intent.MoveCard(offset)) }
    override fun close() = onClose()
    override fun returnCard() { store.accept(WeekArchiveStore.Intent.ReturnCard) }

    private fun Int.pad() = toString().padStart(2, '0')
}
