package app.assister.desktop

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.Image
import java.awt.Taskbar
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/** Видимое имя приложения. Внутренние идентификаторы и папка данных остаются Assister. */
internal const val APP_NAME = "Ritm"

/** Иконка Ritm из ресурсов; исходник и генератор — design/icon. */
internal object AppIcon {
    private val image: BufferedImage by lazy { readImage("ritm/icon.png") }

    val painter: Painter by lazy { BitmapPainter(image.toComposeImageBitmap()) }

    /** Плитка для трея Windows: 16 px и 32 px для масштаба 200%. */
    fun trayImage(): Image = java.awt.image.BaseMultiResolutionImage(readImage("ritm/tray-16.png"), readImage("ritm/tray-32.png"))

    /** Иконка в доке при запуске без пакета .app; в пакете она та же, что в Ritm.icns. */
    fun installTaskbarIcon() {
        if (!Taskbar.isTaskbarSupported()) return
        val taskbar = Taskbar.getTaskbar()
        if (taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) runCatching { taskbar.iconImage = image }
    }

    private fun readImage(path: String): BufferedImage =
        checkNotNull(AppIcon::class.java.classLoader.getResourceAsStream(path)) { "Нет ресурса $path" }.use(ImageIO::read)
}
