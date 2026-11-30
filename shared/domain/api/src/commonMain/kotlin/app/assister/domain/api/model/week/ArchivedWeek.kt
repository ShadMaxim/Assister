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

data class ArchivedWeekCard(
    val id: CardId,
    val title: String,
    val description: String,
    val deadline: LocalDate?,
    val carryCount: Int,
    val doneAt: kotlin.time.Instant?,
)
