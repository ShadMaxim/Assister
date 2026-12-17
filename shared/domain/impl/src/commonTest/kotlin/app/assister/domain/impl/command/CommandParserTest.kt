package app.assister.domain.impl.command

import app.assister.domain.api.command.CommandArgument
import app.assister.domain.api.command.CommandDraft
import app.assister.domain.api.command.CommandInputMode
import app.assister.domain.api.command.CommandParseResult
import app.assister.domain.api.command.CommandSyntaxError
import app.assister.domain.api.command.PlannedWeek
import app.assister.domain.api.command.PossibleProject
import kotlin.test.Test
import kotlin.test.assertEquals

class CommandParserTest {
    private val parse = DefaultParseCommandUseCase()

    @Test fun archiveRequestsNeverBecomeQuickAddCards() {
        for (command in listOf("Удали проект Работа", "Удалить проект Работа.", "Перемести проект Работа в архив")) {
            assertEquals(CommandParseResult.ArchiveProject("Работа"), parse(command, CommandInputMode.Explicit))
            assertEquals(CommandParseResult.Unsupported, parse(command, CommandInputMode.QuickAdd))
        }
    }

    @Test fun voiceAliasesAndProjectNames() {
        for (verb in listOf("Заверши", "Закрой задачу", "Отметь выполненной", "Отметь выполненную", "Отметь задачу как выполненной")) {
            assertEquals(CommandParseResult.Parsed(CommandDraft.CompleteCard("купить молоко")), parse("$verb купить молоко", CommandInputMode.Explicit))
        }
        for (verb in listOf("Добавить", "Создать задачу", "Добавь задачу", "Создай задачу")) {
            assertEquals(CommandParseResult.Parsed(CommandDraft.AddCard("Купить молоко")), parse("$verb купить молоко", CommandInputMode.Explicit))
        }
        assertEquals(CommandParseResult.Incomplete(CommandDraft.CreateProject(null)), parse("создать новый проект.", CommandInputMode.Explicit))
        assertEquals(CommandParseResult.Parsed(CommandDraft.CreateProject("Дом в деревне")), parse("Создай проект дом в деревне", CommandInputMode.Explicit))
        assertEquals(CommandParseResult.Parsed(CommandDraft.CreateColumn("Планы")), parse("Добавить колонку планы", CommandInputMode.Explicit))
    }

    @Test
    fun separatesExplicitProjectColumnWeekAndDeadlineFromTitle() {
        assertEquals(
            CommandParseResult.Parsed(CommandDraft.AddCard(
                title = "Подготовить API в Supabase",
                project = "Assister Desktop",
                column = "На проверке",
                plannedWeek = PlannedWeek.Next,
                deadlineExpression = "5 декабря",
            )),
            parse("ДОБАВЬ подготовить API в Supabase в проект Assister Desktop на следующую неделю, в колонку На проверке до 5 декабря.",
                CommandInputMode.Explicit),
        )
        assertEquals(
            CommandParseResult.Parsed(CommandDraft.CompleteCard("проверить авторизацию", "Андроид", "Следующая неделя")),
            parse("Отметь выполненной проверить авторизацию в колонке Следующая неделя в проекте Андроид", CommandInputMode.Explicit),
        )
        assertEquals(
            CommandParseResult.Parsed(CommandDraft.CreateColumn("На проверке", "Android")),
            parse("Создай колонку На проверке в проекте Android", CommandInputMode.Explicit),
        )
    }

    @Test
    fun keepsBareTextInQuickAddAndReadsHashtagsWithSeveralWords() {
        assertEquals(
            CommandParseResult.Parsed(CommandDraft.AddCard("Обновить C# и iOS", "Assister Desktop", plannedWeek = PlannedWeek.Current)),
            parse("Обновить C# и iOS #Assister Desktop на эту неделю", CommandInputMode.QuickAdd),
        )
        assertEquals(
            CommandParseResult.Parsed(CommandDraft.AddCard("iOS и .NET")),
            parse("Добавь iOS и .NET", CommandInputMode.Explicit),
        )
        assertEquals(
            CommandParseResult.Unsupported,
            parse("Обновить C# и iOS #Assister Desktop на эту неделю", CommandInputMode.Explicit),
        )
        assertEquals(
            CommandParseResult.Parsed(CommandDraft.AddCard("Проверить API до обновления")),
            parse("Проверить API до обновления", CommandInputMode.QuickAdd),
        )
    }

    @Test
    fun keepsAmbiguousProjectInTheOriginalTitleUntilMatching() {
        assertEquals(
            CommandParseResult.Parsed(CommandDraft.AddCard(
                title = "Обновить Ktor в Бэкенде",
                possibleProject = PossibleProject("Бэкенде", "Обновить Ktor"),
            )),
            parse("Добавь обновить Ktor в Бэкенде", CommandInputMode.Explicit),
        )
        assertEquals(
            CommandParseResult.Parsed(CommandDraft.AddCard(
                title = "Обновить SDK в проекте API до пятницы",
                project = "App #1.0",
                deadlineExpression = "пятницы",
            )),
            parse("""Добавь «обновить SDK в проекте API до пятницы» #"App #1.0" до пятницы""", CommandInputMode.Explicit),
        )
    }

    @Test
    fun keepsArgumentsOfIncompleteCommandsAndReportsInvalidSyntax() {
        assertEquals(
            CommandParseResult.Incomplete(CommandDraft.AddCard(
                null, "Андроид", plannedWeek = PlannedWeek.Next, deadlineExpression = "пятницы",
            )),
            parse("Добавь в проект Андроид на следующую неделю до пятницы", CommandInputMode.Explicit),
        )
        assertEquals(
            CommandParseResult.Incomplete(CommandDraft.CompleteCard(null)),
            parse("Отметь выполненной.", CommandInputMode.Explicit),
        )
        assertEquals(CommandParseResult.Empty, parse(" \t", CommandInputMode.QuickAdd))
        assertEquals(CommandParseResult.Unsupported, parse("Удали все проекты", CommandInputMode.Explicit))
        assertEquals(CommandParseResult.Unsupported, parse("Создай метку", CommandInputMode.QuickAdd))
        assertEquals(
            CommandParseResult.Invalid(CommandSyntaxError.RepeatedArgument, CommandArgument.Project),
            parse("Добавь тест в проект Android #Backend", CommandInputMode.Explicit),
        )
        assertEquals(
            CommandParseResult.Invalid(CommandSyntaxError.ArgumentNotSupported, CommandArgument.Deadline),
            parse("Создай колонку Проверка до пятницы", CommandInputMode.Explicit),
        )
        assertEquals(
            CommandParseResult.Invalid(CommandSyntaxError.UnclosedQuote),
            parse("Добавь тест #«Assister Desktop", CommandInputMode.Explicit),
        )
        assertEquals(
            CommandParseResult.Invalid(CommandSyntaxError.MissingArgument, CommandArgument.Project),
            parse("Добавь тест в проект.", CommandInputMode.Explicit),
        )
        assertEquals(
            CommandParseResult.Invalid(CommandSyntaxError.MissingArgument, CommandArgument.Deadline),
            parse("Добавь тест до", CommandInputMode.Explicit),
        )
    }
}
