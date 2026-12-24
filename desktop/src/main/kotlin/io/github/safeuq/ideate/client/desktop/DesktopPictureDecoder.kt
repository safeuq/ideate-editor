package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.safeuq.ideate.client.ui.DecodedPicture
import io.github.safeuq.ideate.client.ui.PictureDecoder
import io.github.safeuq.ideate.client.ui.pictureSample
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image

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
