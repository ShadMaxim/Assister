package app.assister.desktop

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.platform.AppDirectories
import app.assister.core.platform.HostOs
import app.assister.core.system.BackgroundMode
import app.assister.core.system.GlobalHotKey
import app.assister.data.board.SearchIndexer
import app.assister.data.board.prototype.PrototypeImport
import app.assister.domain.api.usecase.CatchUpWeeksUseCase
import app.assister.domain.api.usecase.GetCurrentWeekUseCase
import app.assister.domain.api.usecase.LoadAccountTimeZoneUseCase
import app.assister.root.api.RootComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import kotlin.time.Clock

/**
 * Граф зависимостей desktop-приложения. Metro собирает в него все привязки `AppScope`
 * из модулей, от которых зависит приложение.
 */
@DependencyGraph(AppScope::class)
interface DesktopAppGraph {
    val rootComponentFactory: RootComponent.Factory

    val hostOs: HostOs
    val appDirectories: AppDirectories

    /** Фоновый режим и глобальное сочетание обслуживает оболочка приложения: окна, трей и меню. */
    val backgroundMode: BackgroundMode
    val globalHotKey: GlobalHotKey

    /** Однократный перенос данных первого прототипа в базу Room до показа интерфейса. */
    val prototypeImport: PrototypeImport

    /** Заполнение поискового индекса после переноса и миграций. */
    val searchIndexer: SearchIndexer

    val clock: Clock
    val dispatchers: AppDispatchers
    val getCurrentWeek: GetCurrentWeekUseCase

    /** Закрытие пропущенных недель. */
    val catchUpWeeks: CatchUpWeeksUseCase

    val loadAccountTimeZone: LoadAccountTimeZoneUseCase
}
