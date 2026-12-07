package app.assister.data.trello

/** Колонка существующего проекта, доступная для сопоставления при импорте. */
data class TrelloTargetColumn(
    val id: String,
    val title: String,
)

/** Решение пользователя о том, куда импортировать список Trello. */
data class TrelloColumnMapping(
    val sourceListId: String,
    val targetColumnId: String,
)

/** Данные, которые экран должен показать до подтверждения импорта. */
data class TrelloImportPreview(
    val board: TrelloBoardImport,
    val diagnostics: List<TrelloImportDiagnostic>,
    val targetColumns: List<TrelloTargetColumn>,
    val suggestedMappings: List<TrelloColumnMapping>,
    val unmappedListIds: List<String>,
    val availableCommentCount: Int,
    val commentHistoryMayBeTruncated: Boolean,
) {
    val canImport: Boolean get() = diagnostics.none { it.severity == TrelloImportDiagnostic.Severity.Error }
}

/** Стабильная запись импорта. IDs не зависят от запуска и подходят для повторного импорта. */
data class TrelloImportRecord(
    val sourceId: String,
    val targetId: String,
)

data class TrelloImportPlan(
    val boardSourceId: String,
    val project: TrelloImportRecord,
    val columns: List<TrelloImportRecord>,
    val cards: List<TrelloImportRecord>,
    val mappings: List<TrelloColumnMapping>,
) {
    val importedCardCount: Int get() = cards.size
}

data class TrelloImportColumn(
    val id: String,
    val sourceId: String,
    val title: String,
    val targetColumnId: String,
)

data class TrelloImportCard(
    val id: String,
    val sourceId: String,
    val title: String,
    val description: String,
    val targetColumnId: String?,
    val isDone: Boolean,
    val deadline: String?,
    val labels: List<TrelloLabelImport>,
    val checklists: List<TrelloChecklistImport>,
    val comments: List<TrelloCommentImport>,
)

/** Полный снимок, который следующий слой может записать в Room одной операцией. */
data class TrelloImportSnapshot(
    val projectId: String,
    val projectName: String,
    val sourceBoardId: String,
    val columns: List<TrelloImportColumn>,
    val cards: List<TrelloImportCard>,
)

/**
 * Чистый слой предпросмотра импорта Trello.
 *
 * Никаких обращений к Room здесь нет: отмена, ошибка файла и повторный preview
 * не могут изменить пользовательские проекты. Запись в базу выполняет следующий
 * слой по [TrelloImportPlan].
 */
class TrelloImportPlanner {
    fun preview(
        result: TrelloParseResult,
        targetColumns: List<TrelloTargetColumn>,
    ): TrelloImportPreview? {
        val board = result.board ?: return null
        val targetsByName = targetColumns.groupBy { normalize(it.title) }
        val suggested = board.lists.mapNotNull { source ->
            targetsByName[normalize(source.name)]?.singleOrNull()?.let { target ->
                TrelloColumnMapping(source.sourceId, target.id)
            }
        }
        val mapped = suggested.mapTo(mutableSetOf()) { it.sourceListId }
        return TrelloImportPreview(
            board = board,
            diagnostics = result.diagnostics,
            targetColumns = targetColumns,
            suggestedMappings = suggested,
            unmappedListIds = board.lists.map { it.sourceId }.filterNot(mapped::contains),
            availableCommentCount = board.availableCommentCount,
            commentHistoryMayBeTruncated = board.commentHistoryMayBeTruncated,
        )
    }

    /** Возвращает null при неполном сопоставлении: запись не должна быть частичной. */
    fun plan(preview: TrelloImportPreview, mappings: List<TrelloColumnMapping>): TrelloImportPlan? {
        if (!preview.canImport) return null
        val sourceIds = preview.board.lists.map { it.sourceId }.toSet()
        val targetIds = preview.targetColumns.map { it.id }.toSet()
        val bySource = mappings.associateBy { it.sourceListId }
        if (bySource.keys != sourceIds || bySource.values.map { it.targetColumnId }.toSet().any { it !in targetIds }) return null
        if (bySource.size != mappings.size) return null

        val boardId = stableId("board", preview.board.sourceId)
        return TrelloImportPlan(
            boardSourceId = preview.board.sourceId,
            project = TrelloImportRecord(preview.board.sourceId, boardId),
            columns = preview.board.lists.map { TrelloImportRecord(it.sourceId, stableId("column", preview.board.sourceId, it.sourceId)) },
            cards = preview.board.cards.map { TrelloImportRecord(it.sourceId, stableId("card", preview.board.sourceId, it.sourceId)) },
            mappings = mappings.sortedBy { it.sourceListId },
        )
    }

    /** Материализует весь импорт, включая чек-листы и комментарии, без записи в базу. */
    fun snapshot(preview: TrelloImportPreview, plan: TrelloImportPlan): TrelloImportSnapshot? {
        if (plan.boardSourceId != preview.board.sourceId) return null
        val targetBySource = plan.mappings.associate { it.sourceListId to it.targetColumnId }
        if (targetBySource.keys != preview.board.lists.map { it.sourceId }.toSet()) return null
        val columnIds = plan.columns.associate { it.sourceId to it.targetId }
        return TrelloImportSnapshot(
            projectId = plan.project.targetId,
            projectName = preview.board.name,
            sourceBoardId = preview.board.sourceId,
            columns = preview.board.lists.map { list ->
                TrelloImportColumn(
                    id = columnIds.getValue(list.sourceId),
                    sourceId = list.sourceId,
                    title = list.name,
                    targetColumnId = targetBySource.getValue(list.sourceId),
                )
            },
            cards = preview.board.cards.map { card ->
                TrelloImportCard(
                    id = plan.cards.first { it.sourceId == card.sourceId }.targetId,
                    sourceId = card.sourceId,
                    title = card.name,
                    description = card.description,
                    targetColumnId = card.sourceListId?.let(targetBySource::get),
                    isDone = card.dueComplete,
                    deadline = card.due,
                    labels = card.labels,
                    checklists = card.checklists,
                    comments = card.comments,
                )
            },
        )
    }

    private fun normalize(value: String): String = value.trim().lowercase()

    private fun stableId(kind: String, vararg parts: String): String =
        "trello:$kind:" + parts.joinToString(":") { it.trim() }
}
