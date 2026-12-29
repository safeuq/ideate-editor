package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.tooling.ComposeToolingApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeDialog
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.DropDownPosition
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import java.awt.AWTEvent
import java.awt.Cursor
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.GraphicsEnvironment
import java.awt.Insets
import java.awt.Point
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.Window
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.awt.event.WindowEvent
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A popup that can be pinned, moved and resized, as JetBrains Client's connection details. */
class FramedPopupTest {
  private val size = Dimension(500, 430)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/571
   *
   * An unpinned popup hangs from the widget: its top left corner stays, so only the right and the
   * bottom edge resize it.
   */
  @Test
  fun onlyAPinnedPopupIsResizedFromTheLeftAndTheTop() {
    val pinned = Insets(8, 8, 8, 8)
    val unpinned = Insets(0, 0, 8, 8)
    assertEquals(pinned, resizeArea(movable = true, onMac = true))
    assertEquals(unpinned, resizeArea(movable = false, onMac = true))
    assertEquals(Insets(4, 4, 4, 4), resizeArea(movable = true, onMac = false))
    assertEquals(Cursor.W_RESIZE_CURSOR, resizeCursor(Point(3, 200), size, pinned))
    assertNull(resizeCursor(Point(3, 200), size, unpinned))
    assertEquals(Cursor.E_RESIZE_CURSOR, resizeCursor(Point(495, 200), size, unpinned))
    assertEquals(Cursor.S_RESIZE_CURSOR, resizeCursor(Point(200, 425), size, unpinned))
    // A corner reaches 16 along each edge.
    assertEquals(Cursor.SE_RESIZE_CURSOR, resizeCursor(Point(488, 425), size, unpinned))
    assertEquals(Cursor.NW_RESIZE_CURSOR, resizeCursor(Point(12, 3), size, pinned))
    assertNull(resizeCursor(Point(200, 200), size, pinned))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/571 */
  @Test
  fun aDragKeepsTheOtherEdgeAndTheLeastSize() {
    val start = Rectangle(100, 100, 600, 500)
    fun dragged(cursor: Int, x: Int, y: Int) = draggedBounds(start, cursor, Point(x, y), size)
    assertEquals(Rectangle(130, 80, 600, 500), dragged(Cursor.DEFAULT_CURSOR, 30, -20))
    assertEquals(Rectangle(100, 100, 640, 530), dragged(Cursor.SE_RESIZE_CURSOR, 40, 30))
    assertEquals(Rectangle(60, 100, 640, 500), dragged(Cursor.W_RESIZE_CURSOR, -40, 30))
    // 600 can lose 100 at most: the right edge stays at 700, the bottom one at 600.
    assertEquals(Rectangle(200, 170, 500, 430), dragged(Cursor.NW_RESIZE_CURSOR, 300, 300))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/571
   *
   * Real windows: the popup opens under its button, a drag of its edge resizes it and its title
   * doesn't move it; pinned, the title does, and losing the focus leaves it open; unpinned, it goes
   * back under the button and closes with the focus.
   */
  @Test
  fun aPinnedPopupMovesAndStays() {
    if (GraphicsEnvironment.isHeadless()) return
    val realMouseIgnored = RealMouseIgnored()
    val eventQueue = Toolkit.getDefaultToolkit().systemEventQueue
    // On the event thread, as the end below: swapped from here, a second event thread could start,
    // and then nothing ran any more (issue 688).
    SwingUtilities.invokeAndWait { eventQueue.push(realMouseIgnored) }
    lateinit var frame: ComposeWindow
    val open = mutableStateOf(true)
    val pinned = mutableStateOf(false)
    val menu = mutableStateOf(false)
    val sizes = mutableListOf<DpSize>()
    val stored = mutableStateOf<DpSize?>(null)
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 400, 300)
      frame.setContent {
        CompositionLocalProvider(LocalPopupHost provides WindowPopupHost(frame)) {
          Box(Modifier.offset(20.dp, 10.dp).size(100.dp, 30.dp)) {
            if (open.value)
              AppPopup(
                DropDownPosition(beside = false),
                { open.value = false },
                frame =
                  PopupFrame(pinned.value, 39.dp, DpSize(200.dp, 150.dp), stored.value) {
                    sizes += it
                    stored.value = it
                  },
              ) {
                Box(Modifier.fillMaxSize().background(Color.Red)) {
                  if (menu.value)
                    AppPopup(DropDownPosition(beside = false), { menu.value = false }) {
                      Box(Modifier.size(80.dp))
                    }
                }
              }
          }
        }
      }
      frame.isVisible = true
    }
    try {
      waitForContent(frame)
      fun popup() = frame.ownedWindows.first { it.isShowing }
      assertTrue(waitUntil { frame.ownedWindows.any { it.isShowing && it.height == 150 } })
      val popup = popup()
      waitForContent(popup)
      val home = popup.location
      drag(popup, 100, 20, 60, 40)
      assertEquals(home, popup.location, "an unpinned popup moved")

      drag(popup, 196, 146, 50, 30)
      waitUntil { popup.width == 250 && sizes.lastOrNull()?.width == 250.dp }
      assertEquals(Rectangle(home, Dimension(250, 180)), popup.bounds)
      assertEquals(DpSize(250.dp, 180.dp), sizes.last())

      SwingUtilities.invokeAndWait { pinned.value = true }
      Thread.sleep(300)
      assertEquals(home, popup.location, "pinning moved the popup")
      drag(popup, 100, 20, 60, 40)
      waitUntil { popup.x == home.x + 60 }
      assertEquals(Point(home.x + 60, home.y + 40), popup.location, "moved by the title")
      drag(popup, 3, 100, -20, 0)
      // The drag's last step can come late on a busy machine (issue 688).
      waitUntil { popup.width == 270 }
      assertEquals(Rectangle(home.x + 40, home.y + 40, 270, 180), popup.bounds, "from the left")
      loseFocus(popup, frame)
      assertTrue(open.value, "a pinned popup closed with the focus")

      SwingUtilities.invokeAndWait { menu.value = true }
      assertTrue(waitUntil { popup.ownedWindows.any { it.isShowing } }, "no menu")
      loseFocus(popup.ownedWindows.first { it.isShowing }, frame)
      assertTrue(!menu.value, "the menu stayed open")
      assertTrue(open.value, "the menu closed its pinned popup")

      SwingUtilities.invokeAndWait { pinned.value = false }
      assertTrue(waitUntil { popup.location == home }, "unpinned at ${popup.location}, not $home")
      assertEquals(Dimension(270, 180), popup.size)

      // Restore Popup Size of the branches popup (issue 1104).
      SwingUtilities.invokeAndWait { stored.value = null }
      waitUntil { popup.height == 150 }
      assertEquals(Rectangle(home, Dimension(200, 150)), popup.bounds, "the size given back")
      loseFocus(popup, frame)
      assertTrue(!open.value, "an unpinned popup stayed open without the focus")
    } finally {
      SwingUtilities.invokeAndWait {
        frame.dispose()
        realMouseIgnored.end()
      }
    }
  }

  /**
   * The Mac's own pointer over the popup, e.g. because the window opens under it, sends a move
   * without a button, which ends the test's drag (issue 688). Real mouse events come through the
   * event queue, the test's own don't.
   */
  private class RealMouseIgnored : EventQueue() {
    override fun dispatchEvent(event: AWTEvent) {
      if (event !is MouseEvent) super.dispatchEvent(event)
    }

    fun end() = pop()
  }

  /**
   * As AWT drags: the component that got the press gets every event until the release, also from
   * outside the window. Not `ComposeWindowInput.drag`, which leaves the component at the window's
   * edge with an exit that has no button, and Compose ends the drag there.
   */
  private fun drag(popup: Window, x: Int, y: Int, byX: Int, byY: Int) {
    val target = SwingUtilities.getDeepestComponentAt((popup as ComposeDialog).contentPane, x, y)
    val start = Point(popup.x + x, popup.y + y)
    fun send(id: Int, step: Int, button: Int, held: Int) = SwingUtilities.invokeAndWait {
      val screen = Point(start.x + byX * step / 5, start.y + byY * step / 5)
      val point = Point(screen).also { SwingUtilities.convertPointFromScreen(it, target) }
      val time = System.currentTimeMillis()
      // With the screen place given: worked out from the window's, it is a step off while it moves.
      target.dispatchEvent(
        MouseEvent(
          target,
          id,
          time,
          held,
          point.x,
          point.y,
          screen.x,
          screen.y,
          1,
          false,
          button,
        ),
      )
    }
    val held = InputEvent.BUTTON1_DOWN_MASK
    send(MouseEvent.MOUSE_MOVED, 0, MouseEvent.NOBUTTON, 0)
    send(MouseEvent.MOUSE_PRESSED, 0, MouseEvent.BUTTON1, held)
    // The real pointer moves over the popup now: see [RealMouseIgnored].
    val realMove =
      MouseEvent(target, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0, 50, 50, 0, false)
    Toolkit.getDefaultToolkit().systemEventQueue.postEvent(realMove)
    for (step in 1..5) send(MouseEvent.MOUSE_DRAGGED, step, MouseEvent.NOBUTTON, held)
    send(MouseEvent.MOUSE_RELEASED, 5, MouseEvent.BUTTON1, 0)
  }

  private fun loseFocus(popup: Window, to: Window) = SwingUtilities.invokeAndWait {
    val event = WindowEvent(popup, WindowEvent.WINDOW_LOST_FOCUS, to)
    popup.windowFocusListeners.forEach { it.windowLostFocus(event) }
  }

  private fun waitUntil(condition: () -> Boolean): Boolean {
    val deadline = System.nanoTime() + 10_000_000_000
    while (!condition()) {
      if (System.nanoTime() > deadline) return false
      Thread.sleep(10)
    }
    return true
  }

  @OptIn(ComposeToolingApi::class)
  private fun waitForContent(window: Window) =
    assertTrue(
      waitUntil {
        var laidOut = false
        SwingUtilities.invokeAndWait {
          val owners =
            when (window) {
              is ComposeWindow -> window.semanticsOwners
              is ComposeDialog -> window.semanticsOwners
              else -> error("no Compose window: $window")
            }
          laidOut = window.isShowing && owners.any { it.rootSemanticsNode.size != IntSize.Zero }
        }
        laidOut
      },
    )
}
