package app.assister.inbox.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.mapStateIn
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ProjectId
import app.assister.inbox.api.InboxComponent
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxUiState
import app.assister.inbox.impl.mapper.InboxUiStateMapper
import app.assister.inbox.impl.store.InboxStore
import app.assister.inbox.impl.store.InboxStoreFactory
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import com.arkivanov.essenty.backhandler.BackCallback

@ContributesBinding(AppScope::class)
@AssistedFactory
interface DefaultInboxComponentFactory : InboxComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onShowArchive: () -> Unit): DefaultInboxComponent
}

@AssistedInject
class DefaultInboxComponent(
    storeFactory: InboxStoreFactory,
    mapper: InboxUiStateMapper,
    dispatchers: AppDispatchers,
    @Assisted componentContext: ComponentContext,
    @Assisted private val onShowArchive: () -> Unit,
) : InboxComponent, ComponentContext by componentContext {

    private val store: InboxStore = instanceKeeper.getStore { storeFactory.create() }

    override val uiState: StateFlow<InboxUiState> =
        store.mapStateIn(scope = componentScope(dispatchers), transform = mapper::map)

    // «Назад» на телефоне отменяет разбор карточки, если он не сохраняется.
    private val cancelTriageOnBack = BackCallback(isEnabled = false) {
        if (uiState.value.triage?.saving == false) onIntent(InboxIntent.CancelTriage)
    }

    init {
        backHandler.register(cancelTriageOnBack)
        componentScope(dispatchers).launch { uiState.collect { cancelTriageOnBack.isEnabled = it.triage != null } }
    }

    override fun onIntent(intent: InboxIntent) {
        if (intent == InboxIntent.ShowArchive) return onShowArchive()
        store.accept(
            when (intent) {
                InboxIntent.ShowArchive -> error("Переход обрабатывает компонент, а не Store")
                is InboxIntent.EditDraft -> InboxStore.Intent.EditDraft(intent.text)
                InboxIntent.Submit -> InboxStore.Intent.Submit
                is InboxIntent.SetDone -> InboxStore.Intent.SetDone(CardId(intent.cardId), intent.isDone)
                InboxIntent.Retry -> InboxStore.Intent.Retry
                is InboxIntent.MoveSelection -> InboxStore.Intent.MoveSelection(intent.offset)
                is InboxIntent.SelectCard -> InboxStore.Intent.SelectCard(CardId(intent.cardId))
                is InboxIntent.OpenTriage -> InboxStore.Intent.OpenTriage(intent.cardId?.let(::CardId))
                InboxIntent.CancelTriage -> InboxStore.Intent.CancelTriage
                is InboxIntent.ChooseProject -> InboxStore.Intent.ChooseProject(ProjectId(intent.projectId))
                is InboxIntent.ChooseProjectByNumber -> InboxStore.Intent.ChooseProjectByNumber(intent.number)
                is InboxIntent.ChooseColumn -> InboxStore.Intent.ChooseColumn(ColumnId(intent.columnId))
                is InboxIntent.EditDeadline -> InboxStore.Intent.EditDeadline(intent.text)
                InboxIntent.KeepInInbox -> InboxStore.Intent.KeepInInbox
                InboxIntent.MoveToProject -> InboxStore.Intent.MoveToProject
                InboxIntent.RetryDestinations -> InboxStore.Intent.RetryDestinations
                is InboxIntent.UndoMove -> InboxStore.Intent.UndoMove(intent.id)
            },
        )
    }
}
