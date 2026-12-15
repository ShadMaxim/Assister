package app.assister.settings.ui.mobile

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.InternalComposeUiApi
import kotlin.test.assertTrue
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.settings.api.LogoutChange
import app.assister.settings.api.LogoutDialog
import app.assister.settings.api.SettingsState
import java.io.File
import kotlin.test.Test
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class MobileAccountTest {
    @Test fun logoutActionsUseDisplayedQueue() {
        val changes = listOf(LogoutChange("one", "План", "Создание"), LogoutChange("two", "Отчёт", "Изменение"))
        var discarded = emptySet<String>()
        var waited = false
        var cancelled = false
        val scene = ImageComposeScene(width = 320, height = 480, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                LogoutPanel(LogoutDialog(changes), { cancelled = true }, { waited = true }) { discarded = it }
            }
        }
        try {
            val dir = File(System.getProperty("assister.renderDir")).apply { mkdirs() }
            File(dir, "a22-logout.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun click(label: String) {
                val node = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }.single {
                    it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true
                }
                assertTrue(node.boundsInRoot.height > 0)
                requireNotNull(node.config[SemanticsActions.OnClick].action)()
            }
            click("Отмена")
            assertTrue(cancelled && discarded.isEmpty() && !waited)
            click("Дождаться синхронизации")
            assertTrue(waited && discarded.isEmpty())
            click("Выйти и потерять 2 правки")
            assertTrue(discarded == setOf("one", "two"))
        } finally { scene.close() }
    }

    @Test fun accountActionsFollowSession() {
        val cloud = SettingsState(accountEmail = "a@example.invalid", loading = false)
        val state = mutableStateOf(cloud)
        val scene = ImageComposeScene(width = 360, height = 720, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                SettingsScreen(state.value, {}, {}, {}, {}, {})
            }
        }
        try {
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun labels(): List<String> {
                scene.render().close()
                return scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                    .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
            }
            val actions = listOf("a@example.invalid", "Выйти", "Выйти на всех устройствах")
            assertTrue(labels().containsAll(actions))
            val failure = "Есть неотправленные правки. Синхронизируйте данные и повторите выход."
            state.value = cloud.copy(accountError = failure)
            assertTrue(labels().containsAll(actions + failure))
            state.value = SettingsState(accountDeleted = true, loading = false)
            val local = labels()
            assertTrue(local.containsAll(listOf("Локальный профиль", "Аккаунт удалён")))
            assertTrue((actions + failure).none { it in local })
        } finally { scene.close() }
    }

    @Test fun accountAndData() {
        var deletionRequests = 0
        val state = SettingsState(accountEmail = "user@example.invalid", revision = 7, workspaceReady = true, loading = false)
        val scene = ImageComposeScene(width = 412, height = 700, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                androidx.compose.runtime.CompositionLocalProvider(
                    app.assister.settings.api.LocalSyncSection provides { androidx.compose.material3.Text("СИНХРОНИЗАЦИЯ") },
                ) {
                    SettingsScreen(state, {}, {}, {}, {}, {}, onDelete = { deletionRequests++ })
                }
            }
        }
        try {
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun find(label: String) = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }.single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text.contains(label) } == true
            }
            val dir = File(System.getProperty("assister.renderDir")).apply { mkdirs() }
            fun save(name: String) {
                File(dir, "h12-$name.png").writeBytes(requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes)
            }
            save("account")
            find("Ручная синхронизация · ревизия 7")
            find("СИНХРОНИЗАЦИЯ")
            requireNotNull(find("Перейти к данным").config[SemanticsActions.OnClick].action)()
            val now = System.nanoTime()
            repeat(60) { scene.render(now + it * 16_000_000L).close() }
            save("data")
            assertTrue(find("Удалить аккаунт").boundsInRoot.height > 0)
            requireNotNull(find("Удалить…").config[SemanticsActions.OnClick].action)()
            assertTrue(deletionRequests == 1)
            assertTrue(find("Выгрузить профиль").boundsInRoot.height > 0)
        } finally { scene.close() }
    }
}
