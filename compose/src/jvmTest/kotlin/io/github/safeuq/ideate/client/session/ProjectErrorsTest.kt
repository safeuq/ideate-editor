package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray

/**
 * Event shapes follow the serializers of `ProblemEventDto`, `FileProblemDto`, `GenericProblemDto`.
 */
class ProjectErrorsTest {
  private val prefix = "com.intellij.analysis.problemsView.toolWindow.splitApi"

  private fun apply(problems: MutableMap<String, ProjectProblem>, json: String) =
    applyProblemEvents(problems, Json.parseToJsonElement(json).jsonArray)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Appeared updated and disappeared keep the list by id.
   */
  @Test
  fun appearedUpdatedAndDisappearedKeepTheListById() {
    val problems = LinkedHashMap<String, ProjectProblem>()
    apply(
      problems,
      """[{"type":"$prefix.ProblemEventDto.Appeared","problemDto":{"type":"$prefix.FileProblemDto",
        "id":"a","text":"Cannot resolve symbol 'Strin'","description":null,"icon":null,
        "filePath":"/work/demo/src/Main.java","fileId":{},"line":5,"column":4}},
        {"type":"$prefix.ProblemEventDto.Appeared","problemDto":{"type":"$prefix.GenericProblemDto",
        "id":"b","text":"Build file is broken","description":"details","icon":null}}]""",
    )
    assertEquals(
      listOf(
        ProjectProblem(
          "a",
          "Cannot resolve symbol 'Strin'",
          null,
          null,
          "/work/demo/src/Main.java",
          5,
          4,
        ),
        ProjectProblem("b", "Build file is broken", "details", null, null, 0, 0),
      ),
      problems.values.toList(),
    )
    apply(
      problems,
      """[{"type":"$prefix.ProblemEventDto.Updated","problemDto":{"type":"$prefix.GenericProblemDto",
        "id":"b","text":"Build file is fine","description":null,"icon":null}},
        {"type":"$prefix.ProblemEventDto.Disappeared","problemId":"a"}]""",
    )
    assertEquals(listOf("Build file is fine"), problems.values.map { it.text })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Offset at follows line and column.
   */
  @Test
  fun offsetAtFollowsLineAndColumn() {
    val text = "package demo;\n\n    Strin greeting;\n}"
    assertEquals(19, ProblemsView.offsetAt(text, line = 2, column = 4))
    // A column past the line's end stops at the line's end, a line past the text at its end.
    assertEquals(13, ProblemsView.offsetAt(text, line = 0, column = 99))
    assertEquals(text.length, ProblemsView.offsetAt(text, line = 9, column = 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * A tab counts to the next tab stop.
   */
  @Test
  fun aTabCountsToTheNextTabStop() {
    // "\tStrin": the tab fills columns 0 to 3, so column 4 is `S` (offset 15), as IntelliJ opens
    // it.
    assertEquals(15, ProblemsView.offsetAt("package demo;\n\tStrin x;", line = 1, column = 4))
  }
}
