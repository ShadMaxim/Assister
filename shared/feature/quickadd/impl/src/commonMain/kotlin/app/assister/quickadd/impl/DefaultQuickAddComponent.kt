package app.assister.quickadd.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.consumeLabels
import app.assister.core.decompose.mapStateIn
import app.assister.domain.api.model.ProjectId
import app.assister.quickadd.api.QuickAddComponent
import app.assister.quickadd.api.QuickAddIntent
import app.assister.quickadd.api.QuickAddUiState
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.flow.StateFlow

@ContributesBinding(AppScope::class)
@AssistedFactory
interface DefaultQuickAddComponentFactory : QuickAddComponent.Factory {
    override fun create(componentContext: ComponentContext, activeProjectId: String?, onClose: () -> Unit): DefaultQuickAddComponent
}

@AssistedInject
class DefaultQuickAddComponent(
    factory: QuickAddStoreFactory,
    dispatchers: AppDispatchers,
    @Assisted componentContext: ComponentContext,
    @Assisted activeProjectId: String?,
    @Assisted onClose: () -> Unit,
) : QuickAddComponent, ComponentContext by componentContext {
    private val store = instanceKeeper.getStore { factory.create(activeProjectId?.let(::ProjectId)) }
    private val scope = componentScope(dispatchers)

    override val uiState: StateFlow<QuickAddUiState> = store.mapStateIn(scope, QuickAddStore.State::toUiState)

    init { store.consumeLabels(scope) { onClose() } }

    override fun onIntent(intent: QuickAddIntent) = store.accept(intent)
}
