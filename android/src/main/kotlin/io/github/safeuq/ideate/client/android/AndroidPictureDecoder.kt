package io.github.safeuq.ideate.client.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import com.caverock.androidsvg.RenderOptions
import com.caverock.androidsvg.SVG
import io.github.safeuq.ideate.client.ui.DecodedPicture
import io.github.safeuq.ideate.client.ui.PictureDecoder
import io.github.safeuq.ideate.client.ui.SVG_FORMAT
import io.github.safeuq.ideate.client.ui.pictureSample
import io.github.safeuq.ideate.client.ui.svgScale
import kotlin.math.ceil

/** Reads the size first, then the picture, with fewer pixels when it is very large. */
object AndroidPictureDecoder : PictureDecoder {
  override fun decode(data: ByteArray): DecodedPicture? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, options)
    val (width, height) = options.outWidth to options.outHeight
    if (width <= 0 || height <= 0) return null
    // The picture's own pixels, not scaled for the screen's density.
    val reading =
      BitmapFactory.Options().apply {
        inSampleSize = pictureSample(width, height)
        inScaled = false
      }
    val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size, reading) ?: return null
    // e.g. "image/jpeg"
    val format = options.outMimeType.orEmpty().substringAfter('/')
    return DecodedPicture(bitmap.asImageBitmap(), width, height, format)
  }

  /** AndroidSVG loads nothing from outside, as no `SVGExternalFileResolver` is registered. */
  override fun decodeSvg(text: String): DecodedPicture? {
    // shortcut: a file with entities of its own (old Illustrator) isn't shown, as in Skia. Read, a
    // few lines of them could fill the memory; left out, the picture has wrong colours and gaps.
    if ("<!ENTITY" in text) return null
    SVG.setInternalEntitiesEnabled(false)
    val svg = SVG.getFromString(text)
    val box = svg.documentViewBox
    val width = svg.documentWidth.takeIf { it > 0 } ?: box?.width() ?: 100f
    val height = svg.documentHeight.takeIf { it > 0 } ?: box?.height() ?: 100f
    if (!(width > 0 && height > 0)) return null
    // It scales only when the size is relative (AndroidResources.render).
    if (box == null) svg.setDocumentViewBox(0f, 0f, width, height)
    svg.setDocumentWidth("100%")
    svg.setDocumentHeight("100%")
    val scale = svgScale(width, height)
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
    return DecodedPicture(
      bitmap.asImageBitmap(),
      ceil(width).toInt(),
      ceil(height).toInt(),
      SVG_FORMAT,
    )
  }
}
