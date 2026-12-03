package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.WindowExceptionHandler
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Row 153: narrowing the window removes a popup while Compose 1.12.2 measures the main owner, and
 * its measure loop then fails on the disposed popup owner. [DisposedOwnerGuard] skips that one
 * exception, and the next frame lays out the rest at the new width.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DisposedOwnerGuardTest {
  @Test
  fun aPopupRemovedByAResizeSkipsOneFrameAndTheNextLaysOutTheRest() {
    if (GraphicsEnvironment.isHeadless()) return
    val toDefault = AtomicInteger()
    val mainWidth = AtomicInteger()
    val popupWidth = AtomicInteger()
    lateinit var frame: ComposeWindow
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.exceptionHandler =
        DisposedOwnerGuard.skipDisposedOwner(WindowExceptionHandler { toDefault.incrementAndGet() })
      frame.bounds = Rectangle(100, 100, 800, 400)
      frame.setContent {
        BoxWithConstraints(Modifier.fillMaxSize().onSizeChanged { mainWidth.set(it.width) }) {
          // Attached first, so its owner comes before the other popup's in Compose's loop.
          if (maxWidth > 650.dp) Popup { Box(Modifier.size(10.dp)) }
        }
        Popup {
          Box(Modifier.fillMaxWidth().height(10.dp).onSizeChanged { popupWidth.set(it.width) })
        }
      }
      frame.isVisible = true
    }
    try {
      waitUntil { popupWidth.get() > 0 && popupWidth.get() == mainWidth.get() }
      val wide = mainWidth.get()
      SwingUtilities.invokeAndWait { frame.setSize(500, 400) }
      waitUntil { mainWidth.get() < wide && popupWidth.get() == mainWidth.get() }
      assertEquals(0, toDefault.get(), "the disposed-owner exception reached the default handler")
      assertTrue(mainWidth.get() < wide, "the window's content was not laid out at the new width")
      assertEquals(mainWidth.get(), popupWidth.get(), "the remaining popup kept the old width")
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }

  @Test
  fun onlyThatExceptionIsSkipped() {
    val inLoop =
      IllegalArgumentException("RootNodeOwner is already disposed").apply {
        stackTrace =
          arrayOf(
            StackTraceElement(
              "androidx.compose.ui.scene.CanvasLayersComposeSceneImpl",
              "doMeasureAndLayout",
              null,
              299,
            ),
          )
      }
    assertTrue(DisposedOwnerGuard.isDisposedOwnerInMeasureLoop(inLoop))
    assertFalse(
      DisposedOwnerGuard.isDisposedOwnerInMeasureLoop(
        IllegalArgumentException("RootNodeOwner is already disposed"),
      ),
      "matched without the measure loop's frame",
    )
    assertFalse(
      DisposedOwnerGuard.isDisposedOwnerInMeasureLoop(
        IllegalStateException("RootNodeOwner is already disposed").apply {
          stackTrace = inLoop.stackTrace
        },
      ),
      "matched another exception type",
    )
    assertFalse(
      DisposedOwnerGuard.isDisposedOwnerInMeasureLoop(
        IllegalArgumentException("other").apply { stackTrace = inLoop.stackTrace },
      ),
      "matched another message",
    )
  }

  private fun waitUntil(condition: () -> Boolean) {
    val end = System.currentTimeMillis() + 5_000
    while (!condition() && System.currentTimeMillis() < end) Thread.sleep(50)
  }
}
