package io.github.safeuq.ideate.client.desktop

import java.awt.GraphicsEnvironment
import java.awt.event.WindowEvent
import javax.swing.JFrame
import kotlin.test.Test
import kotlin.test.assertEquals

class ApplicationDeactivationTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/693
   *
   * Leaving for another app counts; one of Ideate's own windows taking over doesn't, as saving
   * there would strip trailing spaces while the user still types.
   */
  @Test
  fun onlyAnotherAppDeactivates() {
    if (GraphicsEnvironment.isHeadless()) return
    var count = 0
    val deactivation = ApplicationDeactivation { count++ }
    val (window, popup) = JFrame() to JFrame()
    deactivation.eventDispatched(WindowEvent(window, WindowEvent.WINDOW_DEACTIVATED, popup))
    deactivation.eventDispatched(WindowEvent(window, WindowEvent.WINDOW_ACTIVATED))
    assertEquals(0, count)
    deactivation.eventDispatched(WindowEvent(window, WindowEvent.WINDOW_DEACTIVATED))
    assertEquals(1, count)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * The backend was told that Ideate lost the focus while a second window of Ideate had it.
   */
  @Test
  fun theAppIsActiveInAnyOfItsWindows() {
    if (GraphicsEnvironment.isHeadless()) return
    val deactivation = ApplicationDeactivation {}
    val (window, dock) = JFrame() to JFrame()
    assertEquals(false, deactivation.isActive)
    deactivation.eventDispatched(WindowEvent(window, WindowEvent.WINDOW_ACTIVATED))
    deactivation.eventDispatched(WindowEvent(window, WindowEvent.WINDOW_DEACTIVATED, dock))
    assertEquals(true, deactivation.isActive)
    deactivation.eventDispatched(WindowEvent(dock, WindowEvent.WINDOW_ACTIVATED))
    deactivation.eventDispatched(WindowEvent(dock, WindowEvent.WINDOW_DEACTIVATED))
    assertEquals(false, deactivation.isActive)
  }
}
