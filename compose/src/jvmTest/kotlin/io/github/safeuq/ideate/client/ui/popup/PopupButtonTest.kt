package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

/** A press on the button whose popup is drawn over it in the window ([PopupLayer]). */
@OptIn(ExperimentalTestApi::class)
class PopupButtonTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/572
   *
   * The press on the button closes its popup and is not a click, which would open it again; a press
   * on another button is a click there too.
   */
  @Test
  fun aPressOnThePopupsButtonOnlyClosesIt() {
    for (finger in listOf(false, true)) {
      var cancels = 0
      var ownClicks = 0
      var otherClicks = 0
      showUi(
        300,
        300,
        {
          // The layer starts below the window's top, as under a phone's status bar.
          Box(Modifier.fillMaxSize().padding(top = 20.dp)) {
            Box(Modifier.offset(10.dp, 0.dp).size(30.dp).clickable { ownClicks++ })
            Box(Modifier.offset(100.dp, 0.dp).size(30.dp).clickable { otherClicks++ })
            PopupLayer(true, { cancels++ }, IntRect(10, 20, 40, 50)) {
              Box(Modifier.padding(top = 100.dp).size(50.dp))
            }
          }
        },
      ) {
        fun press(x: Float) {
          val at = Offset(x, 35f)
          if (finger) onRoot().performTouchInput { click(at) }
          else onRoot().performMouseInput { click(at) }
          waitForIdle()
        }
        press(25f)
        assertEquals(1 to 0, cancels to ownClicks, "finger = $finger")
        press(115f)
        assertEquals(2 to 1, cancels to otherClicks, "finger = $finger")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/578
   *
   * The popup goes while the finger is still down, and the button under the finger gets its click.
   * [PopupLayer] stays without a popup ([BackendPopups]): when it goes too, the click is cancelled.
   */
  @Test
  fun aButtonGetsItsClickWhenThePopupGoesOnThePress() {
    for (finger in listOf(false, true)) {
      var isOpen by mutableStateOf(true)
      var clicks = 0
      showUi(
        300,
        300,
        {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.offset(100.dp, 0.dp).size(30.dp).clickable { clicks++ })
            PopupLayer(true, { isOpen = false }) {
              if (isOpen) Box(Modifier.padding(top = 100.dp).size(50.dp))
            }
          }
        },
      ) {
        val at = Offset(115f, 15f)
        if (finger) onRoot().performTouchInput { down(at) }
        else
          onRoot().performMouseInput {
            moveTo(at)
            press()
          }
        waitForIdle()
        assertEquals(false to 0, isOpen to clicks, "finger = $finger")
        if (finger) onRoot().performTouchInput { up() }
        else onRoot().performMouseInput { release() }
        waitForIdle()
        assertEquals(1, clicks, "finger = $finger")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/572
   *
   * A status bar popup ends at the top of its widget (`EditorBasedStatusBarPopup.showPopup`), a
   * toolbar's starts at its button's bottom; both stay inside the window.
   */
  @Test
  fun aPopupGoesOverOrUnderItsButton() {
    for ((above, y, top) in
      listOf(Triple(true, 200, 150), Triple(false, 200, 200), Triple(true, 30, 0))) showUi(
      300,
      300,
      {
        Box(Modifier.anchoredAt(280.dp, y.dp, above)) {
          Box(Modifier.size(80.dp, 50.dp).testTag("popup"))
        }
      },
    ) {
      val bounds = onNodeWithTag("popup").getBoundsInRoot()
      assertEquals(220.dp to top.dp, bounds.left to bounds.top, "above = $above, y = $y")
    }
  }
}
