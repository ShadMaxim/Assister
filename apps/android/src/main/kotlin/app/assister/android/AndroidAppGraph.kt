package app.assister.android

import android.content.Context
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.auth.AccountController
import app.assister.core.database.dao.BoardDao
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.DatabaseProfile
import app.assister.core.files.impl.AndroidFilePicker
import app.assister.core.platform.AppDirectories
import app.assister.core.speech.impl.AndroidSpeechRecognizer
import app.assister.core.startup.AppStartup
import app.assister.data.board.OperationTransport
import app.assister.data.board.ProfileRevisionDownload
import app.assister.data.board.ProfileSyncCoordinator
import app.assister.domain.api.usecase.LoadAccountTimeZoneUseCase
import app.assister.domain.impl.week.WeekBoundaryMonitor
import app.assister.root.api.RootComponent
import app.assister.root.api.RootUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides

/** Граф зависимостей Android-приложения: привязки `AppScope` из модулей плюс `Context` приложения. */
@DependencyGraph(AppScope::class)
interface AndroidAppGraph {
    val accountController: AccountController
    val database: AssisterDatabase
    val syncCoordinator: ProfileSyncCoordinator
    val unsentChanges: app.assister.domain.api.usecase.ObserveUnsentChangesUseCase
    val revisionDownload: ProfileRevisionDownload
    val rootComponentFactory: RootComponent.Factory

    /** Телефонная оболочка из `root:ui-mobile` с экранами фич из их `ui-mobile`. */
    val rootUi: RootUi

    /** Подготовка профиля: пояс, закрытие пропущенных недель, поисковый индекс. */
    val appStartup: AppStartup

    /** Закрытие недель на границе, пока приложение на экране. */
    val weekBoundaryMonitor: WeekBoundaryMonitor

    /** Сохраняет пояс, выбранный при первом запуске. */
    val loadAccountTimeZone: LoadAccountTimeZoneUseCase

    val dispatchers: AppDispatchers
    val appDirectories: AppDirectories
    val boardDao: BoardDao

    /** Activity регистрирует в них свои лаунчеры: оба — синглтоны графа. */
    val filePicker: AndroidFilePicker
    val speechRecognizer: AndroidSpeechRecognizer

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides context: Context,
            @Provides profile: DatabaseProfile,
            @Provides accountController: AccountController,
            @Provides transport: OperationTransport,
        ): AndroidAppGraph
    }
}
