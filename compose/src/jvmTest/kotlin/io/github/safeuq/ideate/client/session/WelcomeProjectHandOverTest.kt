package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdSolutionCloseOptions
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.ide.model.solutionModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** A project opened from the welcome project in This Window takes its place. */
class WelcomeProjectHandOverTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/69
   *
   * The backend adds the chosen project, then asks the client to close the welcome one
   * (`closeRequested`): the client removes it from the solutions and shows the new project.
   */
  @Test
  fun closingTheWelcomeProjectShowsTheProjectOpenedFromIt() {
    lateinit var welcome: Solution
    fakeBackend.backend { protocol -> welcome = protocol.addSolution(1, "/home/IdeaHome", true) }
    fakeBackend.settle()
    val session = fakeBackend.session(null)
    fakeBackend.settle()
    assertEquals("/home/IdeaHome", session.state.value.project.shownProject)
    fakeBackend.backend { protocol -> protocol.addSolution(2, "/work/alpha") }
    fakeBackend.settle()
    assertEquals("/home/IdeaHome", session.state.value.project.shownProject)
    fakeBackend.backend { welcome.closeRequested.set(RdSolutionCloseOptions()) }
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      assertFalse(
        1 in protocol.solutionModel.solutions,
        "the client removes what the backend closes",
      )
    }
    assertEquals("/work/alpha", session.state.value.project.shownProject)
  }
}
