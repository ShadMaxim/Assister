package app.assister.week.ui.mobile

import app.assister.week.ui.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.assister.week.api.*

/** Телефонная «Моя неделя»: карточку открывает корень навигации по событию компонента. */
@Composable
fun MyWeekContent(component: MyWeekComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    MyWeekScreen(state, component::onIntent, modifier)
}
