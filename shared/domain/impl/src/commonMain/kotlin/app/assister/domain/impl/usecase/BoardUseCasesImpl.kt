package app.assister.domain.impl.usecase

import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.model.Board
import app.assister.domain.api.usecase.ObserveLatestUndoUseCase
import app.assister.domain.api.usecase.UndoActionUseCase
import app.assister.domain.api.usecase.AddVoiceCardUseCase
import app.assister.domain.api.model.CardId
import app.assister.domain.api.usecase.AddCardCommentUseCase
import app.assister.domain.api.model.CardLinkId
import app.assister.domain.api.link.isValidWebAddress
import app.assister.domain.api.usecase.AddCardLinkUseCase
import app.assister.domain.api.usecase.EditCardLinkUseCase
import app.assister.domain.api.usecase.DeleteCardLinkUseCase
import app.assister.domain.api.model.LabelId
import app.assister.domain.api.usecase.CreateAndAssignLabelUseCase
import app.assister.domain.api.usecase.SetLabelAssignedUseCase
import app.assister.domain.api.model.ChecklistItemId
import app.assister.domain.api.usecase.AddChecklistItemUseCase
import app.assister.domain.api.usecase.RenameChecklistItemUseCase
import app.assister.domain.api.usecase.SetChecklistItemDoneUseCase
import app.assister.domain.api.usecase.DeleteChecklistItemUseCase
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.ProjectColor
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.repository.BoardRepository
import app.assister.domain.api.usecase.ArchiveProjectUseCase
import app.assister.domain.api.usecase.DeleteArchivedProjectUseCase
import app.assister.domain.api.usecase.RestoreProjectUseCase
import app.assister.domain.api.usecase.ObserveArchivedProjectsUseCase
import app.assister.domain.api.usecase.MoveCustomColumnUseCase
import app.assister.domain.api.usecase.DeleteCustomColumnUseCase
import app.assister.domain.api.usecase.RenameColumnUseCase
import app.assister.domain.api.usecase.MoveCardUseCase
import app.assister.domain.api.usecase.AddCardUseCase
import app.assister.domain.api.usecase.AddColumnUseCase
import app.assister.domain.api.usecase.CreateProjectUseCase
import app.assister.domain.api.usecase.GetCurrentWeekUseCase
import app.assister.domain.api.usecase.ObserveBoardUseCase
import app.assister.domain.api.usecase.ObserveProjectsUseCase
import app.assister.domain.api.usecase.SetCardTitleUseCase
import app.assister.domain.api.usecase.SetCardDescriptionUseCase
import app.assister.domain.api.usecase.SetCardDoneUseCase
import app.assister.domain.api.usecase.DeleteCardUseCase
import app.assister.domain.api.usecase.SetCardDeadlineUseCase
import kotlinx.datetime.LocalDate
import app.assister.domain.api.usecase.SetProjectColorUseCase
import app.assister.domain.api.usecase.SetProjectPinnedUseCase
import app.assister.domain.impl.week.AccountWeekCalendar
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow

@ContributesBinding(AppScope::class)
class DefaultObserveLatestUndoUseCase(private val repository: BoardRepository) : ObserveLatestUndoUseCase {
    override fun invoke() = repository.observeLatestUndo()
}
@ContributesBinding(AppScope::class)
class DefaultUndoActionUseCase(private val repository: BoardRepository) : UndoActionUseCase {
    override suspend fun invoke(id: Long) = repository.undoAction(id)
}
@ContributesBinding(AppScope::class)
class DefaultAddVoiceCardUseCase(private val repository: BoardRepository) : AddVoiceCardUseCase {
    override suspend fun invoke(columnId: ColumnId, title: String): CardId? = title.trim().let { if (it.isEmpty()) null else repository.addVoiceCard(columnId, it) }
}

@ContributesBinding(AppScope::class)
class DefaultObserveProjectsUseCase(
    private val repository: BoardRepository,
) : ObserveProjectsUseCase {
    override fun invoke(): Flow<List<Project>> = repository.observeProjects()
}

@ContributesBinding(AppScope::class)
class DefaultObserveArchivedProjectsUseCase(private val repository: BoardRepository) : ObserveArchivedProjectsUseCase {
    override fun invoke(): Flow<List<Project>> = repository.observeArchivedProjects()
}

@ContributesBinding(AppScope::class)
class DefaultArchiveProjectUseCase(private val repository: BoardRepository) : ArchiveProjectUseCase {
    override suspend fun invoke(projectId: ProjectId) = repository.archiveProject(projectId)
}

@ContributesBinding(AppScope::class)
class DefaultDeleteArchivedProjectUseCase(private val repository: BoardRepository) : DeleteArchivedProjectUseCase {
    override suspend fun invoke(projectId: ProjectId): Boolean = repository.deleteArchivedProject(projectId)
}

@ContributesBinding(AppScope::class)
class DefaultRestoreProjectUseCase(private val repository: BoardRepository) : RestoreProjectUseCase {
    override suspend fun invoke(projectId: ProjectId) = repository.restoreProject(projectId)
}

@ContributesBinding(AppScope::class)
class DefaultObserveBoardUseCase(
    private val repository: BoardRepository,
) : ObserveBoardUseCase {
    override fun invoke(projectId: ProjectId): Flow<Board?> = repository.observeBoard(projectId)
}

@ContributesBinding(AppScope::class)
class DefaultCreateProjectUseCase(
    private val repository: BoardRepository,
) : CreateProjectUseCase {
    override suspend fun invoke(name: String, color: ProjectColor, isPinned: Boolean): ProjectId {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Имя проекта не может быть пустым" }
        return repository.createProject(trimmed, color, isPinned)
    }
}

@ContributesBinding(AppScope::class)
class DefaultSetProjectColorUseCase(private val repository: BoardRepository) : SetProjectColorUseCase {
    override suspend fun invoke(projectId: ProjectId, color: ProjectColor) = repository.setProjectColor(projectId, color)
}

@ContributesBinding(AppScope::class)
class DefaultSetProjectPinnedUseCase(private val repository: BoardRepository) : SetProjectPinnedUseCase {
    override suspend fun invoke(projectId: ProjectId, isPinned: Boolean) = repository.setProjectPinned(projectId, isPinned)
}

@ContributesBinding(AppScope::class)
class DefaultMoveCustomColumnUseCase(private val repository: BoardRepository) : MoveCustomColumnUseCase {
    override suspend fun invoke(columnId: ColumnId, beforeColumnId: ColumnId?): Boolean = repository.moveCustomColumn(columnId, beforeColumnId)
}

@ContributesBinding(AppScope::class)
class DefaultDeleteCustomColumnUseCase(private val repository: BoardRepository) : DeleteCustomColumnUseCase {
    override suspend fun invoke(columnId: ColumnId): Boolean = repository.deleteCustomColumn(columnId)
}

@ContributesBinding(AppScope::class)
class DefaultRenameColumnUseCase(private val repository: BoardRepository) : RenameColumnUseCase {
    override suspend fun invoke(columnId: ColumnId, title: String): Boolean {
        val trimmed = title.trim()
        require(trimmed.isNotEmpty()) { "Название колонки не может быть пустым" }
        return repository.renameColumn(columnId, trimmed)
    }
}

@ContributesBinding(AppScope::class)
class DefaultAddColumnUseCase(
    private val repository: BoardRepository,
) : AddColumnUseCase {
    override suspend fun invoke(projectId: ProjectId, title: String) {
        val trimmed = title.trim()
        require(trimmed.isNotEmpty()) { "Название колонки не может быть пустым" }
        repository.addColumn(projectId, trimmed)
    }
}

@ContributesBinding(AppScope::class)
class DefaultMoveCardUseCase(private val repository: BoardRepository) : MoveCardUseCase {
    override suspend fun invoke(cardId: CardId, targetColumnId: ColumnId, beforeCardId: CardId?, requireNextColumn: Boolean): Boolean =
        repository.moveCard(cardId, targetColumnId, beforeCardId, requireNextColumn)

    override suspend fun withUndo(cardId: CardId, targetColumnId: ColumnId, beforeCardId: CardId?, requireNextColumn: Boolean) =
        repository.moveCardWithUndo(cardId, targetColumnId, beforeCardId, requireNextColumn)
}

@ContributesBinding(AppScope::class)
class DefaultAddCardUseCase(
    private val repository: BoardRepository,
) : AddCardUseCase {
    override suspend fun invoke(columnId: ColumnId, title: String) {
        val trimmed = title.trim()
        require(trimmed.isNotEmpty()) { "Заголовок карточки не может быть пустым" }
        repository.addCard(columnId, trimmed)
    }
}

@ContributesBinding(AppScope::class)
class DefaultAddCardCommentUseCase(private val repository: BoardRepository) : AddCardCommentUseCase {
    override suspend fun invoke(cardId: CardId, text: String): Boolean = text.trim().let { it.isNotEmpty() && repository.addCardComment(cardId, it) }
}

@ContributesBinding(AppScope::class)
class DefaultAddCardLinkUseCase(private val repository: BoardRepository) : AddCardLinkUseCase {
    override suspend fun invoke(cardId: CardId, title: String, url: String): Boolean =
        title.trim().let { it.isNotEmpty() && isValidWebAddress(url.trim()) && repository.addCardLink(cardId, it, url.trim()) }
}
@ContributesBinding(AppScope::class)
class DefaultEditCardLinkUseCase(private val repository: BoardRepository) : EditCardLinkUseCase {
    override suspend fun invoke(id: CardLinkId, title: String, url: String): Boolean =
        title.trim().let { it.isNotEmpty() && isValidWebAddress(url.trim()) && repository.editCardLink(id, it, url.trim()) }
}
@ContributesBinding(AppScope::class)
class DefaultDeleteCardLinkUseCase(private val repository: BoardRepository) : DeleteCardLinkUseCase {
    override suspend fun invoke(id: CardLinkId) = repository.deleteCardLink(id)
}

@ContributesBinding(AppScope::class)
class DefaultCreateAndAssignLabelUseCase(private val repository: BoardRepository) : CreateAndAssignLabelUseCase {
    override suspend fun invoke(cardId: CardId, name: String): Boolean = name.trim().let { it.isNotEmpty() && repository.createAndAssignLabel(cardId, it) }
}
@ContributesBinding(AppScope::class)
class DefaultSetLabelAssignedUseCase(private val repository: BoardRepository) : SetLabelAssignedUseCase {
    override suspend fun invoke(cardId: CardId, labelId: LabelId, assigned: Boolean) = repository.setLabelAssigned(cardId, labelId, assigned)
}

@ContributesBinding(AppScope::class)
class DefaultAddChecklistItemUseCase(private val repository: BoardRepository) : AddChecklistItemUseCase {
    override suspend fun invoke(cardId: CardId, title: String): Boolean = title.trim().let { it.isNotEmpty() && repository.addChecklistItem(cardId, it) }
}
@ContributesBinding(AppScope::class)
class DefaultRenameChecklistItemUseCase(private val repository: BoardRepository) : RenameChecklistItemUseCase {
    override suspend fun invoke(id: ChecklistItemId, title: String): Boolean = title.trim().let { it.isNotEmpty() && repository.renameChecklistItem(id, it) }
}
@ContributesBinding(AppScope::class)
class DefaultSetChecklistItemDoneUseCase(private val repository: BoardRepository) : SetChecklistItemDoneUseCase {
    override suspend fun invoke(id: ChecklistItemId, isDone: Boolean) = repository.setChecklistItemDone(id, isDone)
}
@ContributesBinding(AppScope::class)
class DefaultDeleteChecklistItemUseCase(private val repository: BoardRepository) : DeleteChecklistItemUseCase {
    override suspend fun invoke(id: ChecklistItemId) = repository.deleteChecklistItem(id)
}

@ContributesBinding(AppScope::class)
class DefaultSetCardTitleUseCase(private val repository: BoardRepository) : SetCardTitleUseCase {
    override suspend fun invoke(cardId: CardId, title: String): Boolean {
        val trimmed = title.trim()
        require(trimmed.isNotEmpty())
        return repository.setCardTitle(cardId, trimmed)
    }
}

@ContributesBinding(AppScope::class)
class DefaultSetCardDescriptionUseCase(private val repository: BoardRepository) : SetCardDescriptionUseCase {
    override suspend fun invoke(cardId: CardId, description: String) = repository.setCardDescription(cardId, description)
}

@ContributesBinding(AppScope::class)
class DefaultSetCardDeadlineUseCase(private val repository: BoardRepository) : SetCardDeadlineUseCase {
    override suspend fun invoke(cardId: CardId, deadline: LocalDate?) = repository.setCardDeadline(cardId, deadline)
    override suspend fun withTime(cardId: CardId, deadline: LocalDate?, time: kotlinx.datetime.LocalTime?) = repository.setCardDeadlineWithTime(cardId, deadline, time)
}

@ContributesBinding(AppScope::class)
class DefaultDeleteCardUseCase(private val repository: BoardRepository) : DeleteCardUseCase {
    override suspend fun invoke(cardId: CardId) = repository.deleteCard(cardId)
}

@ContributesBinding(AppScope::class)
class DefaultSetCardDoneUseCase(
    private val repository: BoardRepository,
) : SetCardDoneUseCase {
    override suspend fun invoke(cardId: CardId, isDone: Boolean) = repository.setCardDone(cardId, isDone)

    override suspend fun withUndo(cardId: CardId, isDone: Boolean) = repository.setCardDoneWithUndo(cardId, isDone)
}

@ContributesBinding(AppScope::class)
class DefaultGetCurrentWeekUseCase(
    private val clock: Clock,
    private val timeZoneProvider: AccountTimeZoneProvider,
) : GetCurrentWeekUseCase {
    override fun invoke(): WeekPeriod = AccountWeekCalendar.periodAt(timeZoneProvider.settings(), clock.now())
}
