package app.assister.week.ui.desktop

import app.assister.week.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.core.ui.preview.AssisterPreview
import app.assister.week.api.MyWeekComponent
import app.assister.week.api.MyWeekUiState
import app.assister.week.ui.preview.previewMyWeek
import app.assister.week.ui.preview.previewMyWeekComponent

@Composable
fun MyWeekContent(component: MyWeekComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    MyWeekScreen(state, component::onIntent, modifier)
}

@Composable
@Preview(name = "Моя неделя", widthDp = 940, heightDp = 670)
private fun MyWeekContent_CardsPreview() {
    AssisterPreview(padding = 0.dp) {
        MyWeekContent(remember { previewMyWeekComponent(previewMyWeek) }, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Ошибка", widthDp = 940, heightDp = 670)
private fun MyWeekContent_ErrorPreview() {
    AssisterPreview(padding = 0.dp) {
        MyWeekContent(remember { previewMyWeekComponent(MyWeekUiState.Error) }, Modifier.fillMaxSize())
    }
}
