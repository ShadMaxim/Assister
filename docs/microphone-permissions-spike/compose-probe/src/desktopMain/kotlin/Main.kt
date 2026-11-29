import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import java.nio.file.Path

fun main() = application {
    var message by remember { mutableStateOf("Готово к проверке") }
    Window(onCloseRequest = ::exitApplication, title = "Assister Compose — проверка разрешений") {
        Column(Modifier.padding(24.dp)) {
            Text(message)
            Button(onClick = {
                try {
                    val launcher = Path.of(System.getProperty("jpackage.app-path"))
                    val helper = launcher.parent.resolve("PermissionHelper.app/Contents/MacOS/AssisterPermissions")
                    val process = ProcessBuilder(helper.toString()).inheritIO().start()
                    message = "Помощник запущен"
                    process.onExit().thenAccept { println("Помощник завершён: ${it.exitValue()}") }
                } catch (error: Exception) {
                    message = "Ошибка запуска: ${error.message}"
                }
            }) { Text("Открыть Swift-помощник") }
        }
    }
}
