package io.github.safeuq.ideate.client.ui.component

import kotlin.test.Test
import kotlin.test.assertEquals

class SpinningProgressTest {
  @Test
  fun barOpacityMovesOneBarPerFrame() {
    assertEquals(1.0f, barOpacity(bar = 0, frame = 0))
    assertEquals(0.93f, barOpacity(bar = 1, frame = 0))
    assertEquals(1.0f, barOpacity(bar = 7, frame = 1))
  }
}
