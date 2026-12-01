package app.assister.domain.api.usecase

import app.assister.domain.api.model.Board
import app.assister.domain.api.model.InboxColumn
import app.assister.domain.api.model.InboxDeadlineChange
import app.assister.domain.api.model.UndoAction
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.model.CardChange
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardLinkId
import app.assister.domain.api.model.LabelId
import app.assister.domain.api.model.ChecklistItemId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.ProjectColor
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.api.model.week.PendingWeekSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

/** Закрывает неделю, начинающуюся в понедельник [weekStart], если её граница уже наступила. */
interface CloseWeekUseCase {
    suspend operator fun invoke(weekStart: LocalDate): CloseWeekResult
}
