package app.assister.board.impl

import app.assister.board.impl.store.ArchiveStore
import app.assister.board.impl.store.ArchiveStoreFactory
import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.usecase.DeleteArchivedProjectUseCase
import app.assister.domain.api.usecase.ObserveArchivedProjectsUseCase
import app.assister.domain.api.usecase.RestoreProjectUseCase
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher

@OptIn(ExperimentalCoroutinesApi::class)
class ArchiveStoreTest {
    @BeforeTest fun setup() { isAssertOnMainThreadEnabled = false }
    @AfterTest fun cleanup() { isAssertOnMainThreadEnabled = true }

    @Test fun dateUsesAccountTimeZone() {
        val instant = Instant.parse("2026-11-28T23:30:00Z")
        assertEquals("28.11.2026", archiveDate(instant, TimeZone.UTC))
        assertEquals("29.11.2026", archiveDate(instant, TimeZone.of("Europe/Minsk")))
    }

    @Test fun restoreUpdatesListAndDoesNotRepeatWhilePending() {
        val dispatcher = UnconfinedTestDispatcher()
        val projects = MutableStateFlow(listOf(Project(ProjectId("one"), "Один"), Project(ProjectId("two"), "Два")))
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val store = ArchiveStoreFactory(DefaultStoreFactory(), TestDispatchers(dispatcher),
            object : ObserveArchivedProjectsUseCase { override fun invoke() = projects },
            object : RestoreProjectUseCase {
                override suspend fun invoke(projectId: ProjectId) {
                    calls++
                    gate.await()
                    projects.update { it.filterNot { project -> project.id == projectId } }
                }
            }, object : DeleteArchivedProjectUseCase { override suspend fun invoke(projectId: ProjectId) = false }).create()
        store.accept(ArchiveStore.Intent.Restore(ProjectId("one")))
        store.accept(ArchiveStore.Intent.Restore(ProjectId("one")))
        assertEquals(1, calls)
        assertEquals(setOf(ProjectId("one")), store.state.restoring)
        gate.complete(Unit)
        assertEquals(listOf("Два"), store.state.projects?.map { it.name })
        assertEquals(emptySet(), store.state.restoring)
        store.dispose()
    }
    @Test fun failedRestoreShowsErrorAndCanRetry() {
        val dispatcher = UnconfinedTestDispatcher()
        val projects = MutableStateFlow(listOf(Project(ProjectId("one"), "Один")))
        var calls = 0
        val store = ArchiveStoreFactory(DefaultStoreFactory(), TestDispatchers(dispatcher),
            object : ObserveArchivedProjectsUseCase { override fun invoke() = projects },
            object : RestoreProjectUseCase {
                override suspend fun invoke(projectId: ProjectId) { calls++; if (calls == 1) error("failure"); projects.value = emptyList() }
            }, object : DeleteArchivedProjectUseCase { override suspend fun invoke(projectId: ProjectId) = false }).create()
        store.accept(ArchiveStore.Intent.Restore(ProjectId("one")))
        assertEquals(true, store.state.error)
        store.accept(ArchiveStore.Intent.Restore(ProjectId("one")))
        assertEquals(false, store.state.error)
        assertEquals(emptyList(), store.state.projects)
        store.dispose()
    }
    @Test fun deleteRequiresConfirmationAndBlocksDuplicates() {
        val dispatcher = UnconfinedTestDispatcher()
        val project = Project(ProjectId("one"), "Один")
        val projects = MutableStateFlow(listOf(project))
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val store = ArchiveStoreFactory(DefaultStoreFactory(), TestDispatchers(dispatcher),
            object : ObserveArchivedProjectsUseCase { override fun invoke() = projects },
            object : RestoreProjectUseCase { override suspend fun invoke(projectId: ProjectId) = Unit },
            object : DeleteArchivedProjectUseCase {
                override suspend fun invoke(projectId: ProjectId): Boolean {
                    calls++
                    gate.await()
                    projects.value = emptyList()
                    return true
                }
            }).create()
        store.accept(ArchiveStore.Intent.RequestDelete(project.id))
        assertEquals(project, store.state.deleteTarget)
        store.accept(ArchiveStore.Intent.CancelDelete)
        assertEquals(null, store.state.deleteTarget)
        assertEquals(0, calls)
        store.accept(ArchiveStore.Intent.ConfirmDelete)
        assertEquals(0, calls)
        store.accept(ArchiveStore.Intent.RequestDelete(project.id))
        store.accept(ArchiveStore.Intent.ConfirmDelete)
        store.accept(ArchiveStore.Intent.ConfirmDelete)
        store.accept(ArchiveStore.Intent.CancelDelete)
        assertEquals(1, calls)
        assertEquals(true, store.state.deleting)
        assertEquals(project, store.state.deleteTarget)
        gate.complete(Unit)
        assertEquals(emptyList(), store.state.projects)
        assertEquals(null, store.state.deleteTarget)
        store.dispose()
    }
    @Test fun staleDeleteShowsError() {
        val dispatcher = UnconfinedTestDispatcher()
        val project = Project(ProjectId("one"), "Один")
        val projects = MutableStateFlow(listOf(project))
        val store = ArchiveStoreFactory(DefaultStoreFactory(), TestDispatchers(dispatcher),
            object : ObserveArchivedProjectsUseCase { override fun invoke() = projects },
            object : RestoreProjectUseCase { override suspend fun invoke(projectId: ProjectId) = Unit },
            object : DeleteArchivedProjectUseCase { override suspend fun invoke(projectId: ProjectId) = false }).create()
        store.accept(ArchiveStore.Intent.RequestDelete(project.id))
        store.accept(ArchiveStore.Intent.ConfirmDelete)
        assertEquals(true, store.state.deleteError)
        assertEquals(project, store.state.deleteTarget)
        store.dispose()
    }
    private class TestDispatchers(dispatcher: CoroutineDispatcher) : AppDispatchers {
        override val main = dispatcher
        override val mainImmediate = dispatcher
        override val io = dispatcher
        override val default = dispatcher
    }
}
