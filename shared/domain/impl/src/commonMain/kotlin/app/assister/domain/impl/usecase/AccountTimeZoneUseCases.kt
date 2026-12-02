package app.assister.domain.impl.usecase

import app.assister.core.time.AccountTimeZoneSettings
import app.assister.core.time.StoredAccountTimeZoneProvider
import app.assister.domain.api.repository.BoardRepository
import app.assister.domain.api.usecase.LoadAccountTimeZoneUseCase
import app.assister.domain.api.usecase.ObserveAccountTimeZoneUseCase
import app.assister.domain.api.usecase.ScheduleAccountTimeZoneChangeUseCase
import app.assister.domain.impl.week.AccountWeekCalendar
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.time.Clock
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.datetime.TimeZone

@ContributesBinding(AppScope::class)
class DefaultLoadAccountTimeZoneUseCase(
    private val repository: BoardRepository,
    private val provider: StoredAccountTimeZoneProvider,
) : LoadAccountTimeZoneUseCase {
    override suspend fun invoke(initialZone: TimeZone): AccountTimeZoneSettings =
        repository.initAccountTimeZone(AccountTimeZoneSettings(initialZone)).also(provider::update)
}

@ContributesBinding(AppScope::class)
class DefaultObserveAccountTimeZoneUseCase(
    private val repository: BoardRepository,
    private val provider: StoredAccountTimeZoneProvider,
) : ObserveAccountTimeZoneUseCase {
    override fun invoke() = repository.observeAccountTimeZone().filterNotNull().onEach(provider::update)
}

@ContributesBinding(AppScope::class)
class DefaultScheduleAccountTimeZoneChangeUseCase(
    private val repository: BoardRepository,
    private val provider: StoredAccountTimeZoneProvider,
    private val clock: Clock,
) : ScheduleAccountTimeZoneChangeUseCase {
    override suspend fun invoke(zone: TimeZone): AccountTimeZoneSettings {
        val now = clock.now()
        val stored = repository.accountTimeZone() ?: AccountTimeZoneSettings(TimeZone.currentSystemDefault())
        // Наступившая смена становится действующим поясом; граница считается по уже сохранённым правилам.
        val boundary = AccountWeekCalendar.periodAt(stored, now).closesAt
        val effective = stored.zoneAt(now)
        val settings = if (zone == effective) AccountTimeZoneSettings(effective)
        else AccountTimeZoneSettings(effective, zone, boundary)
        repository.saveAccountTimeZone(settings)
        provider.update(settings)
        return settings
    }
}
