package app.assister.domain.impl.week

import app.assister.core.time.AccountTimeZoneSettings
import app.assister.domain.api.model.WeekPeriod
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime

/**
 * Недели с учётом пояса аккаунта и запланированной смены (W01). До момента смены недели считаются
 * по старому поясу. Переходная неделя начинается на старой границе (понедельник [transitionWeek]) и закрывается
 * в понедельник 00:00 по новому поясу: при смене на запад она длиннее семи дней, на восток — короче, но не откатывается.
 */
object AccountWeekCalendar {

    fun periodAt(settings: AccountTimeZoneSettings, instant: Instant): WeekPeriod {
        val transition = transitionWeek(settings)
        val pending = settings.pending
        if (transition == null || pending == null || instant < requireNotNull(settings.pendingFrom)) {
            return WeekCalendar.periodAt(instant, settings.current)
        }
        val period = WeekCalendar.periodAt(instant, pending)
        return if (period.start < transition) WeekCalendar.periodOf(transition, pending) else period
    }

    fun periodOf(settings: AccountTimeZoneSettings, weekStart: LocalDate): WeekPeriod {
        val transition = transitionWeek(settings)
        val pending = settings.pending
        val zone = if (transition != null && pending != null && weekStart >= transition) pending else settings.current
        return WeekCalendar.periodOf(weekStart, zone)
    }

    /** Понедельник, с которого действует новый пояс: дата момента смены по старому поясу. */
    fun transitionWeek(settings: AccountTimeZoneSettings): LocalDate? =
        settings.pendingFrom?.takeIf { settings.pending != null }?.toLocalDateTime(settings.current)?.date
}
