package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.unit.dp
import io.github.safeuq.composecontrol.ComposeWindowInput
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.event.KeyEvent
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The one window input test that stays in ideate-editor: it uses [WindowPopupHost], Ideate's own
 * popup code. The other window input tests live in compose-control.
 */
class PopupEscapeInputTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/295
   *
   * Row 123: `press` into a [WindowPopupHost] dialog (a local menu since 3c9ec7c) reaches its
   * Compose content, so Escape dismisses it. At least once: the focus listener may dismiss too.
   */
  @Test
  fun `press escape in a popup dialog dismisses it`() {
    if (GraphicsEnvironment.isHeadless()) return
    val dismissed = AtomicInteger()
    lateinit var frame: ComposeWindow
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 300, 200)
      frame.setContent {
        WindowPopupHost(frame).Show(
          object : androidx.compose.ui.window.PopupPositionProvider {
            override fun calculatePosition(
              anchorBounds: androidx.compose.ui.unit.IntRect,
              windowSize: androidx.compose.ui.unit.IntSize,
              layoutDirection: androidx.compose.ui.unit.LayoutDirection,
              popupContentSize: androidx.compose.ui.unit.IntSize,
            ) = androidx.compose.ui.unit.IntOffset(10, 10)
          },
          onDismissRequest = { dismissed.incrementAndGet() },
          focusable = true,
          frame = null,
          docks = false,
        ) {
          Box(Modifier.size(80.dp))
        }
      }
      frame.isVisible = true
    }
    try {
      Thread.sleep(800)
      val input = ComposeWindowInput(frame)
      val popup = input.popupWindows().single().window
      input.press(KeyEvent.VK_ESCAPE, inside = popup)
      Thread.sleep(300)
      assertTrue(dismissed.get() >= 1, "Escape sent to the popup did not reach its content")
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }
}
