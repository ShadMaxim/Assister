package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import app.assister.board.api.BoardItem
import app.assister.board.api.BoardUiState
import app.assister.board.api.CardItem
import app.assister.board.api.ColumnItem
import app.assister.board.api.ProjectItem
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.skia.EncodedImageFormat

/** Рендерит экран доски без окна и сохраняет PNG в `build/screen-preview` для просмотра. */
@OptIn(ExperimentalComposeUiApi::class)
class BoardScreenRenderTest {

    @Test
    fun rendersBoardWithProjectsAndColumns() = render("board", sampleState())

    @Test
    fun rendersEmptyWorkspace() = render(
        "board-empty",
        BoardUiState.Content(weekLabel = "W48 · 23–29.11", projects = persistentListOf(), board = null),
    )

    @Test
    fun rendersDenseBoardAt125And150PercentScaleWithLongTextAndMetadata() {
        val dense = BoardUiState.Content(
            weekLabel = "W49 · 30.11–06.12 · закрытие через 1д 6ч",
            projects = persistentListOf(ProjectItem("p", "Проект с длинным названием Windows", true)),
            board = BoardItem("Проект с длинным названием Windows", "1/3", persistentListOf(
                ColumnItem("c", "ТЕКУЩАЯ НЕДЕЛЯ С ДЛИННЫМ ЗАГОЛОВКОМ", "1/3", 1f / 3, persistentListOf(
                    CardItem(
                        "long", "Проверить длинный русский заголовок и Windows масштабирование дисплея",
                        false, deadline = "2026-11-27", isOverdue = true, checklistDone = 2,
                        checklistTotal = 5, commentCount = 12, carryCount = 2,
                    ),
                )),
            ), "p"),
        )
        render("board-scale-125", dense, density = 1.25f)
        render("board-scale-150", dense, density = 1.5f)
    }

    private fun render(name: String, state: BoardUiState, density: Float = 1f) {
        val scene = ImageComposeScene(width = (1280 * density).toInt(), height = (720 * density).toInt(), density = Density(density)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                BoardScreen(state = state, onIntent = {}, modifier = Modifier.fillMaxSize())
            }
        }
        try {
            val data = requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG))
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            val file = File(dir, "$name.png").apply { writeBytes(data.bytes) }
            assertTrue(file.length() > 0)
        } finally {
            scene.close()
        }
    }

    private fun sampleState() = BoardUiState.Content(
        weekLabel = "W48 · 23–29.11",
        timeUntilClose = "закрытие через 1д 6ч",
        projects = persistentListOf(
            ProjectItem("android", "Android", isSelected = true),
            ProjectItem("assister", "Assister", isSelected = false),
            ProjectItem("home", "Дом", isSelected = false),
        ),
        board = BoardItem(
            projectName = "Android",
            progressLabel = "1/3",
            columns = persistentListOf(
                ColumnItem(
                    id = "current",
                    title = "Текущая неделя",
                    counter = "1/3",
                    progress = 1f / 3,
                    cards = persistentListOf(
                        CardItem("c1", "Обновить экран поиска", isDone = false),
                        CardItem("c2", "Сравнить Room и SQLDelight", isDone = false),
                        CardItem("c3", "Ревью MR по аналитике", isDone = true),
                    ),
                ),
                ColumnItem(
                    id = "next",
                    title = "Следующая неделя",
                    counter = "2",
                    progress = null,
                    cards = persistentListOf(
                        CardItem("c4", "Голосовые команды: прототип", isDone = false),
                        CardItem("c5", "Обновить зависимости", isDone = false),
                    ),
                ),
                ColumnItem(id = "later", title = "Позже", counter = "0", progress = null, cards = persistentListOf()),
            ),
        ),
    )
}
