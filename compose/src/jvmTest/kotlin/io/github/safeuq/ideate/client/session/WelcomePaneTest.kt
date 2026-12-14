package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showLuxPane
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class WelcomePaneTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/69
   *
   * With no project, the Project window shows the backend's own "Projects and Files" panel (a
   * default pane the backend paints), as JetBrains Client does.
   */
  @Test
  fun theWelcomeProjectShowsTheBackendsPanel() {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/IdeaHome")
      protocol.showLuxPane(solution, luxId = 7)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/IdeaHome")
    fakeBackend.settle()
    val views = session.state.value.projectViews
    assertEquals("Projects and Files", views.current?.name)
    assertNotNull(views.panel, "no panel for the welcome pane")
    assertEquals(7, views.panel?.id)
  }
}
