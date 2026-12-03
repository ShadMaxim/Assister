package app.assister.core.platform

/** Сведения об установленной сборке приложения. */
interface AppInfo {
    /** Версия пакета или `dev` при запуске из Gradle и IDE. */
    val version: String
}
