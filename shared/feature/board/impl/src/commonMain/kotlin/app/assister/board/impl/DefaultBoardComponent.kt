package app.assister.board.impl

import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardNavigation
import app.assister.board.api.BoardUiState
import app.assister.board.impl.mapper.BoardUiStateMapper
import app.assister.board.impl.store.BoardStore
import app.assister.board.impl.store.BoardStoreFactory
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.mapStateIn
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardLinkId
import app.assister.domain.api.model.LabelId
import app.assister.domain.api.model.ChecklistItemId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.ProjectColor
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
import kotlinx.datetime.LocalDate

@ContributesBinding(AppScope::class)
@AssistedFactory
interface DefaultBoardComponentFactory : BoardComponent.Factory {
    override fun invoke(componentContext: ComponentContext, navigation: BoardNavigation): DefaultBoardComponent
}

@AssistedInject
class DefaultBoardComponent(
    storeFactory: BoardStoreFactory,
    mapper: BoardUiStateMapper,
    dispatchers: AppDispatchers,
    @Assisted componentContext: ComponentContext,
    @Assisted private val navigation: BoardNavigation,
) : BoardComponent,
    ComponentContext by componentContext {

    private val store: BoardStore = instanceKeeper.getStore { storeFactory.create() }

    override val uiState: StateFlow<BoardUiState> =
        store.mapStateIn(scope = componentScope(dispatchers), transform = mapper::map)

    // «Назад» на телефоне закрывает открытую карточку, пока заголовок и описание не сохраняются.
    private val closeCardOnBack = BackCallback(isEnabled = false) {
        val card = (uiState.value as? BoardUiState.Content)?.selectedCard
        if (card != null && !card.titleSaving && !card.descriptionSaving) onIntent(BoardIntent.CloseCard)
    }

    init {
        backHandler.register(closeCardOnBack)
        componentScope(dispatchers).launch {
            uiState.collect { closeCardOnBack.isEnabled = (it as? BoardUiState.Content)?.selectedCard != null }
        }
    }

    override fun onIntent(intent: BoardIntent) {
        when (intent) {
            BoardIntent.ShowProjectList -> navigation.showProjectList()
            BoardIntent.ShowSearch -> navigation.showSearch()
            BoardIntent.ShowQuickAdd -> navigation.showQuickAdd()
            is BoardIntent.DictateComment -> navigation.showCommentVoice(intent.initialText, intent.onText)
            else -> store.accept(intent.toStoreIntent())
        }
    }

    private fun BoardIntent.toStoreIntent(): BoardStore.Intent =
        when (this) {
            is BoardIntent.OpenCard -> BoardStore.Intent.OpenCard(CardId(cardId))
            BoardIntent.CloseCard -> BoardStore.Intent.CloseCard
            BoardIntent.ShowProjectList, BoardIntent.ShowSearch, BoardIntent.ShowQuickAdd, is BoardIntent.DictateComment ->
                error("Переходы обрабатывает компонент, а не Store")
            is BoardIntent.OpenProjectCard -> BoardStore.Intent.OpenProjectCard(ProjectId(projectId), CardId(cardId))
            is BoardIntent.Undo -> BoardStore.Intent.Undo(id)
            is BoardIntent.DismissWeekSummary -> BoardStore.Intent.DismissWeekSummary(LocalDate.parse(weekStart))
            is BoardIntent.DismissUndo -> BoardStore.Intent.DismissUndo(id)
            is BoardIntent.SetHideCompleted -> BoardStore.Intent.SetHideCompleted(value)
            BoardIntent.RetryFilter -> BoardStore.Intent.RetryFilter
            BoardIntent.RetryProjects -> BoardStore.Intent.RetryProjects
            BoardIntent.RetryBoard -> BoardStore.Intent.RetryBoard
            is BoardIntent.SelectProject -> BoardStore.Intent.SelectProject(ProjectId(projectId))
            BoardIntent.ObserveProjectProgress -> BoardStore.Intent.ObserveProjectProgress
            BoardIntent.OpenProjectDialog -> BoardStore.Intent.OpenProjectDialog
            BoardIntent.CloseProjectDialog -> BoardStore.Intent.CloseProjectDialog
            is BoardIntent.CreateProject -> BoardStore.Intent.CreateProject(name, ProjectColor.valueOf(color.name), isPinned)
            is BoardIntent.ArchiveProject -> BoardStore.Intent.ArchiveProject(ProjectId(projectId))
            is BoardIntent.SetProjectColor -> BoardStore.Intent.SetProjectColor(ProjectId(projectId), ProjectColor.valueOf(color.name))
            is BoardIntent.SetProjectPinned -> BoardStore.Intent.SetProjectPinned(ProjectId(projectId), isPinned)
            is BoardIntent.MoveCard -> BoardStore.Intent.MoveCard(CardId(cardId), ColumnId(targetColumnId), beforeCardId?.let(::CardId))
            is BoardIntent.MoveColumn -> BoardStore.Intent.MoveColumn(ColumnId(columnId), beforeColumnId?.let(::ColumnId))
            is BoardIntent.DeleteColumn -> BoardStore.Intent.DeleteColumn(ColumnId(columnId))
            is BoardIntent.RenameColumn -> BoardStore.Intent.RenameColumn(ColumnId(columnId), title)
            is BoardIntent.AddColumn -> BoardStore.Intent.AddColumn(title)
            is BoardIntent.AddCard -> BoardStore.Intent.AddCard(ColumnId(columnId), title)
            is BoardIntent.AddCardComment -> BoardStore.Intent.AddCardComment(CardId(cardId), text)
            is BoardIntent.AddCardLink -> BoardStore.Intent.AddCardLink(CardId(cardId), title, url)
            is BoardIntent.EditCardLink -> BoardStore.Intent.EditCardLink(CardLinkId(id), title, url)
            is BoardIntent.DeleteCardLink -> BoardStore.Intent.DeleteCardLink(CardLinkId(id))
            is BoardIntent.CreateAndAssignLabel -> BoardStore.Intent.CreateAndAssignLabel(CardId(cardId), name)
            is BoardIntent.SetLabelAssigned -> BoardStore.Intent.SetLabelAssigned(CardId(cardId), LabelId(labelId), assigned)
            is BoardIntent.AddChecklistItem -> BoardStore.Intent.AddChecklistItem(CardId(cardId), title)
            is BoardIntent.RenameChecklistItem -> BoardStore.Intent.RenameChecklistItem(ChecklistItemId(itemId), title)
            is BoardIntent.SetChecklistItemDone -> BoardStore.Intent.SetChecklistItemDone(ChecklistItemId(itemId), isDone)
            is BoardIntent.DeleteChecklistItem -> BoardStore.Intent.DeleteChecklistItem(ChecklistItemId(itemId))
            is BoardIntent.SetCardTitle -> BoardStore.Intent.SetCardTitle(CardId(cardId), title)
            is BoardIntent.SetCardDescription -> BoardStore.Intent.SetCardDescription(CardId(cardId), description)
            is BoardIntent.SetCardDeadline -> BoardStore.Intent.SetCardDeadline(CardId(cardId), deadline)
            is BoardIntent.DeleteCard -> BoardStore.Intent.DeleteCard(CardId(cardId))
            is BoardIntent.SetCardDone -> BoardStore.Intent.SetCardDone(CardId(cardId), isDone)
        }
}
