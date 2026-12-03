package app.assister.core.platform

/** Файлы локального профиля. Пути абсолютные, каталог рабочей базы уже создан. */
interface AppDirectories {
    /** Рабочая база Room `assister-room.db`. */
    val databaseFile: String

    /** База первого прототипа `assister.db`, которую переносят в Room; `null`, если на платформе её не бывает. */
    val prototypeFile: String?
}
