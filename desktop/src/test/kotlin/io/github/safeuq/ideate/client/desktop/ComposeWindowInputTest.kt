package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.input.pointer.pointerInput
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals

class ComposeWindowInputTest {
  /**
   * Row 117: two press/release pairs sent back to back fall inside Compose's 40 ms
   * doubleTapMinTimeMillis, so `detectTapGestures` saw two single taps and no double tap.
   */
  @Test
  fun `click with count 2 is a Compose double tap`() {
    if (GraphicsEnvironment.isHeadless()) return
    val doubleTaps = AtomicInteger()
    lateinit var frame: ComposeWindow
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 300, 200)
      frame.setContent {
        Box(
          Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { doubleTaps.incrementAndGet() })
          },
        )
      }
      frame.isVisible = true
    }
    try {
      Thread.sleep(500)
      ComposeWindowInput(frame).click(50, 50, clicks = 2)
      Thread.sleep(500)
      assertEquals(1, doubleTaps.get(), "click(count = 2) was not seen as a double tap")
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }
}
