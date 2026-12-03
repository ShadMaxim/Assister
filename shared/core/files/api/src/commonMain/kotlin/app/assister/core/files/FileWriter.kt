package app.assister.core.files

/** Записывает файл целиком или не оставляет следов: при сбое целевой файл остаётся прежним. */
interface FileWriter {
    suspend fun writeText(path: String, content: String)
}
