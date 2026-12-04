package app.assister.core.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier

/**
 * Рисует экран компонента. Контракт `XxxUi : Renderer<XxxComponent>` лежит в `api` фичи,
 * реализации для desktop и телефона — в её модулях `ui-desktop` и `ui-mobile`.
 */
@Stable
interface Renderer<in C : Any> {
    @Composable
    fun Content(component: C, modifier: Modifier = Modifier)
}
