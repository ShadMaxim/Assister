package app.assister.core.decompose

import app.assister.core.coroutines.AppDispatchers
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.essenty.lifecycle.coroutines.coroutineScope
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.arkivanov.mvikotlin.extensions.coroutines.stateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Область корутин компонента: работает на главном потоке и отменяется вместе
 * с жизненным циклом компонента.
 */
fun ComponentContext.componentScope(dispatchers: AppDispatchers): CoroutineScope =
    coroutineScope(dispatchers.mainImmediate + SupervisorJob())

/**
 * Превращает состояние Store в UI-состояние компонента. Начальное значение считается
 * синхронно, поэтому экран не мигает пустым состоянием.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun <State : Any, UiState> Store<*, State, *>.mapStateIn(
    scope: CoroutineScope,
    transform: (State) -> UiState,
): StateFlow<UiState> =
    stateFlow.map(transform).stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = transform(state),
    )

/** Обрабатывает одноразовые события Store, пока жив [scope]. */
fun <Label : Any> Store<*, *, Label>.consumeLabels(
    scope: CoroutineScope,
    onLabel: (Label) -> Unit,
): Job = scope.launch {
    labels.collect(onLabel)
}
