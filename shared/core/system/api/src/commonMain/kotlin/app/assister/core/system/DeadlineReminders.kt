package app.assister.core.system

/** После окончания срока ещё можно доставить задержанное системой напоминание. */
const val DEADLINE_REMINDER_GRACE_MILLIS = 24 * 60 * 60 * 1_000L

/** Платформенное расписание локальных напоминаний. Идентификатор срока меняется при его редактировании. */
data class DeadlineReminder(
    val cardId: String,
    val title: String,
    val deadlineKey: String,
    val remindAtMillis: Long,
    val expiresAtMillis: Long,
)

fun interface DeadlineReminders {
    /** Заменяет расписание целиком, сохраняя отметки уже доставленных напоминаний. */
    suspend fun replace(reminders: List<DeadlineReminder>)
}
