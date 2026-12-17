package app.assister.desktop

import app.assister.core.auth.GoogleLogin
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class WelcomeScreenRenderTest {
    @Test fun googleOnlyAppearsInTestModeAndAllowsCancellation() {
        val google = androidx.compose.runtime.mutableStateOf<GoogleLogin?>(null)
        val events = mutableListOf<Boolean>()
        val scene = ImageComposeScene(width = 960, height = 720, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                val waiting = google.value == GoogleLogin.Waiting
                WelcomeScreen(onContinue = {}, error = null, busy = waiting, google = google.value, onGoogle = { events.add(it) })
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
            scene.render().use { File(dir, "h13-welcome.png").writeBytes(requireNotNull(it.encodeToData(EncodedImageFormat.PNG)).bytes) }
            google.value = GoogleLogin.Waiting
            requireNotNull(requireNotNull(button("Отменить вход")).config[SemanticsActions.OnClick].action)()
            assertEquals(listOf(false, true), events)
        } finally {
            scene.close()
        }
    }

    @Test fun rendersFirstLaunchWelcome() {
        render(false)
        render(true)
    }

    private fun render(signIn: Boolean) {
        var submitted: Pair<String, String>? = null
        var registered: Pair<String, String>? = null
        val scene = ImageComposeScene(width = 960, height = 640, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                WelcomeScreen(onContinue = {}, error = null, busy = false, onSignIn = { email, password -> submitted = email to password },
                    onRegister = { email, password -> registered = email to password })
            }
        }
        try {
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun all() = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
            fun click(label: String) {
                val button = all().single { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true }
                requireNotNull(button.config[SemanticsActions.OnClick].action)()
                scene.render()
            }
            scene.render()
            if (signIn) click("Войти по email")
            val directory = File(System.getProperty("assister.renderDir") ?: "build/render-preview").apply { mkdirs() }
            File(directory, if (signIn) "welcome-login.png" else "welcome-first-launch.png").writeBytes(
                requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes,
            )
            if (signIn) {
                fun fields() = all().filter { it.config.getOrNull(SemanticsActions.SetText) != null }
                assertEquals(2, fields().size)
                listOf(" user@example.invalid ", "test-password").forEachIndexed { index, text ->
                    requireNotNull(fields()[index].config[SemanticsActions.SetText].action)(AnnotatedString(text))
                    scene.render()
                }
                click("Войти")
                assertEquals("user@example.invalid" to "test-password", submitted)
                assertTrue(fields().last().config[SemanticsProperties.EditableText].text.isEmpty())
                click("Создать аккаунт")
                assertEquals(3, fields().size)
                for (i in 1..2) {
                    requireNotNull(fields()[i].config[SemanticsActions.SetText].action)(AnnotatedString("new-password"))
                    scene.render()
                }
                click("Зарегистрироваться")
                assertEquals("user@example.invalid" to "new-password", registered)
                assertTrue(fields().drop(1).all { it.config[SemanticsProperties.EditableText].text.isEmpty() })
                click("Вернуться ко входу")
                assertEquals(2, fields().size)
            }
        } finally {
            scene.close()
        }
    }
}
