package app.assister.domain.api.command

fun interface ResolveCommandDatesUseCase {
    operator fun invoke(draft: CommandDraft.AddCard): CommandDates
}
