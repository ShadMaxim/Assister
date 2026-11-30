package app.assister.domain.api.model.week

import app.assister.domain.api.model.CardId
import kotlinx.datetime.LocalDate

data class ArchivedWeek(
    val start: LocalDate,
    val end: LocalDate,
    val archived: Int,
    val carried: Int,
    val raised: Int,
)

/** Результат возврата архивной карточки в работу (W11). */
enum class ReturnArchivedCardResult { Returned, AlreadyReturned, ProjectArchived, Unavailable }

data class ArchivedWeekCard(
    val id: CardId,
    val title: String,
    val description: String,
    val deadline: LocalDate?,
    val carryCount: Int,
    val doneAt: kotlin.time.Instant?,
)
