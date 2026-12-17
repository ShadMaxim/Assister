package app.assister.domain.impl.command

import app.assister.domain.api.command.*
import app.assister.domain.api.model.*
import app.assister.domain.api.repository.BoardRepository
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class MatchCommandTest {
    private val android = Project(ProjectId("android"), "Android")
    private val backend = Project(ProjectId("backend"), "Backend")
    private val desktop = Project(ProjectId("desktop"), "Assister Desktop")
    private val boards = listOf(
        Board(android, listOf(
            BoardColumn(ColumnId("current"), "Текущая неделя", ColumnKind.CurrentWeek, listOf(Card(CardId("one"), "Проверить авторизацию", false), Card(CardId("room"), "Проверить миграцию Room", false))),
            BoardColumn(ColumnId("next"), "Следующая неделя", ColumnKind.NextWeek, listOf(Card(CardId("two"), "Проверить авторизацию", false))),
        )),
        Board(backend, listOf(BoardColumn(ColumnId("backend-current"), "Текущая неделя", ColumnKind.CurrentWeek, listOf(Card(CardId("three"), "Проверить авторизацию", false))))),
        Board(desktop, emptyList()),
    )
    private val repository = Proxy.newProxyInstance(BoardRepository::class.java.classLoader, arrayOf(BoardRepository::class.java)) { _, method, args ->
        when (method.name) {
            "observeProjects" -> flowOf(boards.map { it.project })
            "observeInbox" -> flowOf(listOf(InboxCard(CardId("milk"), "Купить молоко", false, kotlin.time.Instant.fromEpochMilliseconds(0))))
            else -> if (method.name.startsWith("observeBoard")) flowOf(boards.firstOrNull { it.project.id.value == args!![0] }) else error("Unexpected call ${method.name}")
        }
    } as BoardRepository
    private val match = DefaultMatchCommandUseCase(repository)
    private val parse = DefaultParseCommandUseCase()

    private fun draft(text: String) = (parse(text, CommandInputMode.Explicit) as CommandParseResult.Parsed).draft
    private fun <T> found(matches: CommandMatches<T>) = assertIs<CommandMatches.Found<T>>(matches).candidates

    @Test fun spokenCompletionFindsInboxTask() = runBlocking {
        val result = match(draft("Отметь выполненной купить молоко"), null)
        assertEquals(CardId("milk"), found(result.cards).single().id)
    }

    @Test fun transliterationAndOptionalProject() = runBlocking {
        val first = match(draft("Добавь проверить уведомления в проекте Андроид"), null)
        assertEquals(android.id, found(first.projects).single().id)
        assertEquals(CommandMatchRank.Normalized, found(first.projects).single().rank)
        assertEquals(desktop.id, found(match(draft("Добавь собрать DMG в проект Ассистер Десктоп"), null).projects).single().id)
        val optional = match(draft("Добавь обновить Ktor в Бэкенде"), null)
        assertEquals(backend.id, found(optional.projects).single().id)
        assertEquals("Обновить Ktor", optional.draft.title)
        val unknown = match(draft("Добавь обновить Ktor в неизвестном"), null)
        assertEquals("Обновить Ktor в неизвестном", unknown.draft.title)
        assertEquals(CommandMatches.NotRequested, unknown.projects)
        Unit
    }

    @Test fun duplicateCardsScopeAndNoMatch() = runBlocking {
        val command = draft("Отметь выполненной проверить авторизацию в проекте Android")
        val result = match(command, null)
        assertEquals(setOf(CardId("one"), CardId("two")), found(result.cards).map { it.id }.toSet())
        assertEquals(setOf("Текущая неделя", "Следующая неделя"), found(result.cards).map { it.columnTitle }.toSet())
        assertEquals(3, found(match(draft("Отметь выполненной проверить авторизацию"), null).cards).size)
        assertEquals(2, found(match(draft("Отметь выполненной проверить авторизацию"), android.id).cards).size)
        val filtered = match(draft("Отметь выполненной проверить авторизацию в колонке Следующая неделя в проекте Андроид"), null)
        assertEquals(CardId("two"), found(filtered.cards).single().id)
        assertIs<CommandMatches.NoMatch>(match(draft("Отметь выполненной проверить миграцию Realm в проекте Android"), null).cards)
        assertIs<CommandMatches.NoMatch>(match(draft("Добавь тест в проект Несуществующий"), android.id).projects)
        Unit
    }

    @Test fun rankingKeepsEveryMatchingProject() = runBlocking {
        val duplicateRepository = Proxy.newProxyInstance(BoardRepository::class.java.classLoader, arrayOf(BoardRepository::class.java)) { _, method, args ->
            when {
                method.name == "observeProjects" -> flowOf(listOf(android, Project(ProjectId("ru"), "Андроид")))
                method.name.startsWith("observeBoard") -> flowOf(null)
                else -> error("Unexpected call ${method.name}")
            }
        } as BoardRepository
        val result = DefaultMatchCommandUseCase(duplicateRepository)(draft("Добавь тест в проект Андроид"), null)
        assertEquals(listOf(ProjectId("ru"), android.id), found(result.projects).map { it.id })
        assertEquals(listOf(CommandMatchRank.Exact, CommandMatchRank.Normalized), found(result.projects).map { it.rank })
    }

    @Test fun exactMatchesAreRankedBeforeNormalized() {
        assertEquals(CommandMatchRank.Exact, rank("Android", "android"))
        assertEquals(CommandMatchRank.Normalized, rank("Андроид", "Android"))
        assertEquals(CommandMatchRank.Normalized, rank("встречи", "встреча"))
        assertEquals(null, rank("Realm", "Room"))
    }
}
