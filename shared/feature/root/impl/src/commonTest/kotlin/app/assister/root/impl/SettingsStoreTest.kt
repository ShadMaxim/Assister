package app.assister.root.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.speech.*
import app.assister.root.impl.voice.VoiceInputUseCase
import kotlinx.coroutines.CoroutineScope
import app.assister.core.time.AccountTimeZoneSettings
import app.assister.domain.api.model.CurrentWeekState
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.usecase.*
import app.assister.domain.api.export.ExportProfileResult
import app.assister.domain.api.export.ExportFilePicker
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlin.test.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsStoreTest {
    @Test fun settingsObserveChangesAndReportSaveFailures() {
        val previous = isAssertOnMainThreadEnabled; isAssertOnMainThreadEnabled = false
        val dispatcher = UnconfinedTestDispatcher()
        val dispatchers = object : AppDispatchers {
            override val main: CoroutineDispatcher = dispatcher
            override val mainImmediate: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }
        val zone = MutableStateFlow(AccountTimeZoneSettings(TimeZone.of("Europe/Minsk")))
        val filter = MutableStateFlow(false)
        val speechContext = MutableStateFlow(true)
        val boundary = Instant.parse("2026-12-06T21:00:00Z")
        val week = CurrentWeekState(WeekPeriod(49, LocalDate(2026, 11, 30), LocalDate(2026, 12, 6), boundary), 1.days)
        val store = SettingsStoreFactory(DefaultStoreFactory(), dispatchers,
            ObserveAccountTimeZoneUseCase { zone }, ObserveCurrentWeekUseCase { flowOf(week) },
            object : ObserveHideCompletedUseCase { override fun invoke() = filter },
            ScheduleAccountTimeZoneChangeUseCase { selected -> AccountTimeZoneSettings(zone.value.current, selected, boundary).also { zone.value = it } },
            object : SetHideCompletedUseCase { override suspend fun invoke(value: Boolean) { if (!value) error("failed"); filter.value = value } },
            { speechContext }, { value -> if (value) error("failed") else speechContext.value = value }, VoiceInputUseCase(object : SpeechRecognizer {
                override suspend fun capabilities(locale: String) = SpeechCapabilities(true, true, true, SpeechModelStatus.SystemManaged, SpeechPermission.Undetermined, SpeechPermission.Undetermined)
                override suspend fun requestPermissions(): SpeechPermissions = error("settings must not request permissions")
                override fun start(scope: CoroutineScope, locale: String, mode: SpeechMode): SpeechSession = error("settings must not start recording")
            }),
            object : ExportFilePicker { override suspend fun pick(suggestedName: String) = "/tmp/settings-export.json" },
            object : ExportProfileUseCase { override suspend fun invoke(destinationPath: String) = ExportProfileResult.Success(destinationPath) },
            kotlin.time.Clock.System,
        ).create()
        try {
            assertEquals(true, store.state.speechContext)
            assertEquals(true, store.state.speechCapabilities?.onDeviceSupported)
            store.accept(SettingsStore.Intent.SpeechContext(false)); assertEquals(false, store.state.speechContext)
            store.accept(SettingsStore.Intent.SpeechContext(true)); assertEquals(false, store.state.speechContext)
            assertNotNull(store.state.speechPreferenceError); assertFalse(store.state.busy)
            assertEquals(false, store.state.filter)
            store.accept(SettingsStore.Intent.Filter(true)); assertEquals(true, store.state.filter)
            store.accept(SettingsStore.Intent.Zone("Europe/Berlin")); assertEquals("Europe/Berlin", store.state.zone?.pending?.id)
            store.accept(SettingsStore.Intent.Filter(false)); assertEquals(true, store.state.filter); assertNotNull(store.state.error); assertFalse(store.state.busy)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = previous }
    }
}
