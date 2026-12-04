package app.assister.board.impl

import app.assister.board.api.ArchiveComponent
import app.assister.board.api.ArchiveUiState
import app.assister.board.api.ArchivedProjectItem
import app.assister.board.impl.store.ArchiveStore
import app.assister.board.impl.store.ArchiveStoreFactory
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.mapStateIn
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.model.ProjectId
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesBinding
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.number
import kotlinx.coroutines.flow.StateFlow

@ContributesBinding(AppScope::class)
@AssistedFactory
interface DefaultArchiveComponentFactory : ArchiveComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onClose: () -> Unit): DefaultArchiveComponent
}

@AssistedInject
class DefaultArchiveComponent(
    storeFactory: ArchiveStoreFactory,
    dispatchers: AppDispatchers,
    timeZoneProvider: AccountTimeZoneProvider,
    @Assisted componentContext: ComponentContext,
    @Assisted private val onClose: () -> Unit,
) : ArchiveComponent, ComponentContext by componentContext {
    private val store = instanceKeeper.getStore { storeFactory.create() }
    override val uiState: StateFlow<ArchiveUiState> = store.mapStateIn(componentScope(dispatchers)) { state ->
        ArchiveUiState(
            projects = state.projects?.mapNotNull { project ->
                project.archivedAt?.let { archivedAt ->
                    ArchivedProjectItem(project.id.value, project.name, archiveDate(archivedAt, timeZoneProvider.current()))
                }
            },
            restoringIds = state.restoring.map { it.value }.toSet(),
            error = state.error,
            deleteTarget = state.deleteTarget?.let { ArchivedProjectItem(it.id.value, it.name, "") },
            deleting = state.deleting,
            deleteError = state.deleteError,
        )
    }
    override fun close() = onClose()
    override fun restore(projectId: String) { store.accept(ArchiveStore.Intent.Restore(ProjectId(projectId))) }
    override fun requestDelete(projectId: String) { store.accept(ArchiveStore.Intent.RequestDelete(ProjectId(projectId))) }
    override fun cancelDelete() { store.accept(ArchiveStore.Intent.CancelDelete) }
    override fun confirmDelete() { store.accept(ArchiveStore.Intent.ConfirmDelete) }
}

internal fun archiveDate(instant: Instant, timeZone: TimeZone): String {
    val date = instant.toLocalDateTime(timeZone).date
    val day = date.day.toString().padStart(2, '0')
    val month = date.month.number.toString().padStart(2, '0')
    return "$day.$month.${date.year}"
}
