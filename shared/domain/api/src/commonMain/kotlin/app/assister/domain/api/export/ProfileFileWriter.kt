package app.assister.domain.api.export

/** Записывает выгрузку целиком или не оставляет следов: при сбое целевой файл остаётся прежним. */
interface ProfileFileWriter {
    suspend fun write(path: String, content: String)
}
