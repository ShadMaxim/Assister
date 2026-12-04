package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.preview.AssisterPreview

/** Поле ввода, которое отправляет непустой текст и очищается. Текст поля — локальное состояние UI. */
@Composable
internal fun SubmitField(placeholder: String, onSubmit: (String) -> Unit, modifier: Modifier = Modifier) {
    var text by rememberSaveable { mutableStateOf("") }
    AssisterTextField(
        value = text,
        onValueChange = { text = it },
        placeholder = placeholder,
        onSubmit = {
            if (text.isNotBlank()) {
                onSubmit(text.trim())
                text = ""
            }
        },
        modifier = modifier,
    )
}

@Composable
@Preview(name = "Добавление колонки", widthDp = 300)
private fun SubmitField_DefaultPreview() {
    AssisterPreview {
        SubmitField("Название колонки", onSubmit = {}, modifier = Modifier.fillMaxWidth())
    }
}
