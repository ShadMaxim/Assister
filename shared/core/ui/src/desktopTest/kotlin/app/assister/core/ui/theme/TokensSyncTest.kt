package app.assister.core.ui.theme

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Сверяет токены в коде с `design/tokens.json` в обе стороны: новый токен в файле
 * без значения в коде, лишний токен в коде и любое расхождение значений роняют тест.
 */
class TokensSyncTest {
    private val tokens: JsonObject = Json.parseToJsonElement(
        File(requireNotNull(System.getProperty("assister.tokens")) { "Не задан путь assister.tokens" }).readText(),
    ).jsonObject

    @Test
    fun colorsMatchTokens() {
        val c = DarkAssisterColors
        val expected = mapOf(
            "bg.base" to c.bgBase,
            "bg.sunken" to c.bgSunken,
            "surface.sidebar" to c.surfaceSidebar,
            "surface.raised" to c.surfaceRaised,
            "surface.selected" to c.surfaceSelected,
            "surface.muted" to c.surfaceMuted,
            "surface.toast" to c.surfaceToast,
            "border.subtle" to c.borderSubtle,
            "border.default" to c.borderDefault,
            "border.strong" to c.borderStrong,
            "chip.selected" to c.chipSelected,
            "chip.selectedBorder" to c.chipSelectedBorder,
            "track" to c.track,
            "text.primary" to c.textPrimary,
            "text.secondary" to c.textSecondary,
            "text.muted" to c.textMuted,
            "text.done" to c.textDone,
            "control.border" to c.controlBorder,
            "control.off" to c.controlOff,
            "accent.default" to c.accent,
            "accent.on" to c.onAccent,
            "accent.text" to c.accentText,
            "accent.soft" to c.accentSoft,
            "accent.highlight" to c.accentHighlight,
            "warning.default" to c.warning,
            "warning.soft" to c.warningSoft,
            "danger.default" to c.danger,
            "danger.soft" to c.dangerSoft,
            "scrim" to c.scrim,
            "project.green" to c.projects.green,
            "project.blue" to c.projects.blue,
            "project.yellow" to c.projects.yellow,
            "project.pink" to c.projects.pink,
            "project.violet" to c.projects.violet,
            "project.teal" to c.projects.teal,
        )
        val actual = leaves(group("color"))
        assertEquals(actual.keys, expected.keys, "Набор цветов в tokens.json и AssisterColors различается")
        expected.forEach { (path, color) ->
            assertEquals(parseColor(actual.getValue(path).jsonPrimitive.content), hex(color.toArgb()), "color.$path")
        }
    }

    @Test
    fun typographyMatchesTokens() {
        listOf(AssisterFormFactor.Desktop to "desktop", AssisterFormFactor.Mobile to "android").forEach { (platform, key) ->
            val t = assisterTypography(platform, AssisterFonts.System)
            val styles = mapOf(
                "body" to t.body,
                "bodyStrong" to t.bodyStrong,
                "caption" to t.caption,
                "listTitle" to t.listTitle,
                "screenTitle" to t.screenTitle,
                "searchInput" to t.searchInput,
                "quickAddInput" to t.quickAddInput,
                "panelTitle" to t.panelTitle,
                "heroTitle" to t.heroTitle,
                "columnTitle" to t.columnTitle,
                "label" to t.label,
                "meta" to t.meta,
                "number" to t.number,
            )
            val actual = leaves(group("type").getValue(key).jsonObject)
            assertEquals(actual.keys, styles.keys, "Набор стилей type.$key различается")
            styles.forEach { (name, style) -> assertStyle("type.$key.$name", actual.getValue(name).jsonObject, style) }
        }
    }

    @Test
    fun radiusMatchesTokens() = assertDimens(
        "radius",
        mapOf(
            "tag" to AssisterRadius.tag,
            "item" to AssisterRadius.item,
            "card" to AssisterRadius.card,
            "control" to AssisterRadius.control,
            "panel" to AssisterRadius.panel,
            "popover" to AssisterRadius.popover,
            "dialog" to AssisterRadius.dialog,
            "chip" to AssisterRadius.chip,
            "sheet" to AssisterRadius.sheet,
        ),
    )

    @Test
    fun spacingMatchesTokens() = assertDimens(
        "space",
        mapOf(
            "xxs" to AssisterSpacing.xxs,
            "xs" to AssisterSpacing.xs,
            "columnInset" to AssisterSpacing.columnInset,
            "s" to AssisterSpacing.s,
            "m" to AssisterSpacing.m,
            "toast" to AssisterSpacing.toast,
            "l" to AssisterSpacing.l,
            "xl" to AssisterSpacing.xl,
            "xxl" to AssisterSpacing.xxl,
        ),
    )

    @Test
    fun sizesMatchTokens() = assertDimens(
        "size",
        mapOf(
            "desktop.conflictDialogWidth" to AssisterSizes.Desktop.conflictDialogWidth,
            "desktop.conflictDialogHeight" to AssisterSizes.Desktop.conflictDialogHeight,
            "desktop.syncDialogWidth" to AssisterSizes.Desktop.syncDialogWidth,
            "desktop.syncDialogHeight" to AssisterSizes.Desktop.syncDialogHeight,
            "desktop.projectDialogWidth" to AssisterSizes.Desktop.projectDialogWidth,
            "desktop.projectDialogHeight" to AssisterSizes.Desktop.projectDialogHeight,
            "desktop.projectInputHeight" to AssisterSizes.Desktop.projectInputHeight,
            "desktop.projectButtonHeight" to AssisterSizes.Desktop.projectButtonHeight,
            "desktop.projectSwitchWidth" to AssisterSizes.Desktop.projectSwitchWidth,
            "desktop.projectSwitchHeight" to AssisterSizes.Desktop.projectSwitchHeight,
            "desktop.projectSwitchThumb" to AssisterSizes.Desktop.projectSwitchThumb,
            "desktop.sidebar" to AssisterSizes.Desktop.sidebar,
            "desktop.cardPanel" to AssisterSizes.Desktop.cardPanel,
            "desktop.welcomeWidth" to AssisterSizes.Desktop.welcomeWidth,
            "desktop.welcomeHeight" to AssisterSizes.Desktop.welcomeHeight,
            "desktop.welcomeSidebar" to AssisterSizes.Desktop.welcomeSidebar,
            "desktop.column" to AssisterSizes.Desktop.column,
            "desktop.commandBar" to AssisterSizes.Desktop.commandBar,
            "desktop.voiceWidth" to AssisterSizes.Desktop.voiceWidth,
            "desktop.voiceHeight" to AssisterSizes.Desktop.voiceHeight,
            "desktop.voiceWaveHeight" to AssisterSizes.Desktop.voiceWaveHeight,
            "desktop.searchWidth" to AssisterSizes.Desktop.searchWidth,
            "desktop.searchHeight" to AssisterSizes.Desktop.searchHeight,
            "desktop.searchHeader" to AssisterSizes.Desktop.searchHeader,
            "desktop.quickAddWidth" to AssisterSizes.Desktop.quickAddWidth,
            "desktop.quickAddHeight" to AssisterSizes.Desktop.quickAddHeight,
            "desktop.emailCodeCell" to AssisterSizes.Desktop.emailCodeCell,
            "desktop.quickAddFooter" to AssisterSizes.Desktop.quickAddFooter,
            "desktop.quickAddChip" to AssisterSizes.Desktop.quickAddChip,
            "desktop.quickAddMic" to AssisterSizes.Desktop.quickAddMic,
            "desktop.quickAddBadge" to AssisterSizes.Desktop.quickAddBadge,
            "desktop.quickAddButton" to AssisterSizes.Desktop.quickAddButton,
            "desktop.quickAddIndent" to AssisterSizes.Desktop.quickAddIndent,
            "desktop.searchFooter" to AssisterSizes.Desktop.searchFooter,
            "desktop.searchResult" to AssisterSizes.Desktop.searchResult,
            "desktop.searchToggle" to AssisterSizes.Desktop.searchToggle,
            "desktop.searchIcon" to AssisterSizes.Desktop.searchIcon,
            "desktop.statusBar" to AssisterSizes.Desktop.statusBar,
            "desktop.menuBarWidth" to AssisterSizes.Desktop.menuBarWidth,
            "desktop.menuBarHeight" to AssisterSizes.Desktop.menuBarHeight,
            "desktop.navItem" to AssisterSizes.Desktop.navItem,
            "desktop.inboxRow" to AssisterSizes.Desktop.inboxRow,
            "desktop.inboxChoice" to AssisterSizes.Desktop.inboxChoice,
            "desktop.inboxAction" to AssisterSizes.Desktop.inboxAction,
            "desktop.projectDot" to AssisterSizes.Desktop.projectDot,
            "desktop.checkbox" to AssisterSizes.Desktop.checkbox,
            "desktop.toastMaxWidth" to AssisterSizes.Desktop.toastMaxWidth,
            "desktop.toastButton" to AssisterSizes.Desktop.toastButton,
            "desktop.toastIcon" to AssisterSizes.Desktop.toastIcon,
            "ios.touchTarget" to AssisterSizes.Ios.touchTarget,
            "ios.listRow" to AssisterSizes.Ios.listRow,
            "ios.settingsRow" to AssisterSizes.Ios.settingsRow,
            "ios.checkbox" to AssisterSizes.Ios.checkbox,
            "ios.addButton" to AssisterSizes.Ios.addButton,
            "ios.button" to AssisterSizes.Ios.button,
            "ios.progressRing" to AssisterSizes.Ios.progressRing,
            "ios.progressHeight" to AssisterSizes.Ios.progressHeight,
            "ios.pageInset" to AssisterSizes.Ios.pageInset,
            "ios.groupRadius" to AssisterSizes.Ios.groupRadius,
            "ios.sheetRadius" to AssisterSizes.Ios.sheetRadius,
            "android.touchTarget" to AssisterSizes.Android.touchTarget,
            "android.listRow" to AssisterSizes.Android.listRow,
            "android.projectRow" to AssisterSizes.Android.projectRow,
            "android.projectProgressWidth" to AssisterSizes.Android.projectProgressWidth,
            "android.projectProgressHeight" to AssisterSizes.Android.projectProgressHeight,
            "android.bottomNav" to AssisterSizes.Android.bottomNav,
            "android.micButton" to AssisterSizes.Android.micButton,
            "android.chip" to AssisterSizes.Android.chip,
            "android.button" to AssisterSizes.Android.button,
            "android.checkbox" to AssisterSizes.Android.checkbox,
            "stroke.hairline" to AssisterSizes.Stroke.hairline,
            "stroke.control" to AssisterSizes.Stroke.control,
            "stroke.progress" to AssisterSizes.Stroke.progress,
        ),
    )

    @Test
    fun shadowsMatchTokens() {
        val expected = mapOf(
            "dialog" to AssisterShadows.dialog,
            "toast" to AssisterShadows.toast,
            "selected" to AssisterShadows.selected,
            "recording" to AssisterShadows.recording,
        )
        val actual = leaves(group("shadow"))
        assertEquals(actual.keys, expected.keys, "Набор теней различается")
        expected.forEach { (name, shadow) ->
            val json = actual.getValue(name).jsonObject
            assertEquals(px(json, "offsetX"), shadow.offsetX.value, "shadow.$name.offsetX")
            assertEquals(px(json, "offsetY"), shadow.offsetY.value, "shadow.$name.offsetY")
            assertEquals(px(json, "blur"), shadow.blur.value, "shadow.$name.blur")
            assertEquals(px(json, "spread"), shadow.spread.value, "shadow.$name.spread")
            assertEquals(parseColor(json.getValue("color").jsonPrimitive.content), hex(shadow.color.toArgb()), "shadow.$name.color")
        }
    }

    private fun assertStyle(path: String, json: JsonObject, style: TextStyle) {
        val family = when (val ref = json.getValue("fontFamily").jsonPrimitive.content) {
            "{font.family.sans}" -> FontFamily.SansSerif
            "{font.family.mono}" -> FontFamily.Monospace
            else -> error("$path: неизвестное семейство $ref")
        }
        assertEquals(family, style.fontFamily, "$path.fontFamily")
        assertEquals(json.getValue("fontWeight").jsonPrimitive.int, style.fontWeight?.weight, "$path.fontWeight")
        assertEquals(px(json, "fontSize").sp, style.fontSize, "$path.fontSize")
        assertEquals(px(json, "lineHeight").sp, style.lineHeight, "$path.lineHeight")
        val letterSpacing = json["letterSpacing"]?.jsonPrimitive?.content?.removeSuffix("em")?.toFloat()?.em
            ?: TextUnit.Unspecified
        assertEquals(letterSpacing, style.letterSpacing, "$path.letterSpacing")
    }

    private fun assertDimens(groupName: String, expected: Map<String, Dp>) {
        val actual = leaves(group(groupName))
        assertEquals(actual.keys, expected.keys, "Набор токенов $groupName различается")
        expected.forEach { (path, dp) ->
            assertEquals(px(actual.getValue(path).jsonPrimitive.content), dp.value, "$groupName.$path")
        }
    }

    private fun group(name: String): JsonObject = tokens.getValue(name).jsonObject

    /** Листья группы токенов: путь через точку → `$value`. Служебные ключи `$…` пропускаются. */
    private fun leaves(node: JsonObject, prefix: String = ""): Map<String, JsonElement> = buildMap {
        for ((key, value) in node) {
            if (key.startsWith('$')) continue
            val path = if (prefix.isEmpty()) key else "$prefix.$key"
            val obj = value.jsonObject
            val leaf = obj["\$value"]
            if (leaf != null) put(path, leaf) else putAll(leaves(obj, path))
        }
    }

    private fun px(value: String): Float = value.removeSuffix("px").toFloat()

    private fun px(json: JsonObject, key: String): Float = px(json.getValue(key).jsonPrimitive.content)

    private fun parseColor(value: String): String {
        val argb = if (value.startsWith("#")) {
            0xFF000000.toInt() or value.removePrefix("#").toInt(16)
        } else {
            val parts = value.removePrefix("rgba(").removeSuffix(")").split(",").map { it.trim() }
            val (r, g, b) = parts.take(3).map { it.toInt() }
            val a = (parts[3].toFloat() * 255).roundToInt()
            (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return hex(argb)
    }

    private fun hex(argb: Int): String = "%08X".format(argb)
}
