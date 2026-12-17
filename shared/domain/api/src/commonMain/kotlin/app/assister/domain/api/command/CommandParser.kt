package app.assister.domain.api.command

enum class CommandInputMode {
    /** Речь и поиск. Для команды требуется явный глагол. */
    Explicit,
    /** Быстрый ввод. Обычный текст становится черновиком карточки. */
    QuickAdd,
}

enum class PlannedWeek { Current, Next }

/** Вариант разбора оборота «в …» для проверки по списку проектов. */
data class PossibleProject(val name: String, val titleWithoutProject: String)

sealed interface CommandDraft {
    val title: String?
    val project: String?
    val possibleProject: PossibleProject?

    data class AddCard(
        override val title: String?,
        override val project: String? = null,
        val column: String? = null,
        val plannedWeek: PlannedWeek? = null,
        /** Текст после «до» для последующего расчёта даты в контексте аккаунта. */
        val deadlineExpression: String? = null,
        override val possibleProject: PossibleProject? = null,
    ) : CommandDraft

    data class CompleteCard(
        override val title: String?,
        override val project: String? = null,
        val column: String? = null,
        override val possibleProject: PossibleProject? = null,
    ) : CommandDraft

    data class CreateProject(override val title: String?) : CommandDraft {
        override val project: String? = null
        override val possibleProject: PossibleProject? = null
    }

    data class CreateColumn(
        override val title: String?,
        override val project: String? = null,
        override val possibleProject: PossibleProject? = null,
    ) : CommandDraft
}

enum class CommandArgument { Project, Column, PlannedWeek, Deadline }

enum class CommandSyntaxError {
    UnclosedQuote,
    MissingArgument,
    RepeatedArgument,
    ArgumentNotSupported,
    UnexpectedText,
}

/** Результат синтаксического разбора. Сопоставление имён и выполнение команды происходят после него. */
sealed interface CommandParseResult {
    /** Только запрос подтверждения, без автоматического выполнения. */
    data class ArchiveProject(val name: String) : CommandParseResult
    data object Empty : CommandParseResult
    data object Unsupported : CommandParseResult
    data class Parsed(val draft: CommandDraft) : CommandParseResult
    /** Требуется название новой карточки, существующей карточки или колонки. */
    data class Incomplete(val draft: CommandDraft) : CommandParseResult
    data class Invalid(val reason: CommandSyntaxError, val argument: CommandArgument? = null) : CommandParseResult
}
