package app.assister.core.system.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.platform.HostOs
import app.assister.core.system.DEADLINE_REMINDER_GRACE_MILLIS
import app.assister.core.system.DeadlineReminder
import app.assister.core.system.DeadlineReminders
import java.util.prefs.Preferences
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Desktop-напоминания работают, пока приложение запущено, включая фоновый режим. */
class DesktopDeadlineReminders(
    private val os: HostOs,
    private val clock: Clock,
    dispatchers: AppDispatchers,
) : DeadlineReminders {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val preferences = Preferences.userRoot().node("app/assister/deadline-reminders")
    private val jobs = mutableMapOf<String, Pair<DeadlineReminder, Job>>()

    override suspend fun replace(reminders: List<DeadlineReminder>) {
        val next = reminders.associateBy { it.cardId }
        jobs.keys.toList().forEach { id ->
            if (next[id] != jobs[id]?.first) jobs.remove(id)?.second?.cancel()
        }
        reminders.forEach { reminder ->
            if (reminder.cardId in jobs || preferences.get(reminder.cardId, null) == reminder.deadlineKey) return@forEach
            val job = scope.launch {
                val delayMillis = (reminder.remindAtMillis - clock.now().toEpochMilliseconds()).coerceAtLeast(0)
                delay(delayMillis)
                val now = clock.now().toEpochMilliseconds()
                if (now < reminder.expiresAtMillis + DEADLINE_REMINDER_GRACE_MILLIS && notify(reminder.title, now >= reminder.expiresAtMillis)) {
                    preferences.put(reminder.cardId, reminder.deadlineKey)
                    preferences.flush()
                }
            }
            jobs[reminder.cardId] = reminder to job
        }
    }

    private fun notify(title: String, overdue: Boolean): Boolean = when (os) {
        HostOs.MacOs -> runCatching {
            ProcessBuilder(
                "osascript",
                "-e",
                "on run argv\n display notification (item 1 of argv) with title (item 2 of argv)\nend run",
                title,
                if (overdue) "Срок задачи истёк" else "Приближается срок задачи",
            )
                .start().waitFor() == 0
        }.getOrDefault(false)
        else -> false
    }
}
