package io.github.safeuq.ideate.client.ui

import com.jetbrains.rd.ide.model.RdCallActionRequest
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerToolbarGroups
import io.github.safeuq.ideate.client.testing.projectRow
import io.github.safeuq.ideate.client.testing.recordActionCalls
import java.util.concurrent.CopyOnWriteArrayList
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
      listOf("New File or Directory…", "Select Opened File", "Expand Selected", "Collapse All"),
      headerActions(ToolWindow.PROJECT, state, session).map { it.name },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/829
   *
   * Project's ⋮ has Behavior > Always Select Opened File with its check mark; while it is on,
   * Select Opened File isn't in the header (measured in JetBrains Client 263.7307.200).
   */
  @Test
  fun alwaysSelectOpenedFileIsInTheOptionsAndHidesTheButton() {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      addProjectPane(solution, rows = mapOf(1 to projectRow(null, "demo", true)))
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fun row(): MenuItem {
      val menu =
        projectGearMenu(
          session.state.value,
          session::setProjectBehavior,
          session::setPreviewTab,
        )
      val behavior = menu.first() as SubMenu
      assertEquals("Behavior", behavior.label)
      return behavior.entries.last() as MenuItem
    }
    assertEquals("Always Select Opened File", row().label)
    assertEquals(false, row().checked)
    row().onClick()
    fakeBackend.settle()
    assertEquals(true, row().checked)
    assertEquals(
      listOf("New File or Directory…", "Expand Selected", "Collapse All"),
      headerActions(ToolWindow.PROJECT, session.state.value, session).map { it.name },
    )
    row().onClick()
    fakeBackend.settle()
    assertEquals(false, row().checked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1148
   *
   * Project's ⋮ left out Edit Scopes…, its last own row; the backend runs it.
   */
  @Test
  fun projectsOptionsHaveEditScopes() {
    val calls = CopyOnWriteArrayList<RdCallActionRequest>()
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      addProjectPane(solution, rows = mapOf(1 to projectRow(null, "demo", true)))
      protocol.recordActionCalls(calls)
      protocol.answerToolbarGroups(
        mapOf(
          "ProjectView.ToolWindow.SecondaryActions" to listOf("ScopeView.EditScopes", "Other"),
        ),
      )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fun rows() =
      projectGearMenu(session.state.value, session::setProjectBehavior, session::setPreviewTab)
        .filterIsInstance<MenuItem>()
    val deadline = System.nanoTime() + 5_000_000_000
    while (rows().isEmpty() && System.nanoTime() < deadline) fakeBackend.settle()
    assertEquals(listOf("ScopeView.EditScopes"), rows().map { it.label })
    rows().single().onClick()
    repeat(3) { fakeBackend.settle() }
    assertEquals(listOf("ScopeView.EditScopes"), calls.map { it.actionId })
  }
}
