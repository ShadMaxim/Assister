package app.assister.board.impl.mapper

import app.assister.board.api.CardDetailsItem
import app.assister.board.api.UndoNoticeItem
import app.assister.board.api.WeekSummaryStatus
import app.assister.board.api.WeekSummaryItem
import app.assister.board.api.WeekSummaryProjectItem
import app.assister.board.api.WeekSummaryCardItem
import app.assister.domain.api.model.UndoKind
import app.assister.board.api.ChecklistEntry
import app.assister.board.api.CardCommentItem
import app.assister.board.api.CardTimelineItem
import app.assister.domain.api.model.Card
import app.assister.domain.api.model.CardHistoryEvent
import app.assister.domain.api.model.CardHistoryKind
import app.assister.core.time.isCardDeadlineOverdue
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.core.time.formatWeekDates
import kotlinx.datetime.toLocalDateTime
import app.assister.board.api.CardLinkEntry
import app.assister.board.api.LabelOption
import app.assister.board.api.BoardItem
import app.assister.board.api.BoardUiState
import app.assister.board.api.CardItem
import app.assister.board.api.ColumnItem
import app.assister.board.api.ProjectItem
import app.assister.board.api.ProjectColor
import app.assister.board.impl.store.BoardStore
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.BoardColumn
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.WeekPeriod
import dev.zacsweers.metro.Inject
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.datetime.number
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Собирает UI-состояние доски из состояния Store. Статичные подписи живут здесь, а не в Store. */
@Inject
class BoardUiStateMapper(private val timeZoneProvider: AccountTimeZoneProvider) {

    fun map(state: BoardStore.State): BoardUiState {
        val projects = state.projects ?: return if (state.projectsError) BoardUiState.ProjectsError else BoardUiState.Loading
        return BoardUiState.Content(
            undoNotice = state.undoNotice?.let { action ->
                val verb = when (action.kind) {
                    UndoKind.Move -> "Перемещено"
                    UndoKind.Status -> if (action.done == false) "Снова в работе" else "Выполнено"
                    UndoKind.Delete -> "Удалено"
                    UndoKind.Create -> "Добавлено"
                    UndoKind.VoiceCreate -> "Добавлено"
                }
                val destination = if (action.kind == UndoKind.Move || action.kind == UndoKind.Create || action.kind == UndoKind.VoiceCreate) "${action.projectName} · ${action.columnName}" else null
                UndoNoticeItem(action.id, "$verb «${action.cardTitle}»", destination, state.undoBusy, state.undoError)
            },
            weekSummary = state.weekSummary?.let { summary ->
                WeekSummaryItem(
                    weekStart = summary.weekStart.toString(),
                    status = when {
                        !summary.cloud -> WeekSummaryStatus.Local
                        summary.confirmed -> WeekSummaryStatus.Confirmed
                        else -> WeekSummaryStatus.Pending
                    },
                    dates = dateRange(summary.weekStart, summary.weekStart.plus(DatePeriod(days = 6))),
                    archived = summary.archived,
                    carried = summary.carried,
                    raised = summary.raised,
                    dismissing = state.dismissingWeekSummary,
                    dismissFailed = state.weekSummaryDismissFailed,
                    projects = summary.projects.map {
                        WeekSummaryProjectItem(it.name, ProjectColor.entries.firstOrNull { color -> color.name.equals(it.color, ignoreCase = true) } ?: ProjectColor.Green, it.archived, it.carried, it.raised, it.id)
                    }.toImmutableList(),
                    mostCarried = summary.mostCarried.map { WeekSummaryCardItem(it.title, it.projectName, it.carryCount) }.toImmutableList(),
                )
            },
            weekLabel = state.week?.let(::weekLabel) ?: "",
            timeUntilClose = state.timeUntilClose?.let(::timeUntilClose) ?: "",
            projects = projects.map { project ->
                ProjectItem(
                    id = project.id.value,
                    name = project.name,
                    isSelected = project.id == state.selectedProjectId,
                    color = ProjectColor.valueOf(project.color.name),
                    isPinned = project.isPinned,
                    progressDone = state.projectBoards[project.id]?.columns?.filter { it.kind == ColumnKind.CurrentWeek }?.flatMap { it.cards }?.count { it.isDone },
                    progressTotal = state.projectBoards[project.id]?.columns?.filter { it.kind == ColumnKind.CurrentWeek }?.sumOf { it.cards.size },
                )
            }.toImmutableList(),
            board = state.board?.let { boardItem(it, state.hideCompleted, state.today, state.nowLocal, state.nowInstant, state.savingStatuses, state.statusFailures) },
            projectDialogOpen = state.projectDialogOpen,
            isCreatingProject = state.isCreatingProject,
            projectCreationError = state.projectCreationError,
            currentWeekDates = state.week?.let { dateRange(it.start, it.end) } ?: "",
            nextWeekDates = state.week?.let { dateRange(it.start.plus(DatePeriod(days = 7)), it.end.plus(DatePeriod(days = 7))) } ?: "",
            projectsError = state.projectsError,
            boardLoading = state.boardLoading,
            boardError = state.boardError,
            renamingColumnIds = state.renamingColumns.map { it.value }.toImmutableSet(),
            renameFailedColumnIds = state.renameFailures.map { it.value }.toImmutableSet(),
            deletingColumnIds = state.deletingColumns.map { it.value }.toImmutableSet(),
            deleteFailedColumnIds = state.deleteFailures.map { it.value }.toImmutableSet(),
            movingColumnIds = state.movingColumns.map { it.value }.toImmutableSet(),
            moveFailedColumnIds = state.moveFailures.map { it.value }.toImmutableSet(),
            movingCardIds = state.movingCards.map { it.value }.toImmutableSet(),
            moveFailedCardIds = state.cardMoveFailures.map { it.value }.toImmutableSet(),
            hideCompleted = state.hideCompleted,
            filterBusy = state.filterLoading || state.filterSaving || state.filterReadError,
            filterError = state.filterError,
            selectedCard = state.board?.let { board ->
                board.columns.firstNotNullOfOrNull { column ->
                    column.cards.firstOrNull { it.id == state.selectedCardId }?.let { card ->
                        CardDetailsItem(
                            id = card.id.value,
                            title = card.title,
                            projectName = board.project.name,
                            columnName = column.title,
                            isDone = card.isDone,
                            columnId = column.id.value,
                            deadline = card.deadlineIso(),
                            isOverdue = card.overdue(state.today, state.nowLocal, state.nowInstant),
                            deadlineSaving = card.id in state.savingDeadlines,
                            deadlineError = card.id in state.deadlineFailures,
                            description = card.description,
                            titleSaving = card.id in state.savingTitles,
                            titleError = card.id in state.titleFailures,
                            descriptionSaving = card.id in state.savingDescriptions,
                            descriptionError = card.id in state.descriptionFailures,
                            checklist = card.checklist.map { ChecklistEntry(it.id.value, it.title, it.isDone, it.id in state.updatingChecklist, it.id in state.checklistFailures) }.toImmutableList(),
                            checklistAdding = card.id in state.addingChecklist,
                            checklistAddError = card.id in state.checklistAddFailures,
                            checklistAddVersion = state.checklistAddVersions[card.id] ?: 0,
                            labels = board.labels.map { LabelOption(it.id.value, it.name, it.id in card.labelIds) }.toImmutableList(),
                            labelsBusy = card.id in state.savingLabels,
                            labelsError = card.id in state.labelFailures,
                            labelsVersion = state.labelVersions[card.id] ?: 0,
                            links = card.links.map { CardLinkEntry(it.id.value, it.title, it.url, it.id in state.updatingLinks, it.id in state.linkFailures) }.toImmutableList(),
                            linkAdding = card.id in state.addingLinks,
                            linkAddError = card.id in state.linkAddFailures,
                            linkAddVersion = state.linkAddVersions[card.id] ?: 0,
                            comments = card.comments.map { comment ->
                                val local = comment.createdAt.toLocalDateTime(timeZoneProvider.current())
                                CardCommentItem(
                                    id = comment.id.value,
                                    text = comment.text,
                                    author = if (comment.authorId == "local") "Вы" else comment.authorId,
                                    date = "${local.day.twoDigits()}.${local.month.number.twoDigits()}.${local.year} ${local.hour.twoDigits()}:${local.minute.twoDigits()}",
                                )
                            }.toImmutableList(),
                            commentAdding = card.id in state.addingComments,
                            commentError = card.id in state.commentFailures,
                            commentVersion = state.commentVersions[card.id] ?: 0,
                            statusSaving = card.id in state.savingStatuses,
                            statusError = card.id in state.statusFailures,
                            deleting = card.id in state.deletingCards,
                            deleteError = card.id in state.cardDeleteFailures,
                            timeline = timeline(card),
                        )
                    }
                }
            },
        )
    }

    private fun dateTime(instant: kotlin.time.Instant): String {
        val local = instant.toLocalDateTime(timeZoneProvider.current())
        return "${local.day.twoDigits()}.${local.month.number.twoDigits()}.${local.year} ${local.hour.twoDigits()}:${local.minute.twoDigits()}"
    }

    private fun timeline(card: Card): kotlinx.collections.immutable.ImmutableList<CardTimelineItem> {
        val events = card.history.map { it.at to CardTimelineItem(it.id, historyText(it), if (it.isSystem) "Система" else "Вы", dateTime(it.at), false) }
        val comments = card.comments.map { it.createdAt to CardTimelineItem(it.id.value, it.text, if (it.authorId == "local") "Вы" else it.authorId, dateTime(it.createdAt), true) }
        // Устойчивый порядок: по времени, при равенстве события раньше комментариев, затем по исходному порядку.
        return (events + comments).sortedWith(compareBy({ it.first }, { it.second.isComment })).map { it.second }.toImmutableList()
    }

    private fun historyText(event: CardHistoryEvent): String = when (event.kind) {
        CardHistoryKind.Changed -> with(requireNotNull(event.change)) {
            val label = when (field) {
                "title" -> "Название"
                "description" -> "Описание"
                "column_id" -> "Колонка"
                "sort_key" -> "Позиция"
                "is_done" -> "Статус"
                "deadline" -> "Срок"
                "deadline_time" -> "Время"
                "recurrence_id" -> "Повторение"
                else -> field
            }
            fun display(value: String?) = when {
                value.isNullOrEmpty() -> "—"
                field == "is_done" -> if (value == "true") "Выполнено" else "В работе"
                field == "recurrence_id" -> "Еженедельно"
                else -> value
            }
            val prefix = if (item != null) "Пункт чек-листа · " else ""
            val period = event.weekStart?.let { " · Принято за неделю " + dateRange(it, it.plus(DatePeriod(days = 6))) }.orEmpty()
            "$prefix$label · ${display(previous)} → ${display(current)}$period"
        }
        CardHistoryKind.Created -> "Создана"
        CardHistoryKind.Done -> "Выполнено"
        CardHistoryKind.Reopened -> "Снова в работе"
        CardHistoryKind.Moved -> "Перемещена в «${event.columnTitle ?: "удалённую колонку"}»"
        CardHistoryKind.Raised -> "Поднята в «${event.columnTitle ?: "удалённую колонку"}»"
        CardHistoryKind.Carried -> "Перенесена на следующую неделю" + (event.carryCount?.let { " (×$it)" } ?: "")
        CardHistoryKind.Archived -> "В архиве недели " + (event.weekStart?.let { dateRange(it, it.plus(DatePeriod(days = 6))) } ?: "")
        CardHistoryKind.Returned -> "Возвращена из архива"
        CardHistoryKind.Restored -> "Восстановлена"
    }

    private fun boardItem(board: Board, hideCompleted: Boolean, today: LocalDate?, nowLocal: kotlinx.datetime.LocalDateTime?, nowInstant: kotlin.time.Instant?, savingStatuses: Set<app.assister.domain.api.model.CardId>, statusFailures: Set<app.assister.domain.api.model.CardId>): BoardItem {
        val currentWeek = board.columns.filter { it.kind == ColumnKind.CurrentWeek }.flatMap { it.cards }
        return BoardItem(
            projectName = board.project.name,
            projectId = board.project.id.value,
            progressLabel = "${currentWeek.count { it.isDone }}/${currentWeek.size}",
            columns = board.columns.map { columnItem(it, hideCompleted, today, nowLocal, nowInstant, savingStatuses, statusFailures) }.toImmutableList(),
        )
    }

    private fun columnItem(column: BoardColumn, hideCompleted: Boolean, today: LocalDate?, nowLocal: kotlinx.datetime.LocalDateTime?, nowInstant: kotlin.time.Instant?, savingStatuses: Set<app.assister.domain.api.model.CardId>, statusFailures: Set<app.assister.domain.api.model.CardId>): ColumnItem {
        val done = column.cards.count { it.isDone }
        val isCurrentWeek = column.kind == ColumnKind.CurrentWeek
        return ColumnItem(
            id = column.id.value,
            title = column.title,
            counter = if (isCurrentWeek) "$done/${column.cards.size}" else column.cards.size.toString(),
            progress = if (isCurrentWeek) {
                if (column.cards.isEmpty()) 0f else done.toFloat() / column.cards.size
            } else {
                null
            },
            cards = column.cards.filter { !hideCompleted || !it.isDone }.map { CardItem(id = it.id.value, title = it.title, isDone = it.isDone, deadline = it.deadlineIso(), isOverdue = it.overdue(today, nowLocal, nowInstant), checklistDone = it.checklist.count { item -> item.isDone }, checklistTotal = it.checklist.size, commentCount = it.comments.size, carryCount = it.carryCount, statusSaving = it.id in savingStatuses, statusError = it.id in statusFailures) }.toImmutableList(),
            allCards = column.cards.map { CardItem(id = it.id.value, title = it.title, isDone = it.isDone, deadline = it.deadlineIso(), isOverdue = it.overdue(today, nowLocal, nowInstant), checklistDone = it.checklist.count { item -> item.isDone }, checklistTotal = it.checklist.size, commentCount = it.comments.size, carryCount = it.carryCount, statusSaving = it.id in savingStatuses, statusError = it.id in statusFailures) }.toImmutableList(),
            isCustom = column.kind == ColumnKind.Custom,
        )
    }

    private fun Card.deadlineIso(): String? = deadline?.let { date -> date.toString() + (deadlineTime?.let { "T${it.toString().take(5)}" } ?: "") }

    private fun Card.overdue(today: LocalDate?, now: kotlinx.datetime.LocalDateTime?, instant: kotlin.time.Instant?): Boolean {
        val date = deadline ?: return false
        if (isDone || today == null) return false
        if (instant != null) return isCardDeadlineOverdue(date, deadlineTime, instant, timeZoneProvider.current())
        return date < today || (date == today && now != null && deadlineTime?.let { it < now.time } == true)
    }

    private fun weekLabel(week: WeekPeriod): String = formatWeekDates(week.start, week.end)

    private fun timeUntilClose(duration: kotlin.time.Duration): String {
        if (duration <= kotlin.time.Duration.ZERO) return "закрытие недели"
        val minutes = (duration.inWholeMilliseconds + 59_999) / 60_000
        val days = minutes / (24 * 60)
        val hours = (minutes / 60) % 24
        val remainingMinutes = minutes % 60
        return when {
            days > 0 -> "закрытие через ${days}д ${hours}ч"
            hours > 0 -> "закрытие через ${hours}ч ${remainingMinutes}м"
            else -> "закрытие через ${minutes}м"
        }
    }

    private fun dateRange(start: LocalDate, end: LocalDate): String =
        if (start.month == end.month && start.year == end.year) {
            "${start.day}–${end.day.twoDigits()}.${end.month.number.twoDigits()}"
        } else {
            "${start.day.twoDigits()}.${start.month.number.twoDigits()}–${end.day.twoDigits()}.${end.month.number.twoDigits()}"
        }

    private fun Int.twoDigits(): String = toString().padStart(2, '0')
}
