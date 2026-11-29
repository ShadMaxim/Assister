package app.assister.root.impl

import app.assister.board.api.ArchiveComponent
import app.assister.board.api.ArchiveUiState
import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.root.api.RootComponent
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlinx.coroutines.flow.MutableStateFlow

class RootNavigationTest {
    @Test fun archiveKeepsBoardAndReturnsToSameComponent() {
        val board = object : BoardComponent {
            override val uiState = MutableStateFlow<BoardUiState>(BoardUiState.Loading)
            override fun onIntent(intent: BoardIntent) = Unit
        }
        val archive = object : ArchiveComponent {
            override val uiState = MutableStateFlow(ArchiveUiState())
            override fun restore(projectId: String) = Unit
            override fun requestDelete(projectId: String) = Unit
            override fun cancelDelete() = Unit
            override fun confirmDelete() = Unit
        }
        val root = DefaultRootComponent(BoardComponent.Factory { board }, ArchiveComponent.Factory { archive },
            DefaultComponentContext(LifecycleRegistry()))
        assertSame(board, assertIs<RootComponent.Child.Board>(root.stack.value.active.instance).component)
        root.showArchive()
        assertSame(archive, assertIs<RootComponent.Child.Archive>(root.stack.value.active.instance).component)
        assertSame(board, assertIs<RootComponent.Child.Board>(root.stack.value.backStack.single().instance).component)
        root.showArchive()
        kotlin.test.assertEquals(1, root.stack.value.backStack.size)
        root.showBoard()
        assertSame(board, assertIs<RootComponent.Child.Board>(root.stack.value.active.instance).component)
        root.showBoard()
        assertSame(board, assertIs<RootComponent.Child.Board>(root.stack.value.active.instance).component)
    }
}
