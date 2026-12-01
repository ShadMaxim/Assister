package app.assister.domain.api.command

enum class CommandTokenKind { Project, Date }

/** Диапазон текста быстрого ввода, распознанный как параметр: [start] включительно, [end] исключительно. */
data class CommandToken(val kind: CommandTokenKind, val start: Int, val end: Int)

/** Находит параметры команды для подсветки в поле ввода. Не меняет текст и не обращается к данным. */
fun interface HighlightCommandUseCase {
    operator fun invoke(text: String): List<CommandToken>
}
