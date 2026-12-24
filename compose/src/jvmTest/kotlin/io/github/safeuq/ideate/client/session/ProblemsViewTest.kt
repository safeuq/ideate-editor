package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Rules follow `ProblemsViewHighlightingWatcher`, `HighlightingProblem`,
 * `ProblemsViewNodeComparator`.
 */
class ProblemsViewTest {
  private val text = "class A {\n  Strin a;\n  int unused;\n}\n"

  private fun highlight(id: Long, start: Int, severity: Int, description: String?) =
    Highlight(
      id,
      start,
      start + 1,
      layer = 4000,
      style = TextStyle(),
      info = HighlightInfo("S$severity", severity, description, null, null, null, false, false),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Lists errors before warnings with line and column.
   */
  @Test
  fun listsErrorsBeforeWarningsWithLineAndColumn() {
    val problems =
      ProblemsView.highlightingProblems(
        text,
        listOf(
          highlight(1, text.indexOf("unused"), 300, "Variable 'unused' is never used"),
          highlight(2, text.indexOf("Strin"), 400, "Cannot resolve symbol 'Strin'"),
        ),
      )
    assertEquals(listOf(2L, 1L), problems.map { it.highlightId })
    assertEquals(1 to 2, problems[0].line to problems[0].column)
    assertEquals(2 to 6, problems[1].line to problems[1].column)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Leaves out highlights without description or below the level.
   */
  @Test
  fun leavesOutHighlightsWithoutDescriptionOrBelowTheLevel() {
    val problems =
      ProblemsView.highlightingProblems(
        text,
        listOf(
          highlight(1, 0, 400, null),
          highlight(2, 0, 11, "text attributes only"),
          highlight(3, 0, 12, "listed"),
          Highlight(4, 0, 1, 1000, TextStyle()),
        ),
      )
    assertEquals(listOf(3L), problems.map { it.highlightId })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Cuts the text at the first line break unless html.
   */
  @Test
  fun cutsTheTextAtTheFirstLineBreakUnlessHtml() {
    assertEquals("first…", ProblemsView.problemText("first\nsecond"))
    assertEquals(
      "<html>first\nsecond</html>",
      ProblemsView.problemText("<html>first\nsecond</html>"),
    )
    assertEquals("one line", ProblemsView.problemText("one line"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/301
   *
   * A reopened String.java showed 192 errors: the editor's own markup held 192
   * `ELEMENT_UNDER_CARET` (401) highlights, the occurrences of the word under the restored caret.
   * `TrafficLightRenderer` counts only the project's document markup
   * (`DocumentMarkupModel.forDocument`), never an editor's, so they are not counted.
   */
  @Test
  fun theEditorsOwnHighlightsAreNotCounted() {
    val severities = listOf(HighlightSeverity("S400", 400, listOf("error.svg"), "Error", null))
    val items =
      ProblemsView.statusItems(
        listOf(
          highlight(1, 0, 401, null).copy(editorMarkup = true),
          highlight(2, 1, 401, null).copy(editorMarkup = true),
          highlight(3, 2, 400, "unresolved"),
        ),
        severities,
      )
    assertEquals(listOf(StatusItem("S400", listOf("error.svg"), 1, "1 Error")), items)
  }

  /**
   * The mouse over the name at the caret showed the text of its line as a problem.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/766
   */
  @Test
  fun theNameAtTheCaretIsNoProblem() {
    val unused = highlight(1, 0, 300, "unused")
    val name = highlight(2, 0, 401, "int total = 0;")
    val atCaret = name.copy(info = checkNotNull(name.info).copy(severityId = "ELEMENT_UNDER_CARET"))
    assertEquals(listOf(unused), ProblemsView.problemsAt(listOf(unused, atCaret), 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/387
   *
   * Status items count per severity most severe first.
   */
  @Test
  fun statusItemsCountPerSeverityMostSevereFirst() {
    val severities = listOf(HighlightSeverity("S400", 400, listOf("error.svg"), "Error", null))
    val items =
      ProblemsView.statusItems(
        listOf(
          highlight(1, 0, 300, "unused"),
          highlight(2, 1, 400, "unresolved"),
          highlight(3, 2, 400, "unresolved too"),
          // TEXT ATTRIBUTES (11) and below are not counted.
          highlight(4, 3, 11, "attributes"),
        ),
        severities,
      )
    assertEquals(
      listOf(
        StatusItem("S400", listOf("error.svg"), 2, "2 Error"),
        StatusItem("S300", listOf("expui/status/warning.svg"), 1, "1 S300"),
      ),
      items,
    )
  }

  private fun problem(id: Long, line: Int, severity: Int, text: String) =
    HighlightingProblem(id, 0, line, 0, text, text, severity, "S$severity", false)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * View options filter and sort as IntelliJ.
   */
  @Test
  fun viewOptionsFilterAndSortAsIntelliJ() {
    val problems =
      listOf(
        problem(1, line = 5, severity = 300, text = "b warning"),
        problem(2, line = 1, severity = 200, text = "a weak"),
        problem(3, line = 3, severity = 400, text = "c error"),
        problem(4, line = 2, severity = 300, text = "a warning"),
      )
    fun ids(options: ProblemsOptions) =
      ProblemsView.arrange(problems, options).map { it.highlightId }
    // Default: severity, then position.
    assertEquals(listOf(3L, 4L, 1L, 2L), ids(ProblemsOptions()))
    // Severity, then name.
    assertEquals(listOf(3L, 4L, 1L, 2L), ids(ProblemsOptions(byName = true)))
    // Position only.
    assertEquals(listOf(2L, 4L, 3L, 1L), ids(ProblemsOptions(bySeverity = false)))
    // Name only.
    assertEquals(listOf(4L, 2L, 1L, 3L), ids(ProblemsOptions(bySeverity = false, byName = true)))
    // Warnings hidden.
    assertEquals(listOf(3L, 2L), ids(ProblemsOptions(hiddenSeverities = setOf(300))))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Severity toggles are those below error split at server problems.
   */
  @Test
  fun severityTogglesAreThoseBelowErrorSplitAtServerProblems() {
    fun severity(id: String, value: Int) = HighlightSeverity(id, value, emptyList(), id, null)
    val (main, other) =
      ProblemsView.severityFilters(
        listOf(
          severity("ERROR", 400),
          severity("WEAK_WARNING", 200),
          severity("WARNING", 300),
          severity("GENERIC_SERVER_ERROR_OR_WARNING", 100),
          severity("TYPO", 50),
          severity("INFO", 10),
          severity("INFORMATION", 10),
        ),
      )
    assertEquals(
      listOf("WARNING", "WEAK_WARNING", "GENERIC_SERVER_ERROR_OR_WARNING"),
      main.map { it.id },
    )
    assertEquals(listOf(50), other)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/377
   *
   * Problems at shows error and warning at the same offset.
   */
  @Test
  fun problemsAtShowsErrorAndWarningAtTheSameOffset() {
    val offset = text.indexOf("Strin")
    val highlights =
      listOf(
        highlight(1, offset, 400, "Cannot resolve symbol 'Strin'"),
        highlight(2, offset, 300, "Variable 'unused' is never used"),
      )
    val problems = ProblemsView.problemsAt(highlights, offset)
    // Both returned, error first (most severe).
    assertEquals(2, problems.size)
    assertEquals(1L, problems[0].id)
    assertEquals(2L, problems[1].id)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/377
   *
   * Problems at deduplicates by tooltip text.
   */
  @Test
  fun problemsAtDeduplicatesByTooltipText() {
    val offset = text.indexOf("Strin")
    val sameText = "Cannot resolve symbol 'Strin'"
    val highlights =
      listOf(
        highlight(1, offset, 400, sameText),
        highlight(2, offset, 300, sameText),
      )
    val problems = ProblemsView.problemsAt(highlights, offset)
    // Only one kept (deduplicated by tooltip).
    assertEquals(1, problems.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/377
   *
   * Problems at sorts same severity by case sensitive text.
   */
  @Test
  fun problemsAtSortsSameSeverityByCaseSensitiveText() {
    val offset = text.indexOf("Strin")
    val highlights =
      listOf(
        highlight(1, offset, 400, "b problem"),
        highlight(2, offset, 400, "B problem"),
      )
    val problems = ProblemsView.problemsAt(highlights, offset)
    // "B problem" before "b problem" (uppercase sorts first in case-sensitive compare).
    assertEquals(
      listOf("B problem", "b problem"),
      problems.map { requireNotNull(it.info).description },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/377
   *
   * Problems at skips highlights not covering the offset.
   */
  @Test
  fun problemsAtSkipsHighlightsNotCoveringTheOffset() {
    val offset = text.indexOf("Strin")
    val highlights =
      listOf(
        highlight(1, offset, 400, "Problem at offset"),
        highlight(2, offset + 20, 300, "Problem far away"),
      )
    val problems = ProblemsView.problemsAt(highlights, offset)
    // Only the one covering the offset.
    assertEquals(1, problems.size)
    assertEquals("Problem at offset", requireNotNull(problems[0].info).description)
  }
}
