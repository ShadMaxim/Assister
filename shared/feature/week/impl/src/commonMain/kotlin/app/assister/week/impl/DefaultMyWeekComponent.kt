package app.assister.week.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.consumeLabels
import app.assister.core.decompose.mapStateIn
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ProjectId
import app.assister.week.api.MyWeekComponent
import app.assister.week.api.MyWeekIntent
import app.assister.week.api.MyWeekUiState
import app.assister.week.impl.mapper.MyWeekUiStateMapper
import app.assister.week.impl.store.MyWeekStore
import app.assister.week.impl.store.MyWeekStoreFactory
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.flow.StateFlow

@ContributesBinding(AppScope::class)
@AssistedFactory
interface DefaultMyWeekComponentFactory : MyWeekComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOpenCard: (projectId: String, cardId: String) -> Unit): DefaultMyWeekComponent
}

@AssistedInject
class DefaultMyWeekComponent(
    storeFactory: MyWeekStoreFactory,
    mapper: MyWeekUiStateMapper,
    dispatchers: AppDispatchers,
    @Assisted componentContext: ComponentContext,
    @Assisted onOpenCard: (projectId: String, cardId: String) -> Unit,
) : MyWeekComponent, ComponentContext by componentContext {

    private val store: MyWeekStore = instanceKeeper.getStore { storeFactory.create() }
    private val scope = componentScope(dispatchers)

    override val uiState: StateFlow<MyWeekUiState> = store.mapStateIn(scope = scope, transform = mapper::map)

    init {
        store.consumeLabels(scope) { label ->
            when (label) {
                is MyWeekStore.Label.OpenCard -> onOpenCard(label.projectId.value, label.cardId.value)
            }
        }
    }

    override fun onIntent(intent: MyWeekIntent) {
        store.accept(
            when (intent) {
                is MyWeekIntent.SetCardDone -> MyWeekStore.Intent.SetCardDone(CardId(intent.cardId), intent.isDone)
                is MyWeekIntent.SelectCard -> MyWeekStore.Intent.SelectCard(CardId(intent.cardId))
                is MyWeekIntent.MoveSelection -> MyWeekStore.Intent.MoveSelection(intent.offset)
                is MyWeekIntent.OpenCard -> MyWeekStore.Intent.OpenCard(intent.cardId?.let(::CardId))
                is MyWeekIntent.ToggleDone -> MyWeekStore.Intent.ToggleDone(ProjectId(intent.projectId))
                is MyWeekIntent.ToggleProject -> MyWeekStore.Intent.ToggleProject(ProjectId(intent.projectId))
                is MyWeekIntent.SetHideCompleted -> MyWeekStore.Intent.SetHideCompleted(intent.value)
                is MyWeekIntent.SplitReviewCard -> MyWeekStore.Intent.SplitReviewCard(CardId(intent.cardId), intent.title)
                is MyWeekIntent.DeferReviewCard -> MyWeekStore.Intent.DeferReviewCard(CardId(intent.cardId))
                is MyWeekIntent.KeepReviewCard -> MyWeekStore.Intent.KeepReviewCard(CardId(intent.cardId))
                MyWeekIntent.Retry -> MyWeekStore.Intent.Retry
            },
        )
    }
}
