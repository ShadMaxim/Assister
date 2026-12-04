package app.assister.board.api

import app.assister.core.render.RendererWithOptions
import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.flow.StateFlow

interface ArchiveComponent {
    val uiState: StateFlow<ArchiveUiState>
    fun restore(projectId: String)
    fun requestDelete(projectId: String)
    fun cancelDelete()
    fun confirmDelete()

    /** Закрыть архив проектов: родитель решает, куда вернуться. */
    fun close()

    fun interface Factory { operator fun invoke(componentContext: ComponentContext, onClose: () -> Unit): ArchiveComponent }
}

data class ArchiveUiState(
    val projects: List<ArchivedProjectItem>? = null,
    val restoringIds: Set<String> = emptySet(),
    val error: Boolean = false,
    val deleteTarget: ArchivedProjectItem? = null,
    val deleting: Boolean = false,
    val deleteError: Boolean = false,
)

data class ArchivedProjectItem(val id: String, val name: String, val archivedDate: String)

/** Архив проектов; параметр — проект, который выделить при открытии. */
interface ArchiveUi : RendererWithOptions<ArchiveComponent, String?>
