package app.assister.quickadd.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.QuickAddChip
import app.assister.quickadd.api.QuickAddChipKind
import app.assister.quickadd.api.QuickAddIntent
import app.assister.quickadd.api.QuickAddOption
import app.assister.quickadd.api.QuickAddResult
import app.assister.quickadd.api.QuickAddToken
import app.assister.quickadd.api.QuickAddTokenKind
import app.assister.quickadd.api.QuickAddUiState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class QuickAddScreenTest {
    private val text = "Купить батарейки для мыши #Дом до пятницы"
    private val chips = persistentListOf(
        QuickAddChip(QuickAddChipKind.Project, "проект", "Дом"),
        QuickAddChip(QuickAddChipKind.Column, "колонка", "Текущая неделя"),
        QuickAddChip(QuickAddChipKind.Deadline, "дедлайн", "пт 04.12"),
    )
    private val typed = QuickAddUiState(
        text = text,
        tokens = persistentListOf(
            QuickAddToken(QuickAddTokenKind.Project, text.indexOf('#'), text.indexOf(" до")),
            QuickAddToken(QuickAddTokenKind.Date, text.indexOf("до"), text.length),
        ),
        chips = chips,
        message = "Без проекта задача уйдёт во «Входящие». По умолчанию — активный проект и текущая неделя.",
    )

    private fun render(name: String, state: QuickAddUiState, block: (ImageComposeScene, MutableList<QuickAddIntent>) -> Unit = { _, _ -> }) {
        val intents = mutableListOf<QuickAddIntent>()
        val current = mutableStateOf(state)
        val scene = ImageComposeScene(width = 720, height = 320, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { QuickAddScreen(current.value, onIntent = { intents += it }) }
        }
        try {
            scene.render()
            block(scene, intents)
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, name).writeBytes(assertNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
        } finally {
            scene.close()
        }
    }

    @Test fun rendersTheLayoutFromTheMockupStates() {
        render("quickadd-typed.png", typed)
        render("quickadd-empty.png", QuickAddUiState(chips = chips, message = typed.message))
        render(
            "quickadd-project-picker.png",
            typed.copy(chips = persistentListOf(
                chips[0].copy(expanded = true, options = persistentListOf(
                    QuickAddOption(null, "Входящие", false), QuickAddOption("home", "Дом", true), QuickAddOption("android", "Android", false),
                )),
                chips[1], chips[2],
            )),
        )
        render("quickadd-error.png", typed.copy(message = "Не понял команду — поправьте текст", isError = true))
        render("quickadd-added.png", typed.copy(result = QuickAddResult("Добавлено «Купить батарейки для мыши»", "Дом · Текущая неделя", 7)))
    }

    @Test fun enterSubmitsAndEscapeClosesTheDialog() {
        render("quickadd-keys.png", typed) { scene, intents ->
            assertTrue(scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown)))
            assertTrue(scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown)))
            assertEquals(listOf(QuickAddIntent.Submit, QuickAddIntent.Dismiss), intents)
        }
    }

    @Test fun resultIsClosedByEnterInsteadOfSubmittingAgain() {
        val result = typed.copy(result = QuickAddResult("Добавлено", "Входящие", 1))
        render("quickadd-result-keys.png", result) { scene, intents ->
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
            assertEquals(listOf<QuickAddIntent>(QuickAddIntent.Dismiss), intents)
        }
    }
}
