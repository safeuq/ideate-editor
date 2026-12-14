package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
