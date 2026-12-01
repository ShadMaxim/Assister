package app.assister.domain.api.command

fun interface ParseCommandUseCase {
    operator fun invoke(text: String, mode: CommandInputMode): CommandParseResult
}
