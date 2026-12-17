package app.assister.core.system.impl

import app.assister.core.system.DeadlineReminder

internal const val HIDDEN_REMINDER_TEXT = "Откройте Ritm, чтобы посмотреть задачу"

internal fun DeadlineReminder.notificationText(owner: String, authorizedProfile: String?): String =
    if (owner == "local" || owner == authorizedProfile) title
    else HIDDEN_REMINDER_TEXT
