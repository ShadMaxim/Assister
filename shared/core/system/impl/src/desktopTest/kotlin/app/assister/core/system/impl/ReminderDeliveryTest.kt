package app.assister.core.system.impl

import app.assister.core.system.DEADLINE_REMINDER_GRACE_MILLIS
import app.assister.core.system.DeadlineReminder
import app.assister.core.system.canDeliver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ReminderDeliveryTest {
    private val item = DeadlineReminder("card", "Задача 🔔", "date/time", 100, 200)

    @Test
    fun cloudTitleRequiresMatchingAuthorizationAtDelivery() {
        val hidden = "Откройте Ritm, чтобы посмотреть задачу"
        assertEquals(hidden, item.notificationText("cloud_a", null))
        assertEquals(hidden, item.notificationText("cloud_a", "cloud_b"))
        assertEquals(item.title, item.notificationText("cloud_a", "cloud_a"))
        assertEquals(item.title, item.notificationText("local", null))
    }

    @Test
    fun macAuthorizationChangesOnlyTheBodyOfFutureCloudRequests() {
        fun rows(profile: String?) = notificationRows("cloud_a", listOf(item), 50, profile)
        val hidden = rows(null)
        assertEquals(HIDDEN_REMINDER_TEXT, hidden.last())
        assertEquals(hidden.toList(), rows("cloud_b").toList())
        val visible = rows("cloud_a")
        assertEquals(item.title, visible.last())
        assertEquals(hidden.dropLast(1), visible.dropLast(1))
    }

    @Test
    fun systemQueueHidesFutureCloudTitlesEvenWhileSignedIn() {
        val cloud = notificationRows("cloud_a", listOf(item), 50, "cloud_a")
        val local = notificationRows("local", listOf(item), 50)
        val safe = systemNotificationRows(cloud + local, 50)
        assertEquals(HIDDEN_REMINDER_TEXT, safe[3])
        assertEquals(item.title, safe[7])
        assertEquals(item.title, cloud[3])
        assertEquals(item.title, systemNotificationRows(cloud, 100)[3])
    }

    @Test
    fun rejectsEarlyDuplicateAndExpiredSignals() {
        assertFalse(item.canDeliver(99, null))
        assertTrue(item.canDeliver(100, null))
        assertFalse(item.canDeliver(101, item.deadlineKey))
        assertTrue(item.canDeliver(200, "previous"))
        assertFalse(item.canDeliver(200 + DEADLINE_REMINDER_GRACE_MILLIS, null))
    }

    @Test
    fun scheduleSeparatesProfilesAndUpdatesTitlesInPlace() {
        fun rows(owner: String, reminder: DeadlineReminder) = notificationRows(owner, listOf(reminder), 50)
        val local = rows("local", item)
        assertEquals(item.title, local.last())
        assertEquals(local.first(), rows("local", item.copy(title = "new")).first())
        assertNotEquals(local.first(), rows("cloud", item).first())
        assertNotEquals(local.first(), rows("local", item.copy(deadlineKey = "later")).first())
        assertTrue(notificationRows("local", listOf(item), 200 + DEADLINE_REMINDER_GRACE_MILLIS).isEmpty())
    }
}
