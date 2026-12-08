package app.assister.domain.api.model

import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/** Как создана карточка. */
enum class CardSource { Manual, Voice }

/** Карточка «Входящих»: без проекта и колонки, с обычным ID, статусом, временем и источником. */
data class InboxCard(
    val id: CardId,
    val title: String,
    val isDone: Boolean,
    val createdAt: Instant,
    val doneAt: Instant? = null,
    val source: CardSource = CardSource.Manual,
    /** Неделя архива входящих; `null` — карточка во «Входящих». */
    val archivedWeekStart: LocalDate? = null,
    val deadline: LocalDate? = null,
    val deadlineTime: kotlinx.datetime.LocalTime? = null,
)

data class InboxColumn(val id: ColumnId, val title: String, val kind: ColumnKind)

/** Неизменённый черновик сохраняет актуальный дедлайн. Set(null) снимает дату явно. */
sealed interface InboxDeadlineChange {
    data object Keep : InboxDeadlineChange
    data class Set(val date: LocalDate?, val time: kotlinx.datetime.LocalTime? = null) : InboxDeadlineChange
}
