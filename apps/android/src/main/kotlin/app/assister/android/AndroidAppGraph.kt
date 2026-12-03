package app.assister.android

import android.content.Context
import app.assister.core.coroutines.AppDispatchers
import app.assister.data.board.SearchIndexer
import app.assister.domain.api.usecase.LoadAccountTimeZoneUseCase
import app.assister.core.files.impl.AndroidFilePicker
import app.assister.core.platform.AppDirectories
import app.assister.core.speech.impl.AndroidSpeechRecognizer
import app.assister.root.api.RootComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides

/** Граф зависимостей Android-приложения: привязки `AppScope` из модулей плюс `Context` приложения. */
@DependencyGraph(AppScope::class)
interface AndroidAppGraph {
    val rootComponentFactory: RootComponent.Factory

    /** Заполнение поискового индекса после миграций. */
    val searchIndexer: SearchIndexer

    val loadAccountTimeZone: LoadAccountTimeZoneUseCase
    val dispatchers: AppDispatchers
    val appDirectories: AppDirectories

    /** Activity регистрирует в них свои лаунчеры: оба — синглтоны графа. */
    val filePicker: AndroidFilePicker
    val speechRecognizer: AndroidSpeechRecognizer

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides context: Context): AndroidAppGraph
    }
}
