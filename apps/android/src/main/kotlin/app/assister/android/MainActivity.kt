package app.assister.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import app.assister.core.ui.theme.AssisterPlatform
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.ui.AndroidRootContent
import com.arkivanov.decompose.defaultComponentContext

/** Точка входа: общий корень Decompose на контексте, привязанном к жизненному циклу Activity. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val graph = (application as AssisterApplication).graph
        val root = graph.rootComponentFactory(defaultComponentContext())
        if (savedInstanceState == null) root.showProjects()
        setContent {
            AssisterTheme(platform = AssisterPlatform.Android) {
                // Системные отступы до нижней навигации Android (A02) применяются ко всему корню.
                AndroidRootContent(
                    component = root,
                    modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                )
            }
        }
    }
}
