package app.assister.voice.ui.desktop

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.runtime.mutableStateOf
import kotlinx.collections.immutable.persistentListOf
import app.assister.voice.api.VoiceField
import app.assister.voice.api.VoiceCandidate
import app.assister.voice.api.VoiceToken
import app.assister.voice.api.VoiceTokenKind
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.voice.api.VoiceIntent
import app.assister.voice.api.VoiceStage
import app.assister.voice.api.VoiceUiState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class VoiceScreenTest {
    @Test fun warningAndTextFallbackAreAvailableBeforeRecording() {
        val intents = mutableListOf<VoiceIntent>()
        val state = VoiceUiState(VoiceStage.Ready, "Голосовая команда", "Локальный режим ru-RU недоступен. Распознавание может использовать сеть Apple.")
        val scene = ImageComposeScene(width = 720, height = 460, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { VoiceScreen(state, intents::add) }
        }
        try {
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "voice-network.png").writeBytes(assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            val nodes = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun text(value: String) = nodes.first { it.config.getOrNull(SemanticsProperties.Text)?.any { item -> item.text == value } == true }
            assertTrue(nodes.any { it.config.getOrNull(SemanticsProperties.Text)?.any { item -> item.text.contains("сеть Apple") } == true })
            requireNotNull(text("Ввести текстом").config[SemanticsActions.OnClick].action)()
            requireNotNull(text("Начать").config[SemanticsActions.OnClick].action)()
            assertEquals(listOf(VoiceIntent.TextInput, VoiceIntent.Begin), intents)
        } finally { scene.close() }
    }

    @Test fun unavailableStateKeepsTextFallback() {
        val scene = ImageComposeScene(width = 720, height = 460, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                VoiceScreen(VoiceUiState(VoiceStage.Unavailable, "Голосовой ввод недоступен", "Нет доступа к микрофону."), {})
            }
        }
        try {
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "voice-unavailable.png").writeBytes(assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            val nodes = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            assertTrue(nodes.any { it.config.getOrNull(SemanticsProperties.Text)?.any { item -> item.text == "Ввести текстом" } == true })
            assertTrue(nodes.none { it.config.getOrNull(SemanticsProperties.Text)?.any { item -> item.text == "Начать" } == true })
        } finally { scene.close() }
    }

    @Test fun listeningAndCandidatesHandleKeyboardAndRender() {
        val intents = mutableListOf<VoiceIntent>()
        val state = mutableStateOf(VoiceUiState(
            stage = VoiceStage.Listening, title = "Слушаю…", detail = "ru-RU · на устройстве",
            text = "Добавь подготовить демо в проект Android на следующую неделю",
            tokens = persistentListOf(VoiceToken(VoiceTokenKind.Project, 24, 40), VoiceToken(VoiceTokenKind.Date, 41, 61)),
            fields = persistentListOf(VoiceField("действие", "Добавить карточку"), VoiceField("заголовок", "Подготовить демо"), VoiceField("проект", "Android"), VoiceField("колонка", "Следующая неделя")),
        ))
        val scene = ImageComposeScene(width = 720, height = 460, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { VoiceScreen(state.value, intents::add) }
        }
        try {
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            fun render(name: String) { File(dir, name).writeBytes(assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes) }
            render("voice-listening.png")
            assertTrue(scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown)))
            assertEquals(VoiceIntent.Edit, intents.last())
            state.value = state.value.copy(stage = VoiceStage.Candidates, title = "Какую карточку отметить?", detail = "Выберите карточку и подтвердите действие.",
                candidates = persistentListOf(VoiceCandidate("1", "Проверить авторизацию", "Android · Текущая"), VoiceCandidate("2", "Проверить авторизацию", "Android · Позже")))
            render("voice-candidates.png")
            assertTrue(scene.sendKeyEvent(KeyEvent(Key.DirectionDown, KeyEventType.KeyDown)))
            assertEquals(VoiceIntent.SelectCandidate("1"), intents.last())
            state.value = state.value.copy(selectedCandidateId = "1")
            render("voice-candidate-selected.png")
            assertTrue(scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown)))
            assertEquals(VoiceIntent.Submit, intents.last())
            assertTrue(scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown)))
            assertEquals(VoiceIntent.Dismiss, intents.last())
        } finally { scene.close() }
    }

    @Test fun editingHasInputFocusAndResultSupportsUndoShortcut() {
        val intents = mutableListOf<VoiceIntent>()
        val state = mutableStateOf(VoiceUiState(stage = VoiceStage.Editing, title = "Изменить команду", text = "Добавь задачу"))
        val scene = ImageComposeScene(width = 720, height = 460, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { VoiceScreen(state.value, intents::add) }
        }
        try {
            scene.render()
            val nodes = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            val input = nodes.first { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Текст голосовой команды") }
            assertEquals(true, input.config.getOrNull(SemanticsProperties.Focused))
            assertTrue(scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown)))
            assertEquals(VoiceIntent.Submit, intents.last())
            state.value = state.value.copy(stage = VoiceStage.Result, title = "Добавлено", canUndo = true)
            scene.render()
            assertTrue(scene.sendKeyEvent(KeyEvent(Key.Z, KeyEventType.KeyDown, isMetaPressed = true)))
            assertEquals(VoiceIntent.Undo, intents.last())
        } finally { scene.close() }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
}
