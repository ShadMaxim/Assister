package app.assister.domain.impl.command

import app.assister.domain.api.command.CommandArgument
import app.assister.domain.api.command.CommandDraft
import app.assister.domain.api.command.CommandInputMode
import app.assister.domain.api.command.CommandParseResult
import app.assister.domain.api.command.CommandSyntaxError
import app.assister.domain.api.command.ParseCommandUseCase
import app.assister.domain.api.command.PlannedWeek
import app.assister.domain.api.command.PossibleProject
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

private const val CREATE = "(?:создай|создать|добавь|добавить)"
private const val END = """(?=\s|$|[.,;:!?])"""
private val archivePrefix = Regex("""^(?:удали(?:ть)?|архивируй|заархивируй)\s+проект$END""", RegexOption.IGNORE_CASE)
private val moveToArchive = Regex("""^перемести(?:ть)?\s+проект(?:\s+(.+?))?\s+в\s+архив$""", RegexOption.IGNORE_CASE)
private val projectPrefix = Regex("""^$CREATE\s+(?:новый\s+)?проект$END""", RegexOption.IGNORE_CASE)
private val columnPrefix = Regex("""^$CREATE\s+(?:новую\s+)?колонку$END""", RegexOption.IGNORE_CASE)
private val completePrefix = Regex(
    pattern = """^(?:(?:отметь|отметить)(?:\s+задачу)?\s+(?:как\s+)?выполнен(?:ной|ную|ным|о)|заверши(?:ть)?|закрой|закрыть)(?:\s+задачу)?$END""",
    option = RegexOption.IGNORE_CASE,
)
private val simpleAddPrefix = Regex("""^(добавь|добавить)$END""", RegexOption.IGNORE_CASE)
private val addPrefix = Regex("""^(?:$CREATE\s+(?:новую\s+)?задачу|добавь|добавить)$END""", RegexOption.IGNORE_CASE)
private val reservedVerb = Regex("""^(добавь|отметь|создай)$END""", RegexOption.IGNORE_CASE)

// «До» становится аргументом перед числом или известным словом даты. В остальных случаях оно остаётся в заголовке.
private const val DEADLINE_START = """(?:\d|(?:сегодня|завтра|послезавтра|понедельника|вторника|среды|четверга|пятницы|субботы|воскресенья)(?=\s|$|[.,;!?]))"""
internal val argumentMarker = Regex(
    pattern = """(?<!\S)(?:(?<project>#|в\s+проект(?:е)?(?=\s|$|[.,;!?]$))""" +
        """|(?<column>в\s+колонк[уе](?=\s|$|[.,;!?]$))""" +
        """|(?<week>на\s+(?:эту|текущую|следующую)\s+неделю)(?=\s|$|[.,;!?])""" +
        """|(?<deadline>до)(?=\s+$DEADLINE_START|$|[.,;!?]$))""",
    option = RegexOption.IGNORE_CASE,
)
private val possibleProjectMarker = Regex("""(?<!\S)в(?=\s)""", RegexOption.IGNORE_CASE)

@ContributesBinding(AppScope::class)
class DefaultParseCommandUseCase : ParseCommandUseCase {
    override fun invoke(text: String, mode: CommandInputMode): CommandParseResult {
        val input = text.trim()
        if (input.isEmpty()) return CommandParseResult.Empty

        val phrase = input.trimEnd('.', '!', '?').trimEnd()
        val archive = archivePrefix.find(phrase)
        val move = moveToArchive.matchEntire(phrase)
        if (archive != null || move != null) {
            if (mode != CommandInputMode.Explicit) return CommandParseResult.Unsupported
            val name = if (archive != null) phrase.drop(archive.value.length).trim() else move!!.groupValues[1]
            if (maskQuotes(name) == null) return CommandParseResult.Invalid(CommandSyntaxError.UnclosedQuote)
            return CommandParseResult.ArchiveProject(name.unquote().trim())
        }

        val projectMatch = projectPrefix.find(input)
        if (projectMatch != null) {
            val name = input.drop(projectMatch.value.length).trimStart { it in ".,;:!?" }.trim()
            if (maskQuotes(name) == null) return CommandParseResult.Invalid(CommandSyntaxError.UnclosedQuote)
            val draft = CommandDraft.CreateProject(name.argumentText()?.takeIf { it.isNotBlank() }?.let(Action.AddCard::title))
            return if (draft.title == null) CommandParseResult.Incomplete(draft) else CommandParseResult.Parsed(draft)
        }
        val column = columnPrefix.find(input)
        val completion = completePrefix.find(input)
        val add = addPrefix.find(input)?.takeUnless {
            it.value.contains(' ') && input.drop(it.value.length).trim().let { rest ->
                rest.isBlank() || argumentMarker.find(rest)?.range?.first == 0
            } && input.startsWith("добав", ignoreCase = true)
        } ?: simpleAddPrefix.find(input)
        val prefix = column ?: completion ?: add
        val action = when {
            column != null -> Action.CreateColumn
            completion != null -> Action.CompleteCard
            add != null -> Action.AddCard
            mode == CommandInputMode.QuickAdd && !reservedVerb.containsMatchIn(input) -> Action.AddCard
            else -> return CommandParseResult.Unsupported
        }
        val body = if (prefix == null) input else input.substring(prefix.range.last + 1).trimStart { it in ".,;:!?" }.trimStart()
        val masked = maskQuotes(body) ?: return CommandParseResult.Invalid(CommandSyntaxError.UnclosedQuote)
        val markers = argumentMarker.findAll(masked).toList()

        var week: PlannedWeek? = null
        val arguments = mutableMapOf<CommandArgument, String>()
        for ((index, marker) in markers.withIndex()) {
            val kind = marker.argument()
            if (!action.accepts(kind)) return CommandParseResult.Invalid(CommandSyntaxError.ArgumentNotSupported, kind)
            if (kind in arguments || kind == CommandArgument.PlannedWeek && week != null) {
                return CommandParseResult.Invalid(CommandSyntaxError.RepeatedArgument, kind)
            }
            val end = markers.getOrNull(index + 1)?.range?.first ?: body.length
            val remainder = body.substring(marker.range.last + 1, end).argumentText()
            if (kind == CommandArgument.PlannedWeek) {
                if (remainder != null) return CommandParseResult.Invalid(CommandSyntaxError.UnexpectedText, kind)
                week = if (marker.value.contains("следующую", ignoreCase = true)) PlannedWeek.Next else PlannedWeek.Current
            } else {
                arguments[kind] = remainder ?: return CommandParseResult.Invalid(CommandSyntaxError.MissingArgument, kind)
            }
        }

        val titleEnd = markers.firstOrNull()?.range?.first ?: body.length
        val titleSource = body.substring(0, titleEnd).trim().let {
            if (markers.isEmpty()) it else it.trimEnd(',', ';').trimEnd()
        }
        val title = titleSource.unquote().takeIf(String::isNotBlank)?.let(action::title)
        val project = arguments[CommandArgument.Project]
        val possibleProject = if (project == null && title != null) {
            possibleProject(action, titleSource, masked.substring(0, titleSource.length))
        } else null
        val draft = when (action) {
            Action.AddCard -> CommandDraft.AddCard(title, project, arguments[CommandArgument.Column], week, arguments[CommandArgument.Deadline], possibleProject)
            Action.CompleteCard -> CommandDraft.CompleteCard(title, project, arguments[CommandArgument.Column], possibleProject)
            Action.CreateColumn -> CommandDraft.CreateColumn(title, project, possibleProject)
        }
        return if (title == null) CommandParseResult.Incomplete(draft) else CommandParseResult.Parsed(draft)
    }

    private enum class Action {
        AddCard, CompleteCard, CreateColumn;

        fun accepts(argument: CommandArgument): Boolean = when (argument) {
            CommandArgument.Project -> true
            CommandArgument.Column -> this != CreateColumn
            CommandArgument.PlannedWeek, CommandArgument.Deadline -> this == AddCard
        }

        // Для новых карточек и колонок оформляем начало русского заголовка как в T08.
        fun title(value: String): String = if (this == CompleteCard) value else value.replaceFirstChar {
            if (it in 'а'..'я' || it == 'ё') it.titlecase() else it.toString()
        }
    }

    private fun MatchResult.argument(): CommandArgument = when {
        groups["project"] != null -> CommandArgument.Project
        groups["column"] != null -> CommandArgument.Column
        groups["week"] != null -> CommandArgument.PlannedWeek
        else -> CommandArgument.Deadline
    }

    private fun possibleProject(action: Action, title: String, masked: String): PossibleProject? {
        val marker = possibleProjectMarker.findAll(masked).lastOrNull() ?: return null
        val before = title.substring(0, marker.range.first).trim().unquote()
        val name = title.substring(marker.range.last + 1).argumentText()
        if (before.isBlank() || name == null) return null
        return PossibleProject(name, action.title(before))
    }

    private fun String.argumentText(): String? =
        trim().trimEnd('.', ',', ';', '!', '?').trimEnd().unquote().takeIf(String::isNotBlank)

    private fun String.unquote(): String {
        val closer = firstOrNull()?.let(::quoteCloser) ?: return this
        if (indexOf(closer, startIndex = 1) != lastIndex || length < 2) return this
        return substring(1, lastIndex).trim()
    }

}

/** Скрывает содержимое кавычек, сохраняя исходные позиции для выделения значений. */
internal fun maskQuotes(text: String): String? {
    val masked = text.toCharArray()
    var closing: Char? = null
    for ((index, char) in text.withIndex()) {
        if (closing != null) {
            masked[index] = '\u0000'
            if (char == closing) closing = null
        } else if (index == 0 || text[index - 1].isWhitespace() || text[index - 1] == '#') {
            closing = quoteCloser(char)
            if (closing != null) masked[index] = '\u0000'
        }
    }
    return if (closing == null) masked.concatToString() else null
}


private fun quoteCloser(opening: Char): Char? = when (opening) {
    '"' -> '"'
    '«' -> '»'
    '“' -> '”'
    else -> null
}
