package app.assister.core.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat

/**
 * Рендерит витрину темы без окна: проверяет, что тема закрашивает фон, и сохраняет
 * снимки в `build/theme-preview` для просмотра глазами.
 */
@OptIn(ExperimentalComposeUiApi::class)
class ThemeRenderTest {
    @Test
    fun desktopShowcase() = render("desktop", AssisterFormFactor.Desktop, width = 720, height = 560)

    @Test
    fun androidShowcase() = render("android", AssisterFormFactor.Mobile, width = 412, height = 640)

    private fun render(name: String, formFactor: AssisterFormFactor, width: Int, height: Int) {
        val scale = 2
        val scene = ImageComposeScene(width * scale, height * scale, Density(scale.toFloat())) {
            AssisterTheme(formFactor = formFactor) { Showcase() }
        }
        try {
            val image = scene.render()
            val bitmap = Bitmap.makeFromImage(image)
            assertEquals(
                "%08X".format(DarkAssisterColors.bgBase.toArgb()),
                "%08X".format(bitmap.getColor(1, 1)),
                "Фон витрины должен быть bg.base",
            )
            val dir = File(requireNotNull(System.getProperty("assister.renderDir"))).apply { mkdirs() }
            File(dir, "$name.png").writeBytes(requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).bytes)
        } finally {
            scene.close()
        }
    }
}

@Composable
private fun Showcase() {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val shapes = AssisterTheme.shapes
    Column(
        Modifier.fillMaxSize().background(colors.bgBase).padding(AssisterSpacing.xxl),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.l),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
            Text("Неделя 48", style = type.heroTitle)
            Text("W48 · 23–29.11 · 3/7 · закрытие через 1д 6ч", style = type.meta, color = colors.textMuted)
        }
        Text("ТЕКУЩАЯ НЕДЕЛЯ", style = type.columnTitle, color = colors.textSecondary)
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.surfaceSelected, shapes.card)
                .border(1.dp, colors.accent, shapes.card)
                .padding(AssisterSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        ) {
            Checkbox(checked = false, onCheckedChange = {})
            Column(Modifier.weight(1f)) {
                Text("Обновить экран поиска", style = type.listTitle)
                Text("до 30.11 · [2/5] · 3 комм", style = type.meta, color = colors.textMuted)
            }
            Text("↻1", style = type.meta, color = colors.warning)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.surfaceRaised, shapes.card)
                .border(1.dp, colors.borderDefault, shapes.card)
                .padding(AssisterSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        ) {
            Checkbox(checked = true, onCheckedChange = {})
            Text("Ревью MR по аналитике", style = type.listTitle, color = colors.textDone, modifier = Modifier.weight(1f))
            Text("до 27.11", style = type.meta, color = colors.danger)
        }
        OutlinedTextField(
            value = "",
            onValueChange = {},
            placeholder = { Text("Найти или скомандовать…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {}) { Text("Добавить") }
            OutlinedButton(onClick = {}) { Text("Отмена") }
            TextButton(onClick = {}) { Text("Ещё") }
            Switch(checked = true, onCheckedChange = {})
        }
        Text("ЦВЕТА ПРОЕКТОВ", style = type.label, color = colors.textMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            (listOf(colors.accent, colors.warning, colors.danger) + colors.projects.all).forEach { color ->
                Box(Modifier.size(24.dp).background(color, shapes.tag))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.xl), verticalAlignment = Alignment.Bottom) {
            Text("12", style = type.number)
            Text("открыто", style = type.caption, color = colors.textMuted)
            Text("Сводка недели", style = type.screenTitle)
        }
    }
}
