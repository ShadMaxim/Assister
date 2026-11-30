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
    @Test fun weeklyArchiveReceivesProjectAndReturnsToBoard() {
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
        val weekArchive = object : app.assister.root.api.WeekArchiveComponent {
            override val uiState = MutableStateFlow(app.assister.root.api.WeekArchiveState("Проект"))
            override fun selectWeek(start: String) = Unit
            override fun moveWeek(offset: Int) = Unit
            override fun selectCard(id: String) = Unit
            override fun moveCard(offset: Int) = Unit
            override fun returnCard() = Unit
        }
        var args: List<String?>? = null
        val root = DefaultRootComponent(
            BoardComponent.Factory { board },
            ArchiveComponent.Factory { archive },
            app.assister.root.api.WeekArchiveComponent.Factory { _, project, name, week ->
                args = listOf(project, name, week)
                weekArchive
            },
            DefaultComponentContext(LifecycleRegistry()),
        )
        root.showWeekArchive("p1", "Проект", "2026-11-23")
        assertSame(weekArchive, assertIs<RootComponent.Child.WeekArchive>(root.stack.value.active.instance).component)
        kotlin.test.assertEquals(listOf("p1", "Проект", "2026-11-23"), args)
        root.showBoard()
        assertSame(board, assertIs<RootComponent.Child.Board>(root.stack.value.active.instance).component)
    }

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
            app.assister.root.api.WeekArchiveComponent.Factory { _, _, _, _ -> error("not used") },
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
