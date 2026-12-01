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

/** Карточки текущей недели по всем активным проектам: группы в порядке боковой панели, строки — в порядке доски. */
fun interface ObserveMyWeekUseCase {
    operator fun invoke(): Flow<List<app.assister.domain.api.model.MyWeekGroup>>
}
