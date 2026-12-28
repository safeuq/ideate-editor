package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.IconProvider
import io.github.safeuq.ideate.client.ui.LocalIcons
import kotlin.test.Test
import kotlin.test.assertEquals

class DisabledIconTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1071
   *
   * A disabled icon was only fainter, so Problems' bulb stayed yellow. In the dark theme it is
   * 5A5A5A in JetBrains Client, as the gray icons beside it.
   */
  @Test
  fun aDisabledIconIsGray() {
    for (color in listOf(Color(0xFFF2C55C), Color(0xFFCED0D6))) {
      showUi(
        22,
        22,
        {
          CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(color) }) {
            Box(Modifier.background(Color.Black)) {
              IconButton("icon.svg", "Icon", {}, enabled = false)
            }
          }
        },
      ) {
        val pixels = onRoot().captureToImage().toPixelMap()
        val middle = pixels[pixels.width / 2, pixels.height / 2]
        for (part in listOf(middle.red, middle.green, middle.blue)) assertEquals(
          0x5A.toFloat(),
          part * 255,
          // `GrayFilter` cuts the decimals off, so it can be one less than here.
          1.5f,
          "$color became $middle",
        )
      }
    }
  }
}
