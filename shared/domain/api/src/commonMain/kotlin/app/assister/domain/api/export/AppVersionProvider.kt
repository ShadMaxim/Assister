package app.assister.domain.api.export

fun interface AppVersionProvider {
    fun version(): String
}
