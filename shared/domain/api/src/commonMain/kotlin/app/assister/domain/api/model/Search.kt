package app.assister.domain.api.model

import kotlinx.datetime.LocalDate

/**
 * Найденный проект или карточка (S02). Удалённое в выдачу не попадает; архивное помечено,
 * отбор архива и подсчёт дополнительных совпадений — задача S03.
 */
sealed interface SearchHit {
    val title: String
    val isArchived: Boolean

    data class ProjectHit(
        val projectId: ProjectId,
        override val title: String,
        val color: ProjectColor,
        override val isArchived: Boolean,
    ) : SearchHit

    data class CardHit(
        val cardId: CardId,
        override val title: String,
        /** Проект карточки; `null` — карточка во «Входящих». */
        val projectId: ProjectId?,
        val projectName: String?,
        val isDone: Boolean,
        /** Понедельник недели архива; `null` — карточка не в архиве недель. */
        val archivedWeekStart: LocalDate?,
        /** Карточка в архиве недели или в архивном проекте. */
        override val isArchived: Boolean,
    ) : SearchHit
}
