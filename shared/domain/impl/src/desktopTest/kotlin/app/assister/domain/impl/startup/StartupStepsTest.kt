package app.assister.domain.impl.startup

import app.assister.core.startup.StartupOrder
import app.assister.core.time.AccountTimeZoneSettings
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.api.usecase.CatchUpWeeksUseCase
import app.assister.domain.api.usecase.LoadAccountTimeZoneUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone

class StartupStepsTest {
    @Test fun timeZoneStepRunsBeforeWeeksAndOffersDeviceZoneOnlyAsInitial() = runTest {
        val offered = mutableListOf<TimeZone>()
        val saved = AccountTimeZoneSettings(TimeZone.of("Europe/Minsk"))
        val step = AccountTimeZoneStep(object : LoadAccountTimeZoneUseCase {
            override suspend fun invoke(initialZone: TimeZone): AccountTimeZoneSettings {
                offered += initialZone
                return saved
            }
        })
        assertEquals(StartupOrder.ACCOUNT_TIME_ZONE, step.order)
        assertFalse(step.runsInBackground)
        // Сохранённый при онбординге пояс возвращается как есть, пояс устройства — только начальное значение.
        assertEquals("Europe/Minsk", step.run())
        assertEquals(listOf(TimeZone.currentSystemDefault()), offered)
    }

    @Test fun catchUpStepClosesWeeksBeforeTheBoardIsShown() = runTest {
        var calls = 0
        val step = CatchUpWeeksStep(object : CatchUpWeeksUseCase {
            override suspend fun invoke(): List<CloseWeekResult.Closed> {
                calls++
                return emptyList()
            }
        })
        assertEquals(StartupOrder.CATCH_UP_WEEKS, step.order)
        assertFalse(step.runsInBackground)
        assertEquals("закрыто 0", step.run())
        assertEquals(1, calls)
    }
}
