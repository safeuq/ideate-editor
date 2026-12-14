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
import java.util.concurrent.atomic.AtomicReference
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Narrows a window while a popup is open and asserts the window keeps laying out at the new width
 * and the exception handler records nothing. Compose 1.12.2 failed this with "RootNodeOwner is
 * already disposed" from the measure loop (row 153, CMP-10884); Compose 1.13.0 skips disposed
 * owners, so no guard is needed.
 */
@OptIn(ExperimentalComposeUiApi::class)
class PopupRemovedOnResizeTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/298
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/336
   *
   * Fails on Compose 1.12.2 ("RootNodeOwner is already disposed"); guards the 1.13.0 bump.
   */
  @Test
  fun aPopupRemovedByAResizeLaysOutWithoutAnError() {
    if (GraphicsEnvironment.isHeadless()) return
    val toDefault = AtomicInteger()
    val thrown = AtomicReference<Throwable>()
    val mainWidth = AtomicInteger()
    val popupWidth = AtomicInteger()
    lateinit var frame: ComposeWindow
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.exceptionHandler = WindowExceptionHandler { throwable ->
        thrown.compareAndSet(null, throwable)
        toDefault.incrementAndGet()
      }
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
      assertNull(thrown.get(), "the measure loop threw at the window's exception handler")
      assertEquals(0, toDefault.get(), "the exception reached the default handler")
      assertTrue(mainWidth.get() < wide, "the window's content was not laid out at the new width")
      assertEquals(mainWidth.get(), popupWidth.get(), "the remaining popup kept the old width")
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }

  private fun waitUntil(condition: () -> Boolean) {
    val end = System.currentTimeMillis() + 5_000
    while (!condition() && System.currentTimeMillis() < end) Thread.sleep(50)
  }
}
