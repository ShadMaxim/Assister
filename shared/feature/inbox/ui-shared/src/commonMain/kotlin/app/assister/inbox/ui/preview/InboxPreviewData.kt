package app.assister.inbox.ui.preview

import app.assister.board.api.ProjectColor
import app.assister.board.api.ProjectItem
import app.assister.inbox.api.InboxCardItem
import app.assister.inbox.api.InboxColumnItem
import app.assister.inbox.api.InboxComponent
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxTriageItem
import app.assister.inbox.api.InboxUiState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow

val previewInboxCard = InboxCardItem("report", "Посмотреть доклад про Compose", "голос · 01.12", false)
val previewInboxProject = ProjectItem("android", "Android", true, ProjectColor.Green)
val previewInboxColumn = InboxColumnItem("current", "Текущая неделя", true)

val previewInboxTriage = InboxTriageItem(
    cardId = previewInboxCard.id,
    cardTitle = previewInboxCard.title,
    source = previewInboxCard.metadata,
    deadline = "04.12.2026",
    deadlineInvalid = false,
    projects = persistentListOf(previewInboxProject, ProjectItem("home", "Дом", false, ProjectColor.Blue)),
    columns = persistentListOf(previewInboxColumn, InboxColumnItem("next", "Следующая неделя", false)),
    projectSelected = true,
    destinationsLoading = false,
    destinationsFailed = false,
    saving = false,
    canMove = true,
    error = null,
)

val previewInbox = InboxUiState(
    loading = false,
    cards = persistentListOf(previewInboxCard, InboxCardItem("book", "Вернуть книгу", "быстрый ввод · 30.11 · выполнено", true)),
    openCount = 1,
    doneCount = 1,
    weekNumber = 49,
    selectedCardId = previewInboxCard.id,
)

fun previewInboxComponent(state: InboxUiState) = object : InboxComponent {
    override val uiState = MutableStateFlow(state)
    override fun onIntent(intent: InboxIntent) = Unit
}
