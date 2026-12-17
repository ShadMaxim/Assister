package app.assister.core.system.impl

import app.assister.core.system.canDeliver
import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import app.assister.core.system.DEADLINE_REMINDER_GRACE_MILLIS
import app.assister.core.system.DeadlineReminder
import app.assister.core.system.DeadlineReminders
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

/** Только подтверждённая сессия текущего процесса, без чтения сохранённых учётных данных. */
interface ReminderAuthorization {
    val authorizedReminderProfile: String?
}

/** Расписание хранится отдельно от базы, чтобы восстановить его после перезагрузки телефона. */
class AndroidDeadlineReminders(private val context: Context) : DeadlineReminders {
    override suspend fun replace(reminders: List<DeadlineReminder>) =
        replaceForProfile(activeProfile(context), reminders)

    override suspend fun replaceForProfile(owner: String, reminders: List<DeadlineReminder>) = synchronized(lock) {
        if (owner != activeProfile(context)) return@synchronized
        val old = read(context)
        val next = reminders.associateBy { it.cardId }
        old.keys.filter { old[it]?.deadlineKey != next[it]?.deadlineKey }.forEach { cancel(context, it) }
        val prefs = preferences(context)
        val scheduled = next.values.filter { prefs.getString(deliveredKey(activeProfile(context), it.cardId), null) != it.deadlineKey }
        write(context, next.values)
        scheduled.forEach { reminder ->
            if (old[reminder.cardId] != reminder) arm(context, reminder)
        }
    }

    companion object {
        private val lock = Any()
        private const val CHANNEL = "deadline_reminders"
        private fun preferences(context: Context) = context.getSharedPreferences("deadline_reminders", Context.MODE_PRIVATE)

        fun hasCloudSchedule(context: Context): Boolean = activeProfile(context) != "local"

        private fun activeProfile(context: Context): String =
            preferences(context).getString("active_profile", "local") ?: "local"

        // Старые локальные отметки остаются на прежних ключах, аккаунты получают отдельные.
        private fun deliveredKey(profile: String, cardId: String): String =
            if (profile == "local") "delivered:$cardId" else "delivered:$profile:$cardId"

        /** После остановки старого профиля снимает его будильники и атомарно выбирает новый. */
        fun activateProfile(context: Context, profile: String) = synchronized(lock) {
            require(profile == "local" || profile.matches(Regex("cloud_[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")))
            val previous = activeProfile(context)
            if (previous != profile) {
                read(context).keys.forEach { cancel(context, it, previous) }
                check(preferences(context).edit().putString("schedule", "[]").putString("active_profile", profile).commit())
            }
            app.assister.core.system.ReminderOwner.select(profile)
        }

        private fun read(context: Context): Map<String, DeadlineReminder> = runCatching {
            val items = JSONArray(preferences(context).getString("schedule", "[]"))
            (0 until items.length()).associate { index ->
                val item = items.getJSONObject(index)
                val reminder = DeadlineReminder(item.getString("id"), item.getString("title"), item.getString("key"), item.getLong("at"), item.getLong("expires"))
                reminder.cardId to reminder
            }
        }.getOrDefault(emptyMap())

        private fun write(context: Context, reminders: Collection<DeadlineReminder>) {
            val json = JSONArray()
            reminders.forEach { item -> json.put(JSONObject().put("id", item.cardId).put("title", item.title).put("key", item.deadlineKey).put("at", item.remindAtMillis).put("expires", item.expiresAtMillis)) }
            preferences(context).edit().putString("schedule", json.toString()).commit()
        }

        private fun intent(context: Context, cardId: String, profile: String = activeProfile(context)): PendingIntent {
            val data = Uri.Builder().scheme("assister").authority("deadline").apply {
                if (profile != "local") appendPath(profile)
                appendPath(cardId)
            }.build()
            val broadcast = Intent(context, DeadlineAlarmReceiver::class.java).setData(data)
            // Параметры Java-метода нельзя передать по имени, поэтому все аргументы — в одной строке.
            return PendingIntent.getBroadcast(context, 0, broadcast, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        private fun cancel(context: Context, cardId: String, profile: String = activeProfile(context)) {
            context.getSystemService(AlarmManager::class.java).cancel(intent(context, cardId, profile))
            context.getSystemService(NotificationManager::class.java).cancel(cardId, 0)
        }

        private fun arm(context: Context, reminder: DeadlineReminder) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            val at = maxOf(System.currentTimeMillis() + 1_000, reminder.remindAtMillis)
            val pending = intent(context, reminder.cardId)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
                try {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
                    return
                } catch (_: SecurityException) { /* Разрешение могли отозвать между проверкой и вызовом. */ }
            }
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }

        /** После перезагрузки или изменения разрешений Android отменяет будильники. */
        fun restore(context: Context) = synchronized(lock) {
            val now = System.currentTimeMillis()
            val active = read(context).values.filter { it.expiresAtMillis + DEADLINE_REMINDER_GRACE_MILLIS > now }
            write(context, active)
            val prefs = preferences(context)
            active.filter { prefs.getString(deliveredKey(activeProfile(context), it.cardId), null) != it.deadlineKey }.forEach { arm(context, it) }
        }

        fun deliver(context: Context, cardId: String, profile: String = "local") = synchronized(lock) {
            if (profile != activeProfile(context)) return@synchronized
            val scheduled = read(context)
            val item = scheduled[cardId] ?: return@synchronized
            val now = System.currentTimeMillis()
            if (now >= item.expiresAtMillis + DEADLINE_REMINDER_GRACE_MILLIS) {
                write(context, scheduled.values.filter { it.cardId != cardId })
                return@synchronized
            }
            val delivered = preferences(context).getString(deliveredKey(profile, cardId), null)
            if (!item.canDeliver(now, delivered)) {
                if (now < item.remindAtMillis && delivered != item.deadlineKey) arm(context, item)
                return@synchronized
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return@synchronized
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled()) return@synchronized
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Сроки задач", NotificationManager.IMPORTANCE_DEFAULT))
            if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return@synchronized
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val content = launch?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }
            val authorization = context.applicationContext as? ReminderAuthorization
            val text = item.notificationText(profile, authorization?.authorizedReminderProfile)
            val notification = Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(if (now >= item.expiresAtMillis) "Срок задачи истёк" else "Приближается срок задачи")
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(content)
                .setAutoCancel(true)
                .build()
            try {
                manager.notify(cardId, 0, notification)
                preferences(context).edit().putString(deliveredKey(profile, cardId), item.deadlineKey).commit()
            } catch (_: SecurityException) { /* Разрешение отозвали во время отправки. */ }
        }
    }
}

private val receiverExecutor = Executors.newSingleThreadExecutor()

class DeadlineAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val parts = intent.data?.pathSegments ?: return
        if (parts.size !in 1..2) return
        val id = parts.last()
        val profile = if (parts.size == 1) "local" else parts.first()
        val pending = goAsync()
        receiverExecutor.execute {
            try { AndroidDeadlineReminders.deliver(context.applicationContext, id, profile) } finally { pending.finish() }
        }
    }
}

class DeadlineRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            intent.action != AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) return
        val pending = goAsync()
        receiverExecutor.execute {
            try { AndroidDeadlineReminders.restore(context.applicationContext) } finally { pending.finish() }
        }
    }
}
