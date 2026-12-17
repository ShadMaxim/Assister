package app.assister.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Шкала отступов. Источник значений — группа `space` в `design/tokens.json`. */
object AssisterSpacing {
    val xxs = 2.dp
    val xs = 4.dp
    val columnInset = 6.dp
    val s = 8.dp
    val m = 10.dp
    val toast = 12.dp
    val l = 14.dp
    val xl = 16.dp
    val xxl = 24.dp
}

/** Размеры элементов по платформам. Источник значений — группа `size` в `design/tokens.json`. */
object AssisterSizes {
    object Desktop {
        val conflictDialogWidth = 520.dp
        val conflictDialogHeight = 340.dp
        val syncDialogWidth = 400.dp
        val syncDialogHeight = 420.dp
        val projectDialogWidth = 520.dp
        val projectDialogHeight = 480.dp
        val projectInputHeight = 38.dp
        val projectButtonHeight = 34.dp
        val projectSwitchWidth = 38.dp
        val projectSwitchHeight = 22.dp
        val projectSwitchThumb = 18.dp
        val sidebar = 208.dp
        val cardPanel = 360.dp
        val welcomeWidth = 960.dp
        val welcomeHeight = 640.dp
        val welcomeSidebar = 380.dp
        val column = 236.dp
        val commandBar = 44.dp
        val quickAddWidth = 680.dp
        val quickAddHeight = 280.dp
        val emailCodeCell = 52.dp
        val quickAddFooter = 52.dp
        val quickAddChip = 28.dp
        val quickAddMic = 34.dp
        val quickAddBadge = 22.dp
        val quickAddButton = 32.dp
        val quickAddIndent = 52.dp
        val voiceWidth = 720.dp
        val voiceHeight = 460.dp
        val voiceWaveHeight = 26.dp
        val searchWidth = 720.dp
        val searchHeight = 560.dp
        val searchHeader = 56.dp
        val searchFooter = 36.dp
        val searchResult = 44.dp
        val searchToggle = 26.dp
        val searchIcon = 18.dp
        val statusBar = 30.dp
        val menuBarWidth = 320.dp
        val menuBarHeight = 480.dp
        val navItem = 28.dp
        val inboxRow = 52.dp
        val inboxChoice = 32.dp
        val inboxAction = 36.dp
        val projectDot = 7.dp
        val checkbox = 15.dp
        val toastMaxWidth = 720.dp
        val toastButton = 26.dp
        val toastIcon = 16.dp
    }

    object Ios {
        val touchTarget = 44.dp
        val listRow = 58.dp
        val settingsRow = 50.dp
        val checkbox = 22.dp
        val addButton = 55.dp
        val button = 49.dp
        val progressRing = 58.dp
        val progressHeight = 5.dp
        val pageInset = 17.dp
        val groupRadius = 19.dp
        val sheetRadius = 32.dp
    }

    object Android {
        val touchTarget = 48.dp
        val listRow = 56.dp
        val projectRow = 60.dp
        val projectProgressWidth = 120.dp
        val projectProgressHeight = 3.dp
        val bottomNav = 80.dp
        val micButton = 64.dp
        val chip = 36.dp
        val button = 48.dp
        val checkbox = 18.dp
    }

    /** Толщина линий: разделители и рамки, рамка чекбокса, полоса прогресса. */
    object Stroke {
        val hairline = 1.dp
        val control = 1.5.dp
        val progress = 2.dp
    }
}

@Immutable
data class AssisterShadow(
    val offsetX: Dp,
    val offsetY: Dp,
    val blur: Dp,
    val spread: Dp,
    val color: Color,
)

/** Тени и обводки. Источник значений — группа `shadow` в `design/tokens.json`. */
object AssisterShadows {
    val dialog = AssisterShadow(0.dp, 24.dp, 60.dp, 0.dp, Color(0x80000000))
    val toast = AssisterShadow(0.dp, 8.dp, 24.dp, 0.dp, Color(0x66000000))
    val selected = AssisterShadow(0.dp, 0.dp, 0.dp, 1.dp, Color(0xFFC6F36B))
    val recording = AssisterShadow(0.dp, 0.dp, 0.dp, 6.dp, Color(0x2EC6F36B))
}
