package app.assister.domain.api.export

/** Системный выбор файла для выгрузки; `null` — пользователь отменил диалог. */
interface ExportFilePicker {
    suspend fun pick(suggestedName: String): String?
}
