package app.assister.android

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.api.RootLayout
import com.arkivanov.decompose.defaultComponentContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Точка входа: общий корень Decompose на контексте, привязанном к жизненному циклу Activity. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Тема только тёмная: панели прозрачные поверх фона приложения, значки светлые.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val app = application as AssisterApplication
        val graph = app.graph
        graph.filePicker.register(this)
        graph.speechRecognizer.register(this)
        val showWelcome = app.firstLaunch.shouldShowWelcome()
        // Пока приложение на экране, монитор закрывает недели на границе и проверяет её при каждом возврате.
        lifecycleScope.launch {
            app.profileReady.first { it }
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                graph.weekBoundaryMonitor.run { error ->
                    Log.e(AssisterApplication.TAG, "Не удалось обработать границу недели. Проверка повторится.", error)
                }
            }
        }
        setContent {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                Box(Modifier.fillMaxSize().background(AssisterTheme.colors.bgBase)) {
                    var onboarding by remember { mutableStateOf(showWelcome) }
                    var busy by remember { mutableStateOf(false) }
                    var error by remember { mutableStateOf<String?>(null) }
                    val profileReady by app.profileReady.collectAsState()
                    val scope = rememberCoroutineScope()
                    when {
                        onboarding -> AndroidWelcomeScreen(
                            onContinue = { zone ->
                                busy = true
                                error = null
                                scope.launch {
                                    // Выбранный пояс сохраняется до подготовки профиля: шаг пояса его не перезапишет.
                                    runCatching { withContext(graph.dispatchers.io) { graph.loadAccountTimeZone(zone) } }
                                        .onSuccess { app.firstLaunch.complete(); app.prepareProfile(); onboarding = false }
                                        .onFailure { error = "Не удалось сохранить профиль: ${it.message ?: "неизвестная ошибка"}" }
                                    busy = false
                                }
                            },
                            error = error,
                            busy = busy,
                            modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                        )
                        // Доска показывается после закрытия пропущенных недель, как на desktop.
                        !profileReady -> Box(Modifier.fillMaxSize().background(AssisterTheme.colors.bgBase))
                        else -> {
                            val root = remember { graph.rootComponentFactory(defaultComponentContext(), RootLayout.Mobile) }
                            graph.rootUi.Content(root, Modifier.fillMaxSize().safeDrawingPadding())
                        }
                    }
                }
            }
        }
    }
}
