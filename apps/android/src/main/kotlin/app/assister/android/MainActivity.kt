package app.assister.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import app.assister.core.ui.theme.AssisterPlatform
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.ui.AndroidRootContent
import com.arkivanov.decompose.defaultComponentContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Точка входа: общий корень Decompose на контексте, привязанном к жизненному циклу Activity. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val graph = (application as AssisterApplication).graph
        graph.filePicker.register(this)
        graph.speechRecognizer.register(this)
        val firstLaunch = AndroidFirstLaunchState(applicationContext, graph.appDirectories)
        val showWelcome = firstLaunch.shouldShowWelcome()
        setContent {
            AssisterTheme(platform = AssisterPlatform.Android) {
                var onboarding by remember { mutableStateOf(showWelcome) }
                var busy by remember { mutableStateOf(false) }
                var error by remember { mutableStateOf<String?>(null) }
                val scope = rememberCoroutineScope()
                if (onboarding) {
                    AndroidWelcomeScreen(
                        onContinue = { zone ->
                            busy = true
                            error = null
                            scope.launch {
                                runCatching { withContext(graph.dispatchers.io) { graph.loadAccountTimeZone(zone) } }
                                    .onSuccess { firstLaunch.complete(); onboarding = false }
                                    .onFailure { error = "Не удалось сохранить профиль: ${it.message ?: "неизвестная ошибка"}" }
                                busy = false
                            }
                        },
                        error = error,
                        busy = busy,
                        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                    )
                } else {
                    val root = remember { graph.rootComponentFactory(defaultComponentContext()).also { if (savedInstanceState == null) it.showProjects() } }
                    AndroidRootContent(component = root, modifier = Modifier.fillMaxSize().safeDrawingPadding())
                }
            }
        }
    }
}
