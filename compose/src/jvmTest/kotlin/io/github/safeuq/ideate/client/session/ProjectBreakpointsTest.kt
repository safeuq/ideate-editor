package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** The Breakpoints dialog's list of breakpoints and its tree (issue 538). */
class ProjectBreakpointsTest {
  private val types =
    ProjectBreakpoints.types(
      Json.parseToJsonElement(
        """{"breakpointTypes":[
          {"id":{"id":"java-exception"},"index":0,"title":"Java Exception Breakpoints","lineTypeInfo":null,
           "suspendThreadSupported":true,"temporaryBreakpointSupported":false,"standardPanels":["SUSPEND_POLICY"]},
          {"id":{"id":"java-method"},"index":1,"title":"Java Method Breakpoints","lineTypeInfo":{"priority":50}},
          {"id":{"id":"java-line"},"index":2,"title":"Java Line Breakpoints","lineTypeInfo":{"priority":100}}]}""",
      ),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/756
   *
   * The program can run to a line that takes a plain line breakpoint, not to a method's line.
   */
  @Test
  fun runsOnlyToALineForALineBreakpoint() {
    val kinds = types.map {
      if ("java-line" in it.id) it.copy(enabledIcon = Breakpoints.HOVER_ICON) else it
    }
    fun canRunTo(available: String) =
      Breakpoints.canRunTo(Json.parseToJsonElement("""[{"availableTypes":$available}]"""), kinds)
    assertTrue(canRunTo("""[{"id":"java-method"},{"id":"java-line"}]"""))
    assertFalse(canRunTo("""[{"id":"java-method"}]"""))
    assertFalse(canRunTo("[]"))
  }

  private fun breakpoint(
    name: String,
    type: String,
    time: Long,
    line: Int? = null,
    group: String? = null,
    enabled: Boolean = true,
    isDefault: Boolean = false,
    path: String = "/p/Main.java",
  ): ProjectBreakpoint {
    val place = line?.let { """{"line":$it,"fileUrl":"file://$path"}""" }
    val state =
      """{"displayText":"$name","shortText":"$name","isDefault":$isDefault,"enabled":$enabled,
        "isTemporary":false,"timestamp":$time,"group":${group?.let { "\"$it\"" }},
        "lineBreakpointInfo":$place}"""
    return ProjectBreakpoints.fromState(
      JsonPrimitive(name),
      Json.parseToJsonElement(state).jsonObject,
      null,
      """{"id":"$type"}""",
      expressions = true,
    )
  }

  /** Each row as its name, indented under its group. */
  private fun List<BreakpointRow>.shown(): List<String> {
    val byKey = associateBy { it.key }
    fun depth(row: BreakpointRow): Int = row.parent?.let { 1 + depth(byKey.getValue(it)) } ?: 0
    return map { "  ".repeat(depth(it)) + it.name }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * The user's groups come first, then the types: those on lines by their priority, the others by
   * their index. In a type the ones that are always there come first, then the newest.
   */
  @Test
  fun rowsAreGroupedAndSortedAsInIntelliJ() {
    val rows =
      ProjectBreakpoints.rows(
        listOf(
          breakpoint("NullPointerException", "java-exception", 9),
          breakpoint("Any exception", "java-exception", 1, isDefault = true),
          breakpoint("Main.java:5", "java-line", 2, line = 4),
          breakpoint("Main.java:9", "java-line", 3, line = 8),
          breakpoint("Main.run", "java-method", 4, line = 2),
          breakpoint("Main.java:7", "java-line", 5, line = 6, group = "mine"),
        ),
        types,
        groupByFile = false,
      )
    assertEquals(
      listOf(
        "mine",
        "  Java Line Breakpoints",
        "    Main.java:7",
        "Java Line Breakpoints",
        "  Main.java:9",
        "  Main.java:5",
        "Java Method Breakpoints",
        "  Main.run",
        "Java Exception Breakpoints",
        "  Any exception",
        "  NullPointerException",
      ),
      rows.shown(),
    )
    assertEquals(rows.size, rows.map { it.key }.toSet().size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * Group by file adds the files under a type, with their whole path; an exception has no file.
   */
  @Test
  fun filesGroupOnlyWhatIsOnALine() {
    val rows =
      ProjectBreakpoints.rows(
        listOf(
          breakpoint("B.java:1", "java-line", 1, line = 0, path = "/p/B.java"),
          breakpoint("A.java:1", "java-line", 2, line = 0, path = "/p/A.java"),
          breakpoint("Any exception", "java-exception", 3),
        ),
        types,
        groupByFile = true,
      )
    assertEquals(
      listOf(
        "Java Line Breakpoints",
        "  /p/A.java",
        "    A.java:1",
        "  /p/B.java",
        "    B.java:1",
        "Java Exception Breakpoints",
        "  Any exception",
      ),
      rows.shown(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * A group's box is on when one of its breakpoints is.
   */
  @Test
  fun aGroupIsCheckedWithOneOfItsBreakpoints() {
    fun box(vararg enabled: Boolean) =
      ProjectBreakpoints.rows(
          enabled.mapIndexed { index, on ->
            breakpoint("b$index", "java-line", index.toLong(), line = index, enabled = on)
          },
          types,
          groupByFile = false,
        )
        .first()
        .checked
    assertTrue(box(false, true))
    assertFalse(box(false, false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * An exception's breakpoint is read for the dialog, but the editor gets none.
   */
  @Test
  fun aBreakpointWithoutALineStaysOutOfTheEditor() {
    val state =
      Json.parseToJsonElement(
          """{"displayText":"Any exception","enabled":true,"isTemporary":false,"timestamp":1}""",
        )
        .jsonObject
    val type = """{"id":"java-exception"}"""
    val read = ProjectBreakpoints.fromState(JsonPrimitive("b"), state, null, type, true)
    assertFalse(read.onLine)
    assertEquals(null, Breakpoints.fromState(JsonPrimitive("b"), state, null, type))
    val exceptions = types.first { it.id == type }
    assertEquals(setOf("SUSPEND_POLICY"), exceptions.panels)
    assertFalse(exceptions.temporary)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * A breakpoint's state is logged without its description and its group's name.
   */
  @Test
  fun theLogHasNoDescriptionAndNoGroupName() {
    val state = """{"group":"my \"own\"","userDescription":"why","enabled":true}"""
    assertEquals(
      """{"group":"…","userDescription":"…","enabled":true}""",
      withoutExpressions(Json.parseToJsonElement(state)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * A dependency goes by the same keys as the breakpoints, and a type says whether Add lists it.
   */
  @Test
  fun dependenciesAndTypesToAdd() {
    val dto =
      Json.parseToJsonElement(
        """{"child":{"id":"1"},"parent":{"id":"2"},"isLeaveEnabled":true}""",
      )
    assertEquals(
      """{"id":"1"}""" to MasterBreakpoint("""{"id":"2"}""", true),
      ProjectBreakpoints.dependency(dto.jsonObject),
    )
    val types =
      Json.parseToJsonElement(
        """{"breakpointTypes":[{"id":{"id":"a"},"index":0,"isAddBreakpointButtonVisible":true},""" +
          """{"id":{"id":"b"},"index":1}]}""",
      )
    assertEquals(listOf(true, false), ProjectBreakpoints.types(types).map { it.canAdd })
  }
}
