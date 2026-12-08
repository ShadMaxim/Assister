package app.assister.inbox.impl.mapper

import app.assister.board.api.ProjectColor
import app.assister.board.api.ProjectItem
import app.assister.board.api.UndoNoticeItem
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.core.time.formatCardDeadline
import app.assister.core.time.formatCardDeadlineInput
import app.assister.core.time.CardDeadlineInput
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.InboxCard
import app.assister.inbox.api.InboxCardItem
import app.assister.inbox.api.InboxColumnItem
import app.assister.inbox.api.InboxTriageItem
import app.assister.inbox.api.InboxUiState
import app.assister.inbox.impl.store.InboxStore
import dev.zacsweers.metro.Inject
import kotlinx.collections.immutable.toImmutableList
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

@Inject
class InboxUiStateMapper(private val timeZone: AccountTimeZoneProvider) {
    fun map(state: InboxStore.State): InboxUiState {
        val zone = timeZone.current()
        val cards = state.orderedCards
        val doneCount = cards.count { it.isDone }
        return InboxUiState(
            draft = state.draft,
            adding = state.adding,
            addFailed = state.addFailed,
            loading = state.loading,
            loadFailed = state.loadFailed,
            cards = cards.map { card ->
                val created = shortDate(card.createdAt.toLocalDateTime(zone).date)
                val completed = card.doneAt?.takeIf { card.isDone }?.let { "выполнено ${shortDate(it.toLocalDateTime(zone).date)}" }
                val deadline = card.deadline?.let { "до ${shortDate(it)}" + (card.deadlineTime?.let { time -> " ${time.toString().take(5)}" } ?: "") }
                InboxCardItem(
                    id = card.id.value,
                    title = card.title,
                    metadata = listOfNotNull(sourceName(card.source), created, deadline, completed).joinToString(" · "),
                    isDone = card.isDone,
                    statusSaving = card.id in state.savingStatuses,
                    statusFailed = card.id in state.failedStatuses,
                )
            }.toImmutableList(),
            openCount = state.cards?.let { it.size - doneCount },
            doneCount = doneCount,
            weekNumber = state.weekNumber,
            selectedCardId = state.selectedCardId?.value,
            triage = state.triage?.let { triage ->
                cards.firstOrNull { it.id == triage.cardId }?.let { card -> triageItem(triage, card, zone) }
            },
            undoNotice = state.undoNotice?.let {
                UndoNoticeItem(it.id, "Перемещено «${it.cardTitle}»", "${it.projectName} · ${it.columnName}", state.undoBusy, state.undoError)
            },
        )
    }

    private fun triageItem(triage: InboxStore.Triage, card: InboxCard, zone: TimeZone): InboxTriageItem {
        val created = card.createdAt.toLocalDateTime(zone)
        return InboxTriageItem(
            cardId = card.id.value,
            cardTitle = card.title,
            source = "${sourceName(card.source)} · ${shortDate(created.date)}, ${created.hour.twoDigits()}:${created.minute.twoDigits()}",
            deadline = triage.deadlineDraft ?: card.deadline?.let { formatCardDeadlineInput(CardDeadlineInput(it, card.deadlineTime)) }.orEmpty(),
            deadlineInvalid = triage.deadlineInvalid,
            projects = triage.projects.orEmpty().map { project ->
                ProjectItem(project.id.value, project.name, project.id == triage.projectId, ProjectColor.valueOf(project.color.name), project.isPinned)
            }.toImmutableList(),
            columns = triage.columns.orEmpty().map {
                InboxColumnItem(it.id.value, it.title, it.id == triage.columnId)
            }.toImmutableList(),
            projectSelected = triage.projectId != null,
            destinationsLoading = !triage.projectsFailed && !triage.columnsFailed &&
                (triage.projects == null || (triage.projectId != null && triage.columns == null)),
            destinationsFailed = triage.projectsFailed || triage.columnsFailed,
            saving = triage.saving,
            canMove = triage.canMove,
            error = triage.error,
        )
    }

    private fun sourceName(source: CardSource): String = when (source) {
        CardSource.Manual -> "быстрый ввод"
        CardSource.Voice -> "голос"
    }

    private fun shortDate(date: LocalDate): String = "${date.day.twoDigits()}.${date.month.number.twoDigits()}"

    private fun Int.twoDigits(): String = toString().padStart(2, '0')
}
