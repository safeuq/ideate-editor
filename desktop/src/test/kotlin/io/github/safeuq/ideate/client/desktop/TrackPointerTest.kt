package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.trackPointer
import kotlin.test.Test
import kotlin.test.assertEquals

/** ClientScreen's root follows the pointer in window dp, for "at the mouse" backend popups. */
@OptIn(ExperimentalTestApi::class)
class TrackPointerTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/326
   *
   * Pointer move is tracked in window dp through aconsuming child.
   */
  @Test
  fun pointerMoveIsTrackedInWindowDpThroughAConsumingChild() = runDesktopComposeUiTest {
    var tracked: Pair<Double, Double>? = null
    setContent {
      Box(Modifier.fillMaxSize().padding(start = 10.dp, top = 20.dp)) {
        Box(Modifier.fillMaxSize().trackPointer { x, y -> tracked = x to y }) {
          Box(Modifier.fillMaxSize().clickable {})
        }
      }
    }
    onRoot().performMouseInput { moveTo(Offset(50f * density, 60f * density)) }
    waitForIdle()
    assertEquals(50.0 to 60.0, tracked)
  }
}
