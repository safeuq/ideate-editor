package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TouchLongPressEventsTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/177
   *
   * A long press lets go of the left button then right clicks.
   */
  @Test
  fun aLongPressLetsGoOfTheLeftButtonThenRightClicks() {
    assertEquals(
      listOf(
        Triple(LxMouseEventType.Released, 1, false),
        Triple(LxMouseEventType.Pressed, 3, true),
        Triple(LxMouseEventType.Released, 3, false),
        Triple(LxMouseEventType.Clicked, 3, false),
      ),
      touchLongPressEvents(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/691
   *
   * The left button is let go outside the window, so a button under the finger doesn't run.
   */
  @Test
  fun aLongPressLetsGoOfTheLeftButtonOutsideTheWindow() {
    val events = mutableListOf<LxMouseEvent>()
    val dialog = LuxDialog(7, modal = false, popup = false, undecorated = false, "", 200, 100)
    showUi(
      200,
      100,
      {
        Box(
          Modifier.fillMaxSize()
            .luxPointer(dialog, 1f, { if (it is LxMouseEvent) events += it }, focus = null),
        )
      },
    ) {
      onRoot().performTouchInput { longClick(Offset(50 * density, 10 * density)) }
      waitForIdle()
      val pressed =
        events
          .dropWhile { it.type != LxMouseEventType.Pressed }
          .filter { it.type != LxMouseEventType.Moved }
      assertEquals(
        listOf(
          Triple(LxMouseEventType.Pressed, 1, 50),
          Triple(LxMouseEventType.Released, 1, -10000),
          Triple(LxMouseEventType.Pressed, 3, 50),
          Triple(LxMouseEventType.Released, 3, 50),
          Triple(LxMouseEventType.Clicked, 3, 50),
          Triple(LxMouseEventType.Exited, 1, 50),
        ),
        pressed.map { Triple(it.type, it.button, it.x) },
      )
    }
  }
}
