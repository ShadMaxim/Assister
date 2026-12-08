package app.assister.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/** Подписи сочетаний клавиш: на macOS — символы ⌘ и ⌥, на Windows — Ctrl, Alt и Win. Выбирает приложение по ОС. */
@Immutable
data class ShortcutLabels(val search: String, val voice: String, val quickAdd: String, val undo: String) {
    companion object {
        val MacOs = ShortcutLabels(search = "⌘K", voice = "⌥Space", quickAdd = "⌥⌘N", undo = "⌘Z")
        val Windows = ShortcutLabels(search = "Ctrl+K", voice = "Alt+Space", quickAdd = "Win+Alt+N", undo = "")
    }
}

internal val LocalShortcutLabels = staticCompositionLocalOf { ShortcutLabels.MacOs }
