package io.github.safeuq.ideate.client.testing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import io.github.safeuq.ideate.client.ui.IconProvider
import kotlin.math.abs

/** Icons of which only those with [part] in their path are drawn, as green squares. */
internal fun onlyIcon(part: String) = IconProvider { path ->
  ColorPainter(if (part in path) Color.Green else Color.Transparent)
}

/** Most of an icon's 16 × 16 pixels have the colour [gray], a disabled icon's. */
internal fun ComposeUiTest.assertIconIs(gray: Color = Color(0xFF5A5A5A)) {
  fun near(one: Float, other: Float) = abs(one - other) * 255 < 1.5f
  fun count(): Int {
    // A popup is a root of its own, after the window's.
    val pixels = onAllNodes(isRoot()).onLast().captureToImage().toPixelMap()
    return (0 until pixels.height).sumOf { y ->
      (0 until pixels.width).count { x ->
        val pixel = pixels[x, y]
        near(pixel.red, gray.red) && near(pixel.green, gray.green) && near(pixel.blue, gray.blue)
      }
    }
  }
  // Some content is made off the UI thread (the Keymap page's tree), so it can come later.
  waitUntil("an icon in $gray", timeoutMillis = 5_000) { count() > 150 }
}
