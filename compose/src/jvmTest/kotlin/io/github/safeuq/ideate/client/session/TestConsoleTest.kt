package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeConsoleViewImpl
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeStyleControl
import com.jetbrains.ide.model.uiautomation.BeTab
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.LxLocalBeControl
import com.jetbrains.rd.ide.model.LxLocalComponentId
import com.jetbrains.rd.ide.model.LxRect
import com.jetbrains.rd.ide.model.RdAbstractDocumentId
import com.jetbrains.rd.ide.model.TextControlLocation
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addToolWindow
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The console beside a test run's tree, in the Run and Debug windows. */
class TestConsoleTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/517
   *
   * The backend sends a test run's console inside a `BeStyleControl`, which Ideate didn't look
   * into: the tree showed and the output beside it stayed blank.
   */
  @Test
  fun aTestsConsoleShowsBesideItsTree() {
    val bounds = LxRect(224, 34, 856, 126)
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      val run = addToolWindow(solution, "Run")
      val panel = protocol.addLuxPanel(5)
      val editorId =
        KernelAwareTextControlId(
          "console-1",
          RdAbstractDocumentId("output"),
          24,
          TextControlLocation.Console,
          "c",
          solution.projectId,
        )
      val console = LxLocalBeControl(BeStyleControl(BeConsoleViewImpl(editorId)))
      console.bounds.set(bounds)
      console.visible.set(true)
      panel.localComponents[LxLocalComponentId(0)] = console
      run.content.tabs.add(BeTab(BeLabel(false), BeneluxView(5), false))
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.setBackendToolWindowsShown(setOf("Run"))
    fakeBackend.settle()
    val shown = session.state.value.toolWindowsState.backendViews["Run"]?.panel
    assertEquals(listOf<PanelLocal>(PanelConsole("console-1", bounds)), shown?.locals)
  }
}
