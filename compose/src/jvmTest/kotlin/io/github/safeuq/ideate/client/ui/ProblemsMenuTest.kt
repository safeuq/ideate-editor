package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.HighlightingProblem
import kotlin.test.Test
import kotlin.test.assertEquals

/** The context menu of the Problems window's rows, `ProblemsView.Frontend.TreePopup`. */
class ProblemsMenuTest {
  private val problem =
    HighlightingProblem(1, 10, 2, 3, "Unused", "Variable 'a' is never used", 200, "WARNING", true)
  private val fixes = SubMenu("Show Quick-Fixes", listOf(MenuItem("Remove variable")))

  private fun shown(menu: List<MenuEntry>) = menu.map { entry ->
    when (entry) {
      is MenuItem -> entry.label to entry.enabled
      is SubMenu -> entry.label to entry.enabled
      else -> error("Unexpected entry $entry")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/821
   *
   * The menu of the file's row had no entries, which the menu showed as loading forever.
   */
  @Test
  fun theFileRowHasQuickFixesDisabledAndJumpToSource() {
    var jumps = 0
    val none = quickFixesEntry(null, emptyList()) { _, _ -> }
    val menu = problemsMenu(emptyList(), none, copy = { error("Nothing to copy") }) { jumps++ }

    assertEquals(listOf("Show Quick-Fixes" to false, "Jump to Source" to true), shown(menu))
    (menu.last() as MenuItem).onClick()
    assertEquals(1, jumps)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/821
   *
   * A problem's row keeps all three.
   */
  @Test
  fun aProblemRowHasAllThree() {
    val copied = mutableListOf<String>()
    val menu = problemsMenu(listOf(problem), fixes, copy = copied::add) {}

    assertEquals(
      listOf(
        "Show Quick-Fixes" to true,
        "Copy Problem Description" to true,
        "Jump to Source" to true,
      ),
      shown(menu),
    )
    (menu[1] as MenuItem).onClick()
    assertEquals(listOf(problem.description), copied)
  }
}
