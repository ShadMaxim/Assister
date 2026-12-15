package app.assister.settings.ui.desktop

import app.assister.settings.ui.account.changeCount
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.InternalComposeUiApi
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.settings.api.SettingsComponent
import app.assister.settings.api.SettingsState
import java.io.File
import kotlin.test.Test
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SettingsRenderTest {
    @Test fun deletionStates() {
        val dir = File(System.getProperty("assister.renderDir")).apply { mkdirs() }
        val account = SettingsState(accountEmail = "user@example.com", workspaceReady = true, revision = 42, loading = false)
        val warning = app.assister.settings.api.DeletionDialog(setOf("edit-a", "edit-b"))
        val confirm = account.copy(deletion = warning.copy(confirm = true))
        for ((name, state) in mapOf(
            "account" to account,
            "empty" to account.copy(deletion = warning.copy(ids = emptySet())),
            "warning" to account.copy(deletion = warning),
            "confirm" to confirm,
            "busy" to confirm.copy(accountBusy = true),
            "error" to confirm.copy(accountError = "Неверный пароль."),
        )) {
            val component = app.assister.settings.ui.preview.previewSettingsComponent(state)
            val scene = ImageComposeScene(width = 380, height = 510, density = Density(1f)) {
                AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                    if (state.deletion == null) {
                        app.assister.settings.ui.account.AccountSettings(state, { _, _ -> }, {}, true, {}, {})
                    } else app.assister.settings.ui.account.DeletionPanel(state, component)
                }
            }
            try {
                File(dir, "h11-$name.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            } finally { scene.close() }
        }
    }

    @Test fun logoutShowsTheReviewedQueueAndOnlyConfirmsVisibleIds() {
        val rows = listOf(
            app.assister.settings.api.LogoutChange("a", "Проверить авторизацию", "Статус → выполнена"),
            app.assister.settings.api.LogoutChange("b", "Обновить зависимости", "Колонка → Текущая"),
        )
        var confirmed = emptySet<String>()
        val scene = ImageComposeScene(width = 520, height = 320, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                LogoutPanel(app.assister.settings.api.LogoutDialog(rows), {}, {}) { confirmed = it }
            }
        }
        try {
            val dir = File(System.getProperty("assister.renderDir")); dir.mkdirs()
            File(dir, "d-logout.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            val all = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun find(label: String) = all.single { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
            }
            rows.forEach { find(it.title + " · " + it.action) }
            find("Дождаться синхронизации")
            val action = find("Выйти и потерять 2 правки")
            requireNotNull(action.config[SemanticsActions.OnClick].action)()
            assertEquals(setOf("a", "b"), confirmed)
            assertEquals("21 правку", changeCount(21, true))
            assertEquals("12 правок", changeCount(12))
        } finally { scene.close() }
    }

    @Test fun globalConfirmationRequiresExplicitAction() {
        var exits = 0
        var cancelled = false
        val scene = ImageComposeScene(width = 400, height = 300, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                app.assister.settings.ui.account.GlobalExitPanel({ cancelled = true }, { exits++ })
            }
        }
        try {
            val dir = File(System.getProperty("assister.renderDir")); dir.mkdirs()
            File(dir, "global-logout.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun click(label: String) {
                val node = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }.single {
                    it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true
                }
                requireNotNull(node.config[SemanticsActions.OnClick].action)()
            }
            click("Отмена")
            assertTrue(cancelled)
            assertEquals(0, exits)
            click("Выйти на всех устройствах")
            assertEquals(1, exits)
        } finally { scene.close() }
    }

    @Test fun renderSettings() {
        var exits = 0
        val component = object : SettingsComponent {
            override val uiState = MutableStateFlow(SettingsState(zone = "Europe/Minsk", pending = "Europe/Berlin", boundary = "2026-12-07 00:00", appliesFrom = "2026-12-07", zones = listOf("Europe/Minsk", "Europe/Berlin"), loading = false))
            override fun setZone(value: String) = Unit
            override fun setHideCompleted(value: Boolean) = Unit
            override fun setWeeklyTarget(value: Int?) = Unit
            override fun setSpeechContextEnabled(value: Boolean) = Unit
            override fun setHotKeyEnabled(value: Boolean) = Unit
            override fun setBackgroundMode(value: Boolean) = Unit
            override fun setLaunchAtLogin(value: Boolean) = Unit
            override fun signOut() { exits++ }
            override fun retry() = Unit
        }
        val scene = ImageComposeScene(width = 1100, height = 700, density = Density(1f)) { AssisterTheme(formFactor = AssisterFormFactor.Desktop) { SettingsContent(component) } }
        try {
            val dir = File(System.getProperty("assister.renderDir")); dir.mkdirs()
            File(dir, "settings.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            component.uiState.value = component.uiState.value.copy(accountEmail = "test@example.invalid",
                accountError = "Есть неотправленные правки. Синхронизируйте данные и повторите выход.")
            scene.render()
            File(dir, "settings-logout.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            val exit = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }.single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Выйти" } == true
            }
            requireNotNull(exit.config[SemanticsActions.OnClick].action)()
            assertEquals(1, exits)
        } finally { scene.close() }
    }
    @Test fun voiceSectionShowsStatusAndChangesPreference() {
        var selected: Boolean? = null
        val component = object : SettingsComponent {
            override val uiState = MutableStateFlow(SettingsState(loading = false, speechStatus = "ru-RU · может использовать сеть Apple", speechDetail = "Разрешения будут запрошены при начале записи.", speechContextEnabled = true))
            override fun setZone(value: String) = Unit
            override fun setHideCompleted(value: Boolean) = Unit
            override fun setWeeklyTarget(value: Int?) = Unit
            override fun setSpeechContextEnabled(value: Boolean) { selected = value }
            override fun setHotKeyEnabled(value: Boolean) = Unit
            override fun setBackgroundMode(value: Boolean) = Unit
            override fun setLaunchAtLogin(value: Boolean) = Unit
            override fun retry() = Unit
        }
        val scene = ImageComposeScene(width = 1100, height = 700, density = Density(1f)) { AssisterTheme(formFactor = AssisterFormFactor.Desktop) { SettingsContent(component) } }
        fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
        fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
        try {
            scene.render()
            val voice = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Голос" } == true }
            requireNotNull(voice.config[SemanticsActions.OnClick].action)()
            scene.render()
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text.contains("сеть Apple") } == true })
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text.contains("активном окне") } == true })
            val toggle = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Подсказывать распознавателю названия") }
            requireNotNull(toggle.config[SemanticsActions.OnClick].action)()
            assertEquals(false, selected)
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))); dir.mkdirs()
            File(dir, "settings-voice.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
        } finally { scene.close() }
    }

    @Test fun applicationSectionShowsAndChangesHotKeySwitch() {
        var selected: Boolean? = null
        val component = object : SettingsComponent {
            override val uiState = MutableStateFlow(SettingsState(loading = false, hotKeyEnabled = true, hotKeyStatus = "зарегистрировано"))
            override fun setZone(value: String) = Unit
            override fun setHideCompleted(value: Boolean) = Unit
            override fun setWeeklyTarget(value: Int?) = Unit
            override fun setSpeechContextEnabled(value: Boolean) = Unit
            override fun setHotKeyEnabled(value: Boolean) { selected = value }
            override fun setBackgroundMode(value: Boolean) = Unit
            override fun setLaunchAtLogin(value: Boolean) = Unit
            override fun retry() = Unit
        }
        val scene = ImageComposeScene(width = 1100, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { SettingsContent(component) }
        }
        fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
        fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
        try {
            scene.render()
            val application = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Приложение" } == true }
            requireNotNull(application.config[SemanticsActions.OnClick].action)()
            scene.render()
            val toggle = all().first { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Быстро добавить поверх приложений") }
            requireNotNull(toggle.config[SemanticsActions.OnClick].action)()
            assertEquals(false, selected)
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))); dir.mkdirs()
            File(dir, "settings-application.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            val week = all().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Неделя и время" } == true }
            requireNotNull(week.config[SemanticsActions.OnClick].action)()
            scene.render()
            assertTrue(all().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "НЕДЕЛЯ И ВРЕМЯ" } == true })
        } finally { scene.close() }
    }

}
