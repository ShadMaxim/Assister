package app.assister.desktop

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.auth.AccountController
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.DatabaseProfile
import app.assister.core.platform.AppDirectories
import app.assister.core.platform.HostOs
import app.assister.core.startup.AppStartup
import app.assister.core.system.BackgroundMode
import app.assister.core.system.GlobalHotKey
import app.assister.data.board.OperationTransport
import app.assister.data.board.defaultSyncTransport
import app.assister.data.board.ProfileRevisionDownload
import app.assister.data.board.ProfileSyncCoordinator
import app.assister.domain.api.usecase.LoadAccountTimeZoneUseCase
import app.assister.domain.impl.week.WeekBoundaryMonitor
import app.assister.root.api.RootComponent
import app.assister.root.api.RootUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides

/**
 * Граф зависимостей desktop-приложения. Metro собирает в него все привязки `AppScope`
 * из модулей, от которых зависит приложение.
 */
@DependencyGraph(AppScope::class)
interface DesktopAppGraph {
    @Provides
    @dev.zacsweers.metro.SingleIn(AppScope::class)
    fun syncTransport(controller: AccountController): OperationTransport =
        if (controller.emailCode == null && controller.google == null) defaultSyncTransport()
        else OperationTransport { _, _, _ -> throw app.assister.data.board.SyncConnectionFailure() }

    val database: AssisterDatabase
    val syncCoordinator: ProfileSyncCoordinator
    val unsentChanges: app.assister.domain.api.usecase.ObserveUnsentChangesUseCase
    val revisionDownload: ProfileRevisionDownload

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides profile: DatabaseProfile, @Provides accountController: AccountController): DesktopAppGraph
    }

    val rootComponentFactory: RootComponent.Factory

    /** Оболочка desktop из `root:ui-desktop` с экранами фич из их `ui-desktop`. */
    val accountController: AccountController
    val rootUi: RootUi

    val hostOs: HostOs
    val appDirectories: AppDirectories

    /** Фоновый режим и глобальное сочетание обслуживает оболочка приложения: окна, трей и меню. */
    val backgroundMode: BackgroundMode
    val globalHotKey: GlobalHotKey

    /** Подготовка профиля: перенос прототипа, пояс, закрытие пропущенных недель, поисковый индекс. */
    val appStartup: AppStartup

    /** Закрытие недель на границе, пока приложение открыто. */
    val weekBoundaryMonitor: WeekBoundaryMonitor

    /** Сохраняет пояс, выбранный при первом запуске. */
    val loadAccountTimeZone: LoadAccountTimeZoneUseCase

    val dispatchers: AppDispatchers
}
