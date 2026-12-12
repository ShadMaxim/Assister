package app.assister.core.platform

/** Файлы локального профиля. Пути абсолютные, каталог рабочей базы уже создан. */
interface AppDirectories {
    /** Рабочая база Room `assister-room.db`. */
    val databaseFile: String

    /** Изолированный файл для UUID аккаунта; существующий локальный путь не меняется. */
    fun cloudDatabaseFile(accountId: String): String

    /** База первого прототипа `assister.db`, которую переносят в Room; `null`, если на платформе её не бывает. */
    val prototypeFile: String?
}

/** Только канонический UUID может стать компонентом пути. */
fun cloudProfileDirectoryName(accountId: String): String {
    val normalized = accountId.lowercase()
    require(normalized.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")))
    return normalized
}
