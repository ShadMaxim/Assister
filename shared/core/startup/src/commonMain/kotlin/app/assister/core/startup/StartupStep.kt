package app.assister.core.startup

/**
 * Шаг подготовки профиля при запуске приложения. Модули добавляют шаги через
 * `@ContributesIntoSet(AppScope::class)`, а [AppStartup] выполняет их по [order].
 */
interface StartupStep {
    /** Название для лога. */
    val name: String

    /** Место в последовательности — константа из [StartupOrder]. */
    val order: Int

    /** Фоновый шаг не задерживает показ интерфейса. */
    val runsInBackground: Boolean get() = false

    /** Долгоживущий фоновый монитор запускается после обычных шагов и не блокирует другие мониторы. */
    val ongoing: Boolean get() = false

    /** Выполняет шаг и возвращает краткий итог для лога. Шаг должен быть безопасен при повторе. */
    suspend fun run(): String
}
