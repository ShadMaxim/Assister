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
                scene.render().use { File(dir, "a21-$name.png").writeBytes(requireNotNull(it.encodeToData(EncodedImageFormat.PNG)).bytes) }
            }
            fun click(label: String, expected: SyncIntent) {
                val button = actions().single { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == label }
                assertTrue(button.boundsInRoot.height >= 48)
                requireNotNull(button.config[SemanticsActions.OnClick].action)()
                assertEquals(listOf(expected), intents.toList())
                intents.clear()
            }
            show("ready", ready)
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
            show("conflict", queued.copy(canDiscardImport = true, importNotice = "Перенос отменён."))
            click("Убрать отклонённую копию из очереди", SyncIntent.DiscardRejectedImport)
        } finally {
            scene.close()
        }
    }
}
