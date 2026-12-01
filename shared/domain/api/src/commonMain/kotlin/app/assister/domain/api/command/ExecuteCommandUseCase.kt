package app.assister.domain.api.command

fun interface ExecuteCommandUseCase {
    suspend operator fun invoke(request: CommandExecutionRequest): CommandExecutionResult
}
