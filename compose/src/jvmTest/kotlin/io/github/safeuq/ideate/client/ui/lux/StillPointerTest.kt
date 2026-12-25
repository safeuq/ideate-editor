package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class StillPointerTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/873
   *
   * A move at the place where the mouse already is isn't sent: the backend would show a button's
   * tooltip again, over the list its click opened. A move to another place is.
   */
  @Test
  fun aMoveOfAStillMouseIsNotSent() {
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
      val button = Offset(50 * density.density, 10 * density.density)
      onRoot().performMouseInput { moveTo(button) }
      waitForIdle()
      onRoot().performMouseInput { click(button) }
      waitForIdle()
      assertEquals(LxMouseEventType.Clicked, events.last().type)
      events.clear()
      onRoot().performMouseInput { moveTo(button) }
      waitForIdle()
      assertEquals(emptyList(), events.map { it.type })
      val beside = Offset(52 * density.density, 10 * density.density)
      onRoot().performMouseInput { moveTo(beside) }
      waitForIdle()
      assertEquals(listOf(LxMouseEventType.Moved to 52), events.map { it.type to it.x })
    }
  }
}
