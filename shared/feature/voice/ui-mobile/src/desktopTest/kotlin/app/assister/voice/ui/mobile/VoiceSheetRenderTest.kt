package app.assister.voice.ui.mobile

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.voice.api.VoiceCandidate
import app.assister.voice.api.VoiceStage
import app.assister.voice.api.VoiceUiState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class VoiceSheetRenderTest {
    @Test fun showsExamplesAndNextActions() {
        render(VoiceUiState(VoiceStage.ArchiveConfirmation, "Переместить проект в архив?", "Проект «Работа». Задач на доске — 2. Все данные сохранятся. Проект можно восстановить."), "Отмена", "В архив")
        render(VoiceUiState(VoiceStage.Result, "Проект «Дом» создан"), "Готово", "Сказать заново")
        render(VoiceUiState(VoiceStage.Ready, "Голосовая команда"), "Создай проект", "Начать")
        render(VoiceUiState(VoiceStage.Editing, "Как назвать проект?", namingProject = true), "Сказать", "Создать")
        render(
            VoiceUiState(
                stage = VoiceStage.Candidates,
                title = "Завершить задачу?",
                text = "Отметь выполненной купить молоко",
                candidates = persistentListOf(VoiceCandidate("1", "Купить молоко", "Входящие")),
                selectedCandidateId = "1",
            ),
            "Входящие", "Подтвердить",
        )
    }

    @Test fun actionStaysVisibleWithKeyboardSizedViewport() {
        render(
            VoiceUiState(VoiceStage.Editing, "Голосовая команда", "Проверьте текст команды.", "Добавь молоко"),
            "Сказать заново", "Выполнить", height = 220,
        )
    }

    private fun render(state: VoiceUiState, vararg labels: String, height: Int = 640) {
        val scene = ImageComposeScene(width = 360, height = height, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) { VoiceSheetContent(state) {} }
        }
        try {
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "voice-${state.stage}-$height.png").writeBytes(assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            val allNodes = scene.semanticsOwners.flatMap { nodes(it.unmergedRootSemanticsNode) }
            val action = allNodes.first { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == labels.last() }
            }
            assertTrue(action.boundsInRoot.height > 0 && action.boundsInRoot.bottom <= height)
            val texts = allNodes
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            labels.forEach { label -> assertTrue(texts.any { it.text.contains(label) }, label) }
        } finally { scene.close() }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
}
