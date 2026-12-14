package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.HighlightingProblem
import io.github.safeuq.ideate.client.session.QuickFix
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Show Quick-Fixes menu, as IntelliJ's intention popup. */
class QuickFixesEntryTest {
  private val problem =
    HighlightingProblem(7, 42, 3, 4, "unused", "Variable 'unused' is never used", 200, "W", true)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * A click on afix with options runs the fix and its arrow opens the options.
   */
  @Test
  fun aClickOnAFixWithOptionsRunsTheFixAndItsArrowOpensTheOptions() {
    val runs = mutableListOf<Pair<Int, String>>()
    val fix =
      QuickFix(
        "Remove local variable 'unused'",
        "fix-1",
        listOf(QuickFix("Disable inspection", "option-1", emptyList())),
      )
    val menu = quickFixesEntry(problem, listOf(fix)) { offset, id -> runs += offset to id }
    val row = (menu as SubMenu).entries.single() as SubMenu
    row.onClick!!()
    assertEquals(listOf(42 to "fix-1"), runs)
    // Behind the arrow: the fix itself first, then its options.
    assertEquals(
      listOf("Remove local variable 'unused'", "Disable inspection"),
      row.entries.map { (it as MenuItem).label },
    )
  }
}
