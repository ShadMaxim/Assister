package app.assister.data.board

import app.assister.core.database.DatabaseProfile
import app.assister.core.database.dao.BoardDao
import app.assister.core.database.dao.CardClosingUpdate
import app.assister.core.database.dao.WeekClosingSnapshot
import app.assister.core.database.dao.WeekClosingWrite
import app.assister.core.database.entity.WeekSummaryCardEntity
import app.assister.core.database.entity.ClosedWeekEntity
import app.assister.core.database.entity.ClosedWeekProjectEntity
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.api.model.week.PendingWeekSummary
import app.assister.domain.api.model.week.PendingSummaryProject
import app.assister.domain.api.model.week.PendingSummaryCard
import app.assister.domain.api.model.week.ClosingCard
import app.assister.domain.api.model.week.ClosingColumn
import app.assister.domain.api.model.week.ClosingProject
import app.assister.domain.api.model.week.WeekClosingInput
import app.assister.domain.api.model.week.WeekClosingResult
import app.assister.domain.api.model.week.WeekClosingSummary
import app.assister.core.database.dao.CommentDao
import app.assister.core.database.entity.CardCommentEntity
import app.assister.domain.api.model.CardComment
import app.assister.domain.api.model.CardCommentId
import app.assister.core.database.dao.CardLinkDao
import app.assister.domain.api.link.isValidWebAddress
import app.assister.domain.api.model.CardLink
import app.assister.domain.api.model.CardLinkId
import app.assister.core.database.dao.LabelDao
import app.assister.domain.api.model.Label
import app.assister.domain.api.model.LabelId
import app.assister.core.database.dao.ChecklistDao
import app.assister.core.database.entity.ChecklistItemEntity
import app.assister.domain.api.model.ChecklistItem
import app.assister.domain.api.model.ChecklistItemId
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.ColumnKindValue
import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import app.assister.core.database.entity.SyncQueueEntity
import app.assister.core.database.entity.ProjectEntity
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.InboxColumn
import app.assister.domain.api.model.InboxDeadlineChange
import app.assister.domain.api.model.UndoAction
import app.assister.domain.api.model.UndoKind
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.model.BoardColumn
import app.assister.domain.api.model.Card
import app.assister.domain.api.model.CardChange
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.command.CommandCardCreation
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.core.database.search.SearchText
import app.assister.domain.api.model.SearchHit
import app.assister.domain.api.model.SearchMoveTarget
import app.assister.domain.api.model.SearchTarget
import app.assister.domain.api.model.ProjectColor
import app.assister.domain.api.repository.BoardRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.plus
import app.assister.domain.api.model.week.ArchivedWeek
import app.assister.domain.api.model.week.ArchivedWeekCard
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.ExperimentalCoroutinesApi

/**
 * [BoardRepository] на Room. Каждая запись идёт одной транзакцией вместе с операцией
 * в журнале истории. Транспортная очередь хранится отдельно.
 */
@ContributesBinding(AppScope::class)
class RoomBoardRepository(
    private val dao: BoardDao,
    private val clock: Clock,
    private val checklistDao: ChecklistDao,
    private val labelDao: LabelDao,
    private val cardLinkDao: CardLinkDao,
    private val commentDao: CommentDao,
    private val profile: DatabaseProfile = DatabaseProfile.Local,
) : BoardRepository {
    private val queue = BoardQueue(dao, profile)


    override fun observeLatestUndo(): Flow<UndoAction?> = dao.observeLatestUndoDisplay().map { row ->
        row?.let { display ->
            val action = display.action
            val kind = when (action.kind) { "move" -> UndoKind.Move; "status" -> UndoKind.Status; "delete" -> UndoKind.Delete; "create" -> UndoKind.Create; "voice_create" -> UndoKind.VoiceCreate; else -> null }
            kind?.let { value -> UndoAction(action.id, CardId(action.cardId), value, display.title, display.project, display.column, action.expectedDone.takeIf { value == UndoKind.Status }) }
        }
    }

    override suspend fun undoAction(id: Long): UndoResult = queue.write {
        when (dao.undoAction(id, clock.now().toEpochMilliseconds())) {
            "applied" -> UndoResult.Applied
            "already_undone" -> UndoResult.AlreadyUndone
            "conflict" -> UndoResult.Conflict("Карточка или её прежнее место изменились после действия.")
            else -> UndoResult.Unavailable("Карточка, проект или прежняя колонка недоступны.")
        }
    }

    override suspend fun addVoiceCard(columnId: ColumnId, title: String): CardId? = queue.write {
        val value = title.trim()
        if (value.isEmpty()) return@write null
        val id = newId()
        return@write if (dao.addVoiceCard(id, columnId.value, value, clock.now().toEpochMilliseconds(), SortKeys::after)) CardId(id) else null
    }

    override suspend fun setCardWeeklyRecurrence(cardId: CardId, enabled: Boolean): Boolean = queue.write {
        dao.setCardWeeklyRecurrence(cardId.value, enabled, clock.now().toEpochMilliseconds())
    }

    override suspend fun materializeRecurringCards(weekStart: LocalDate): Int =
        queue.compound { scope ->
            if (scope == null) dao.materializeRecurringCards(weekStart.toString(), clock.now().toEpochMilliseconds())
            else recurringPackets(weekStart, scope.first, scope.second)
        }

    /** Internal seam: the local instance and its immutable upload packet commit together. */
    internal suspend fun materializeRecurringCardsWithSyncPackets(
        weekStart: LocalDate, accountId: String, workspaceId: String,
    ): Int {
        val account = Uuid.parse(accountId).toString()
        val workspace = Uuid.parse(workspaceId).toString()
        return recurringPackets(weekStart, account, workspace)
    }

    private suspend fun recurringPackets(weekStart: LocalDate, account: String, workspace: String): Int {
        require(weekStart.year in 1..9999 && weekStart.dayOfWeek.isoDayNumber == 1)
        val now = clock.now().toEpochMilliseconds()
        return dao.materializeRecurringCards(weekStart.toString(), now) { card, items ->
            val operationId = newId()
            val body = buildJsonObject {
                put("rpc", "y01_create_recurring_instance")
                put("params", buildJsonObject {
                    put("p_workspace", workspace)
                    put("p_operation", operationId)
                    put("p_template", checkNotNull(card.recurrenceId))
                    put("p_week", checkNotNull(card.recurrenceWeekStart))
                    put("p_snapshot", buildJsonObject {
                        put("id", card.id)
                        put("column_id", checkNotNull(card.columnId))
                        put("title", card.title)
                        put("description", card.description)
                        put("sort_key", card.sortKey)
                        put("deadline", card.deadline)
                        put("deadline_time", card.deadlineTime)
                        put("source", card.source)
                        put("created_at", card.createdAt)
                    })
                    putJsonArray("p_items") {
                        items.forEach { item -> add(buildJsonObject {
                            put("id", item.id)
                            put("title", item.title)
                            put("sort_key", item.sortKey)
                        }) }
                    }
                })
            }
            SyncQueueEntity(
                operationId = operationId,
                accountId = account,
                workspaceId = workspace,
                protocolVersion = 1,
                payload = body.toString(),
                state = "pending",
                createdAt = now,
            )
        }
    }

    override fun observeProjects(): Flow<List<Project>> =
        dao.observeProjects().map { projects -> projects.map { it.toProject() } }

    override fun observeArchivedProjects(): Flow<List<Project>> =
        dao.observeArchivedProjects().map { projects -> projects.map { it.toProject() } }

    override fun observeArchivedWeeks(projectId: ProjectId): Flow<List<ArchivedWeek>> =
        combine(dao.observeArchivedWeeks(projectId.value), dao.observeClosedWeekProjects(projectId.value)) { weeks, summaries ->
            val byDate = summaries.associateBy { it.weekStart }
            weeks.map { week ->
                val start = LocalDate.parse(week.weekStart)
                val summary = byDate[week.weekStart]
                ArchivedWeek(start, start.plus(DatePeriod(days = 6)), summary?.archived ?: 0, summary?.carried ?: 0, summary?.raised ?: 0)
            }
        }

    override fun observeInboxArchivedWeeks(): Flow<List<ArchivedWeek>> =
        dao.observeInboxArchivedWeeks().map { weeks ->
            weeks.map { week ->
                val start = LocalDate.parse(week.weekStart)
                ArchivedWeek(start, start.plus(DatePeriod(days = 6)), week.inboxArchived, 0, 0)
            }
        }

    override fun observeInboxArchivedWeekCards(weekStart: LocalDate): Flow<List<ArchivedWeekCard>> =
        dao.observeInboxArchivedWeekCards(weekStart.toString()).map { cards ->
            cards.map { ArchivedWeekCard(CardId(it.id), it.title, it.description, it.deadline?.let(LocalDate::parse), it.carryCount, it.doneAt?.let(Instant::fromEpochMilliseconds)) }
        }

    override suspend fun returnArchivedCard(cardId: CardId): app.assister.domain.api.model.week.ReturnArchivedCardResult =
        queue.compound { returnArchivedCardInternal(cardId, it) }

    /** Internal seam: a returned card and its upload packet commit or roll back together. */
    internal suspend fun returnArchivedCardWithSyncPacket(
        cardId: CardId, accountId: String, workspaceId: String,
    ): app.assister.domain.api.model.week.ReturnArchivedCardResult {
        val account = Uuid.parse(accountId).toString()
        val workspace = Uuid.parse(workspaceId).toString()
        return returnArchivedCardInternal(cardId, account to workspace)
    }

    private suspend fun returnArchivedCardInternal(
        cardId: CardId, scope: Pair<String, String>?,
    ): app.assister.domain.api.model.week.ReturnArchivedCardResult {
        val now = clock.now().toEpochMilliseconds()
        val result = dao.returnArchivedCard(
            cardId = cardId.value,
            now = now,
            keyAfter = SortKeys::after,
            syncPacket = scope?.let { (account, workspace) ->
                { card, target, key ->
                    val operationId = newId()
                    val expectedWeek = checkNotNull(card.archivedWeekStart)
                    val week = LocalDate.parse(expectedWeek)
                    require(week.year in 1..9999 && week.dayOfWeek.isoDayNumber == 1 && week.toString() == expectedWeek)
                    val body = buildJsonObject {
                        put("rpc", "y01_return_archived_card")
                        put("params", buildJsonObject {
                            put("p_workspace", workspace)
                            put("p_operation", operationId)
                            put("p_card", card.id)
                            put("p_expected_week", expectedWeek)
                            put("p_target", target)
                            put("p_sort_key", key)
                        })
                    }
                    SyncQueueEntity(
                        operationId = operationId,
                        accountId = account,
                        workspaceId = workspace,
                        protocolVersion = 1,
                        payload = body.toString(),
                        state = "pending",
                        createdAt = now,
                    )
                }
            },
        )
        return when (result) {
            "returned" -> app.assister.domain.api.model.week.ReturnArchivedCardResult.Returned
            "already_returned" -> app.assister.domain.api.model.week.ReturnArchivedCardResult.AlreadyReturned
            "project_archived" -> app.assister.domain.api.model.week.ReturnArchivedCardResult.ProjectArchived
            else -> app.assister.domain.api.model.week.ReturnArchivedCardResult.Unavailable
        }
    }

    override fun observeArchivedWeekCards(projectId: ProjectId, weekStart: LocalDate): Flow<List<ArchivedWeekCard>> =
        dao.observeArchivedWeekCards(projectId.value, weekStart.toString()).map { cards ->
            cards.map { ArchivedWeekCard(CardId(it.id), it.title, it.description, it.deadline?.let(LocalDate::parse), it.carryCount, it.doneAt?.let(Instant::fromEpochMilliseconds)) }
        }

    override fun observeBoard(projectId: ProjectId): Flow<Board?> =
        combine(
            flow = combine(
                flow = dao.observeProject(projectId.value),
                flow2 = dao.observeColumns(projectId.value),
                flow3 = dao.observeCards(projectId.value),
                flow4 = checklistDao.observeProjectItems(projectId.value),
                flow5 = combine(dao.observeProjectCardHistory(projectId.value), dao.observeAllColumns()) { ops, all -> ops to all },
                transform = { project, columns, cards, checklist, (ops, all) ->
                project?.let {
                    val history = CardHistory.build(ops, all.associate { column -> column.id to column.title }, cards.associate { card -> card.id to card.createdAt })
                    toBoard(it, columns, cards, checklist, history)
                }
            },
            ),
            flow2 = labelDao.observeLabels(),
            flow3 = labelDao.observeProjectLinks(projectId.value),
            flow4 = cardLinkDao.observeProjectLinks(projectId.value),
            flow5 = commentDao.observeProjectComments(projectId.value),
            transform = { board, labels, links, cardLinks, comments ->
                board?.copy(labels = labels.map { Label(LabelId(it.id), it.name) }, columns = board.columns.map { column ->
                    column.copy(cards = column.cards.map { card -> card.copy(labelIds = links.filter { it.cardId == card.id.value }.map { LabelId(it.labelId) },
                        links = cardLinks.filter { it.cardId == card.id.value }.map { CardLink(CardLinkId(it.id), it.title, it.url) },
                        comments = comments.filter { it.cardId == card.id.value }.map { CardComment(CardCommentId(it.id), it.text, it.authorId, Instant.fromEpochMilliseconds(it.createdAt)) }) })
                })
            },
        )

    override suspend fun createProject(name: String, color: ProjectColor, isPinned: Boolean): ProjectId = queue.write {
        val now = clock.now().toEpochMilliseconds()
        val project = ProjectEntity(
            id = newId(),
            name = name,
            sortKey = SortKeys.after(dao.lastProjectSortKey()),
            isPinned = isPinned,
            color = color.name.lowercase(),
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
        )
        val columns = SYSTEM_COLUMNS.zip(SortKeys.sequence(SYSTEM_COLUMNS.size)) { (title, kind), sortKey ->
            ColumnEntity(
                id = newId(),
                projectId = project.id,
                title = title,
                kind = kind,
                sortKey = sortKey,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            )
        }
        val operations = listOf(
            createOperation(EntityType.PROJECT, project.id, name, now),
            projectOperation(ProjectId(project.id), "color", project.color, now),
            projectOperation(ProjectId(project.id), "is_pinned", isPinned.toString(), now),
        ) +
            columns.map { createOperation(EntityType.COLUMN, it.id, it.title, now) }
        dao.createProject(project, columns, operations)
        return@write ProjectId(project.id)
    }

    override suspend fun deleteArchivedProject(projectId: ProjectId): Boolean = queue.write {
        val now = clock.now().toEpochMilliseconds()
        val operation = OperationEntity(
            id = newId(),
            entityType = EntityType.PROJECT,
            entityId = projectId.value,
            action = OperationAction.DELETE,
            field = null,
            value = null,
            createdAt = now,
            syncedAt = null,
        )
        return@write dao.deleteArchivedProject(projectId.value, now, operation)
    }

    override suspend fun archiveProject(projectId: ProjectId) = queue.write {
        val now = clock.now().toEpochMilliseconds()
        dao.setProjectArchive(projectId.value, now, now, projectOperation(projectId, "archived_at", now.toString(), now))
    }

    override suspend fun restoreProject(projectId: ProjectId) = queue.write {
        val now = clock.now().toEpochMilliseconds()
        dao.setProjectArchive(projectId.value, null, now, projectOperation(projectId, "archived_at", null, now))
    }

    override suspend fun setProjectColor(projectId: ProjectId, color: ProjectColor) = queue.write {
        val now = clock.now().toEpochMilliseconds()
        val value = color.name.lowercase()
        dao.setProjectColor(projectId.value, value, now, projectOperation(projectId, "color", value, now))
    }

    override suspend fun setProjectPinned(projectId: ProjectId, isPinned: Boolean) = queue.write {
        val now = clock.now().toEpochMilliseconds()
        dao.setProjectPinned(projectId.value, isPinned, now, projectOperation(projectId, "is_pinned", isPinned.toString(), now))
    }

    override suspend fun addInboxCard(title: String, source: app.assister.domain.api.model.CardSource): CardId? = queue.write {
        val value = title.trim()
        if (value.isEmpty()) return@write null
        val stored = if (source == app.assister.domain.api.model.CardSource.Voice) app.assister.core.database.entity.CardSourceValue.VOICE
        else app.assister.core.database.entity.CardSourceValue.MANUAL
        return@write dao.addInboxCard(newId(), value, stored, clock.now().toEpochMilliseconds(), SortKeys::after)?.let { CardId(it.id) }
    }

    override fun observeInbox(): Flow<List<app.assister.domain.api.model.InboxCard>> = dao.observeInbox().map { cards -> cards.map { it.toInboxCard() } }

    override fun observeInboxArchive(): Flow<List<app.assister.domain.api.model.InboxCard>> = dao.observeInboxArchive().map { cards -> cards.map { it.toInboxCard() } }

    override fun observeInboxColumns(projectId: ProjectId): Flow<List<InboxColumn>> =
        dao.observeColumns(projectId.value, includeArchivedProject = false).map { columns ->
            columns.map { InboxColumn(ColumnId(it.id), it.title, it.kind.toColumnKind()) }
        }

    override suspend fun setInboxCardDeadline(cardId: CardId, deadline: LocalDate?): Boolean = queue.write {
        dao.setInboxCardDeadline(cardId.value, deadline?.toString(), clock.now().toEpochMilliseconds())
    }

    override suspend fun setInboxCardDeadlineWithTime(cardId: CardId, deadline: LocalDate?, time: kotlinx.datetime.LocalTime?): Boolean = queue.write {
        require(deadline != null || time == null)
        return@write dao.setInboxCardDeadlineWithTime(cardId.value, deadline?.toString(), time?.toString(), clock.now().toEpochMilliseconds())
    }

    override suspend fun moveInboxCard(
        cardId: CardId,
        projectId: ProjectId,
        columnId: ColumnId,
        deadline: InboxDeadlineChange,
    ): Long? = queue.write(inboxDeadline = deadline is InboxDeadlineChange.Set) {
        dao.moveInboxCard(
            cardId = cardId.value,
            projectId = projectId.value,
            columnId = columnId.value,
            updateDeadline = deadline is InboxDeadlineChange.Set,
            deadline = (deadline as? InboxDeadlineChange.Set)?.date?.toString(),
            deadlineTime = (deadline as? InboxDeadlineChange.Set)?.time?.toString(),
            now = clock.now().toEpochMilliseconds(),
            nextKey = SortKeys::after,
        )
    }

    private fun CardEntity.toInboxCard() = app.assister.domain.api.model.InboxCard(
        id = CardId(id),
        title = title,
        isDone = isDone,
        createdAt = Instant.fromEpochMilliseconds(createdAt),
        doneAt = doneAt?.let(Instant::fromEpochMilliseconds),
        source = if (source == app.assister.core.database.entity.CardSourceValue.VOICE) app.assister.domain.api.model.CardSource.Voice else app.assister.domain.api.model.CardSource.Manual,
        archivedWeekStart = archivedWeekStart?.let(LocalDate::parse),
        deadline = deadline?.let(LocalDate::parse),
        deadlineTime = deadlineTime?.let(kotlinx.datetime.LocalTime::parse),
    )

    override fun observeMyWeek(): Flow<List<app.assister.domain.api.model.MyWeekGroup>> = dao.observeMyWeek().map { rows ->
        // Строки уже упорядочены по проекту и доске; группы идут в порядке первого появления проекта.
        rows.groupBy { it.projectId }.values.map { group ->
            val first = group.first()
            app.assister.domain.api.model.MyWeekGroup(
                projectId = ProjectId(first.projectId),
                projectName = first.projectName,
                projectColor = ProjectColor.entries.firstOrNull { it.name.equals(first.projectColor, ignoreCase = true) } ?: ProjectColor.Green,
                cards = group.map { row ->
                    app.assister.domain.api.model.MyWeekCard(
                        id = CardId(row.cardId),
                        projectId = ProjectId(row.projectId),
                        title = row.title,
                        isDone = row.isDone,
                        deadline = row.deadline?.let(LocalDate::parse),
                        checklistDone = row.checklistDone,
                        checklistTotal = row.checklistTotal,
                        commentCount = row.commentCount,
                        carryCount = row.carryCount,
                        deadlineTime = row.deadlineTime?.let(kotlinx.datetime.LocalTime::parse),
                    )
                },
            )
        }
    }

    override suspend fun search(query: String): List<SearchHit> {
        val match = SearchText.matchQuery(query) ?: return emptyList()
        val queryTerms = SearchText.terms(query)
        val prefixes = queryTerms.split(' ')
        // Порядок S01: точное совпадение названия, затем начало названия, затем остальное; внутри — название и ID.
        fun rank(titleTerms: String) = when {
            titleTerms == queryTerms -> 0
            titleTerms.startsWith(queryTerms) -> 1
            else -> 2
        }
        val projects = dao.searchProjects(match).map { row ->
            val id = ProjectId(row.project.id)
            val archived = row.project.archivedAt != null
            row.titleTerms to SearchHit.ProjectHit(
                projectId = id,
                title = row.project.name,
                color = row.project.color.toProjectColor(),
                isArchived = archived,
                matchRank = rank(row.titleTerms),
                target = if (archived) SearchTarget.ArchivedProjects(id) else SearchTarget.Board(id),
                titleMatches = SearchText.titleMatches(row.project.name, prefixes),
            )
        }
        val cards = dao.searchCards(match).map { row ->
            val id = CardId(row.card.id)
            val week = row.card.archivedWeekStart?.let(LocalDate::parse)
            val project = row.projectId?.let(::ProjectId)
            val target = when {
                project == null && week != null -> SearchTarget.InboxArchive(week, id)
                project == null -> SearchTarget.Inbox(id)
                row.projectArchivedAt != null -> SearchTarget.ArchivedProjects(project)
                week != null -> SearchTarget.WeekArchive(project, row.projectName.orEmpty(), week, id)
                else -> SearchTarget.Board(project, id)
            }
            row.titleTerms to SearchHit.CardHit(
                cardId = id,
                title = row.card.title,
                projectId = project,
                projectName = row.projectName,
                isDone = row.card.isDone,
                archivedWeekStart = week,
                isArchived = week != null || row.projectArchivedAt != null,
                matchRank = rank(row.titleTerms),
                target = target,
                titleMatches = SearchText.titleMatches(row.card.title, prefixes),
                projectColor = row.projectColor?.toProjectColor(),
                columnTitle = row.columnTitle,
                deadline = row.card.deadline?.let(LocalDate::parse),
                deadlineTime = row.card.deadlineTime?.let(kotlinx.datetime.LocalTime::parse),
                checklistTotal = row.checklistTotal,
                checklistDone = row.checklistDone,
                nextColumn = row.nextColumnId?.let { SearchMoveTarget(ColumnId(it), requireNotNull(row.nextColumnTitle)) },
            )
        }
        return (projects + cards).sortedWith(
            compareBy<Pair<String, SearchHit>>({ it.second.matchRank }, { it.first }, { it.second.title.lowercase() })
                .thenBy { (it.second as? SearchHit.ProjectHit)?.projectId?.value ?: (it.second as SearchHit.CardHit).cardId.value },
        ).map { it.second }
    }

    private fun ProjectEntity.toProject(): Project = Project(
        id = ProjectId(id),
        name = name,
        color = color.toProjectColor(),
        isPinned = isPinned,
        archivedAt = archivedAt?.let(Instant::fromEpochMilliseconds),
    )

    private fun String.toProjectColor(): ProjectColor =
        ProjectColor.entries.firstOrNull { it.name.equals(this, ignoreCase = true) } ?: ProjectColor.Green

    private fun projectOperation(projectId: ProjectId, field: String, value: String?, now: Long) = OperationEntity(
        id = newId(),
        entityType = EntityType.PROJECT,
        entityId = projectId.value,
        action = OperationAction.SET,
        field = field,
        value = value,
        createdAt = now,
        syncedAt = null,
    )

    override suspend fun moveCustomColumn(columnId: ColumnId, beforeColumnId: ColumnId?): Boolean = queue.write {
        val now = clock.now().toEpochMilliseconds()
        return@write dao.moveCustomColumn(columnId.value, beforeColumnId?.value, now, SortKeys::between) { key ->
            OperationEntity(
                id = newId(),
                entityType = EntityType.COLUMN,
                entityId = columnId.value,
                action = OperationAction.SET,
                field = "sort_key",
                value = key,
                createdAt = now,
                syncedAt = null,
            )
        }
    }

    override suspend fun deleteCustomColumn(columnId: ColumnId): Boolean =
        queue.compound { deleteCustomColumnInternal(columnId, it) }

    internal suspend fun deleteCustomColumnWithSyncPacket(
        columnId: ColumnId, accountId: String, workspaceId: String,
    ): Boolean {
        val account = Uuid.parse(accountId).toString()
        val workspace = Uuid.parse(workspaceId).toString()
        return deleteCustomColumnInternal(columnId, account to workspace)
    }

    private suspend fun deleteCustomColumnInternal(columnId: ColumnId, scope: Pair<String, String>?): Boolean {
        val now = clock.now().toEpochMilliseconds()
        fun operation(type: String, id: String, action: String, field: String?, value: String?) = OperationEntity(
            id = newId(),
            entityType = type,
            entityId = id,
            action = action,
            field = field,
            value = value,
            createdAt = now,
            syncedAt = null,
        )
        val deletion = operation(EntityType.COLUMN, columnId.value, OperationAction.DELETE, null, null)
        return dao.deleteCustomColumn(
            columnId = columnId.value,
            now = now,
            nextKey = SortKeys::after,
            moveOperations = { card, target, key -> listOf(
                operation(EntityType.CARD, card.id, OperationAction.SET, "column_id", target),
                operation(EntityType.CARD, card.id, OperationAction.SET, "sort_key", key),
            ) },
            deleteOperation = deletion,
            syncPacket = scope?.let { (account, workspace) -> { target, moves ->
                val body = buildJsonObject {
                    put("rpc", "y01_delete_column")
                    put("params", buildJsonObject {
                        put("p_workspace", workspace)
                        put("p_operation", deletion.id)
                        put("p_column", columnId.value)
                        put("p_target", target)
                        putJsonArray("p_moves") {
                            moves.forEach { move -> add(buildJsonObject {
                                put("id", move.cardId)
                                put("sort_key", move.sortKey)
                            }) }
                        }
                    })
                }
                SyncQueueEntity(
                    operationId = deletion.id,
                    accountId = account,
                    workspaceId = workspace,
                    protocolVersion = 1,
                    payload = body.toString(),
                    state = "pending",
                    createdAt = now,
                )
            } },
        )
    }

    override suspend fun renameColumn(columnId: ColumnId, title: String): Boolean = queue.write {
        val now = clock.now().toEpochMilliseconds()
        val operation = OperationEntity(
            id = newId(),
            entityType = EntityType.COLUMN,
            entityId = columnId.value,
            action = OperationAction.SET,
            field = "title",
            value = title,
            createdAt = now,
            syncedAt = null,
        )
        return@write dao.renameColumn(columnId.value, title, now, operation)
    }

    override suspend fun addColumn(projectId: ProjectId, title: String) = queue.write {
        val now = clock.now().toEpochMilliseconds()
        val column = ColumnEntity(
            id = newId(),
            projectId = projectId.value,
            title = title,
            kind = ColumnKindValue.CUSTOM,
            sortKey = SortKeys.after(dao.lastColumnSortKey(projectId.value)),
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
        )
        dao.addColumn(column, createOperation(EntityType.COLUMN, column.id, title, now))
    }

    override suspend fun moveCardWithUndo(
        cardId: CardId, targetColumnId: ColumnId, beforeCardId: CardId?, requireNextColumn: Boolean,
    ): CardChange? = queue.write {
        val now = clock.now().toEpochMilliseconds()
        fun operation(field: String, value: String) = OperationEntity(
            id = newId(),
            entityType = EntityType.CARD,
            entityId = cardId.value,
            action = OperationAction.SET,
            field = field,
            value = value,
            createdAt = now,
            syncedAt = null,
        )
        return@write dao.moveCard(cardId.value, targetColumnId.value, beforeCardId?.value, now, SortKeys::between, requireNextColumn) { card, target, key ->
            buildList {
                if (card.columnId != target) add(operation("column_id", target))
                add(operation("sort_key", key))
            }
        }?.let { CardChange(it.undoId) }
    }

    override suspend fun addCard(columnId: ColumnId, title: String) = queue.write {
        val now = clock.now().toEpochMilliseconds()
        val card = CardEntity(
            id = newId(),
            columnId = columnId.value,
            title = title,
            description = "",
            sortKey = SortKeys.after(dao.lastCardSortKey(columnId.value)),
            isDone = false,
            doneAt = null,
            deadline = null,
            carryCount = 0,
            archivedWeekStart = null,
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
        )
        dao.addCard(card, createOperation(EntityType.CARD, card.id, title, now))
    }

    override suspend fun addCommandCard(columnId: ColumnId, title: String, deadline: LocalDate?, source: CardSource): CommandCardCreation? = queue.write {
        val id = newId()
        val undoId = dao.addCommandCard(id, columnId.value, title.trim(), deadline?.toString(), source.toStorageValue(), clock.now().toEpochMilliseconds(), SortKeys::after)
            ?: return@write null
        return@write CommandCardCreation(CardId(id), undoId)
    }

    override suspend fun addCommandCardWithTime(columnId: ColumnId, title: String, deadline: LocalDate?, time: kotlinx.datetime.LocalTime?, source: CardSource): CommandCardCreation? = queue.write {
        require(deadline != null || time == null)
        val id = newId()
        val undoId = dao.addCommandCard(id, columnId.value, title.trim(), deadline?.toString(), source.toStorageValue(), clock.now().toEpochMilliseconds(), SortKeys::after, time?.toString())
        return@write undoId?.let { CommandCardCreation(CardId(id), it) }
    }

    override suspend fun addCommandInboxCardWithTime(title: String, deadline: LocalDate?, time: kotlinx.datetime.LocalTime?, source: CardSource): CommandCardCreation? = queue.write {
        require(deadline != null || time == null)
        val id = newId()
        val undoId = dao.addCommandCard(id, null, title.trim(), deadline?.toString(), source.toStorageValue(), clock.now().toEpochMilliseconds(), SortKeys::after, time?.toString())
        return@write undoId?.let { CommandCardCreation(CardId(id), it) }
    }

    override suspend fun addCommandInboxCard(title: String, deadline: LocalDate?, source: CardSource): CommandCardCreation? = queue.write {
        val id = newId()
        val undoId = dao.addCommandCard(id, null, title.trim(), deadline?.toString(), source.toStorageValue(), clock.now().toEpochMilliseconds(), SortKeys::after)
            ?: return@write null
        return@write CommandCardCreation(CardId(id), undoId)
    }

    override suspend fun addCardComment(cardId: CardId, text: String): Boolean = queue.write {
        val value = text.trim()
        if (value.isEmpty()) return@write false
        val now = clock.now().toEpochMilliseconds()
        return@write commentDao.add(CardCommentEntity(newId(), cardId.value, value, "local", now, now, null))
    }

    override suspend fun addCardLink(cardId: CardId, title: String, url: String): Boolean = queue.write {
        val cleanTitle = title.trim(); val cleanUrl = url.trim()
        return@write cleanTitle.isNotEmpty() && isValidWebAddress(cleanUrl) && cardLinkDao.append(newId(), cardId.value, cleanTitle, cleanUrl, clock.now().toEpochMilliseconds(), SortKeys::after)
    }

    override suspend fun editCardLink(id: CardLinkId, title: String, url: String): Boolean = queue.write {
        val cleanTitle = title.trim(); val cleanUrl = url.trim()
        return@write cleanTitle.isNotEmpty() && isValidWebAddress(cleanUrl) && cardLinkDao.edit(id.value, cleanTitle, cleanUrl, clock.now().toEpochMilliseconds())
    }

    override suspend fun deleteCardLink(id: CardLinkId): Boolean = queue.write {
        cardLinkDao.delete(id.value, clock.now().toEpochMilliseconds())
    }

    override suspend fun createAndAssignLabel(cardId: CardId, name: String): Boolean = queue.write {
        labelDao.createAndAssign(cardId.value, name, clock.now().toEpochMilliseconds())
    }

    override suspend fun setLabelAssigned(cardId: CardId, labelId: LabelId, assigned: Boolean): Boolean = queue.write {
        labelDao.setAssigned(cardId.value, labelId.value, assigned, clock.now().toEpochMilliseconds())
    }

    override suspend fun addChecklistItem(cardId: CardId, title: String): Boolean = queue.write {
        val value = title.trim()
        if (value.isEmpty()) return@write false
        return@write checklistDao.appendItem(newId(), cardId.value, value, clock.now().toEpochMilliseconds(), SortKeys::after)
    }

    override suspend fun renameChecklistItem(id: ChecklistItemId, title: String): Boolean = queue.write {
        title.trim().let { it.isNotEmpty() && checklistDao.setTitle(id.value, it, clock.now().toEpochMilliseconds()) }
    }

    override suspend fun setChecklistItemDone(id: ChecklistItemId, isDone: Boolean): Boolean = queue.write {
        checklistDao.setDone(id.value, isDone, clock.now().toEpochMilliseconds())
    }

    override suspend fun deleteChecklistItem(id: ChecklistItemId): Boolean = queue.write {
        checklistDao.deleteItem(id.value, clock.now().toEpochMilliseconds())
    }

    private fun cardFieldOperation(cardId: CardId, field: String, value: String, now: Long) = OperationEntity(
        id = newId(),
        entityType = EntityType.CARD,
        entityId = cardId.value,
        action = OperationAction.SET,
        field = field,
        value = value,
        createdAt = now,
        syncedAt = null,
    )

    override suspend fun setCardTitle(cardId: CardId, title: String): Boolean = queue.write {
        val value = title.trim()
        if (value.isEmpty()) return@write false
        val now = clock.now().toEpochMilliseconds()
        return@write dao.setCardTitle(cardId.value, value, now, cardFieldOperation(cardId, "title", value, now))
    }

    override suspend fun setCardDescription(cardId: CardId, description: String): Boolean = queue.write {
        val now = clock.now().toEpochMilliseconds()
        return@write dao.setCardDescription(cardId.value, description, now, cardFieldOperation(cardId, "description", description, now))
    }

    override suspend fun setCardDeadline(cardId: CardId, deadline: LocalDate?): Boolean = queue.write {
        val now = clock.now().toEpochMilliseconds()
        val value = deadline?.toString()
        val operation = OperationEntity(
            id = newId(),
            entityType = EntityType.CARD,
            entityId = cardId.value,
            action = OperationAction.SET,
            field = "deadline",
            value = value,
            createdAt = now,
            syncedAt = null,
        )
        return@write dao.setCardDeadline(cardId.value, value, now, operation)
    }

    override suspend fun setCardDeadlineWithTime(cardId: CardId, deadline: LocalDate?, time: kotlinx.datetime.LocalTime?): Boolean = queue.write {
        require(deadline != null || time == null)
        return@write dao.setCardDeadlineWithTime(cardId.value, deadline?.toString(), time?.toString(), clock.now().toEpochMilliseconds())
    }

    override suspend fun deleteCard(cardId: CardId): Boolean = queue.write {
        val now = clock.now().toEpochMilliseconds()
        val operation = OperationEntity(newId(), EntityType.CARD, cardId.value, OperationAction.DELETE, null, null, now, null)
        return@write dao.deleteCard(cardId.value, now, operation)
    }

    override suspend fun setCardDoneWithUndo(cardId: CardId, isDone: Boolean): CardChange? = queue.write {
        val now = clock.now().toEpochMilliseconds()
        val operation = OperationEntity(
            id = newId(),
            entityType = EntityType.CARD,
            entityId = cardId.value,
            action = OperationAction.SET,
            field = "is_done",
            value = isDone.toString(),
            createdAt = now,
            syncedAt = null,
        )
        return@write dao.setCardDone(cardId.value, isDone, doneAt = if (isDone) now else null, updatedAt = now, operation = operation)
            ?.let { CardChange(it.undoId) }
    }

    override fun observeActiveWeekStart(): Flow<LocalDate?> =
        dao.observeActiveWeekStart(WEEK_TRACKING_START).map { it?.let(LocalDate::parse) }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observePendingWeekSummary(): Flow<PendingWeekSummary?> =
        dao.observePendingWeekSummary().flatMapLatest { week ->
            if (week == null) {
                flowOf(null)
            } else {
                combine(dao.observeSummaryProjects(week.weekStart), dao.observeSummaryCarriedCards(week.weekStart)) { projects, cards ->
                    PendingWeekSummary(
                        weekStart = LocalDate.parse(week.weekStart),
                        confirmed = week.confirmed,
                        cloud = profile is DatabaseProfile.Cloud,
                        archived = week.archivedCount,
                        carried = week.carriedCount,
                        raised = week.raisedCount,
                        projects = projects.map { PendingSummaryProject(it.projectId, it.projectName, it.projectColor, it.archived, it.carried, it.raised) },
                        mostCarried = cards.map { PendingSummaryCard(it.cardId, it.title, it.projectName, it.carryCount) },
                    )
                }
            }
        }

    override suspend fun dismissWeekSummary(weekStart: LocalDate) {
        dao.dismissWeekSummary(weekStart.toString())
    }

    override suspend fun lastClosedWeek(): LocalDate? = dao.lastClosedWeek()?.let(LocalDate::parse)

    override suspend fun accountTimeZone(): app.assister.core.time.AccountTimeZoneSettings? =
        dao.meta(ZONE)?.let { zoneSettings(it, dao.meta(ZONE_PENDING), dao.meta(ZONE_PENDING_FROM)) }

    override fun observeAccountTimeZone(): Flow<app.assister.core.time.AccountTimeZoneSettings?> =
        dao.observeMetas(listOf(ZONE, ZONE_PENDING, ZONE_PENDING_FROM)).map { metas ->
            val values = metas.associate { it.key to it.value }
            values[ZONE]?.let { zoneSettings(it, values[ZONE_PENDING], values[ZONE_PENDING_FROM]) }
        }

    override suspend fun initAccountTimeZone(settings: app.assister.core.time.AccountTimeZoneSettings): app.assister.core.time.AccountTimeZoneSettings {
        return queue.compound {
            accountTimeZone() ?: run {
                val zone = (profile as? DatabaseProfile.Cloud)?.initialTimeZone
                val initial = zone?.let { runCatching { kotlinx.datetime.TimeZone.of(it) }.getOrNull() }
                // Loading a device default must not overwrite an existing account's zone.
                storeTimeZone(initial?.let { app.assister.core.time.AccountTimeZoneSettings(it) } ?: settings)
                requireNotNull(accountTimeZone())
            }
        }
    }

    override suspend fun saveAccountTimeZone(settings: app.assister.core.time.AccountTimeZoneSettings) = queue.write {
        storeTimeZone(settings)
    }

    private suspend fun storeTimeZone(settings: app.assister.core.time.AccountTimeZoneSettings) {
        val now = clock.now().toEpochMilliseconds()
        val values = mapOf(
            ZONE to settings.current.id,
            ZONE_PENDING to settings.pending?.id,
            ZONE_PENDING_FROM to settings.pendingFrom?.toEpochMilliseconds()?.toString(),
        )
        val operations = values.map { (key, value) ->
            OperationEntity(newId(), EntityType.ACCOUNT, LOCAL_ACCOUNT, OperationAction.SET, key, value, now, null)
        }
        dao.saveMetas(values, operations)
    }

    private fun zoneSettings(zone: String, pending: String?, pendingFrom: String?) = app.assister.core.time.AccountTimeZoneSettings(
        current = kotlinx.datetime.TimeZone.of(zone),
        pending = pending?.let(kotlinx.datetime.TimeZone::of),
        pendingFrom = pendingFrom?.toLongOrNull()?.let(Instant::fromEpochMilliseconds),
    ).let { if (it.pending == null || it.pendingFrom == null) it.copy(pending = null, pendingFrom = null) else it }

    override suspend fun weekTrackingStart(candidate: LocalDate): LocalDate {
        dao.insertMetaIfAbsent(WEEK_TRACKING_START, candidate.toString())
        return LocalDate.parse(requireNotNull(dao.meta(WEEK_TRACKING_START)))
    }

    override suspend fun closeWeek(weekStart: LocalDate, close: (WeekClosingInput) -> WeekClosingResult): CloseWeekResult {
        val now = clock.now().toEpochMilliseconds()
        var summary: WeekClosingSummary? = null
        val write = dao.closeWeek(weekStart.toString(), now) { snapshot ->
            closingWrite(snapshot, weekStart, now, close).also { summary = it.second }.first
        }
        return if (write == null) CloseWeekResult.AlreadyClosed else CloseWeekResult.Closed(requireNotNull(summary))
    }

    /** Вход чистого расчёта закрытия из снимка доски: общий для закрытия и прогноза. */
    private fun closingInput(snapshot: WeekClosingSnapshot, weekStart: LocalDate): WeekClosingInput {
        val cardsByColumn = snapshot.cards.groupBy { it.columnId }
        val columnsByProject = snapshot.columns.groupBy { it.projectId }
        fun CardEntity.toClosing() = ClosingCard(CardId(id), isDone, carryCount, deadline?.let(LocalDate::parse), deletedAt != null)
        return WeekClosingInput(
            weekStart = weekStart,
            projects = snapshot.projects.map { project ->
                ClosingProject(
                    id = ProjectId(project.id),
                    columns = columnsByProject[project.id].orEmpty().map { column ->
                        ClosingColumn(ColumnId(column.id), column.kind.toColumnKind(), cardsByColumn[column.id].orEmpty().map { card ->
                            ClosingCard(CardId(card.id), card.isDone, card.carryCount, card.deadline?.let(LocalDate::parse), card.deletedAt != null)
                        })
                    },
                    isArchived = project.archivedAt != null,
                )
            },
            inbox = snapshot.inbox.map { it.toClosing() },
        )
    }

    override fun observeClosingInput(weekStart: LocalDate): Flow<WeekClosingInput> =
        combine(dao.observeClosingProjects(), dao.observeClosingColumns(), dao.observeClosingCards(), dao.observeClosingInboxCards()) { projects, columns, cards, inbox ->
            closingInput(WeekClosingSnapshot(projects, columns, cards, emptyMap(), inbox), weekStart)
        }

    /** Переводит доску в вход чистого расчёта и результат расчёта — в записи базы и журнала. */
    private fun closingWrite(
        snapshot: WeekClosingSnapshot,
        weekStart: LocalDate,
        now: Long,
        close: (WeekClosingInput) -> WeekClosingResult,
    ): Pair<WeekClosingWrite, WeekClosingSummary> {
        val original = (snapshot.cards + snapshot.inbox).associateBy { it.id }
        val input = closingInput(snapshot, weekStart)
        val result = close(input)
        val week = weekStart.toString()
        val updates = mutableListOf<CardClosingUpdate>()
        val operations = mutableListOf<OperationEntity>()
        fun set(cardId: String, field: String, value: String?) = operations.add(
            OperationEntity(newId(), EntityType.CARD, cardId, OperationAction.SET, field, value, now, null))
        for (project in result.projects) {
            for (card in project.archive) {
                val before = original.getValue(card.id.value)
                val column = snapshot.columns.first { it.id == before.columnId }
                val archiveKey = "${column.sortKey}\u001f${before.sortKey}\u001f${before.id}"
                updates += CardClosingUpdate(before.id, before.columnId, before.sortKey, before.carryCount, week, archiveKey)
                set(before.id, "archived_week_start", week)
                set(before.id, "archived_sort_key", archiveKey)
            }
            for (column in project.columns) {
                // Поднятые карточки встают после всех ключей колонки: перенесённые сохраняют свои.
                var lastKey = snapshot.lastSortKeys[column.id.value]
                for (card in column.cards.filterNot { it.isDeleted }) {
                    val before = original.getValue(card.id.value)
                    val raised = before.columnId != column.id.value
                    val key = if (raised) SortKeys.after(lastKey).also { lastKey = it } else before.sortKey
                    if (!raised && card.carryCount == before.carryCount) continue
                    updates += CardClosingUpdate(before.id, column.id.value, key, card.carryCount, null)
                    if (card.carryCount != before.carryCount) set(before.id, "carry_count", card.carryCount.toString())
                    if (raised) { set(before.id, "column_id", column.id.value); set(before.id, "sort_key", key) }
                }
            }
        }
        // Выполненные «Входящие» уходят в архив входящих этой недели; открытые остаются на месте.
        for (card in result.inboxArchive) {
            val before = original.getValue(card.id.value)
            val archiveKey = "\u001f${before.sortKey}\u001f${before.id}"
            updates += CardClosingUpdate(before.id, null, before.sortKey, before.carryCount, week, archiveKey)
            set(before.id, "archived_week_start", week)
            set(before.id, "archived_sort_key", archiveKey)
        }
        val summary = result.summary
        operations += OperationEntity(newId(), EntityType.WEEK, week, OperationAction.CREATE, null, week, now, null)
        val write = WeekClosingWrite(
            cards = updates,
            // Provisional events are local history only. Replace them by period on confirmation.
            operations = if (profile is DatabaseProfile.Cloud) operations.map {
                it.copy(id = "provisional:$week:${it.id}", syncedAt = now)
            } else operations,
            week = ClosedWeekEntity(
                confirmed = profile !is DatabaseProfile.Cloud,
                weekStart = week,
                closedAt = now,
                archivedCount = summary.archived,
                carriedCount = summary.carried,
                raisedCount = summary.raised,
                inboxArchived = summary.inboxArchived,
                mostCarried = summary.mostCarried.joinToString(",", "[", "]") { "\"${it.value}\"" },
            ),
            projects = summary.byProject.map { ClosedWeekProjectEntity(week, it.projectId.value, it.archived, it.carried, it.raised) },
            summaryCards = summary.mostCarried.mapIndexed { index, id ->
                val before = original.getValue(id.value)
                val project = snapshot.projects.first { project ->
                    snapshot.columns.any { it.id == before.columnId && it.projectId == project.id }
                }
                val carried = result.projects.flatMap { it.columns }.flatMap { it.cards }.first { it.id == id }
                WeekSummaryCardEntity(week, id.value, before.title, project.name, carried.carryCount, index)
            },
        )
        return write to summary
    }

    private fun toBoard(project: ProjectEntity, columns: List<ColumnEntity>, cards: List<CardEntity>, checklist: List<ChecklistItemEntity>,
        history: Map<String, List<app.assister.domain.api.model.CardHistoryEvent>>): Board {
        val cardsByColumn = cards.groupBy { it.columnId }
        val itemsByCard = checklist.groupBy { it.cardId }
        return Board(
            project = project.toProject(),
            columns = columns.map { column ->
                BoardColumn(
                    id = ColumnId(column.id),
                    title = column.title,
                    kind = column.kind.toColumnKind(),
                    cards = cardsByColumn[column.id].orEmpty().map { Card(
                        id = CardId(it.id),
                        title = it.title,
                        isDone = it.isDone,
                        deadline = it.deadline?.let(LocalDate::parse),
                        description = it.description,
                        checklist = itemsByCard[it.id].orEmpty().map { item -> ChecklistItem(ChecklistItemId(item.id), item.title, item.isDone) },
                        history = history[it.id].orEmpty(),
                        carryCount = it.carryCount,
                        deadlineTime = it.deadlineTime?.let(kotlinx.datetime.LocalTime::parse),
                    ) },
                )
            },
        )
    }

    private fun createOperation(entityType: String, entityId: String, value: String, now: Long) = OperationEntity(
        id = newId(),
        entityType = entityType,
        entityId = entityId,
        action = OperationAction.CREATE,
        field = null,
        value = value,
        createdAt = now,
        syncedAt = null,
    )

    private fun newId(): String = Uuid.random().toString()

    companion object {
        /** Понедельник недели, с которой приложение начало отслеживать границы. */
        const val WEEK_TRACKING_START = "week_tracking_start"
        const val ZONE = "account_time_zone"
        const val ZONE_PENDING = "account_time_zone_pending"
        const val ZONE_PENDING_FROM = "account_time_zone_pending_from"
        const val LOCAL_ACCOUNT = "local"

        /** Системные колонки нового проекта в порядке доски. */
        val SYSTEM_COLUMNS = listOf(
            "Текущая неделя" to ColumnKindValue.CURRENT_WEEK,
            "Следующая неделя" to ColumnKindValue.NEXT_WEEK,
            "Позже" to ColumnKindValue.LATER,
        )
    }
}

internal fun String.toColumnKind(): ColumnKind =
    when (this) {
        ColumnKindValue.CURRENT_WEEK -> ColumnKind.CurrentWeek
        ColumnKindValue.NEXT_WEEK -> ColumnKind.NextWeek
        ColumnKindValue.LATER -> ColumnKind.Later
        else -> ColumnKind.Custom
    }

private fun CardSource.toStorageValue(): String =
    if (this == CardSource.Voice) app.assister.core.database.entity.CardSourceValue.VOICE
    else app.assister.core.database.entity.CardSourceValue.MANUAL
