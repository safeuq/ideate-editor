package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeDialog
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.ui.LocalDialog
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.DialogFrame
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.component.WindowKeys
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Rectangle
import java.awt.Window
import java.awt.event.KeyEvent
import java.awt.event.WindowEvent
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * A dialog that doesn't block the main window has one of its own (`DialogWrapper.setModal(false)`).
 */
class DialogWindowTest {
  private val open = mutableStateOf(true)
  private val blocking = mutableStateOf(false)
  private val blockingInDialog = mutableStateOf(false)
  private val pinned = mutableStateOf(true)
  private val asked = mutableIntStateOf(0)
  private val closedAt = mutableListOf<WindowBounds>()
  private val keys = mutableListOf<Key>()
  private var dismissed = 0
  /** Px on the screen. */
  private var blockingAt: Offset? = null
  /** How often the content was made anew: what it remembers (text, selection) goes with it. */
  private var made = 0

  private val minimum = androidx.compose.ui.unit.DpSize(200.dp, 150.dp)

  private fun shows(place: WindowBounds?, test: (ComposeWindow) -> Unit) {
    if (GraphicsEnvironment.isHeadless()) return
    lateinit var frame: ComposeWindow
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 700, 500)
      frame.setContent {
        val host = remember { WindowPopupHost(frame) }
        CompositionLocalProvider(LocalPopupHost provides host) {
          host.Content {
            Box(Modifier.fillMaxSize()) {
              if (open.value)
                AppPopup(
                  PopupPlacement(androidx.compose.ui.unit.IntOffset(40, 40), 0),
                  { dismissed++ },
                  frame =
                    PopupFrame(
                      pinned = pinned.value,
                      movable = true,
                      titleHeight = 28.dp,
                      minimum = minimum,
                      size = androidx.compose.ui.unit.DpSize(300.dp, 200.dp),
                      dialog =
                        DialogFrame(
                          minimum,
                          place,
                          { closedAt += it },
                          asked.intValue,
                          WindowKeys({ false }) {
                            if (it.type == KeyEventType.KeyDown) keys += it.key
                            true
                          },
                        ),
                    ),
                ) {
                  remember { made++ }
                  Box(Modifier.fillMaxSize().background(Color.Red)) {
                    if (blockingInDialog.value) Blocking()
                  }
                }
              if (blocking.value) Blocking()
            }
          }
        }
      }
      frame.isVisible = true
    }
    try {
      test(frame)
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }

  @androidx.compose.runtime.Composable
  private fun Blocking() =
    LocalDialog.current({}, DialogProperties(), false) {
      Box(Modifier.size(50.dp).onGloballyPositioned { blockingAt = it.positionOnScreen() })
    }

  private fun set(change: () -> Unit) = SwingUtilities.invokeAndWait(change)

  private fun window(frame: Window): ComposeDialog {
    assertTrue(waitUntil { frame.ownedWindows.any { it.isShowing && it.width > 1 } }, "no window")
    return frame.ownedWindows.first { it.isShowing } as ComposeDialog
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/588
   *
   * Edit Description of the Breakpoints window opened in the main window and hid its own.
   */
  @Test
  fun itsOwnDialogOpensInIt() =
    shows(null) { frame ->
      val dialog = window(frame)
      set { blockingInDialog.value = true }
      assertTrue(waitUntil { blockingAt != null }, "no dialog")
      val scale = dialog.graphicsConfiguration.defaultTransform.scaleX
      assertTrue(
        waitUntil { abs(blockingAt!!.x / scale + 25 - dialog.bounds.centerX) < 3 },
        "$blockingAt",
      )
      assertTrue(abs(blockingAt!!.y / scale + 25 - dialog.bounds.centerY) < 3, "$blockingAt")
      assertTrue(dialog.isShowing)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/588
   *
   * An ordinary window, not a popup above every app's; it opens where it was closed last.
   */
  @Test
  fun itOpensWhereItWasLeft() {
    val screen = screens().first().free
    val place = WindowBounds(screen.x + 60, screen.y + 70, 420, 330)
    shows(place) { frame ->
      val dialog = window(frame)
      assertTrue(
        waitUntil { dialog.bounds == Rectangle(place.x, place.y, 420, 330) },
        "${dialog.bounds}",
      )
      assertEquals(Window.Type.NORMAL, dialog.type)
      assertEquals(java.awt.Dialog.ModalityType.MODELESS, dialog.modalityType)
      set { dialog.setLocation(place.x + 25, place.y) }
      waitUntil { dialog.x == place.x + 25 }
      set { open.value = false }
      assertTrue(waitUntil { closedAt.isNotEmpty() })
      assertEquals(listOf(place.copy(x = place.x + 25)), closedAt)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   *
   * View Text, 326 wide, was 350 wide the second time: the least width of a project window.
   */
  @Test
  fun aNarrowDialogKeepsItsSize() {
    val screen = screens().first().free
    shows(WindowBounds(screen.x + 60, screen.y + 70, 210, 160)) { frame ->
      val dialog = window(frame)
      assertTrue(waitUntil { dialog.width == 210 && dialog.height == 160 }, "${dialog.bounds}")
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/588 */
  @Test
  fun aPlaceOnAScreenThatIsGoneIsNotUsed() =
    shows(WindowBounds(90_000, 90_000, 420, 330)) { frame ->
      val dialog = window(frame)
      assertTrue(waitUntil { dialog.width == 300 && dialog.height == 200 }, "${dialog.bounds}")
      assertTrue(dialog.x < 90_000)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/588
   *
   * Ideate draws a dialog that blocks inside the main window, so it would be under this one
   * (deviation D75): hidden, not closed, so that its place and all it holds stay.
   */
  @Test
  fun aBlockingDialogHidesItForAsLongAsItIsOpen() =
    shows(null) { frame ->
      val dialog = window(frame)
      val bounds = dialog.bounds
      set { blocking.value = true }
      assertTrue(waitUntil { !dialog.isVisible }, "still over the dialog")
      set { blocking.value = false }
      assertTrue(waitUntil { dialog.isVisible }, "not back")
      assertEquals(bounds, dialog.bounds)
      assertEquals(1, made, "made again")
      assertEquals(0, dismissed)
      assertTrue(waitUntil { dialog.isAutoRequestFocus })
      // One of its own is above it and doesn't hide it.
      set { blockingInDialog.value = true }
      Thread.sleep(300)
      assertTrue(dialog.isVisible, "hidden by its own dialog")
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/588 */
  @Test
  fun closedWhileHiddenItDoesNotComeBack() =
    shows(null) { frame ->
      val dialog = window(frame)
      val bounds = dialog.bounds
      set { blocking.value = true }
      assertTrue(waitUntil { !dialog.isVisible })
      set { open.value = false }
      set { blocking.value = false }
      Thread.sleep(300)
      assertTrue(frame.ownedWindows.none { it.isShowing }, "came back")
      assertEquals(listOf(WindowBounds(bounds.x, bounds.y, bounds.width, bounds.height)), closedAt)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/588
   *
   * The main window's shortcuts work in it; Escape closes it and goes no further.
   */
  @Test
  fun keysItDoesNotUseGoToTheMainWindowsShortcuts() =
    shows(null) { frame ->
      val dialog = window(frame)
      fun press(code: Int) = set {
        val target = dialog.mostRecentFocusOwner ?: dialog
        target.dispatchEvent(
          KeyEvent(target, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, code, '\uffff'),
        )
      }
      assertTrue(waitUntil { press(KeyEvent.VK_F8).let { Key.F8 in keys } }, "F8 went nowhere")
      press(KeyEvent.VK_ESCAPE)
      assertTrue(waitUntil { dismissed == 1 })
      assertNotEquals(Key.Escape, keys.last())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * Find in Files unpinned: unpinning leaves it where the user moved it, another app doesn't close
   * it, and the main window does (`FindPopupPanel.canBeClosed`).
   */
  @Test
  fun unpinnedItClosesWithTheFocusToTheMainWindowOnly() =
    shows(null) { frame ->
      val dialog = window(frame)
      fun loseFocus(to: Window?) = set {
        val event = WindowEvent(dialog, WindowEvent.WINDOW_LOST_FOCUS, to)
        dialog.windowFocusListeners.forEach { it.windowLostFocus(event) }
      }
      val moved = Point(dialog.x + 30, dialog.y + 20)
      set { dialog.location = moved }
      set { pinned.value = false }
      Thread.sleep(300)
      assertEquals(moved, dialog.location)
      loseFocus(null)
      assertEquals(0, dismissed, "closed by another app")
      loseFocus(frame)
      assertEquals(1, dismissed)
    }

  private fun waitUntil(condition: () -> Boolean): Boolean {
    val deadline = System.nanoTime() + 5_000_000_000
    while (!condition()) {
      if (System.nanoTime() > deadline) return false
      Thread.sleep(10)
    }
    return true
  }
}
