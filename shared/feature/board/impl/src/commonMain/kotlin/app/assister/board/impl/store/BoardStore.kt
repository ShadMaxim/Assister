package app.assister.board.impl.store

import app.assister.board.impl.store.BoardStore.Intent
import app.assister.board.impl.store.BoardStore.State
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.WeekPeriod
import com.arkivanov.mvikotlin.core.store.Store

interface BoardStore : Store<Intent, State, Nothing> {

    sealed interface Intent {
        data class SelectProject(val projectId: ProjectId) : Intent

        data class CreateProject(val name: String) : Intent

        data class AddColumn(val title: String) : Intent

        data class AddCard(val columnId: ColumnId, val title: String) : Intent

        data class SetCardDone(val cardId: CardId, val isDone: Boolean) : Intent
    }

    /** [projects] равен `null`, пока список проектов не загружен. */
    data class State(
        val week: WeekPeriod?,
        val projects: List<Project>?,
        val selectedProjectId: ProjectId?,
        val board: Board?,
    ) {
        companion object {
            val Initial = State(
                week = null,
                projects = null,
                selectedProjectId = null,
                board = null,
            )
        }
    }
}
