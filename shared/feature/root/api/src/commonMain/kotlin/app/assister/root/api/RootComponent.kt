package app.assister.root.api

import app.assister.core.render.Renderer
import app.assister.board.api.ArchiveComponent
import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.inbox.api.InboxComponent
import app.assister.quickadd.api.QuickAddComponent
import app.assister.search.api.SearchComponent
import app.assister.settings.api.SettingsComponent
import app.assister.voice.api.VoiceComponent
import app.assister.week.api.MyWeekComponent
import app.assister.weekarchive.api.WeekArchiveComponent
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value

/**
 * Раскладка оболочки. На desktop доска всегда под рукой, проекты — в боковой панели.
 * На телефоне домашний экран — список проектов, доска проекта открывается поверх него.
 */
enum class RootLayout { Desktop, Mobile }

/**
 * Корень навигации приложения. Какой стек строить для перехода, решает [RootLayout];
 * экраны вызывают одни и те же методы на обеих платформах.
 */
interface RootComponent {
    val sync: app.assister.sync.api.SyncComponent? get() = null
    val stack: Value<ChildStack<*, Child>>

    /** Доска лежит на дне стека: её состояние нужно боковой панели, строке меню и телефонным экранам. */
    val board: BoardComponent

    /** Состояние «Входящих» нужно боковой панели и нижней навигации на любом экране. */
    val inbox: InboxComponent
    val archive: ArchiveComponent? get() = null
    val search: Value<ChildSlot<*, SearchComponent>>
    val quickAdd: Value<ChildSlot<*, QuickAddComponent>>
    val voice: Value<ChildSlot<*, VoiceComponent>>

    /** Действие доски из оболочки. Выбор проекта открывает его доску, создание проекта — экран проектов. */
    fun onBoardIntent(intent: BoardIntent)

    /** Голосовая команда в контексте активного проекта. */
    fun showVoice()

    /** Голосовая команда из строки меню — без проекта. */
    fun showGlobalVoice()
    fun dismissVoice()

    fun showSearch()
    fun dismissSearch()

    /** Текстовая команда из поиска открывается в «Быстро добавить». */
    fun editSearchCommand(text: String)

    /** «Быстро добавить» в активном проекте. */
    fun showQuickAdd()

    /** «Быстро добавить» из системного сочетания, трея и строки меню — без проекта. */
    fun showGlobalQuickAdd()
    fun dismissQuickAdd()

    /** Доска активного проекта; на телефоне без выбранного проекта — список проектов. */
    fun showBoard()

    /** Список проектов: домашний экран телефона. На desktop проекты в боковой панели — открывается доска. */
    fun showProjectList()

    /** Доска проекта: на desktop выбирает проект, на телефоне открывает его экран. */
    fun showProject(projectId: String)

    /** Карточка на доске её проекта, например из «Моей недели» или поиска. */
    fun openCard(projectId: String, cardId: String)
    fun showMyWeek()
    fun showInbox()
    fun showInboxArchive()
    fun showArchive()
    fun showSettings()

    /** Архив недели проекта; [weekStart] — неделя, которую выбрать. */
    fun showWeekArchive(projectId: String, projectName: String, weekStart: String? = null)

    /** Архив недели активного проекта. */
    fun showActiveProjectWeekArchive(weekStart: String? = null)

    /** Назад из архива недели: во «Входящие» для их архива, иначе к проектам. */
    fun closeWeekArchive()

    sealed interface Child {
        /** Список проектов на телефоне. */
        data object ProjectList : Child

        /** Экран доски проекта на телефоне; доску рисует [board]. */
        data class ProjectBoard(val projectId: String) : Child
        class Settings(val component: SettingsComponent) : Child
        class Board(val component: BoardComponent) : Child
        class Archive(val component: ArchiveComponent, val selectedProjectId: String? = null) : Child
        class WeekArchive(val component: WeekArchiveComponent) : Child
        class MyWeek(val component: MyWeekComponent) : Child
        class Inbox(val component: InboxComponent) : Child
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, layout: RootLayout): RootComponent
    }
}

/** Оболочка приложения: desktop — `root:ui-desktop`, телефон — `root:ui-mobile`. */
interface RootUi : Renderer<RootComponent>
