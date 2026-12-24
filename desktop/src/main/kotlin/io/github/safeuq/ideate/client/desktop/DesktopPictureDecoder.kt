package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.safeuq.ideate.client.ui.DecodedPicture
import io.github.safeuq.ideate.client.ui.PictureDecoder
import io.github.safeuq.ideate.client.ui.SVG_FORMAT
import io.github.safeuq.ideate.client.ui.pictureSample
import io.github.safeuq.ideate.client.ui.svgScale
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.math.ceil
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.Point
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.svg.SVGDOM
import org.jetbrains.skia.svg.SVGLength
import org.jetbrains.skia.svg.SVGLengthContext
import org.jetbrains.skia.svg.SVGLengthUnit

/**
 * Skia reads the size first. A picture too large for it is read by Java's `ImageIO`, which can
 * leave out pixels while reading.
 */
object DesktopPictureDecoder : PictureDecoder {
  override fun decode(data: ByteArray): DecodedPicture? {
    val codec = Codec.makeFromData(Data.makeFromBytes(data))
    val sample = pictureSample(codec.width, codec.height)
    val image =
      if (sample == 1) Image.makeFromEncoded(data).toComposeImageBitmap()
      else readSmaller(data, sample) ?: return null
    return DecodedPicture(image, codec.width, codec.height, codec.encodedImageFormat.name)
  }

  /** As Compose's `SvgPainter`, whose [SVGDOM] has nothing that loads a file or an address. */
  override fun decodeSvg(text: String): DecodedPicture? {
    val document = SVGDOM(Data.makeFromBytes(text.encodeToByteArray()))
    val root = document.root ?: return null
    val box = root.viewBox
    // Skia gives a relative size, also one that isn't written, as 0.
    val size =
      root.getIntrinsicSize(SVGLengthContext(100f, 100f)).takeIf { it.x > 0 && it.y > 0 }
        ?: Point(box?.width ?: 100f, box?.height ?: 100f)
    if (!(size.x > 0 && size.y > 0)) return null
    if (box == null) root.viewBox = Rect.makeWH(size.x, size.y)
    root.width = SVGLength(100f, SVGLengthUnit.PERCENTAGE)
    root.height = SVGLength(100f, SVGLengthUnit.PERCENTAGE)
    val scale = svgScale(size.x, size.y)
    val width = ceil(size.x * scale).toInt()
    val height = ceil(size.y * scale).toInt()
    document.setContainerSize(width.toFloat(), height.toFloat())
    val image =
      Surface.makeRasterN32Premul(width, height).use { surface ->
        document.render(surface.canvas)
        surface.makeImageSnapshot().toComposeImageBitmap()
      }
    return DecodedPicture(image, ceil(size.x).toInt(), ceil(size.y).toInt(), SVG_FORMAT)
  }

  // shortcut: ImageIO has no WebP reader, so a huge WebP picture isn't loaded.
  private fun readSmaller(data: ByteArray, sample: Int): ImageBitmap? =
    ImageIO.createImageInputStream(ByteArrayInputStream(data)).use { input ->
      val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return null
      try {
        reader.input = input
        val parameters = reader.defaultReadParam
        parameters.setSourceSubsampling(sample, sample, 0, 0)
        reader.read(0, parameters).toComposeImageBitmap()
      } finally {
        reader.dispose()
      }
    }
}
