package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.navigationBarModel
import com.jetbrains.rd.ide.model.Solution
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerBreadcrumbs
import io.github.safeuq.ideate.client.testing.openDocument
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The status bar's breadcrumbs ([Breadcrumbs]) from the backend's navigation bar model. */
class BreadcrumbsTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/206
   *
   * An empty answer (the commit message box has no file) keeps the crumbs already shown, as
   * IntelliJ's NavBarVmImpl does, instead of emptying the bar.
   */
  @Test
  fun anEmptyAnswerKeepsTheCrumbs() {
    lateinit var solution: Solution
    fakeBackend.backend { protocol ->
      solution = protocol.addSolution(1, "/home/demo")
      answerBreadcrumbs(solution, "demo", "Main.java")
      protocol.openDocument(solution.projectId, "/home/demo/Main.java", "class A {}\n")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    // The backend asks for new crumbs; the caret's own refresh waits on a timer.
    fakeBackend.backend { solution.navigationBarModel.updateNavBar.fire(Unit) }
    fakeBackend.settle()
    assertEquals(listOf("demo", "Main.java"), session.state.value.breadcrumbs.map { it.text })
    fakeBackend.backend {
      answerBreadcrumbs(solution)
      solution.navigationBarModel.updateNavBar.fire(Unit)
    }
    fakeBackend.settle()
    assertEquals(listOf("demo", "Main.java"), session.state.value.breadcrumbs.map { it.text })
  }
}
