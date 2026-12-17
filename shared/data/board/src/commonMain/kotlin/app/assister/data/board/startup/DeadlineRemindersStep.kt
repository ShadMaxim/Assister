package app.assister.data.board.startup

import app.assister.core.database.dao.BoardDao
import app.assister.core.startup.StartupOrder
import app.assister.core.startup.StartupStep
import app.assister.core.system.DEADLINE_REMINDER_GRACE_MILLIS
import app.assister.core.system.DeadlineReminder
import app.assister.core.system.DeadlineReminders
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.core.time.deadlineReminderTime
import app.assister.domain.api.repository.BoardRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Следит за изменениями задач, пока процесс жив; система доставляет запланированные напоминания. */
@ContributesIntoSet(AppScope::class)
class DeadlineRemindersStep(
    private val profile: app.assister.core.database.DatabaseProfile,
    private val dao: BoardDao,
    private val repository: BoardRepository,
    private val reminders: DeadlineReminders,
    private val zone: AccountTimeZoneProvider,
    private val clock: Clock,
) : StartupStep {
    override val name = "Напоминания о сроках"
    override val order = StartupOrder.DEADLINE_REMINDERS
    override val runsInBackground = true
    override val ongoing = true

    override suspend fun run(): String {
        val owner = when (profile) {
            app.assister.core.database.DatabaseProfile.Local -> "local"
            is app.assister.core.database.DatabaseProfile.Cloud -> "cloud_" + profile.accountId.lowercase()
        }
        val cardsInZone = combine(dao.observeReminderCards(), repository.observeAccountTimeZone()) { cards, settings ->
            cards to (settings ?: zone.settings())
        }
        combine(cardsInZone, app.assister.core.system.ReminderOwner.profile) { snapshot, active ->
            snapshot.takeIf { active == owner }
        }.map { snapshot ->
            val (cards, settings) = snapshot ?: return@map
            val now = clock.now().toEpochMilliseconds()
            val schedule = cards.mapNotNull { card ->
                val date = card.deadline?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
                val time = card.deadlineTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
                val at = deadlineReminderTime(date, time, settings)
                val expires = at.expiresAt.toEpochMilliseconds()
                if (expires + DEADLINE_REMINDER_GRACE_MILLIS <= now) return@mapNotNull null
                DeadlineReminder(
                    cardId = card.id,
                    title = card.title,
                    deadlineKey = "${card.deadline}/${card.deadlineTime.orEmpty()}",
                    remindAtMillis = at.remindAt.toEpochMilliseconds(),
                    expiresAtMillis = expires,
                )
            }
            reminders.replaceForProfile(owner, schedule)
        }.retryWhen { _, _ ->
            delay(30_000)
            true
        }.collect()
        return "остановлено"
    }
}
