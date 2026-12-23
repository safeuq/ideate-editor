package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class DialogFrameTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/576
   *
   * The square panel a backend paints ends at the frame's rounded corners.
   */
  @Test
  fun theFrameCutsItsContentsCorners() {
    showUi(
      60,
      60,
      content = {
        Box(Modifier.size(60.dp).background(Color.Green)) {
          Box(Modifier.size(60.dp).dialogFrame()) {
            Box(Modifier.size(60.dp).background(Color.Red))
          }
        }
      },
    ) {
      val pixels = onRoot().captureToImage().toPixelMap()
      assertEquals(Color.Green, pixels[0, pixels.height - 1])
      assertNotEquals(Color.Green, pixels[pixels.width / 2, pixels.height / 2])
    }
  }
}
