package app.assister.quickadd.impl

import app.assister.domain.api.command.CommandTokenKind
import app.assister.quickadd.api.QuickAddCandidate
import app.assister.quickadd.api.QuickAddChip
import app.assister.quickadd.api.QuickAddChipKind
import app.assister.quickadd.api.QuickAddOption
import app.assister.quickadd.api.QuickAddToken
import app.assister.quickadd.api.QuickAddTokenKind
import app.assister.quickadd.api.QuickAddUiState
import kotlinx.collections.immutable.toImmutableList

internal const val DEFAULT_HINT = "Без проекта задача уйдёт во «Входящие». При добавлении из проекта он выбран автоматически."

internal fun QuickAddStore.State.toUiState(): QuickAddUiState {
    val preview = preview
    val chips = when (preview.kind) {
        QuickAddStore.Preview.Kind.Project, QuickAddStore.Preview.Kind.Complete -> emptyList()
        QuickAddStore.Preview.Kind.Column -> listOf(projectChip(preview))
        QuickAddStore.Preview.Kind.Card -> listOf(
            projectChip(preview),
            QuickAddChip(
                kind = QuickAddChipKind.Column,
                key = "колонка",
                value = preview.columnLabel ?: "—",
                options = preview.columns.map(QuickAddStore.Option::toApi).toImmutableList(),
                expanded = expanded == QuickAddChipKind.Column && preview.columns.isNotEmpty(),
                enabled = preview.columns.isNotEmpty(),
            ),
            QuickAddChip(
                kind = QuickAddChipKind.Deadline,
                key = "дедлайн",
                value = preview.deadlineLabel,
                draft = deadlineChoice ?: preview.deadlineDraft,
                expanded = expanded == QuickAddChipKind.Deadline,
            ),
        )
    }
    return QuickAddUiState(
        text = text,
        tokens = tokens.map {
            QuickAddToken(if (it.kind == CommandTokenKind.Project) QuickAddTokenKind.Project else QuickAddTokenKind.Date, it.start, it.end)
        }.toImmutableList(),
        chips = chips.toImmutableList(),
        message = error ?: preview.issue ?: DEFAULT_HINT.takeIf { candidates.isEmpty() && result == null },
        isError = error != null || preview.issue != null,
        candidates = candidates.map {
            QuickAddCandidate(it.id.value, it.title, listOfNotNull(it.projectName ?: QuickAddStore.INBOX, it.columnTitle).joinToString(" · "))
        }.toImmutableList(),
        result = result,
        submitting = submitting,
    )
}

private fun QuickAddStore.State.projectChip(preview: QuickAddStore.Preview) = QuickAddChip(
    kind = QuickAddChipKind.Project,
    key = "проект",
    value = preview.projectLabel,
    options = preview.projects.map(QuickAddStore.Option::toApi).toImmutableList(),
    expanded = expanded == QuickAddChipKind.Project,
)

private fun QuickAddStore.Option.toApi() = QuickAddOption(id, label, selected)
