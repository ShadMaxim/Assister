package app.assister.core.platform

/** Операционная система, на которой запущено приложение. Внедряется через граф, а не читается из `os.name`. */
enum class HostOs { MacOs, Windows, Linux, Android }
