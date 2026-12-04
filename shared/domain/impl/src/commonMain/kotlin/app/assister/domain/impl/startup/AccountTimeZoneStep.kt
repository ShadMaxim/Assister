package app.assister.domain.impl.startup

import app.assister.core.startup.StartupOrder
import app.assister.core.startup.StartupStep
import app.assister.domain.api.usecase.LoadAccountTimeZoneUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import kotlinx.datetime.TimeZone

/**
 * Загружает пояс аккаунта до расчёта недель. Если пояса ещё нет, сохраняет пояс устройства;
 * пояс, выбранный при первом запуске, сохраняется раньше и не перезаписывается.
 */
@ContributesIntoSet(AppScope::class)
class AccountTimeZoneStep(private val loadAccountTimeZone: LoadAccountTimeZoneUseCase) : StartupStep {
    override val name = "Пояс аккаунта"
    override val order = StartupOrder.ACCOUNT_TIME_ZONE

    override suspend fun run(): String {
        val settings = loadAccountTimeZone(TimeZone.currentSystemDefault())
        return settings.current.id + (settings.pending?.let { " → ${it.id} с ${settings.pendingFrom}" } ?: "")
    }
}
