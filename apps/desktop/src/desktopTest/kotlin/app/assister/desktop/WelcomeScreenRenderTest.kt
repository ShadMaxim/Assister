package app.assister.desktop

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import java.io.File
import kotlin.test.Test
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class WelcomeScreenRenderTest {
    @Test fun rendersFirstLaunchWelcome() {
        val scene = ImageComposeScene(width = 960, height = 640, density = Density(1f)) {
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                WelcomeScreen(onContinue = {}, error = null, busy = false)
            }
        }
        try {
            val directory = File(System.getProperty("assister.renderDir") ?: "build/render-preview").apply { mkdirs() }
            File(directory, "welcome-first-launch.png").writeBytes(
                requireNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes,
            )
        } finally {
            scene.close()
        }
    }
}
