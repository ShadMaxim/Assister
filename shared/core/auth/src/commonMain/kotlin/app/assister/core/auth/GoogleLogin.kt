package app.assister.core.auth

enum class GoogleLogin { Ready, Waiting, Cancelled, Failed, TimedOut }

/** Only the isolated desktop launcher supplies this transport. Null means user cancellation. */
interface GoogleTestTransport : AuthTransport {
    suspend fun authorize(): AuthResponse?
}
