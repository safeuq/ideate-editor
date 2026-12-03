package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.event.KeyEvent
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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

  /**
   * Row 123: `press` into a [WindowPopupHost] dialog (a local menu since 3c9ec7c) reaches its
   * Compose content, so Escape dismisses it. At least once: the focus listener may dismiss too.
   */
  /**
   * Row 163: Escape in a popup closes it on the press, taking the key listener with it; the release
   * then found no listener and the test failed, about once in five runs.
   */
  @Test
  fun `a press that removes the listener does not fail the release`() {
    if (GraphicsEnvironment.isHeadless()) return
    lateinit var frame: javax.swing.JFrame
    val field = java.awt.Canvas()
    val pressed = AtomicInteger()
    SwingUtilities.invokeAndWait {
      frame = javax.swing.JFrame()
      frame.bounds = Rectangle(100, 100, 200, 100)
      frame.contentPane.add(field)
      field.addKeyListener(
        object : java.awt.event.KeyAdapter() {
          override fun keyPressed(event: KeyEvent) {
            pressed.incrementAndGet()
            field.removeKeyListener(this)
          }
        },
      )
      frame.isVisible = true
    }
    try {
      ComposeWindowInput(frame).press(KeyEvent.VK_ESCAPE)
      assertEquals(1, pressed.get())
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }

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
