package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.ProblemsOptions
import io.github.safeuq.ideate.client.session.ProjectProblem
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Project Errors tab's toolbar and its Sort By Name. */
class ProjectErrorsToolbarTest {
  private fun problem(id: String, text: String, path: String, line: Int) =
    ProjectProblem(id, text, null, null, path, line, 0)

  private val problems =
    listOf(
      problem("1", "Cannot resolve symbol 'b'", "/work/src/Zeta.java", 4),
      problem("2", "Cannot resolve symbol 'a'", "/work/src/Zeta.java", 9),
      problem("3", "Missing return statement", "/work/src/Alpha.java", 2),
    )

  private fun labels(byName: Boolean) =
    projectErrorRows(problems, emptyMap(), 0, byName).map { row ->
      row.problem?.text ?: row.filePath!!.substringAfterLast('/')
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Files come in arrival order and problems by position.
   */
  @Test
  fun filesComeInArrivalOrderAndProblemsByPosition() {
    assertEquals(
      listOf(
        "Zeta.java",
        "Cannot resolve symbol 'b'",
        "Cannot resolve symbol 'a'",
        "Alpha.java",
        "Missing return statement",
      ),
      labels(byName = false),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Sort by name orders files and their problems by name.
   */
  @Test
  fun sortByNameOrdersFilesAndTheirProblemsByName() {
    assertEquals(
      listOf(
        "Alpha.java",
        "Missing return statement",
        "Zeta.java",
        "Cannot resolve symbol 'a'",
        "Cannot resolve symbol 'b'",
      ),
      labels(byName = true),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * View options has only the sort items.
   */
  @Test
  fun viewOptionsHasOnlyTheSortItems() {
    val toolbar =
      problemsToolbar(
        ProblemsOptions(),
        emptyList(),
        {},
        quickFixesEntry(null, emptyList()) { _, _ -> },
        expandAll = {},
        collapseAll = {},
        highlighting = false,
      )
    val viewOptions = toolbar.first() as SubMenu
    assertEquals(listOf("Severity", "Name"), viewOptions.entries.map { (it as MenuItem).label })
    assertEquals(false, (toolbar[1] as SubMenu).enabled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * `FileNode`: a file row's folder writes the home folder as `~`.
   */
  @Test
  fun fileRowsWriteTheHomeFolderAsTilde() {
    assertEquals("~/demo/src", fileLocation("/Users/me/demo/src/Main.java", home = "/Users/me"))
    assertEquals("/work/src", fileLocation("/work/src/Main.java", home = "/Users/me"))
  }
}
