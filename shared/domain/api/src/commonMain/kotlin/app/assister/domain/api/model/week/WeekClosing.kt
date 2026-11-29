package app.assister.domain.api.model.week

import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.ProjectId
import kotlinx.datetime.LocalDate

/**
 * Состояние аккаунта перед границей недели для чистого расчёта закрытия.
 * Колонки перечислены в порядке доски, карточки — в порядке колонки.
 */
data class WeekClosingInput(
    /** Понедельник закрываемой недели. */
    val weekStart: LocalDate,
    val projects: List<ClosingProject>,
    val inbox: List<ClosingCard> = emptyList(),
)

data class ClosingProject(
    val id: ProjectId,
    val columns: List<ClosingColumn>,
    val isArchived: Boolean = false,
)

data class ClosingColumn(
    val id: ColumnId,
    val kind: ColumnKind,
    val cards: List<ClosingCard>,
)

/** Поля карточки, от которых зависит закрытие; остальные поля расчёт не меняет. */
data class ClosingCard(
    val id: CardId,
    val isDone: Boolean,
    val carryCount: Int = 0,
    val deadline: LocalDate? = null,
    val isDeleted: Boolean = false,
)

/**
 * Состояние после границы. Колонки и «Входящие» содержат карточки в новом порядке;
 * удалённые карточки остаются на месте без изменений.
 */
data class WeekClosingResult(
    val weekStart: LocalDate,
    val projects: List<ClosedProject>,
    val inbox: List<ClosingCard>,
    /** Выполненные карточки «Входящих», ушедшие в архив входящих закрытой недели. */
    val inboxArchive: List<ClosingCard>,
    val summary: WeekClosingSummary,
)

data class ClosedProject(
    val id: ProjectId,
    val columns: List<ClosingColumn>,
    /** Архив проекта за закрытую неделю: по колонкам слева направо, внутри — порядок колонки. */
    val archive: List<ClosingCard>,
)

/** Итоги для `closed_weeks` и сводки закрытия. */
data class WeekClosingSummary(
    /** Всего ушло в архив, включая «Входящие». */
    val archived: Int,
    /** Открытые карточки «Текущей недели», перенесённые со счётчиком +1. */
    val carried: Int,
    /** Открытые карточки «Следующей недели», поднятые в текущую. */
    val raised: Int,
    val inboxArchived: Int,
    val byProject: List<ProjectClosingSummary>,
    /** Перенесённые карточки с наибольшим счётчиком переносов, в порядке доски. */
    val mostCarried: List<CardId>,
)

data class ProjectClosingSummary(
    val projectId: ProjectId,
    val archived: Int,
    val carried: Int,
    val raised: Int,
)
