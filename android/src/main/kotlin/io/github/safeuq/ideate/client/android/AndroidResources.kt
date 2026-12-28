package io.github.safeuq.ideate.client.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.caverock.androidsvg.RenderOptions
import com.caverock.androidsvg.SVG
import io.github.safeuq.ideate.client.ui.IconJar
import io.github.safeuq.ideate.client.ui.IconProvider
import io.github.safeuq.ideate.client.ui.svgScale
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
import io.github.safeuq.ideate.client.ui.theme.LafManager
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.min

/**
 * Fonts and icons packaged as assets by the `clientAssets` Gradle task, from JetBrains Client's
 * install.
 */
object AndroidResources {
  fun fonts(context: Context): ClientFonts {
    val assets = context.assets
    fun font(name: String, weight: FontWeight, style: FontStyle = FontStyle.Normal) =
      Font("fonts/$name", assets, weight, style)
    return ClientFonts(
      editor =
        FontFamily(
          font("JetBrainsMono-Regular.ttf", FontWeight.Normal),
          font("JetBrainsMono-Bold.ttf", FontWeight.Bold),
          font("JetBrainsMono-Italic.ttf", FontWeight.Normal, FontStyle.Italic),
          font("JetBrainsMono-BoldItalic.ttf", FontWeight.Bold, FontStyle.Italic),
        ),
      ui =
        FontFamily(
          font("Inter-Regular.otf", FontWeight.Normal),
          font("Inter-SemiBold.otf", FontWeight.SemiBold),
        ),
    )
  }

  /**
   * [IconJar] needs a file; the jar asset (all of the client's SVGs) is copied out on every start,
   * so an app update brings new icons.
   */
  /** Once per process: a project's window may still read the file when the next one opens. */
  fun iconJar(context: Context): IconJar =
    iconJar
      ?: run {
        val file = File(context.noBackupFilesDir, "icons.jar")
        context.assets.open(file.name).use { input -> file.outputStream().use { input.copyTo(it) } }
        IconJar(file).also { iconJar = it }
      }

  private var iconJar: IconJar? = null

  /** Icons from [IconJar], drawn once into a bitmap at the screen's density with AndroidSVG. */
  class SvgIcons(private val jar: IconJar, private val density: Float) : IconProvider {
    private val cache = ConcurrentHashMap<String, Painter?>()

    /** These icons at the zoom [factor], drawn for its pixels. */
    fun zoomed(factor: Float) = if (factor == 1f) this else SvgIcons(jar, density * factor)

    /** Reads [LafManager.currentTheme], so a composable asking for an icon redraws on a switch. */
    override fun painter(path: String): Painter? = painter(path, LafManager.currentTheme.isDark)

    override fun darkPainter(path: String): Painter? = painter(path, isDark = true)

    private fun painter(path: String, isDark: Boolean): Painter? {
      val theme = LafManager.currentTheme
      return cache.computeIfAbsent("${theme.id}:$isDark:$path") {
        (jar.svg(path, theme, isDark) ?: IconJar.extra(path, theme, isDark))
          // A project's own icon can be broken: the caller then draws something else.
          ?.let { svg -> runCatching { render(svg) }.getOrNull() } ?: IconJar.image(path)
      }
    }

    private fun render(text: String): Painter? {
      if ("<!ENTITY" in text) return null // as in AndroidPictureDecoder.decodeSvg
      val svg = SVG.getFromString(text)
      // Width and height in the SVG are in logical px (16 for most icons); -1 when missing.
      val width = svg.documentWidth.takeIf { it > 0 } ?: 16f
      val height = svg.documentHeight.takeIf { it > 0 } ?: 16f
      // AndroidSVG scales to the viewport only when the size is relative: with width="16" it draws
      // 16 px.
      if (svg.documentViewBox == null) svg.setDocumentViewBox(0f, 0f, width, height)
      svg.setDocumentWidth("100%")
      svg.setDocumentHeight("100%")
      // The size is only a number in the file, and Android can't draw a bitmap of over 100 MB.
      val scale = min(density, svgScale(width, height))
      val bitmap =
        Bitmap.createBitmap(
          ceil(width * scale).toInt(),
          ceil(height * scale).toInt(),
          Bitmap.Config.ARGB_8888,
        )
      svg.renderToCanvas(
        Canvas(bitmap),
        RenderOptions().viewPort(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()),
      )
      return BitmapPainter(bitmap.asImageBitmap())
    }
  }
}
