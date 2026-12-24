package io.github.safeuq.ideate.client.android

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import io.github.safeuq.ideate.client.ui.DecodedPicture
import io.github.safeuq.ideate.client.ui.PictureDecoder
import io.github.safeuq.ideate.client.ui.pictureSample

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
}
