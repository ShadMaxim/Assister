package app.assister.settings.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.speech.*
import kotlinx.coroutines.CoroutineScope
import app.assister.core.time.AccountTimeZoneSettings
import app.assister.domain.api.model.CurrentWeekState
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.usecase.*
import app.assister.domain.api.export.ExportProfileResult
import app.assister.core.files.FilePicker
import app.assister.core.system.*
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
        val launch = object : LaunchAtLogin {
            override val state = MutableStateFlow(LaunchAtLoginState(enabled = false, status = LoginItemStatus.Checking))
            override suspend fun refresh() { state.value = state.value.copy(status = LoginItemStatus.Disabled) }
            override suspend fun setEnabled(enabled: Boolean) { state.value = LaunchAtLoginState(enabled, if (enabled) LoginItemStatus.RequiresApproval else LoginItemStatus.Disabled) }
        }
        val background = object : BackgroundMode {
            override val state = MutableStateFlow(BackgroundModeState(enabled = true))
            override fun setEnabled(enabled: Boolean) { state.value = state.value.copy(enabled = enabled) }
            override fun reportIconUnavailable() { state.value = state.value.copy(iconAvailable = false) }
        }
        val hotKey = object : GlobalHotKey {
            override val enabled get() = state.value != GlobalHotKeyState.Disabled
            override val state = MutableStateFlow<GlobalHotKeyState>(GlobalHotKeyState.Registered)
            override val events = kotlinx.coroutines.flow.emptyFlow<GlobalHotKeyEvent>()
            override fun start() = Unit
            override fun stop() = Unit
            override fun setEnabled(enabled: Boolean) { state.value = if (enabled) GlobalHotKeyState.Registered else GlobalHotKeyState.Disabled }
            override fun restoreFocus(sourceProcessId: Int?) = Unit
        }
        val week = CurrentWeekState(WeekPeriod(49, LocalDate(2026, 11, 30), LocalDate(2026, 12, 6), boundary), 1.days)
        val store = SettingsStoreFactory(DefaultStoreFactory(), dispatchers,
            ObserveAccountTimeZoneUseCase { zone }, ObserveCurrentWeekUseCase { flowOf(week) },
            object : ObserveHideCompletedUseCase { override fun invoke() = filter },
            ScheduleAccountTimeZoneChangeUseCase { selected -> AccountTimeZoneSettings(zone.value.current, selected, boundary).also { zone.value = it } },
            object : SetHideCompletedUseCase { override suspend fun invoke(value: Boolean) { if (!value) error("failed"); filter.value = value } },
            { flowOf(null) }, { _ -> },
            { speechContext }, { value -> if (value) error("failed") else speechContext.value = value }, SpeechAvailabilityUseCase(object : SpeechRecognizer {
                override suspend fun capabilities(locale: String) = SpeechCapabilities(true, true, true, SpeechModelStatus.SystemManaged, SpeechPermission.Undetermined, SpeechPermission.Undetermined)
                override suspend fun requestPermissions(): SpeechPermissions = error("settings must not request permissions")
                override fun start(scope: CoroutineScope, locale: String, mode: SpeechMode): SpeechSession = error("settings must not start recording")
            }),
            SystemIntegrationUseCase(launch, background, hotKey),
            object : FilePicker { override suspend fun pickSaveLocation(suggestedName: String) = "/tmp/settings-export.json" },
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
            // Состояние системы приходит из core/system; при открытии экрана автозапуск перечитывается.
            assertEquals(SystemIntegrationState(LaunchAtLoginState(false, LoginItemStatus.Disabled), BackgroundModeState(enabled = true), GlobalHotKeyState.Registered), store.state.system)
            store.accept(SettingsStore.Intent.HotKeyEnabled(false)); assertEquals(GlobalHotKeyState.Disabled, store.state.system?.hotKey)
            store.accept(SettingsStore.Intent.HotKeyEnabled(true)); assertEquals(GlobalHotKeyState.Registered, store.state.system?.hotKey)
            store.accept(SettingsStore.Intent.BackgroundMode(false)); assertEquals(false, store.state.system?.backgroundMode?.enabled)
            store.accept(SettingsStore.Intent.LaunchAtLogin(true)); assertEquals(LaunchAtLoginState(true, LoginItemStatus.RequiresApproval), store.state.system?.launchAtLogin)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = previous }
    }
}
