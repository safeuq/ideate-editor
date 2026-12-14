package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.projectRow
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Project header's buttons, as IntelliJ's: Expand Selected and Collapse All. */
class ProjectTreeHeaderTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/67
   *
   * Expand Selected opens the selected row and every folder under it, also the folders that arrive
   * only after their parent's `expand`; Collapse All closes them all.
   */
  @Test
  fun expandSelectedOpensFoldersAsTheyArrive() {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      addProjectPane(
        solution,
        rows = mapOf(1 to projectRow(null, "demo", true)),
        children =
          mapOf(
            1 to mapOf(2 to projectRow(1, "src", true)),
            2 to mapOf(3 to projectRow(2, "main", true)),
            3 to mapOf(4 to projectRow(3, "A.java", false)),
          ),
      )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.select(2)
    session.expandSelected()
    fakeBackend.settle()
    assertEquals(setOf(1, 2, 3), session.state.value.tree.expanded)
    session.collapseProjectTree()
    fakeBackend.settle()
    assertEquals(emptySet(), session.state.value.tree.expanded)
  }
}
