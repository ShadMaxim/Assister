package app.assister.domain.api.command

/** Одна строка предпросмотра голосовой пачки. */
data class VoiceBatchRow(
    val id: Int,
    val text: String,
    val draft: CommandDraft.AddCard?,
    val selected: Boolean = true,
    val error: String? = null,
    val title: String = draft?.title.orEmpty(),
    val project: String = draft?.project.orEmpty(),
    val column: String = draft?.column.orEmpty(),
)

fun VoiceBatchRow.effectiveDraft(): CommandDraft.AddCard? = draft?.copy(
    title = title.trim().takeIf(String::isNotEmpty),
    project = project.trim().takeIf(String::isNotEmpty),
    column = column.trim().takeIf(String::isNotEmpty),
)
