package io.github.safeuq.ideate.client.ui.lux

import com.jetbrains.rd.ide.model.LxMouseEventType
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
