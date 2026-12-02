package app.assister.domain.api.usecase

import app.assister.domain.api.export.ExportProfileResult

/** Выгружает профиль в JSON-файл по пути [destinationPath]; не меняет данные приложения. */
interface ExportProfileUseCase {
    suspend operator fun invoke(destinationPath: String): ExportProfileResult
}
