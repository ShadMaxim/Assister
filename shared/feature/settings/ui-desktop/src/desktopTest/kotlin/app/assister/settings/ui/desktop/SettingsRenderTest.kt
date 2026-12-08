package app.assister.settings.ui.desktop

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
    @Test fun renderSettings() {
        val component = object : SettingsComponent {
            override val uiState = MutableStateFlow(SettingsState(zone = "Europe/Minsk", pending = "Europe/Berlin", boundary = "2026-12-07 00:00", appliesFrom = "2026-12-07", zones = listOf("Europe/Minsk", "Europe/Berlin"), loading = false))
            override fun setZone(value: String) = Unit
            override fun setHideCompleted(value: Boolean) = Unit
            override fun setWeeklyTarget(value: Int?) = Unit
            override fun setSpeechContextEnabled(value: Boolean) = Unit
            override fun setHotKeyEnabled(value: Boolean) = Unit
            override fun setBackgroundMode(value: Boolean) = Unit
            override fun setLaunchAtLogin(value: Boolean) = Unit
            override fun retry() = Unit
        }
        val scene = ImageComposeScene(width = 1100, height = 700, density = Density(1f)) { AssisterTheme(formFactor = AssisterFormFactor.Desktop) { SettingsContent(component) } }
        try {
            val dir = File(System.getProperty("assister.renderDir")); dir.mkdirs()
            File(dir, "settings.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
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
