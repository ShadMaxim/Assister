package app.assister.core.system.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.platform.HostOs
import app.assister.core.system.DEADLINE_REMINDER_GRACE_MILLIS
import app.assister.core.system.DeadlineReminder
import app.assister.core.system.DeadlineReminders
import java.util.prefs.Preferences
import app.assister.core.system.impl.macos.loginItemHelperPath
import app.assister.core.system.impl.macos.MacLoginItemNativeBridge
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive

/** В пакете Ritm.app расписанием владеет macOS, при запуске из IDE — процесс. */
class DesktopDeadlineReminders(
    private val os: HostOs,
    private val clock: Clock,
    private val dispatchers: AppDispatchers,
) : DeadlineReminders {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val preferences = Preferences.userRoot().node("app/assister/deadline-reminders")
    private val jobs = mutableMapOf<String, Pair<DeadlineReminder, Job>>()

    override suspend fun replace(reminders: List<DeadlineReminder>) = replaceForProfile("local", reminders)

    override suspend fun replaceForProfile(owner: String, reminders: List<DeadlineReminder>) {
        if (os != HostOs.MacOs) return
        val library = loginItemHelperPath(ProcessHandle.current().info().command().orElse(null))
        if (library != null && library.toFile().isFile) {
            withContext(dispatchers.io) {
                synchronized(MacSchedule) {
                    MacLoginItemNativeBridge.load(library)
                    val rows = notificationRows(
                        owner = owner,
                        reminders = reminders,
                        now = clock.now().toEpochMilliseconds(),
                        authorizedProfile = MacSchedule.authorizedProfile,
                    )
                    check(MacSchedule.sync(rows))
                }
            }
            return
        }
        // IDE and Gradle run outside the signed application bundle.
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
                if (now < reminder.expiresAtMillis + DEADLINE_REMINDER_GRACE_MILLIS && notify(reminder.notificationText(owner, MacSchedule.authorizedProfile), now >= reminder.expiresAtMillis)) {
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

internal object MacSchedule {
    @Volatile var authorizedProfile: String? = null
    private val timers = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private val pending = mutableListOf<Job>()
    private external fun schedule(rows: Array<String>): Boolean
    private external fun present(identifier: String, title: String, body: String, at: Long)

    fun cancelTitles() {
        pending.forEach { it.cancel() }
        pending.clear()
    }

    // Only the running process retains the name. macOS owns a neutral fallback.
    @Synchronized
    fun sync(rows: Array<String>): Boolean {
        cancelTitles()
        val now = System.currentTimeMillis()
        val success = schedule(systemNotificationRows(rows, now))
        for (index in rows.indices step 4) {
            val identifier = rows[index]
            val owner = authorizedProfile ?: break
            if (!identifier.startsWith("deadline.$owner.")) continue
            val at = rows[index + 1].toLong()
            if (at <= now) continue
            pending += timers.launch {
                delay((at - System.currentTimeMillis()).coerceAtLeast(0))
                synchronized(MacSchedule) {
                    if (isActive && authorizedProfile == owner) {
                        present(
                            identifier = identifier,
                            title = rows[index + 2],
                            body = rows[index + 3],
                            at = at,
                        )
                    }
                }
            }
        }
        return success
    }

    external fun redact(text: String): Boolean
}

/** Смена текста не меняет идентификатор, время и отметку о принятии запроса. */
fun setDesktopReminderAuthorization(profile: String?): Boolean = synchronized(MacSchedule) {
    MacSchedule.cancelTitles()
    MacSchedule.authorizedProfile = profile
    if (profile != null) return@synchronized true
    val library = loginItemHelperPath(ProcessHandle.current().info().command().orElse(null))
    if (library == null || !library.toFile().isFile) return@synchronized true
    MacLoginItemNativeBridge.load(library)
    MacSchedule.redact(HIDDEN_REMINDER_TEXT).also { success ->
        if (!success) java.util.logging.Logger.getLogger("Ritm").warning("Не удалось обновить все облачные напоминания macOS.")
    }
}

internal fun systemNotificationRows(rows: Array<String>, now: Long): Array<String> =
    rows.copyOf().also { safe ->
        for (index in safe.indices step 4) {
            if (safe[index].startsWith("deadline.cloud_") && safe[index + 1].toLong() > now) {
                safe[index + 3] = HIDDEN_REMINDER_TEXT
            }
        }
    }

internal fun notificationRows(
    owner: String,
    reminders: List<DeadlineReminder>,
    now: Long,
    authorizedProfile: String? = null,
): Array<String> =
    reminders.filter { now < it.expiresAtMillis + DEADLINE_REMINDER_GRACE_MILLIS }.flatMap { item ->
        listOf(
            "deadline.$owner.${item.cardId}.${item.deadlineKey}",
            item.remindAtMillis.toString(),
            if (now >= item.expiresAtMillis) "Срок задачи истёк" else "Приближается срок задачи",
            item.notificationText(owner, authorizedProfile),
        )
    }.toTypedArray()
