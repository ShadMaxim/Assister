package app.assister.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.coroutines.delay

@Composable
fun TransientNotice(message: String) {
    var visible by remember(message) { mutableStateOf(true) }
    LaunchedEffect(message) {
        delay(4000)
        visible = false
    }
    if (!visible) return
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(AssisterSpacing.l), contentAlignment = Alignment.BottomCenter) {
        Text(
            text = message,
            color = AssisterTheme.colors.textPrimary,
            style = AssisterTheme.typography.bodyStrong,
            modifier = Modifier.background(AssisterTheme.colors.surfaceRaised, AssisterTheme.shapes.card)
                .padding(AssisterSpacing.toast).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}
