package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

class BreakpointsTest {
  private val id = buildJsonObject { put("uid", "abc") }
  private val existing =
    LineBreakpoint(id, "/p/src/Main.java", 4, enabled = true, temporary = false)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Click on numbers or empty icons toggles the line's breakpoint.
   */
  @Test
  fun clickOnNumbersOrEmptyIconsTogglesTheLinesBreakpoint() {
    assertEquals(BreakpointClick.Install(4), Breakpoints.click(GutterArea.LINE_NUMBERS, 4, null))
    assertEquals(BreakpointClick.Install(4), Breakpoints.click(GutterArea.ICONS, 4, null))
    assertEquals(
      BreakpointClick.Remove(existing),
      Breakpoints.click(GutterArea.LINE_NUMBERS, 4, existing),
    )
    assertEquals(BreakpointClick.None, Breakpoints.click(GutterArea.OTHER, 4, null))
    assertEquals(BreakpointClick.None, Breakpoints.click(GutterArea.OTHER, 4, existing))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * State gives a line breakpoint and its icon.
   */
  @Test
  fun stateGivesALineBreakpointAndItsIcon() {
    val state =
      Json.parseToJsonElement(
          """{"enabled":true,"isTemporary":false,"lineBreakpointInfo":
          {"line":4,"fileUrl":"file:///p/src/Main.java","placement":"ON_LINE"}}""",
        )
        .jsonObject
    val breakpoint = Breakpoints.fromState(id, state, null)!!
    assertEquals(existing, breakpoint)
    assertEquals("expui/breakpoints/breakpoint.svg", Breakpoints.iconPath(breakpoint))
    assertEquals(
      "expui/breakpoints/breakpointDisabled.svg",
      Breakpoints.iconPath(breakpoint.copy(enabled = false, customIcon = "x.svg")),
    )
    assertNull(Breakpoints.fromState(id, buildJsonObject { put("enabled", true) }, null))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Request is the frontend's for a plain click.
   */
  @Test
  fun requestIsTheFrontendsForAPlainClick() {
    val types = buildJsonArray { add(buildJsonObject { put("id", "java-line") }) }
    val request = Breakpoints.installationRequest(types, 4, 78, JsonPrimitive("f"))
    assertEquals(
      """{"types":[{"id":"java-line"}],"position":{"line":4,"offset":78,"fileId":"f","textRangeDto":null},""" +
        """"placement":"ON_LINE","isTemporary":false,"isLogging":false,"logExpression":null,"hasBreakpoints":false}""",
      request.toString(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Annotation columns are not line numbers.
   */
  @Test
  fun annotationColumnsAreNotLineNumbers() {
    // Blame columns 0..40, line numbers 40..60, icons 64..80.
    fun area(x: Float) = Breakpoints.areaAt(x, 40f, 60f, 64f, 80f)
    assertEquals(GutterArea.OTHER, area(10f))
    assertEquals(GutterArea.LINE_NUMBERS, area(45f))
    assertEquals(GutterArea.OTHER, area(62f))
    assertEquals(GutterArea.ICONS, area(70f))
    assertEquals(GutterArea.OTHER, area(80f))
  }

  private val takesABreakpoint =
    Json.parseToJsonElement(
      """[{"availableTypes":[{"id":"java-line"}],"singleBreakpointVariant":true}]""",
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * A right click on the line number of a line that takes a breakpoint shows JetBrains Client's
   * three breakpoint rows and a separator on top; the first adds the breakpoint, the other two are
   * greyed out until Ideate has a breakpoint editor.
   */
  @Test
  fun lineNumberMenuRowsForALineThatTakesABreakpoint() {
    var added = 0
    val rows =
      Breakpoints.lineNumberMenuRows(GutterArea.LINE_NUMBERS, 3, takesABreakpoint) { added++ }
    assertEquals(
      listOf(
        "Add Breakpoint" to true,
        "Add Conditional Breakpoint\u2026" to false,
        "Add Logging Breakpoint\u2026" to false,
      ),
      rows.take(3).map { (it as MenuItem).label to it.enabled },
    )
    assertEquals(listOf<MenuEntry>(MenuSeparator), rows.drop(3))
    (rows[0] as MenuItem).onClick()
    assertEquals(1, added)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * No breakpoint rows on a line that takes no breakpoint.
   */
  @Test
  fun noRowsWhenTheLineTakesNoBreakpoint() =
    assertEquals(
      emptyList(),
      Breakpoints.lineNumberMenuRows(
        GutterArea.LINE_NUMBERS,
        3,
        Json.parseToJsonElement("""[{"availableTypes":[]}]"""),
      ) {},
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * No breakpoint rows off the line numbers, off any line, or without an answer.
   */
  @Test
  fun noRowsOffTheLineNumbers() {
    assertEquals(
      emptyList(),
      Breakpoints.lineNumberMenuRows(GutterArea.ICONS, 3, takesABreakpoint) {},
    )
    assertEquals(
      emptyList(),
      Breakpoints.lineNumberMenuRows(GutterArea.OTHER, 3, takesABreakpoint) {},
    )
    assertEquals(
      emptyList(),
      Breakpoints.lineNumberMenuRows(GutterArea.LINE_NUMBERS, -1, takesABreakpoint) {},
    )
    assertEquals(emptyList(), Breakpoints.lineNumberMenuRows(GutterArea.LINE_NUMBERS, 3, null) {})
    assertEquals(
      emptyList(),
      Breakpoints.lineNumberMenuRows(
        GutterArea.LINE_NUMBERS,
        3,
        Json.parseToJsonElement("[1]"),
      ) {},
    )
  }
}
