package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TouchMenuRowsTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/73
   *
   * A context menu opened by a long press keeps IntelliJ's 24 dp rows (it had 40 dp rows for
   * touch).
   */
  @Test
  fun aLongPressMenuHas24DpRows() =
    showUi(
      800,
      800,
      {
        ContextMenuArea({ listOf(MenuItem("Copy"), MenuItem("Paste")) }, Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize())
        }
      },
    ) {
      onRoot().performTouchInput { longClick(Offset(100f, 100f)) }
      waitForIdle()
      val copy = boundsOfText("Copy")
      val paste = boundsOfText("Paste")
      assertEquals(24.dp, paste.top - copy.top)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/803
   *
   * In the real window the layout's root is 0 x 0. That counted as a phone's window, whose menus
   * open in the middle. The window's own size counts, not the root's (500 x 500 here, as a test
   * can't click in a root without a size).
   */
  @Test
  fun aRightClickMenuOpensAtThePointerInALargeWindow() {
    val window =
      object : WindowInfo {
        override val isWindowFocused = true
        override val containerSize = IntSize(1400, 900)
      }
    showUi(
      500,
      500,
      {
        CompositionLocalProvider(LocalWindowInfo provides window) {
          ContextMenuArea({ listOf(MenuItem("Copy")) }, Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize())
          }
        }
      },
    ) {
      onRoot().performMouseInput { click(Offset(100f, 100f), MouseButton.Secondary) }
      waitForIdle()
      val copy = boundsOfText("Copy")
      assertTrue(copy.top in 100.dp..150.dp, "$copy")
    }
  }
}
