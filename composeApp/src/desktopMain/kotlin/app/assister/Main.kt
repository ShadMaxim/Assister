package app.assister

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.assister.core.ui.theme.AssisterPlatform
import app.assister.core.ui.theme.AssisterTheme

fun main() = application {
    val store = remember { BoardStore() }
    Window(onCloseRequest = ::exitApplication, title = "Assister", state = rememberWindowState(width = 1000.dp, height = 680.dp)) {
        AssisterTheme(platform = AssisterPlatform.Desktop) {
            var revision by remember { mutableIntStateOf(0) }
            val projects = remember(revision) { store.projects() }
            var selected by remember { mutableStateOf<String?>(null) }
            var projectName by remember { mutableStateOf("") }
            var columnName by remember { mutableStateOf("") }
            val current = projects.firstOrNull { it.id == selected } ?: projects.firstOrNull()
            Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                Column(Modifier.width(220.dp).fillMaxHeight().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Проекты", style = MaterialTheme.typography.titleLarge)
                    projects.forEach { project ->
                        TextButton(onClick = { selected = project.id }) { Text(project.name) }
                    }
                    OutlinedTextField(projectName, { projectName = it }, label = { Text("Новый проект") }, singleLine = true)
                    Button(enabled = projectName.isNotBlank(), onClick = {
                        store.createProject(projectName.trim()); projectName = ""; revision++
                    }) { Text("Создать") }
                }
                VerticalDivider()
                if (current == null) {
                    Text("Создайте первый проект", Modifier.padding(24.dp))
                } else {
                    Column(Modifier.weight(1f).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(current.name, style = MaterialTheme.typography.headlineMedium)
                        val columns = remember(current.id, revision) { store.columns(current.id) }
                        val cards = remember(current.id, revision) { store.cards(current.id) }
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            columns.forEach { column ->
                                Surface(Modifier.width(260.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                                    Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(column.title, style = MaterialTheme.typography.titleMedium)
                                        cards.filter { it.columnId == column.id }.forEach { card ->
                                            Surface(shape = MaterialTheme.shapes.small) {
                                                Row(Modifier.fillMaxWidth().padding(4.dp)) {
                                                    Checkbox(card.done, { store.setDone(card.id, it); revision++ })
                                                    Text(card.title, Modifier.padding(top = 12.dp, end = 8.dp))
                                                }
                                            }
                                        }
                                        var title by remember(column.id) { mutableStateOf("") }
                                        OutlinedTextField(title, { title = it }, label = { Text("Новая карточка") })
                                        TextButton(enabled = title.isNotBlank(), onClick = { store.addCard(column.id, title.trim()); title = ""; revision++ }) { Text("Добавить") }
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(columnName, { columnName = it }, label = { Text("Новая колонка") }, singleLine = true)
                            Button(enabled = columnName.isNotBlank(), onClick = { store.addColumn(current.id, columnName.trim()); columnName = ""; revision++ }) { Text("Добавить колонку") }
                        }
                    }
                }
            }
        }
    }
}
