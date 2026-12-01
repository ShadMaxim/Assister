package app.assister.root.impl.voice

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.consumeLabels
import app.assister.core.decompose.mapStateIn
import app.assister.root.api.VoiceComponent
import app.assister.root.api.VoiceIntent
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesBinding

fun interface VoiceComponentFactory {
    fun create(context: ComponentContext, activeProjectId: String?, target: app.assister.root.api.VoiceInputTarget, initialText: String, onClose: () -> Unit, onText: (String) -> Unit): VoiceComponent
}

@AssistedFactory
@ContributesBinding(AppScope::class)
interface DefaultVoiceComponentFactory : VoiceComponentFactory {
    override fun create(context: ComponentContext, activeProjectId: String?, target: app.assister.root.api.VoiceInputTarget, initialText: String, onClose: () -> Unit, onText: (String) -> Unit): DefaultVoiceComponent
}

@AssistedInject
class DefaultVoiceComponent(
    factory: VoiceStoreFactory,
    dispatchers: AppDispatchers,
    @Assisted context: ComponentContext,
    @Assisted activeProjectId: String?,
    @Assisted target: app.assister.root.api.VoiceInputTarget,
    @Assisted initialText: String,
    @Assisted onClose: () -> Unit,
    @Assisted onText: (String) -> Unit,
) : VoiceComponent, ComponentContext by context {
    private val store = instanceKeeper.getStore { factory.create(activeProjectId?.let { app.assister.domain.api.model.ProjectId(it) }, target, initialText) }
    private val scope = componentScope(dispatchers)
    override val uiState = store.mapStateIn(scope) { it.ui }
    init { store.consumeLabels(scope) { label -> when (label) {
        VoiceStore.Label.Close -> onClose()
        is VoiceStore.Label.TextInput -> onText(label.text)
    } } }
    override fun onIntent(intent: VoiceIntent) = store.accept(intent)
}
