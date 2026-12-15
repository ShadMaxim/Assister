package app.assister.settings.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.auth.DiscardResult
import app.assister.core.auth.SignOutScope
import app.assister.domain.api.model.SyncOutcome
import app.assister.domain.api.model.UnsentChange
import kotlinx.coroutines.CompletableDeferred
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
    @Test fun settingsObserveChangesAndReportSaveFailures() = exerciseSettings(emptySet())
    @Test fun logoutCancellationFailureQueueChangeAndAcknowledgement() = exerciseSettings(SignOutScope.entries.toSet())
    @Test fun globalExitKeepsScopeThroughQueueChangesAndSync() =
        exerciseSettings(SignOutScope.entries.toSet(), SignOutScope.Global)
    @Test fun mobileGlobalExitBlocksWithPendingChanges() =
        exerciseSettings(setOf(SignOutScope.Local), SignOutScope.Global)
    @Test fun mobileLocalExitAllowsExplicitDiscard() = exerciseSettings(setOf(SignOutScope.Local))

    private fun exerciseSettings(allowed: Set<SignOutScope>, expected: SignOutScope = SignOutScope.Local) {
        val exit = if (expected == SignOutScope.Global) SettingsStore.Intent.SignOutEverywhere else SettingsStore.Intent.SignOut
        val first = UnsentChange("a", "Карточка", "Статус", 1, null)
        val rows = MutableStateFlow(listOf(first))
        var sync = CompletableDeferred<SyncOutcome>()
        var deletes = 0
        var exits = 0
        var forced = 0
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
        val syncStatus = MutableStateFlow(app.assister.domain.api.model.SyncStatus(false, "test@example.invalid", true, 0))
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
            changes = ObserveUnsentChangesUseCase { rows },
            synchronize = SynchronizeUseCase { check(expected in allowed); sync.await() },
            observeSync = ObserveSyncStatusUseCase { syncStatus },
            account = object : app.assister.core.auth.AccountController {
                override val status = MutableStateFlow<app.assister.core.auth.AccountStatus>(
                    app.assister.core.auth.AccountStatus.SignedIn("test", "test@example.invalid")
                )
                override fun signIn(email: String, password: String) = Unit
                override suspend fun deletionIds() = setOf("a")
                override fun deleteAccount(password: String, ids: Set<String>) {
                    assertEquals(setOf("a"), ids)
                    deletes++
                }
                override val discardScopes = allowed
                override suspend fun discardAndSignOut(ids: Set<String>, scope: SignOutScope): DiscardResult {
                    assertEquals(expected, scope)
                    forced++
                    assertEquals(setOf("a"), ids)
                    return DiscardResult.QueueChanged
                }
                override fun signOut(scope: SignOutScope) {
                    assertEquals(expected, scope)
                    exits++
                    status.value = app.assister.core.auth.AccountStatus.SignedIn(
                        "test", "test@example.invalid", app.assister.core.auth.AccountError.UnsentChanges
                    )
                }
            },
        ).create()
        try {
            val deletion = SettingsStore.Intent.Delete("secret")
            assertFalse("secret" in deletion.toString())
            store.accept(SettingsStore.Intent.StartDeletion)
            assertEquals(setOf("a"), store.state.deletion?.ids)
            store.accept(deletion)
            store.accept(SettingsStore.Intent.CancelDeletion)
            assertNull(store.state.deletion)
            assertEquals(0, deletes)
            store.accept(SettingsStore.Intent.StartDeletion)
            store.accept(SettingsStore.Intent.ConfirmDeletion)
            store.accept(deletion)
            assertEquals(1, deletes)
            store.accept(SettingsStore.Intent.CancelDeletion)
            store.accept(exit)
            if (expected in allowed) {
                assertEquals("a", assertNotNull(store.state.logout).changes.single().id)
                store.accept(SettingsStore.Intent.WaitForSync)
                assertTrue(assertNotNull(store.state.logout).waiting)
                store.accept(SettingsStore.Intent.CancelLogout)
                sync.complete(SyncOutcome.Success)
                assertNull(store.state.logout)
                assertEquals(listOf(first), rows.value)
                assertEquals(0, exits)
                store.accept(exit)
                sync = CompletableDeferred(SyncOutcome.Offline)
                store.accept(SettingsStore.Intent.WaitForSync)
                assertTrue(assertNotNull(store.state.logout?.error).contains("Нет связи"))
                rows.value = listOf(first.copy(id = "b"))
                store.accept(SettingsStore.Intent.Discard(setOf("a")))
                assertEquals("b", assertNotNull(store.state.logout).changes.single().id)
                store.accept(SettingsStore.Intent.Discard(setOf("a")))
                assertEquals(1, forced)
                sync = CompletableDeferred(SyncOutcome.Rejected)
                store.accept(SettingsStore.Intent.WaitForSync)
                assertNotNull(store.state.logout?.error)
                assertEquals(0, exits)
                sync = CompletableDeferred()
                store.accept(SettingsStore.Intent.WaitForSync)
                rows.value = emptyList()
                assertEquals(0, exits)
                sync.complete(SyncOutcome.Success)
                assertEquals(1, exits)
                assertNull(store.state.logout)
                return
            }
            assertNull(store.state.logout)
            assertEquals(1, exits)
            assertEquals(0, forced)
            assertEquals(0L, store.state.sync?.revision)
            syncStatus.value = syncStatus.value.copy(revision = 42)
            assertEquals(42L, store.state.activeSync?.revision)
            assertNull(store.state.copy(accountEmail = null).activeSync)
            assertNull(store.state.copy(accountEmail = "other@example.invalid").activeSync)
            syncStatus.value = syncStatus.value.copy(local = true)
            assertNull(store.state.activeSync)
            assertEquals("test@example.invalid", store.state.accountEmail)
            assertEquals("Есть неотправленные правки. Синхронизируйте данные и повторите выход.", store.state.accountError)
            assertFalse(store.state.accountBusy)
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
