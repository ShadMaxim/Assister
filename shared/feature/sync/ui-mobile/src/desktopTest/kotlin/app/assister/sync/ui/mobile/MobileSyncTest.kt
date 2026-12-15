package app.assister.sync.ui.mobile

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.*
import app.assister.sync.api.*
import java.io.File
import kotlin.test.*
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class MobileSyncTest {
    @Test fun transferActions() {
        val ready = SyncUiState(label = "В очереди 0", email = "test@example.org", canImport = true,
            detail = "Обмен с сервером запускается вручную.", sendLabel = "Синхронизировать")
        val state = mutableStateOf(ready)
        val intents = mutableListOf<SyncIntent>()
        val scene = ImageComposeScene(width = 328, height = 560, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                SyncSection(state.value, { intents.add(it) })
            }
        }
        try {
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun actions() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                .filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
            fun show(name: String, value: SyncUiState) {
                state.value = value
                repeat(3) { scene.render().close() }
                val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
                scene.render().use { File(dir, if (name.startsWith("a23-")) "$name.png" else "a21-$name.png").writeBytes(requireNotNull(it.encodeToData(EncodedImageFormat.PNG)).bytes) }
            }
            fun click(label: String, expected: SyncIntent) {
                val button = actions().single { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == label }
                assertTrue(button.boundsInRoot.height >= 48)
                requireNotNull(button.config[SemanticsActions.OnClick].action)()
                assertEquals(listOf(expected), intents.toList())
                intents.clear()
            }
            show("automatic", ready.copy(automatic = true, detail = "Автообмен включён, пока приложение активно."))
            click("Выключить автообмен", SyncIntent.SetAutomatic(false))
            show("ready", ready)
            click("Включить автообмен", SyncIntent.SetAutomatic(true))
            click("Добавить локальные проекты", SyncIntent.PreviewImport)
            show("preview", ready.copy(preview = ImportPreview(listOf("Дом", "Работа"), 12, 3)))
            assertEquals(2, actions().size)
            click("Отмена", SyncIntent.CancelImport)
            click("Подготовить копию", SyncIntent.ConfirmImport)
            show("busy", ready.copy(importBusy = true))
            assertTrue(actions().isEmpty())
            val queued = ready.copy(canImport = false, importNotice = "Копия подготовлена.", label = "В очереди 1")
            show("queued", queued)
            click("Синхронизировать", SyncIntent.Send())
            show("sending", queued.copy(busy = true))
            assertTrue(actions().isEmpty())
            show("offline", queued.copy(tone = SyncTone.Error, label = "Нет связи", sendLabel = "Повторить отправку"))
            click("Повторить отправку", SyncIntent.Send())
            val rejected = ChangeItem("operation", "План", "Перенос", "12:00", "Ошибка отправки", retry = true)
            show("a23-retry", ready.copy(canImport = false, changes = listOf(rejected), label = "Отклонено 1", tone = SyncTone.Error))
            click("Повторить отправку изменения", SyncIntent.Send(rejected.id))
            val week = rejected.copy(retry = false, error = "Неделя закрыта",
                week = WeekItem("07.12–13.12", "«План» · 14.12–20.12", "2026-12-14", false))
            val closed = ready.copy(canImport = false, changes = listOf(week), label = "Отклонено 1", tone = SyncTone.Error)
            show("a23-closed", closed)
            click("Открыть конфликт", SyncIntent.ShowConflict(week.id))
            show("a23-week", closed.copy(selected = week))
            assertEquals(3, actions().size)
            click("Переместить", SyncIntent.DecideWeek(week.id, true))
            click("Оставить на месте", SyncIntent.DecideWeek(week.id, false))
            click("Закрыть", SyncIntent.DismissConflict)
            show("a23-resolving", closed.copy(selected = week, resolving = true))
            assertTrue(actions().isEmpty())
            show("conflict", queued.copy(canDiscardImport = true, importNotice = "Перенос отменён."))
            click("Убрать отклонённую копию из очереди", SyncIntent.DiscardRejectedImport)
        } finally {
            scene.close()
        }
    }
}
