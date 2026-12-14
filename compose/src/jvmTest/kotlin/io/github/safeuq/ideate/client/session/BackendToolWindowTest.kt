package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeToolWindow
import com.jetbrains.ide.model.uiautomation.BeToolWindowState
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addToolWindow
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The backend's tool windows ([BackendToolWindowViews]) shown and hidden from either side. */
class BackendToolWindowTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/105
   *
   * Closing the last tab of Build makes the backend hide the window (IntelliJ's
   * `ToolWindowContentUi.contentRemoved`); the window on screen collapses too.
   */
  @Test
  fun theBackendHidingAShownWindowHidesIt() {
    lateinit var build: BeToolWindow
    fakeBackend.backend { protocol ->
      build = addToolWindow(protocol.addSolution(1, "/home/demo"), "Build")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.setBackendToolWindowsShown(setOf("Build"))
    fakeBackend.settle()
    fakeBackend.backend { build.state.set(BeToolWindowState.Hidden) }
    fakeBackend.settle()
    val request = session.state.value.showRequest
    assertEquals("Build" to false, request?.let { it.windowId to it.show }, "request $request")
  }
}
