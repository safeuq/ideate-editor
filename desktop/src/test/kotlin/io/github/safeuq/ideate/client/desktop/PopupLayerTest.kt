package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.popup.PopupLayer
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Row 132: a press outside a backend popup with cancelOnClickOutside cancels it and still reaches
 * the screen under it, as IntelliJ's PopupDispatcher lets the press go on.
 */
@OptIn(ExperimentalTestApi::class)
class PopupLayerTest {
  private class Counts {
    var cancels = 0
    var screenTaps = 0
  }

  /** The screen fills the 400 × 300 window; the popup is 100 × 100 at (150, 20). */
  private fun pressAt(cancelOnClickOutside: Boolean, at: Offset): Counts {
    val counts = Counts()
    runDesktopComposeUiTest(width = 400, height = 300) {
      setContent {
        Box(Modifier.fillMaxSize()) {
          Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
              detectTapGestures { counts.screenTaps++ }
            },
          )
          PopupLayer(cancelOnClickOutside, onCancel = { counts.cancels++ }) {
            Box(
              Modifier.padding(top = 20.dp)
                .size(100.dp)
                // As BackendPopupView: a press inside the popup stays there.
                .clickable(remember { MutableInteractionSource() }, indication = null) {},
            )
          }
        }
      }
      waitForIdle()
      onRoot().performMouseInput { click(at) }
      waitForIdle()
    }
    return counts
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/238
   *
   * A press outside cancels and reaches the screen.
   */
  @Test
  fun `a press outside cancels and reaches the screen`() {
    val counts = pressAt(cancelOnClickOutside = true, Offset(20f, 250f))
    assertEquals(1, counts.cancels, "cancels")
    assertEquals(1, counts.screenTaps, "screen taps")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/238
   *
   * A press inside the popup neither cancels nor reaches the screen.
   */
  @Test
  fun `a press inside the popup neither cancels nor reaches the screen`() {
    val counts = pressAt(cancelOnClickOutside = true, Offset(200f, 70f))
    assertEquals(0, counts.cancels, "cancels")
    assertEquals(0, counts.screenTaps, "screen taps")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/834
   *
   * Without cancelOnClickOutside a press goes on to the screen and the popup stays.
   */
  @Test
  fun `without cancelOnClickOutside a press reaches the screen and the popup stays`() {
    val counts = pressAt(cancelOnClickOutside = false, Offset(20f, 250f))
    assertEquals(0, counts.cancels, "cancels")
    assertEquals(1, counts.screenTaps, "screen taps")
  }
}
