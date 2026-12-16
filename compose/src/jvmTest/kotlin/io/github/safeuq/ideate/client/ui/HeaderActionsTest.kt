package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.projectRow
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The header buttons Ideate draws itself, as JetBrains Client's tool window headers. */
class HeaderActionsTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/476
   *
   * Structure's header has no Expand All or Collapse All (JetBrains Client shows only view options,
   * Options and Hide); Project keeps its three buttons.
   */
  @Test
  fun structureHeaderHasNoExpandOrCollapseAll() {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      addProjectPane(solution, rows = mapOf(1 to projectRow(null, "demo", true)))
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val state = session.state.value
    assertEquals(emptyList(), headerActions(ToolWindow.STRUCTURE, state, session).map { it.name })
    assertEquals(
      listOf("Select Opened File", "Expand Selected", "Collapse All"),
      headerActions(ToolWindow.PROJECT, state, session).map { it.name },
    )
  }
}
