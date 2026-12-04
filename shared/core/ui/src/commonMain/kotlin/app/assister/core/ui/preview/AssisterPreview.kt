package app.assister.core.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

@Composable
fun AssisterPreview(
    modifier: Modifier = Modifier,
    padding: Dp = AssisterSpacing.xl,
    formFactor: AssisterFormFactor = AssisterFormFactor.Desktop,
    content: @Composable () -> Unit,
) {
    AssisterTheme(formFactor) {
        Box(Modifier.background(AssisterTheme.colors.bgBase).then(modifier).padding(padding)) {
            content()
        }
    }
}
