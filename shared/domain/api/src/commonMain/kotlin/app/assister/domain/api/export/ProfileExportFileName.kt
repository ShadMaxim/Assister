package app.assister.domain.api.export

import kotlinx.datetime.LocalDate

/** Имя файла выгрузки по умолчанию: `assister-export-ГГГГ-ММ-ДД.json`. */
fun profileExportFileName(date: LocalDate): String = "assister-export-$date.json"
