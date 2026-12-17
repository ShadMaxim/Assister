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
    suspend fun replaceForProfile(owner: String, reminders: List<DeadlineReminder>) = replace(reminders)
}

/** Временный локальный граф при восстановлении сессии не владеет расписанием. */
object ReminderOwner {
    private val current = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val profile: kotlinx.coroutines.flow.StateFlow<String?> get() = current
    fun select(key: String) { current.value = key }
    fun pauseCloud() {
        val owner = current.value
        if (owner?.startsWith("cloud_") == true) current.compareAndSet(owner, null)
    }
}

fun DeadlineReminder.canDeliver(now: Long, delivered: String?): Boolean =
    delivered != deadlineKey && now >= remindAtMillis && now < expiresAtMillis + DEADLINE_REMINDER_GRACE_MILLIS
