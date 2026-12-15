package app.assister.sync.ui.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.*
import app.assister.sync.api.*
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.semantics.*
import kotlin.test.*
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SyncRenderTest {
    @Test fun importPreview() {
        val intents = mutableListOf<SyncIntent>()
        val component = object : SyncComponent {
            override val uiState = MutableStateFlow(SyncUiState(
                label = "В очереди 0", email = "test@example.org", sendLabel = "Синхронизировать",
                canImport = true, preview = ImportPreview(listOf("Android", "Дом", "Здоровье"), 41, 3),
            ))
            override fun onIntent(intent: SyncIntent) { intents.add(intent) }
        }
        val scene = ImageComposeScene(width = 480, height = 400, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                DesktopSyncUi().Content(component, SyncPlacement.Settings)
            }
        }
        try {
            repeat(4) { scene.render() }
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "h07.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            val button = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                .single { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == "Подготовить копию" }
            requireNotNull(button.config[SemanticsActions.OnClick].action)()
            assertEquals(listOf<SyncIntent>(SyncIntent.ConfirmImport), intents)
            component.uiState.value = component.uiState.value.copy(preview = null, automatic = true,
                detail = "Автообмен включён, пока приложение активно.")
            repeat(4) { scene.render().close() }
            scene.render().use { File(dir, "y06.png").writeBytes(requireNotNull(it.encodeToData(EncodedImageFormat.PNG)).bytes) }
            val toggle = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                .single { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == "Выключить автообмен" }
            requireNotNull(toggle.config[SemanticsActions.OnClick].action)()
            assertEquals(SyncIntent.SetAutomatic(false), intents.last())
        } finally {
            scene.close()
        }
    }

    @Test fun closingRestoresKeyboardFocusToOpener() {
        for (placement in listOf(SyncPlacement.Status, SyncPlacement.Settings)) {
            val component = object : SyncComponent {
                override val uiState = MutableStateFlow(SyncUiState("В очереди 2"))
                override fun onIntent(intent: SyncIntent) { uiState.value = uiState.value.copy(open = intent == SyncIntent.Open) }
            }
            val scene = ImageComposeScene(width = 500, height = 300, density = Density(1f)) {
                AssisterTheme(formFactor = AssisterFormFactor.Desktop) { DesktopSyncUi().Content(component, placement) }
            }
            try {
                fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
                repeat(4) { scene.render() }
                val button = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                    .single { it.config.getOrNull(SemanticsActions.OnClick) != null }
                requireNotNull(button.config[SemanticsActions.OnClick].action)()
                repeat(4) { scene.render() }
                assertTrue(component.uiState.value.open)
                component.onIntent(SyncIntent.Close)
                repeat(4) { scene.render() }
                scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
                repeat(4) { scene.render() }
                assertTrue(component.uiState.value.open, placement.toString())
            } finally { scene.close() }
        }
    }

    @Suppress("DEPRECATION")
    @Test fun conflictPreview() {
        val item = ChangeItem("edit", "Экран онбординга", "Изменение описания", "14:12", null, false,
            ConflictItem("Добавить шаг с выбором часового пояса и проверкой микрофона.", "14:10", false, false))
        val intents = mutableListOf<SyncIntent>()
        var copied: androidx.compose.ui.text.AnnotatedString? = null
        val clipboard = object : androidx.compose.ui.platform.ClipboardManager {
            override fun setText(annotatedString: androidx.compose.ui.text.AnnotatedString) { copied = annotatedString }
            override fun getText() = copied
        }
        val scene = ImageComposeScene(width = 520, height = 340, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalClipboardManager provides clipboard) {
                    ConflictPanel(SyncUiState(selected = item), intents::add)
                }
            }
        }
        try {
            repeat(4) { scene.render() }
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "conflict.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            val copy = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                .single { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == "Скопировать текст" }
            requireNotNull(copy.config[SemanticsActions.OnClick].action)()
            assertEquals(item.conflict!!.text, copied?.text)
            assertTrue(intents.isEmpty())
            scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown))
            assertEquals(SyncIntent.DismissConflict, intents.last())
        } finally { scene.close() }
    }

    @Test fun closedWeekPreview() {
        val item = ChangeItem("move", "Подготовить отчёт", "Перенос", "14:12", null, false,
            week = WeekItem("07.12.2026 – 13.12.2026", "«Текущая неделя» · 14.12.2026 – 20.12.2026", "2026-12-14", false))
        val intents = mutableListOf<SyncIntent>()
        val scene = ImageComposeScene(width = 520, height = 340, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                ConflictPanel(SyncUiState(selected = item), intents::add)
            }
        }
        try {
            repeat(4) { scene.render() }
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "week.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            for ((label, move) in listOf("Отмена" to false, "Переместить" to true)) {
                val button = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                    .single { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == label }
                requireNotNull(button.config[SemanticsActions.OnClick].action)()
                assertEquals(SyncIntent.DecideWeek("move", move), intents.last())
            }
            scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown))
            assertEquals(SyncIntent.DismissConflict, intents.last())
        } finally { scene.close() }
    }

    @Test fun modesHistoryAndKeyboard() {
        val offline = SyncUiState("Нет связи · в очереди 2", SyncTone.Error,
            "Не удалось связаться с сервером. Правки сохранены на устройстве. Проверьте сеть и повторите отправку.",
            "test@example.org", 4812, "2026-12-13 13:58",
            listOf(ChangeItem("1", "Проверить авторизацию", "Статус → выполнена", "2026-12-13 14:02", null, false),
                ChangeItem("2", "Обновить зависимости", "Колонка → Текущая", "2026-12-13 14:05", null, false)),
            listOf(SessionItem(1, "2026-12-13 14:06", "Нет связи", "Принято 0 · ожидает 2 · отклонено 0")),
            sendLabel = "Повторить отправку", open = true)
        val state = mutableStateOf(offline)
        val intents = mutableListOf<SyncIntent>()
        val scene = ImageComposeScene(width = 400, height = 420, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) { SyncPanel(state.value, intents::add) }
        }
        try {
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            fun render(name: String, value: SyncUiState) {
                state.value = value
                repeat(4) { scene.render() }
                File(dir, "$name.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            }
            fun key(key: Key) {
                scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
                repeat(3) { scene.render() }
            }
            render("offline", offline)
            key(Key.Escape)
            assertEquals(SyncIntent.Close, intents.last())
            render("history", offline.copy(history = true))
            key(Key.Enter)
            assertEquals(SyncIntent.Open, intents.last())
            render("busy", offline.copy(busy = true, tone = SyncTone.Waiting, label = "Синхронизация", detail = "Идёт обмен с сервером."))
            render("local", SyncUiState("Локальный режим", needsLogin = true))
            render("success", offline.copy(changes = emptyList(), label = "Синхронизировано", tone = SyncTone.Ok,
                detail = "Обмен с сервером запускается вручную.", sendLabel = "Синхронизировать"))
            render("rejected", offline.copy(label = "Отклонено 1", detail = "Сервер отклонил правку.",
                changes = listOf(offline.changes.first().copy(error = "Объект изменён на сервере", retry = true))))
        } finally { scene.close() }
    }
}
