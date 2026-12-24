package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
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
   * Bug: https://github.com/safeuq/ideate-editor/issues/462
   *
   * XToggleLineBreakpointActionHandler: between the lines a logging breakpoint above the line;
   * Shift-click adds a logging one and never removes; Shift+Alt is a temporary one.
   */
  @Test
  fun betweenLinesAndShiftClicksAddLoggingBreakpoints() {
    assertEquals(
      BreakpointClick.Install(4, interLine = true),
      Breakpoints.click(GutterArea.LINE_NUMBERS, 4, null, betweenLines = true),
    )
    assertEquals(
      BreakpointClick.Install(4, BreakpointAdd.LOGGING),
      Breakpoints.click(GutterArea.LINE_NUMBERS, 4, null, shift = true),
    )
    assertEquals(
      BreakpointClick.Install(4, temporary = true),
      Breakpoints.click(GutterArea.LINE_NUMBERS, 4, null, shift = true, alt = true),
    )
    assertEquals(
      BreakpointClick.None,
      Breakpoints.click(GutterArea.LINE_NUMBERS, 4, existing, shift = true),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/462
   *
   * EditorUtil.yToLogicalLineWithInterLineDetection + BreakpointArea.from at line height 22, ascent
   * 16: a 3 px band at a line's top and bottom is between lines; Shift alone puts the whole line
   * between it and the line above; ⌘ forces the line; no inter-line type keeps the standard logic.
   */
  @Test
  fun spotFollowsTheInterLineBands() {
    fun spot(
      y: Float,
      line: Int = 4,
      onlyShift: Boolean = false,
      onLine: Boolean = false,
      extra: Float = 0f,
      available: (Int) -> Boolean = { true },
    ) = Breakpoints.spotAt(y, line, 10, 22f, 16f, extra, onlyShift, onLine, available)
    assertEquals(BreakpointSpot(4, true), spot(1f))
    assertEquals(BreakpointSpot(4, false), spot(3f))
    assertEquals(BreakpointSpot(4, false), spot(19f))
    assertEquals(BreakpointSpot(5, true), spot(20f))
    assertEquals(BreakpointSpot(4, true), spot(8f, onlyShift = true))
    // Shift alone: above the line from either half (BreakpointArea.from checks Shift first).
    assertEquals(BreakpointSpot(4, true), spot(14f, onlyShift = true))
    assertEquals(BreakpointSpot(4, false), spot(1f, onlyShift = true, onLine = true))
    assertEquals(BreakpointSpot(4, false), spot(1f, available = { false }))
    assertNull(spot(-2f, available = { false }))
    // Block inlays of 1.5 lines below: no band.
    assertEquals(BreakpointSpot(4, false), spot(1f, extra = 33f))
    // Line 0's top edge is nothing; the last line's bottom edge too.
    assertNull(spot(1f, line = 0))
    assertNull(spot(21f, line = 9))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/463
   *
   * Add Logpoint toggles the logpoint above the caret's line, not the breakpoint on it, and logs
   * the selected text; Edit Logpoint finds only the logpoint above the line.
   */
  @Test
  fun addLogpointTogglesTheOneAboveTheLine() {
    val onLine = existing
    val above = existing.copy(id = JsonPrimitive("lp"), placement = "INTER_LINE")
    assertEquals(
      BreakpointClick.Install(4, interLine = true, onLineFallback = false),
      Breakpoints.addLogpoint(4, listOf(onLine), ""),
    )
    assertEquals(
      BreakpointClick.Install(4, interLine = true, onLineFallback = false, logExpression = "i"),
      Breakpoints.addLogpoint(4, emptyList(), "i"),
    )
    assertEquals(
      BreakpointClick.Remove(above),
      Breakpoints.addLogpoint(4, listOf(onLine, above), null),
    )
    assertEquals(above, Breakpoints.logpointAt(4, listOf(onLine, above)))
    assertNull(Breakpoints.logpointAt(4, listOf(onLine)))
    // A click on the line, or its key, means the one on it, also with a logpoint above.
    assertEquals(onLine, Breakpoints.onLineAt(4, listOf(onLine, above)))
    assertNull(Breakpoints.onLineAt(4, listOf(above)))
    val types = buildJsonArray { add(buildJsonObject { put("id", "java-line") }) }
    val request =
      Breakpoints.installationRequest(types, 4, 78, JsonPrimitive("f"), true, logExpression = "i")
    assertEquals("\"i\"", request["logExpression"]!!.jsonObject["expression"].toString())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/678 (an Alt-click set a lasting one) */
  @Test
  fun anAltClickSetsATemporaryBreakpoint() {
    assertEquals(
      BreakpointClick.Install(4, temporary = true),
      Breakpoints.click(GutterArea.LINE_NUMBERS, 4, null, alt = true),
    )
    val types = buildJsonArray { add(buildJsonObject { put("id", "java-line") }) }
    val request =
      Breakpoints.installationRequest(types, 4, 78, JsonPrimitive("f"), temporary = true)
    assertEquals("true", request["isTemporary"].toString())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/462 (getBreakpointHoverType) */
  @Test
  fun hoverTypeFollowsThePromoter() {
    assertEquals(
      BreakpointHoverType.INTER_LINE_ONLY,
      Breakpoints.hoverType(true, true, false, false),
    )
    assertEquals(BreakpointHoverType.ON_LINE_ONLY, Breakpoints.hoverType(true, false, false, false))
    assertEquals(
      BreakpointHoverType.ON_LINE_AS_FALLBACK,
      Breakpoints.hoverType(true, false, true, false),
    )
    assertEquals(BreakpointHoverType.ON_LINE_ONLY, Breakpoints.hoverType(false, true, true, true))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/462 */
  @Test
  fun anInterLineRequestIsALoggingOneBetweenTheLines() {
    val types = buildJsonArray { add(buildJsonObject { put("id", "java-line") }) }
    val request =
      Breakpoints.installationRequest(types, 4, 78, JsonPrimitive("f"), interLine = true)
    assertEquals("\"INTER_LINE\"", request["placement"].toString())
    assertEquals("true", request["isLogging"].toString())
    val info = Json.parseToJsonElement("""[{"availableTypes":[{"id":"java-line"}]}]""")
    assertEquals(
      LineBreakpointTypes(true, true),
      Breakpoints.lineTypes(info, setOf("""{"id":"java-line"}""")),
    )
    assertEquals(LineBreakpointTypes(true, false), Breakpoints.lineTypes(info, emptySet()))
    assertEquals(LineBreakpointTypes(false, false), Breakpoints.lineTypes(null, emptySet()))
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
   * A breakpoint the running program had accepted kept its plain dot, without the check mark.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/524
   */
  @Test
  fun aSessionChoosesTheBreakpointsIcon() {
    val valid = "expui/breakpoints/breakpointValid.svg"
    val breakpoint = existing.copy(customIcon = "custom.svg", sessionIcon = valid)
    val tab = DebugTab("9", "Main")
    fun icon(tab: DebugTab?, breakpoint: LineBreakpoint) =
      Breakpoints.iconPath(Breakpoints.inSession(breakpoint, tab))
    assertEquals(valid, icon(tab, breakpoint))
    assertEquals(valid, icon(tab, breakpoint.copy(suspendPolicy = "NONE")))
    assertEquals("custom.svg", icon(null, breakpoint))
    assertEquals("custom.svg", icon(tab.copy(stopped = true, muted = true), breakpoint))
    val muted = tab.copy(muted = true)
    assertEquals("expui/breakpoints/breakpointMuted.svg", icon(muted, breakpoint))
    assertEquals(
      "expui/breakpoints/breakpointMutedDisabled.svg",
      icon(muted, breakpoint.copy(enabled = false)),
    )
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
   * three breakpoint rows and a separator on top; each adds the breakpoint its way.
   */
  @Test
  fun lineNumberMenuRowsForALineThatTakesABreakpoint() {
    val added = mutableListOf<BreakpointAdd>()
    val rows =
      Breakpoints.lineNumberMenuRows(GutterArea.LINE_NUMBERS, 3, takesABreakpoint) { added += it }
    assertEquals(
      listOf(
        "Add Breakpoint" to true,
        "Add Conditional Breakpoint\u2026" to true,
        "Add Logging Breakpoint\u2026" to true,
      ),
      rows.take(3).map { (it as MenuItem).label to it.enabled },
    )
    assertEquals(listOf<MenuEntry>(MenuSeparator), rows.drop(3))
    rows.take(3).forEach { (it as MenuItem).onClick() }
    assertEquals<List<BreakpointAdd>>(BreakpointAdd.entries, added)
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

  private val fullState =
    Json.parseToJsonElement(
        """{"generalDescription":"Line breakpoint","enabled":true,"isTemporary":false,"suspendPolicy":"ALL",
        "isConditionEnabled":true,"conditionExpression":{"expression":"i > 1","language":{"id":"JAVA"},
        "customInfo":null,"mode":"EXPRESSION"},"logMessage":false,"logStack":false,
        "isLogExpressionEnabled":true,"logExpression":null,
        "lineBreakpointInfo":{"line":4,"fileUrl":"file:///p/src/Main.java","placement":"ON_LINE"}}""",
      )
      .jsonObject

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * The balloon's fields come from the breakpoint state: display text, suspend policy, the
   * condition and the logging flags.
   */
  @Test
  fun stateGivesTheEditorsFields() {
    val breakpoint = Breakpoints.fromState(id, fullState, null)!!
    assertEquals("Line breakpoint", breakpoint.generalDescription)
    assertEquals(
      BreakpointSettings(
        enabled = true,
        suspend = true,
        suspendThread = false,
        conditionEnabled = true,
        condition = "i > 1",
        logMessage = false,
        logStack = false,
        logExpressionEnabled = true,
        logExpression = "",
        temporary = false,
      ),
      Breakpoints.settingsOf(breakpoint),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Closing the balloon sends only the setters whose value changed, in saveProperties' order, and a
   * typed expression keeps the old one's language.
   */
  @Test
  fun changesAreTheChangedSetters() {
    val breakpoint = Breakpoints.fromState(id, fullState, null)!!
    val settings = Breakpoints.settingsOf(breakpoint)
    assertEquals(emptyList(), Breakpoints.changes(breakpoint, settings))
    assertEquals(
      listOf("setSuspendPolicy" to "\"NONE\"", "setLogMessage" to "true", "setEnabled" to "false"),
      Breakpoints.changes(
          breakpoint,
          settings.copy(suspend = false, logMessage = true, enabled = false),
        )
        .map { it.method to it.value.toString() },
    )
    assertEquals(
      listOf("setSuspendPolicy" to "\"THREAD\""),
      Breakpoints.changes(breakpoint, settings.copy(suspendThread = true)).map {
        it.method to it.value.toString()
      },
    )
    assertEquals(
      listOf(
        "setConditionExpression" to
          """{"expression":"i > 2","language":{"id":"JAVA"},"customInfo":null,"mode":"EXPRESSION"}""",
      ),
      Breakpoints.changes(breakpoint, settings.copy(condition = "i > 2")).map {
        it.method to it.value.toString()
      },
    )
    // A blank condition goes as null, its flag on (XLightBreakpointPropertiesPanel.saveProperties).
    assertEquals(
      listOf("setConditionExpression" to "null"),
      Breakpoints.changes(breakpoint, settings.copy(condition = " ", conditionEnabled = false))
        .map {
          it.method to it.value.toString()
        },
    )
    assertEquals(
      listOf(
        "setLogExpressionObject" to
          """{"expression":"total","language":null,"customInfo":null,"mode":"EXPRESSION"}""",
      ),
      Breakpoints.changes(breakpoint, settings.copy(logExpression = "total")).map {
        it.method to it.value.toString()
      },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Add Logging Breakpoint stops suspending and logs the "Breakpoint hit" message
   * (AddLineBreakpointAction.WithLogging, no selection).
   */
  @Test
  fun addLoggingSettings() {
    val plain =
      Breakpoints.fromState(
        id,
        Json.parseToJsonElement(
            fullState
              .toString()
              .replace(
                """"isConditionEnabled":true,"conditionExpression":{"expression":"i > 1","language":{"id":"JAVA"},"customInfo":null,"mode":"EXPRESSION"}""",
                """"isConditionEnabled":true,"conditionExpression":null""",
              ),
          )
          .jsonObject,
        null,
      )!!
    assertEquals(
      listOf("setSuspendPolicy" to "\"NONE\"", "setLogMessage" to "true"),
      Breakpoints.changes(plain, Breakpoints.withLogging(Breakpoints.settingsOf(plain))).map {
        it.method to it.value.toString()
      },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * A breakpoint that does not suspend draws the no-suspend icon, over a custom one, as
   * XBreakpointUIUtil.calculateSpecialIcon with no debug session (seen live: a logging breakpoint
   * stayed the plain red dot).
   */
  @Test
  fun aBreakpointThatDoesNotSuspendDrawsTheNoSuspendIcon() {
    val logging = existing.copy(suspendPolicy = "NONE", customIcon = "x.svg")
    assertEquals("expui/breakpoints/breakpointUnsuspendent.svg", Breakpoints.iconPath(logging))
    assertEquals(
      "expui/breakpoints/breakpointUnsuspendentDisabled.svg",
      Breakpoints.iconPath(logging.copy(enabled = false)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Only an enabled breakpoint that suspends paints its line's background
   * (XBreakpointVisualRepresentation.getBreakpointAttributes; seen in JetBrains Client: a logging
   * breakpoint's line stays plain).
   */
  @Test
  fun onlyASuspendingEnabledBreakpointPaintsItsLine() {
    assertEquals(true, Breakpoints.paintsLine(existing))
    assertEquals(false, Breakpoints.paintsLine(existing.copy(enabled = false)))
    assertEquals(false, Breakpoints.paintsLine(existing.copy(suspendPolicy = "NONE")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * A state that arrives after the breakpoint was removed does not bring it back (seen live: line
   * 5's breakpoint stayed drawn after a click removed it, its last state came after
   * BreakpointRemoved).
   */
  @Test
  fun aStateAfterTheRemovalDoesNotBringTheBreakpointBack() {
    assertEquals(emptyMap(), Breakpoints.withState(emptyMap(), "b", existing))
    val followed = mapOf("b" to existing)
    val disabled = existing.copy(enabled = false)
    assertEquals(mapOf("b" to disabled), Breakpoints.withState(followed, "b", disabled))
    assertEquals(emptyMap(), Breakpoints.withState(followed, "b", null))
  }

  private val javaLine = """{"id":"java-line"}"""

  /** The live backend's logpoint (line 5 of the test project): no suspend, logging on. */
  private val logpoint =
    LineBreakpoint(
      JsonPrimitive("b"),
      "/p/src/Main.java",
      4,
      enabled = true,
      temporary = false,
      suspendPolicy = "NONE",
      logMessage = true,
      typeId = javaLine,
      supportsInterLinePlacement = true,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * The types that may sit between lines come from `getBreakpointTypeList`'s
   * `lineTypeInfo.supportsInterLinePlacement`.
   */
  @Test
  fun interLineTypesComeFromTheTypeList() {
    val list =
      Json.parseToJsonElement(
        """{"breakpointTypes":[
          {"id":{"id":"java-line"},"index":0,"lineTypeInfo":{"priority":100,"supportsInterLinePlacement":true}},
          {"id":{"id":"java-method"},"index":1,"lineTypeInfo":{"priority":0,"supportsInterLinePlacement":false}},
          {"id":{"id":"java-exception"},"index":2,"lineTypeInfo":null}],
          "breakpointTypesFlow":"q1v6l0c4r0s8e5a2n7d3"}""",
      )
    assertEquals(setOf(javaLine), Breakpoints.interLineTypes(list))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * The state's type, placement and whole-line range are read, and the type list decides whether
   * the breakpoint may sit between lines.
   */
  @Test
  fun stateGivesThePlacementAndTheType() {
    val state =
      Json.parseToJsonElement(
          """{"enabled":true,"isTemporary":false,"suspendPolicy":"NONE","logMessage":true,
          "lineBreakpointInfo":{"line":4,"fileUrl":"file:///p/src/Main.java","placement":"INTER_LINE",
          "highlightingRange":null}}""",
        )
        .jsonObject
    val read = Breakpoints.fromState(JsonPrimitive("b"), state, null, javaLine, setOf(javaLine))!!
    assertEquals("INTER_LINE", read.placement)
    assertTrue(read.fullLine)
    assertTrue(read.supportsInterLinePlacement)
    assertFalse(
      Breakpoints.fromState(JsonPrimitive("b"), state, null, javaLine, emptySet())!!
        .supportsInterLinePlacement,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * `XLogpointUtilsKt.canBeLogpoint`: a type that may sit between lines, no suspend, logging on,
   * not temporary, and the whole line.
   */
  @Test
  fun aLogpointDoesNotSuspendLogsAndCoversTheWholeLine() {
    assertTrue(Breakpoints.canBeLogpoint(logpoint))
    assertFalse(Breakpoints.canBeLogpoint(logpoint.copy(suspendPolicy = "ALL")))
    assertFalse(Breakpoints.canBeLogpoint(logpoint.copy(logExpressionEnabled = false)))
    assertFalse(Breakpoints.canBeLogpoint(logpoint.copy(temporary = true)))
    assertFalse(Breakpoints.canBeLogpoint(logpoint.copy(fullLine = false)))
    assertFalse(Breakpoints.canBeLogpoint(logpoint.copy(supportsInterLinePlacement = false)))
  }

  private val expression = buildJsonObject {
    put("expression", "i")
    put("language", buildJsonObject { put("id", "JAVA") })
    put("customInfo", null as String?)
    put("mode", "EXPRESSION")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * `XLogpointPromptObserver.shouldShowPrompt`: every logpoint gets its box when it is first seen;
   * after a change, one that stopped suspending gets a box only once it has a log expression.
   */
  @Test
  fun aBoxShowsForANewLogpointAndForOneThatGotAnExpression() {
    assertTrue(Breakpoints.shouldShowPrompt(logpoint, initial = true, boxAtSamePosition = false))
    assertFalse(Breakpoints.shouldShowPrompt(logpoint, initial = false, boxAtSamePosition = false))
    assertTrue(
      Breakpoints.shouldShowPrompt(
        logpoint.copy(logExpression = expression),
        initial = false,
        boxAtSamePosition = false,
      ),
    )
    assertFalse(Breakpoints.shouldShowPrompt(logpoint, initial = true, boxAtSamePosition = true))
    assertFalse(
      Breakpoints.shouldShowPrompt(
        logpoint.copy(suspendPolicy = "ALL"),
        initial = true,
        boxAtSamePosition = false,
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * `XLogpointPromptObserver.breakpointChanged`: an open box stays while the breakpoint can be a
   * logpoint (also with a blank expression) and closes once it suspends; a removed one goes.
   */
  @Test
  fun anOpenBoxStaysUntilTheBreakpointSuspends() {
    val atStart =
      Breakpoints.logpointBoxes(emptySet(), mapOf("b" to logpoint), initial = setOf("b"))
    assertEquals(setOf("b"), atStart)
    assertEquals(
      setOf("b"),
      Breakpoints.logpointBoxes(atStart, mapOf("b" to logpoint), initial = emptySet()),
    )
    assertEquals(
      emptySet(),
      Breakpoints.logpointBoxes(
        atStart,
        mapOf("b" to logpoint.copy(suspendPolicy = "ALL")),
        initial = emptySet(),
      ),
    )
    assertEquals(emptySet(), Breakpoints.logpointBoxes(atStart, emptyMap(), initial = emptySet()))
    // Unchecking Suspend in the balloon opens no box (no expression yet).
    assertEquals(
      emptySet(),
      Breakpoints.logpointBoxes(emptySet(), mapOf("b" to logpoint), initial = emptySet()),
    )
    // Two logpoints on one line: one box (hasLogpointAtSamePosition).
    assertEquals(
      1,
      Breakpoints.logpointBoxes(
          emptySet(),
          mapOf("b" to logpoint, "c" to logpoint.copy(id = JsonPrimitive("c"))),
          initial = setOf("b", "c"),
        )
        .size,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * `ensureLogpointPlacement` on show and `hidePrompt` on close: the breakpoint moves between the
   * lines while its box shows, and back onto its line after.
   */
  @Test
  fun showingTheBoxPutsTheBreakpointBetweenLinesAndClosingItPutsItBack() {
    assertEquals(
      listOf(logpoint to "INTER_LINE"),
      Breakpoints.placementChanges(emptySet(), setOf("b"), mapOf("b" to logpoint)),
    )
    val between = logpoint.copy(placement = "INTER_LINE")
    assertEquals(
      emptyList(),
      Breakpoints.placementChanges(emptySet(), setOf("b"), mapOf("b" to between)),
    )
    val suspending = between.copy(suspendPolicy = "ALL")
    assertEquals(
      listOf(suspending to "ON_LINE"),
      Breakpoints.placementChanges(setOf("b"), emptySet(), mapOf("b" to suspending)),
    )
    // A removed breakpoint sends nothing.
    assertEquals(emptyList(), Breakpoints.placementChanges(setOf("b"), emptySet(), emptyMap()))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * `XLogpointEditor.saveExpression`: the typed text as the log expression, blank as
   * `XExpressionImpl.EMPTY_EXPRESSION`, and logging the expression switched on if it was off.
   */
  @Test
  fun theBoxSavesTheTypedExpression() {
    assertEquals(
      listOf(
        "setLogExpressionObject" to
          """{"expression":"total","language":{"id":"JAVA"},"customInfo":null,"mode":"EXPRESSION"}""",
      ),
      Breakpoints.logpointExpressionChanges(logpoint.copy(logExpression = expression), "total")
        .map {
          it.method to it.value.toString()
        },
    )
    assertEquals(
      listOf(
        "setLogExpressionObject" to
          """{"expression":"","language":null,"customInfo":null,"mode":"EXPRESSION"}""",
        "setLogExpressionEnabled" to "true",
      ),
      Breakpoints.logpointExpressionChanges(logpoint.copy(logExpressionEnabled = false), " ").map {
        it.method to it.value.toString()
      },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * With a backend document, the box saves the document's latest `expressionFlow` value as it is
   * (its CODE_FRAGMENT mode and language), as JetBrains Client does; a stale value for other text
   * is not used.
   */
  @Test
  fun theBoxSavesTheDocumentsExpression() {
    val fromDocument =
      Json.parseToJsonElement(
          """{"expression":"total","language":{"id":"JAVA"},"customInfo":null,"mode":"CODE_FRAGMENT"}""",
        )
        .jsonObject
    assertEquals(
      listOf("setLogExpressionObject" to fromDocument.toString()),
      Breakpoints.logpointExpressionChanges(logpoint, "total", fromDocument).map {
        it.method to it.value.toString()
      },
    )
    assertEquals(
      listOf(
        "setLogExpressionObject" to
          """{"expression":"total2","language":null,"customInfo":null,"mode":"EXPRESSION"}""",
      ),
      Breakpoints.logpointExpressionChanges(logpoint, "total2", fromDocument).map {
        it.method to it.value.toString()
      },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/472
   *
   * A box that opened becomes the added box, with a new serial; unchanged boxes keep the last one.
   */
  @Test
  fun aBoxThatOpenedIsTheAddedBox() {
    val first = AddedLogpointBox("b", 1)
    assertEquals(first, AddedLogpointBox.next(null, emptySet(), setOf("b")))
    assertEquals(first, AddedLogpointBox.next(first, setOf("b"), setOf("b")))
    assertEquals(first, AddedLogpointBox.next(first, setOf("b"), emptySet()))
    assertEquals(AddedLogpointBox("b", 2), AddedLogpointBox.next(first, emptySet(), setOf("b")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/470
   *
   * EditorUtil.calculateInterLineShift + InterLineShiftAnimationImpl.getShiftForVisualLine:
   * hovering between rows 3 and 4 at line height 22, ascent 16 moves row 3's number up 3 px and row
   * 4's down 3 px, others stay; block inlays of 1.5 lines above row 4 give no shift.
   */
  @Test
  fun hoverBetweenLinesMovesTheTwoNumbersApart() {
    assertEquals(3f, Breakpoints.interLineShift(22f, 16f, extraSpace = 0f))
    assertEquals(0f, Breakpoints.interLineShift(22f, 16f, extraSpace = 33f))
    val shift = InterLineShift(rowBelow = 4, shift = 3f)
    assertEquals(listOf(0f, -3f, 3f, 0f), listOf(2, 3, 4, 5).map(shift::forRow))
  }
}
