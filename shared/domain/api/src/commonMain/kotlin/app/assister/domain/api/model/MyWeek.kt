package app.assister.domain.api.model

import kotlinx.datetime.LocalDate

/** Группа «Моей недели»: карточки текущей недели одного проекта в порядке доски. */
data class MyWeekGroup(
    val projectId: ProjectId,
    val projectName: String,
    val projectColor: ProjectColor,
    val cards: List<MyWeekCard>,
) {
    val doneCount: Int get() = cards.count { it.isDone }
}

/** Строка «Моей недели» со ссылкой на исходную карточку и проект и данными строки метаданных. */
data class MyWeekCard(
    val id: CardId,
    val projectId: ProjectId,
    val title: String,
    val isDone: Boolean,
    val deadline: LocalDate? = null,
    val checklistDone: Int = 0,
    val checklistTotal: Int = 0,
    val commentCount: Int = 0,
    val carryCount: Int = 0,
    val deadlineTime: kotlinx.datetime.LocalTime? = null,
)
