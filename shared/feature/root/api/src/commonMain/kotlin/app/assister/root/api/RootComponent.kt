package app.assister.root.api

import app.assister.board.api.BoardComponent
import app.assister.board.api.ArchiveComponent
import app.assister.inbox.api.InboxComponent
import app.assister.quickadd.api.QuickAddComponent
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value

/**
 * Корень навигации приложения. Новые разделы («Моя неделя», «Входящие», «Архив», «Настройки»)
 * добавляются сюда отдельными дочерними компонентами.
 */
interface RootComponent {
    val stack: Value<ChildStack<*, Child>>
    val inbox: InboxComponent
    val archive: ArchiveComponent? get() = null
    val search: Value<ChildSlot<*, SearchComponent>>
    val quickAdd: Value<ChildSlot<*, QuickAddComponent>>
    val voice: Value<ChildSlot<*, VoiceComponent>>

    fun showVoice(activeProjectId: String?)
    fun showCommentVoice(initialText: String, onText: (String) -> Unit)
    fun dismissVoice()

    fun showSearch()
    fun dismissSearch()

    /** [activeProjectId] — проект по умолчанию для нового окна «Быстро добавить». */
    fun showQuickAdd(activeProjectId: String?)
    fun dismissQuickAdd()

    fun showArchive()
    fun showSettings()
    fun showProjects()
    fun showAndroidProject(projectId: String)
    fun openAndroidWeekCard(projectId: String, cardId: String)
    fun showBoard()
    fun showMyWeek()
    fun showInbox()
    fun showInboxArchive()
    fun showWeekArchive(projectId: String, projectName: String, weekStart: String? = null)

    sealed interface Child {
        data object Projects : Child
        data class AndroidBoard(val projectId: String) : Child
        class Settings(val component: SettingsComponent) : Child
        class Board(val component: BoardComponent) : Child
        class Archive(val component: ArchiveComponent, val selectedProjectId: String? = null) : Child
        class WeekArchive(val component: WeekArchiveComponent) : Child
        class MyWeek(val component: app.assister.week.api.MyWeekComponent) : Child
        class Inbox(val component: InboxComponent) : Child
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext): RootComponent
    }
}
