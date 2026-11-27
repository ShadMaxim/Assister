package app.assister.desktop

import app.assister.root.api.RootComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph

/**
 * Граф зависимостей desktop-приложения. Metro собирает в него все привязки `AppScope`
 * из модулей, от которых зависит приложение.
 */
@DependencyGraph(AppScope::class)
interface DesktopAppGraph {
    val rootComponentFactory: RootComponent.Factory
}
