package app.assister.settings.ui.desktop

import app.assister.settings.ui.account.changeCount
import app.assister.core.auth.AccountStatus
import app.assister.core.auth.EmailCodeState
import app.assister.core.auth.EmailCodeError
import app.assister.core.auth.RecoveryAction
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import app.assister.core.auth.GoogleLogin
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
    @Test fun googleOnlyAppearsInTestModeAndAllowsCancellation() {
        val google = androidx.compose.runtime.mutableStateOf<GoogleLogin?>(null)
        val events = mutableListOf<Boolean>()
        val scene = ImageComposeScene(width = 440, height = 600, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                val waiting = google.value == GoogleLogin.Waiting
                val state = SettingsState(loading = false, google = google.value, accountBusy = waiting)
                app.assister.settings.ui.account.AccountSettings(state, { _, _ -> }, {}, true, {}, {}, onGoogle = { events.add(it) })
            }
        }
        try {
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun button(label: String): SemanticsNode? {
                repeat(3) { scene.render().close() }
                return scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }.singleOrNull {
                    it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == label
                }
            }
            assertTrue(button("Войти через Google") == null)
            google.value = GoogleLogin.Ready
            requireNotNull(requireNotNull(button("Войти через Google")).config[SemanticsActions.OnClick].action)()
            val dir = File(System.getProperty("assister.renderDir") ?: "build/render-preview").apply { mkdirs() }
            scene.render().use { File(dir, "h13-settings.png").writeBytes(requireNotNull(it.encodeToData(EncodedImageFormat.PNG)).bytes) }
            google.value = GoogleLogin.Waiting
            requireNotNull(requireNotNull(button("Отменить вход")).config[SemanticsActions.OnClick].action)()
            assertEquals(listOf(false, true), events)
        } finally {
            scene.close()
        }
    }

    @Test fun registrationRequiresMatchingPasswordsAndClearsSecrets() {
        for (factor in AssisterFormFactor.entries) {
            val state = androidx.compose.runtime.mutableStateOf(SettingsState(loading = false))
            var requests = 0
            val scene = ImageComposeScene(width = if (factor == AssisterFormFactor.Mobile) 328 else 480, height = 560, density = Density(1f)) {
                AssisterTheme(formFactor = factor) {
                    app.assister.settings.ui.account.AccountSettings(state.value, { _, _ -> }, {}, true, {}, {},
                        onRegister = { email, password ->
                            assertEquals("a@example.invalid", email)
                            assertEquals("test-password", password)
                            requests++
                            state.value = state.value.copy(confirmationEmail = email)
                        })
                }
            }
            try {
                fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
                fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                fun fields() = all().filter { it.config.getOrNull(SemanticsActions.SetText) != null }
                fun render() = repeat(3) { scene.render().close() }
                fun click(label: String) {
                    val node = all().single { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == label }
                    node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                    render()
                }
                fun type(i: Int, text: String) {
                    requireNotNull(fields()[i].config[SemanticsActions.SetText].action)(androidx.compose.ui.text.AnnotatedString(text))
                    render()
                }
                fun save(name: String) {
                    val dir = File(System.getProperty("assister.renderDir")).apply { mkdirs() }
                    scene.render().use { File(dir, "h14-$factor-$name.png").writeBytes(requireNotNull(it.encodeToData(EncodedImageFormat.PNG)).bytes) }
                }
                render()
                click("Создать аккаунт")
                assertEquals(3, fields().size)
                type(0, " a@example.invalid ")
                type(1, "test-password")
                type(2, "wrong-password")
                save("mismatch")
                click("Зарегистрироваться")
                assertEquals(0, requests)
                type(2, "test-password")
                click("Зарегистрироваться")
                assertEquals(1, requests)
                assertEquals(2, fields().size)
                assertTrue(fields()[1].config[SemanticsProperties.EditableText].text.isEmpty())
                save("confirmation")
            } finally { scene.close() }
        }
    }

    @Test fun resetPasswordFromSettings() {
        for (factor in AssisterFormFactor.entries) {
            val state = androidx.compose.runtime.mutableStateOf(SettingsState(loading = false))
            val email = "test@example.org"
            var changed = false
            val scene = ImageComposeScene(width = if (factor == AssisterFormFactor.Mobile) 328 else 480, height = 640, density = Density(1f)) {
                AssisterTheme(formFactor = factor) {
                    app.assister.settings.ui.account.AccountSettings(state.value, { _, _ -> }, {}, true, {}, {},
                        onRecover = { action ->
                            assertEquals(email, action.email)
                            if (action is RecoveryAction.Reset) {
                                assertEquals("test-link", action.link)
                                assertEquals("new-password", action.password)
                                changed = true
                            }
                            state.value = state.value.copy(recovery = AccountStatus.Recovery(email, changed))
                        })
                }
            }
            try {
                fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
                fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                fun fields() = all().filter { it.config.getOrNull(SemanticsActions.SetText) != null }
                fun render() = repeat(4) { scene.render().close() }
                fun click(label: String) {
                    val node = all().single { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == label }
                    node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                    render()
                }
                fun type(i: Int, text: String) {
                    requireNotNull(fields()[i].config[SemanticsActions.SetText].action)(androidx.compose.ui.text.AnnotatedString(text))
                    render()
                }
                fun save(name: String) {
                    val dir = File(System.getProperty("assister.renderDir")).apply { mkdirs() }
                    scene.render().use { File(dir, "h15-$factor-$name.png").writeBytes(requireNotNull(it.encodeToData(EncodedImageFormat.PNG)).bytes) }
                }
                render()
                click("Забыли пароль?")
                type(0, email)
                save("request")
                click("Отправить письмо")
                assertEquals(4, fields().size)
                save("reset")
                type(1, "test-link")
                type(2, "new-password")
                type(3, "different")
                click("Изменить пароль")
                assertTrue(!changed)
                type(3, "new-password")
                click("Изменить пароль")
                assertTrue(changed)
                assertEquals(2, fields().size)
                assertTrue(fields()[1].config[SemanticsProperties.EditableText].text.isEmpty())
                save("changed")
            } finally { scene.close() }
        }
    }

    @Test fun emailCodeOnlyAppearsWithTestTransport() {
        for (factor in AssisterFormFactor.entries) {
            val state = androidx.compose.runtime.mutableStateOf(SettingsState(loading = false))
            val requests = mutableListOf<String>()
            val scene = ImageComposeScene(width = if (factor == AssisterFormFactor.Mobile) 328 else 480, height = 510, density = Density(1f)) {
                AssisterTheme(formFactor = factor) {
                    app.assister.settings.ui.account.AccountSettings(state.value, { _, _ -> }, {}, true, {}, {},
                        onRequestCode = { requests.add(it) })
                }
            }
            try {
                fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
                fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
                fun render() = repeat(3) { scene.render().close() }
                fun find(label: String) = all().singleOrNull { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == label }
                fun click(label: String) {
                    requireNotNull(find(label)).config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                    render()
                }
                fun type(value: String) {
                    val field = all().single { it.config.getOrNull(SemanticsActions.SetText) != null }
                    requireNotNull(field.config[SemanticsActions.SetText].action)(androidx.compose.ui.text.AnnotatedString(value))
                    render()
                }
                fun show(name: String, code: EmailCodeState) {
                    state.value = state.value.copy(emailCode = code)
                    render()
                    val dir = File(System.getProperty("assister.renderDir")).apply { mkdirs() }
                    scene.render().use { File(dir, "h03-$factor-$name.png").writeBytes(requireNotNull(it.encodeToData(EncodedImageFormat.PNG)).bytes) }
                }
                render()
                assertEquals(null, find("Получить код на почту"))
                show("entry", EmailCodeState())
                click("Получить код на почту")
                type("invalid")
                click("Отправить код")
                assertTrue(requests.isEmpty())
                val email = "test@example.invalid"
                type(" $email ")
                click("Отправить код")
                assertEquals(listOf(email), requests)
                show("sending", EmailCodeState(email, sending = true))
                show("sent", EmailCodeState(email, sent = true, retrySeconds = 60))
                click("Повторить через 60 с")
                assertEquals(1, requests.size)
                click("Вернуться ко входу")
                click("Получить код на почту")
                assertTrue(find("Повторить через 60 с") != null)
                show("retry", EmailCodeState(email, sent = true))
                click("Отправить ещё раз")
                assertEquals(2, requests.size)
                show("limit", EmailCodeState(email, retrySeconds = 90, error = EmailCodeError.RateLimited))
                show("offline", EmailCodeState(email, error = EmailCodeError.Network))
                type("other@example.invalid")
                click("Отправить код")
                assertEquals("other@example.invalid", requests.last())
                click("Вернуться ко входу")
                assertTrue(find("Войти") != null)
            } finally { scene.close() }
        }
    }

    @Test fun desktopCodePasteEnterRetryAndChangeAddress() {
        val email = "test@example.invalid"
        val sent = EmailCodeState(email, canVerify = true, sent = true, retrySeconds = 42)
        val state = androidx.compose.runtime.mutableStateOf(SettingsState(loading = false, emailCode = sent))
        val submissions = mutableListOf<String>()
        val requests = mutableListOf<String>()
        val scene = ImageComposeScene(width = 440, height = 570, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                app.assister.settings.ui.account.AccountSettings(state.value, { _, _ -> }, {}, true, {}, {},
                    onRequestCode = { requests.add(it) },
                    onVerifyCode = { address, code -> assertEquals(email, address); submissions.add(code) })
            }
        }
        try {
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun render() = repeat(4) { scene.render().close() }
            fun click(label: String) {
                val node = all().single { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == label }
                node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                render()
            }
            fun input(value: String) {
                val field = all().single { it.config.getOrNull(SemanticsActions.SetText) != null }
                requireNotNull(field.config[SemanticsActions.SetText].action)(androidx.compose.ui.text.AnnotatedString(value))
                render()
            }
            fun save(name: String) {
                val dir = File(System.getProperty("assister.renderDir")).apply { mkdirs() }
                scene.render().use { File(dir, "h04-$name.png").writeBytes(requireNotNull(it.encodeToData(EncodedImageFormat.PNG)).bytes) }
            }
            render()
            click("Получить код на почту")
            input("123")
            input("1234a6")
            click("Войти")
            assertTrue(submissions.isEmpty())
            input("654 321")
            save("ready")
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            render()
            assertEquals(listOf("654321"), submissions)
            state.value = state.value.copy(emailCode = sent.copy(error = EmailCodeError.Incorrect))
            render()
            save("wrong")
            input("123456")
            click("Войти")
            assertEquals(listOf("654321", "123456"), submissions)
            state.value = state.value.copy(emailCode = sent.copy(expired = true, retrySeconds = 0))
            render()
            save("expired")
            assertTrue(all().none { it.config.getOrNull(SemanticsActions.SetText) != null })
            click("Отправить новый код")
            assertEquals(listOf(email), requests)
            click("← Изменить email")
            input("new@example.invalid")
            click("Отправить код")
            assertEquals("new@example.invalid", requests.last())
        } finally { scene.close() }
    }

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
