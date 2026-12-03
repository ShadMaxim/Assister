package app.assister.core.files

/** Системный диалог выбора места для сохранения файла. */
interface FilePicker {
    /** Путь или `content://`-адрес выбранного места; `null` — пользователь отменил диалог. */
    suspend fun pickSaveLocation(suggestedName: String): String?
}
