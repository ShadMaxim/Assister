package app.assister.board.impl

import app.assister.board.api.BoardUiState
import app.assister.board.impl.mapper.BoardUiStateMapper
import app.assister.board.impl.store.BoardStore
import app.assister.board.impl.store.BoardStoreFactory
import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.BoardColumn
import app.assister.domain.api.model.Card
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.usecase.AddCardUseCase
import app.assister.domain.api.usecase.AddColumnUseCase
import app.assister.domain.api.usecase.CreateProjectUseCase
import app.assister.domain.api.usecase.GetCurrentWeekUseCase
import app.assister.domain.api.usecase.ObserveBoardUseCase
import app.assister.domain.api.usecase.ObserveProjectsUseCase
import app.assister.domain.api.usecase.SetCardDoneUseCase
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class BoardStoreTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = FakeBoard()
    private val mapper = BoardUiStateMapper()

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
    }

    @AfterTest
    fun tearDown() {
        isAssertOnMainThreadEnabled = true
    }

    @Test
    fun selectsFirstProjectAndShowsItsBoard() {
        val store = createStore()

        val content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals("W48 · 23–29.11", content.weekLabel)
        assertEquals(listOf("Android", "Assister"), content.projects.map { it.name })
        assertEquals(listOf(true, false), content.projects.map { it.isSelected })
        val board = requireNotNull(content.board)
        assertEquals("1/2", board.progressLabel)
        assertEquals(listOf("1/2", "0"), board.columns.map { it.counter })
        assertEquals(0.5f, board.columns.first().progress)
    }

    @Test
    fun togglingCardUpdatesBoard() {
        val store = createStore()

        store.accept(BoardStore.Intent.SetCardDone(CardId("c2"), isDone = true))

        val board = requireNotNull(assertIs<BoardUiState.Content>(mapper.map(store.state)).board)
        assertEquals("2/2", board.progressLabel)
    }

    @Test
    fun creatingProjectSelectsIt() {
        val store = createStore()

        store.accept(BoardStore.Intent.CreateProject("Дом"))

        val content = assertIs<BoardUiState.Content>(mapper.map(store.state))
        assertEquals("Дом", content.projects.single { it.isSelected }.name)
        assertEquals("Дом", content.board?.projectName)
    }

    private fun createStore(): BoardStore = BoardStoreFactory(
        storeFactory = DefaultStoreFactory(),
        dispatchers = TestDispatchers(dispatcher),
        getCurrentWeek = object : GetCurrentWeekUseCase {
            override fun invoke() = WeekPeriod(
                number = 48,
                start = LocalDate(2026, 11, 23),
                end = LocalDate(2026, 11, 29),
                closesAt = Instant.parse("2026-11-29T21:00:00Z"),
            )
        },
        observeProjects = object : ObserveProjectsUseCase {
            override fun invoke(): Flow<List<Project>> = repository.boards.map { boards -> boards.map { it.project } }
        },
        observeBoard = object : ObserveBoardUseCase {
            override fun invoke(projectId: ProjectId): Flow<Board?> =
                repository.boards.map { boards -> boards.firstOrNull { it.project.id == projectId } }
        },
        createProject = object : CreateProjectUseCase {
            override suspend fun invoke(name: String): ProjectId = repository.create(name)
        },
        addColumn = object : AddColumnUseCase {
            override suspend fun invoke(projectId: ProjectId, title: String) = Unit
        },
        addCard = object : AddCardUseCase {
            override suspend fun invoke(columnId: ColumnId, title: String) = Unit
        },
        setCardDone = object : SetCardDoneUseCase {
            override suspend fun invoke(cardId: CardId, isDone: Boolean) = repository.setDone(cardId, isDone)
        },
    ).create()

    private class FakeBoard {
        val boards = MutableStateFlow(
            listOf(
                board(
                    "android",
                    "Android",
                    BoardColumn(
                        ColumnId("current"),
                        "Текущая неделя",
                        ColumnKind.CurrentWeek,
                        listOf(Card(CardId("c1"), "Обновить экран поиска", isDone = true), Card(CardId("c2"), "Проверить авторизацию", isDone = false)),
                    ),
                    BoardColumn(ColumnId("later"), "Позже", ColumnKind.Later, emptyList()),
                ),
                board("assister", "Assister"),
            ),
        )

        fun create(name: String): ProjectId {
            val id = ProjectId(name.lowercase())
            boards.update { it + board(id.value, name) }
            return id
        }

        fun setDone(cardId: CardId, isDone: Boolean) {
            boards.update { boards ->
                boards.map { board ->
                    board.copy(
                        columns = board.columns.map { column ->
                            column.copy(cards = column.cards.map { if (it.id == cardId) it.copy(isDone = isDone) else it })
                        },
                    )
                }
            }
        }

        private fun board(id: String, name: String, vararg columns: BoardColumn) =
            Board(Project(ProjectId(id), name), columns.toList())
    }

    private class TestDispatchers(dispatcher: CoroutineDispatcher) : AppDispatchers {
        override val main = dispatcher
        override val mainImmediate = dispatcher
        override val io = dispatcher
        override val default = dispatcher
    }
}
