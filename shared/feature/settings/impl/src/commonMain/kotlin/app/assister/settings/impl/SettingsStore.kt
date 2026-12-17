package app.assister.settings.impl

import app.assister.core.auth.RecoveryAction
import app.assister.settings.api.messageForUser
import app.assister.domain.api.model.SyncStatus
import app.assister.domain.api.usecase.ObserveSyncStatusUseCase
import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.SyncOutcome
import app.assister.domain.api.usecase.ObserveUnsentChangesUseCase
import app.assister.domain.api.usecase.SynchronizeUseCase
import app.assister.settings.api.DeletionDialog
import app.assister.settings.api.LogoutChange
import app.assister.settings.api.LogoutDialog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import app.assister.core.auth.SignOutScope
import app.assister.core.auth.AccountController
import app.assister.core.auth.AccountStatus
import app.assister.core.auth.AccountError
import app.assister.core.auth.LocalOnlyAccountController
import app.assister.core.speech.SpeechCapabilities
import app.assister.domain.api.usecase.ObserveSpeechContextEnabledUseCase
import app.assister.domain.api.usecase.SetSpeechContextEnabledUseCase
import app.assister.core.time.AccountTimeZoneSettings
import app.assister.domain.api.model.CurrentWeekState
import app.assister.domain.api.usecase.ObserveAccountTimeZoneUseCase
import app.assister.domain.api.usecase.ObserveCurrentWeekUseCase
import app.assister.domain.api.usecase.ObserveHideCompletedUseCase
import app.assister.domain.api.usecase.ScheduleAccountTimeZoneChangeUseCase
import app.assister.domain.api.usecase.SetHideCompletedUseCase
import app.assister.domain.api.usecase.ObserveWeeklyTargetUseCase
import app.assister.domain.api.usecase.SetWeeklyTargetUseCase
import app.assister.core.files.FilePicker
import app.assister.domain.api.export.ExportProfileResult
import app.assister.domain.api.export.profileExportFileName
import app.assister.domain.api.usecase.ExportProfileUseCase
import com.arkivanov.mvikotlin.core.store.*
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

internal interface SettingsStore : Store<SettingsStore.Intent, SettingsStore.State, Nothing> {
    sealed interface Intent { data class Zone(val value: String) : Intent; data class Filter(val value: Boolean) : Intent; data class WeeklyTarget(val value: Int?) : Intent; data class SpeechContext(val value: Boolean) : Intent; data class BackgroundMode(val value: Boolean) : Intent; data class HotKeyEnabled(val value: Boolean) : Intent; data class LaunchAtLogin(val value: Boolean) : Intent; data object Export : Intent; class SignIn(val email: String, val password: String) : Intent { override fun toString() = "SignIn([REDACTED])" }
        data class Google(val cancel: Boolean) : Intent
        class VerifyCode(val email: String, val code: String) : Intent {
            override fun toString() = "VerifyCode([REDACTED])"
        }
        class RequestCode(val email: String) : Intent
        class Recover(val action: RecoveryAction) : Intent
        class Register(val email: String, val password: String) : Intent {
            override fun toString() = "Register([REDACTED])"
        }
        data object SignOut : Intent
        data object StartDeletion : Intent
        data object ConfirmDeletion : Intent
        data object CancelDeletion : Intent
        class Delete(val password: String) : Intent {
            override fun toString() = "Delete([REDACTED])"
        }
        data object SignOutEverywhere : Intent
        data object CancelLogout : Intent
        data object WaitForSync : Intent
        data class Discard(val ids: Set<String>) : Intent
        data object Retry : Intent
    }
    data class State(val sync: SyncStatus? = null, val deletion: DeletionDialog? = null, val accountDeleted: Boolean = false, val logout: LogoutDialog? = null, val zone: AccountTimeZoneSettings? = null, val week: CurrentWeekState? = null, val filter: Boolean? = null, val weeklyTarget: Int? = null, val busy: Boolean = false, val error: String? = null, val speechContext: Boolean? = null, val speechCapabilities: SpeechCapabilities? = null, val speechChecking: Boolean = true, val speechError: String? = null, val speechPreferenceError: String? = null, val google: app.assister.core.auth.GoogleLogin? = null, val emailCode: app.assister.core.auth.EmailCodeState? = null, val recovery: AccountStatus.Recovery? = null, val confirmationEmail: String? = null, val accountEmail: String? = null, val accountBusy: Boolean = false, val accountError: String? = null, val exportBusy: Boolean = false, val exportPath: String? = null, val exportError: String? = null, val system: SystemIntegrationState? = null) {
        val activeSync: SyncStatus?
            get() = sync?.takeIf { !it.local && it.email != null && it.email == accountEmail }
    }
}

@Inject
internal class SettingsStoreFactory(private val factory: StoreFactory, private val dispatchers: AppDispatchers,
    private val zones: ObserveAccountTimeZoneUseCase, private val weeks: ObserveCurrentWeekUseCase,
    private val filters: ObserveHideCompletedUseCase, private val schedule: ScheduleAccountTimeZoneChangeUseCase,
    private val setFilter: SetHideCompletedUseCase,
    private val weeklyTargets: ObserveWeeklyTargetUseCase,
    private val setWeeklyTarget: SetWeeklyTargetUseCase,
    private val observeSpeechContext: ObserveSpeechContextEnabledUseCase,
    private val setSpeechContext: SetSpeechContextEnabledUseCase,
    private val speechAvailability: SpeechAvailabilityUseCase,
    private val system: SystemIntegrationUseCase,
    private val exportPicker: FilePicker,
    private val exportProfile: ExportProfileUseCase,
    private val clock: kotlin.time.Clock,
    private val changes: ObserveUnsentChangesUseCase,
    private val synchronize: SynchronizeUseCase,
    private val observeSync: ObserveSyncStatusUseCase,
    private val account: AccountController = LocalOnlyAccountController) {
    fun create(): SettingsStore = object : SettingsStore, Store<SettingsStore.Intent, SettingsStore.State, Nothing> by factory.create(
        name = "SettingsStore", initialState = SettingsStore.State(), bootstrapper = SimpleBootstrapper(Unit), executorFactory = { Executor() }, reducer = ReducerImpl) {}
    private sealed interface Msg {
        data class Zone(val value: AccountTimeZoneSettings) : Msg
        data class Week(val value: CurrentWeekState) : Msg
        data class Filter(val value: Boolean) : Msg
        data class WeeklyTarget(val value: Int?) : Msg
        data class SpeechContext(val value: Boolean) : Msg
        data object SpeechChecking : Msg
        data class SpeechCapabilitiesResult(val value: SpeechCapabilities?, val error: String?) : Msg
        data class SpeechError(val value: String?) : Msg
        data class Busy(val value: Boolean) : Msg
        data class Error(val value: String?) : Msg
        data class ExportBusy(val value: Boolean) : Msg
        data class ExportResult(val path: String?, val error: String?) : Msg
        data class System(val value: SystemIntegrationState) : Msg
        data class Deletion(val dialog: DeletionDialog?, val failure: String? = null) : Msg
        data class Logout(val dialog: LogoutDialog?, val failure: String? = null) : Msg
        data class Sync(val value: SyncStatus?) : Msg
        data class Google(val value: app.assister.core.auth.GoogleLogin) : Msg
        data class Code(val value: app.assister.core.auth.EmailCodeState) : Msg
        data class Account(val value: AccountStatus) : Msg
    }
    private inner class Executor : CoroutineExecutor<SettingsStore.Intent, Unit, SettingsStore.State, Msg, Nothing>(dispatchers.main + kotlinx.coroutines.SupervisorJob(dispatchers.profileJob)) {
        private var waiting: Job? = null
        private var jobs = emptyList<Job>()
        override fun executeAction(action: Unit) = observe()
        private fun observe() {
            jobs.forEach { it.cancel() }
            dispatch(Msg.Error(null))
            dispatch(Msg.SpeechChecking)
            jobs = listOf(
                scope.launch { try { zones().collect { dispatch(Msg.Zone(it)) } } catch (e: CancellationException) { throw e } catch (_: Exception) { dispatch(Msg.Error("Не удалось загрузить настройки времени")) } },
                scope.launch { try { weeks().collect { dispatch(Msg.Week(it)) } } catch (e: CancellationException) { throw e } catch (_: Exception) { dispatch(Msg.Error("Не удалось загрузить неделю")) } },
                scope.launch { try { filters().collect { dispatch(Msg.Filter(it)) } } catch (e: CancellationException) { throw e } catch (_: Exception) { dispatch(Msg.Error("Не удалось загрузить фильтр")) } },
                scope.launch { try { weeklyTargets().collect { dispatch(Msg.WeeklyTarget(it)) } } catch (e: CancellationException) { throw e } catch (_: Exception) { dispatch(Msg.Error("Не удалось загрузить ориентир недели")) } },
                scope.launch { try { observeSpeechContext().collect { dispatch(Msg.SpeechContext(it)) } } catch (e: CancellationException) { throw e } catch (_: Exception) { dispatch(Msg.SpeechError("Не удалось загрузить настройку подсказок")) } },
                scope.launch { try { dispatch(Msg.SpeechCapabilitiesResult(speechAvailability(), null)) } catch (e: CancellationException) { throw e } catch (_: Exception) { dispatch(Msg.SpeechCapabilitiesResult(null, "Не удалось проверить доступность распознавания")) } },
                scope.launch { system.observe().collect { dispatch(Msg.System(it)) } },
                scope.launch {
                    try {
                        observeSync().collect { dispatch(Msg.Sync(it)) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        dispatch(Msg.Sync(null))
                        dispatch(Msg.Error("Не удалось загрузить состояние синхронизации"))
                    }
                },
                scope.launch { account.google?.collect { dispatch(Msg.Google(it)) } },
                scope.launch { account.emailCode?.collect { dispatch(Msg.Code(it)) } },
                scope.launch { account.status.collect { dispatch(Msg.Account(it)) } },
                // Ошибка обращения к системе приходит как статус автозапуска, а не исключением.
                scope.launch { system.refreshLaunchAtLogin() },
            )
        }
        override fun executeIntent(intent: SettingsStore.Intent) {
            when (intent) {
                SettingsStore.Intent.Retry -> observe()
                is SettingsStore.Intent.Zone -> save { schedule(TimeZone.of(intent.value)) }
                is SettingsStore.Intent.Filter -> save { setFilter(intent.value) }
                is SettingsStore.Intent.WeeklyTarget -> save { setWeeklyTarget(intent.value) }
                is SettingsStore.Intent.SpeechContext -> saveSpeechContext(intent.value)
                is SettingsStore.Intent.BackgroundMode -> system.setBackgroundMode(intent.value)
                is SettingsStore.Intent.HotKeyEnabled -> save { kotlinx.coroutines.withContext(dispatchers.io) { system.setHotKeyEnabled(intent.value) } }
                is SettingsStore.Intent.LaunchAtLogin -> scope.launch { system.setLaunchAtLogin(intent.value) }
                SettingsStore.Intent.Export -> export()
                is SettingsStore.Intent.Google -> account.googleLogin(intent.cancel)
                is SettingsStore.Intent.VerifyCode -> account.verifyEmailCode(intent.email, intent.code)
                is SettingsStore.Intent.RequestCode -> account.requestEmailCode(intent.email)
                is SettingsStore.Intent.Recover -> account.recover(intent.action)
                is SettingsStore.Intent.Register -> account.register(intent.email, intent.password)
                is SettingsStore.Intent.SignIn -> account.signIn(intent.email, intent.password)
                SettingsStore.Intent.StartDeletion -> {
                    if (state().accountBusy || state().accountEmail == null || state().logout != null) return
                    scope.launch {
                        try {
                            val ids = account.deletionIds()
                            if (!state().accountBusy && state().accountEmail != null) dispatch(Msg.Deletion(DeletionDialog(ids)))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            dispatch(Msg.Deletion(null, "Не удалось проверить неотправленные правки."))
                        }
                    }
                }
                SettingsStore.Intent.CancelDeletion -> if (!state().accountBusy) dispatch(Msg.Deletion(null))
                SettingsStore.Intent.ConfirmDeletion -> state().deletion?.let {
                    if (!state().accountBusy && !state().exportBusy) dispatch(Msg.Deletion(it.copy(confirm = true)))
                }
                is SettingsStore.Intent.Delete -> {
                    val dialog = state().deletion ?: return
                    if (dialog.confirm && !state().accountBusy && intent.password.isNotEmpty()) {
                        account.deleteAccount(intent.password, dialog.ids)
                    }
                }
                SettingsStore.Intent.SignOut -> checkExit(SignOutScope.Local)
                SettingsStore.Intent.SignOutEverywhere -> checkExit(SignOutScope.Global)
                SettingsStore.Intent.CancelLogout -> {
                    waiting?.cancel()
                    dispatch(Msg.Logout(null))
                }
                SettingsStore.Intent.WaitForSync -> waitForSync()
                is SettingsStore.Intent.Discard -> {
                    val dialog = state().logout ?: return
                    if (!dialog.waiting && !state().accountBusy && dialog.changes.map { it.id }.toSet() == intent.ids) {
                        dispatch(Msg.Logout(null))
                        scope.launch {
                            try {
                                val result = account.discardAndSignOut(intent.ids, dialog.exitScope)
                                if (result == app.assister.core.auth.DiscardResult.QueueChanged) {
                                    val rows = queue()
                                    val message = "Очередь изменилась. Проверьте список ещё раз."
                                    if (rows.isEmpty()) dispatch(Msg.Logout(null, "Очередь уже пуста. Повторите выход."))
                                    else dispatch(Msg.Logout(dialog.copy(changes = rows, error = message)))
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                dispatch(Msg.Logout(null, "Не удалось проверить очередь. Повторите выход."))
                            }
                        }
                    }
                }
            }
        }
        private suspend fun queue() = changes().first().map { LogoutChange(it.id, it.title, it.action) }

        private val LogoutDialog.exitScope get() = if (global) SignOutScope.Global else SignOutScope.Local

        private fun checkExit(exitScope: SignOutScope) {
            if (state().logout != null || state().accountBusy) return
            if (exitScope !in account.discardScopes) return account.signOut(exitScope)
            if (waiting?.isActive == true) return
            waiting = scope.launch {
                try {
                    val rows = queue()
                    if (rows.isEmpty()) account.signOut(exitScope)
                    else dispatch(Msg.Logout(LogoutDialog(rows, global = exitScope == SignOutScope.Global)))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    dispatch(Msg.Logout(null, "Не удалось проверить очередь. Повторите выход."))
                }
            }
        }

        private fun waitForSync() {
            val dialog = state().logout ?: return
            if (dialog.waiting || state().accountBusy) return
            dispatch(Msg.Logout(dialog.copy(waiting = true, error = null)))
            waiting = scope.launch {
                try {
                    var outcome = synchronize()
                    while (outcome == SyncOutcome.Limit) outcome = synchronize()
                    val rows = queue()
                    currentCoroutineContext().ensureActive()
                    if (outcome == SyncOutcome.Success && rows.isEmpty()) {
                        dispatch(Msg.Logout(null))
                        account.signOut(dialog.exitScope)
                    } else {
                        val reason = when (outcome) {
                            null -> "Обмен уже идёт. Дождитесь его завершения и повторите выход."
                            SyncOutcome.Offline -> "Нет связи с сервером. Проверьте подключение и повторите."
                            SyncOutcome.NeedsAuthentication -> "Сессия истекла. Войдите снова."
                            SyncOutcome.Rejected, SyncOutcome.Deferred -> "Сервер не принял часть правок. Проверьте их в разделе «Синхронизация»."
                            SyncOutcome.Success -> "Очередь изменилась. Проверьте список ещё раз."
                            else -> "Не удалось завершить синхронизацию. Повторите попытку."
                        }
                        if (rows.isEmpty()) dispatch(Msg.Logout(null, reason))
                        else dispatch(Msg.Logout(dialog.copy(changes = rows, waiting = false, error = reason)))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    dispatch(Msg.Logout(null, "Не удалось завершить обмен. Проверьте очередь и повторите выход."))
                }
            }
        }

        private fun export() {
            if (state().exportBusy) return
            dispatch(Msg.ExportBusy(true)); dispatch(Msg.ExportResult(null, null))
            scope.launch {
                try {
                    val date = clock.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
                    val path = exportPicker.pickSaveLocation(profileExportFileName(date))
                    if (path == null) dispatch(Msg.ExportResult(null, null))
                    else when (val result = exportProfile(path)) {
                        is ExportProfileResult.Success -> dispatch(Msg.ExportResult(result.path, null))
                        is ExportProfileResult.Failure -> dispatch(Msg.ExportResult(null, result.message ?: "Не удалось выгрузить профиль. Попробуйте ещё раз."))
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { dispatch(Msg.ExportResult(null, "Не удалось выгрузить профиль. Попробуйте ещё раз.")) }
                finally { dispatch(Msg.ExportBusy(false)) }
            }
        }
        private fun saveSpeechContext(value: Boolean) {
            if (state().busy) return
            dispatch(Msg.Busy(true)); dispatch(Msg.SpeechError(null))
            scope.launch {
                try { setSpeechContext(value) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { dispatch(Msg.SpeechError("Не удалось сохранить настройку подсказок. Попробуйте ещё раз.")) }
                finally { dispatch(Msg.Busy(false)) }
            }
        }
        private fun save(block: suspend () -> Unit) {
            if (state().busy) return
            dispatch(Msg.Busy(true)); dispatch(Msg.Error(null))
            scope.launch { try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { dispatch(Msg.Error("Не удалось сохранить настройку. Проверьте значение и повторите.")) } finally { dispatch(Msg.Busy(false)) } }
        }
    }
    private object ReducerImpl : Reducer<SettingsStore.State, Msg> {
        override fun SettingsStore.State.reduce(msg: Msg) = when (msg) {
            is Msg.Zone -> copy(zone = msg.value); is Msg.Week -> copy(week = msg.value); is Msg.Filter -> copy(filter = msg.value); is Msg.WeeklyTarget -> copy(weeklyTarget = msg.value)
            is Msg.SpeechContext -> copy(speechContext = msg.value, speechPreferenceError = null)
            Msg.SpeechChecking -> copy(speechChecking = true, speechError = null)
            is Msg.SpeechCapabilitiesResult -> copy(speechCapabilities = msg.value, speechChecking = false, speechError = msg.error)
            is Msg.SpeechError -> copy(speechPreferenceError = msg.value)
            is Msg.Busy -> copy(busy = msg.value); is Msg.Error -> copy(error = msg.value)
            is Msg.ExportBusy -> copy(exportBusy = msg.value)
            is Msg.ExportResult -> copy(exportPath = msg.path, exportError = msg.error)
            is Msg.System -> copy(system = msg.value)
            is Msg.Deletion -> copy(deletion = msg.dialog, accountError = msg.failure)
            is Msg.Logout -> copy(logout = msg.dialog, accountError = msg.failure)
            is Msg.Sync -> copy(sync = msg.value)
            is Msg.Google -> copy(google = msg.value)
            is Msg.Code -> copy(emailCode = msg.value)
            is Msg.Account -> when (val value = msg.value) {
                is AccountStatus.Recovery -> copy(
                    recovery = value,
                    confirmationEmail = null,
                    accountBusy = false,
                    accountDeleted = false,
                    accountError = null,
                    accountEmail = null,
                )
                is AccountStatus.CheckEmail -> copy(
                    recovery = null,
                    confirmationEmail = value.email,
                    accountBusy = false,
                    accountDeleted = false,
                    accountError = null,
                    accountEmail = null,
                )
                AccountStatus.Deleted -> copy(recovery = null, confirmationEmail = null, accountDeleted = true, deletion = null, accountEmail = null, accountBusy = false, accountError = null)
                AccountStatus.Local -> copy(recovery = null, confirmationEmail = null, accountEmail = null, accountBusy = false, accountError = null)
                AccountStatus.SigningIn, AccountStatus.SigningOut -> copy(recovery = null, confirmationEmail = null, accountDeleted = false, accountBusy = true, accountError = null)
                is AccountStatus.SignedIn -> copy(
                    recovery = null,
                    confirmationEmail = null,
                    deletion = if (value.error == AccountError.DeleteChanged) null else deletion,
                    accountDeleted = false,
                    accountEmail = value.email,
                    accountBusy = false,
                    accountError = when (value.error) {
                    AccountError.DeleteChanged -> "Список правок изменился. Откройте удаление заново и проверьте количество."
                    AccountError.DeleteExpired -> "Подтверждение истекло или отклонено. Повторите вход."
                    AccountError.InvalidCredentials -> "Неверный пароль."
                    AccountError.Network -> "Нет связи с сервером. Проверьте подключение."
                    AccountError.RateLimited -> "Слишком много попыток. Попробуйте позже."
                    AccountError.GlobalRejected -> "Сервер отклонил выход на всех устройствах. Повторите попытку."
                    AccountError.GlobalUnconfirmed -> "Сервер не подтвердил выход на всех устройствах. Проверьте соединение и повторите попытку."
                    AccountError.SecureStorageUnavailable -> "Не удалось очистить защищённое хранилище. Повторите выход."
                    AccountError.UnsentChanges -> "Есть неотправленные правки. Синхронизируйте данные и повторите выход."
                    AccountError.QueueUnavailable -> "Не удалось проверить неотправленные правки. Повторите выход."
                    else -> null
                })
                is AccountStatus.LocalError -> copy(recovery = null, confirmationEmail = null, deletion = null, accountDeleted = false, accountEmail = null, accountBusy = false, accountError = value.messageForUser())
            }
        }
    }
}
