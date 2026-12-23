package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.safeuq.ideate.client.session.BreakpointChange
import io.github.safeuq.ideate.client.session.BreakpointEditorRequest
import io.github.safeuq.ideate.client.session.BreakpointSettings
import io.github.safeuq.ideate.client.session.Breakpoints
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.ExpressionField
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.LookupItem
import io.github.safeuq.ideate.client.session.LookupKey
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/321
 *
 * The breakpoint editor balloon (DebuggerUIUtil.showXBreakpointEditorBalloon): its rows, the
 * logging rows once Suspend is off, Enabled sent at once, Done and Escape closing with the fields,
 * and a right click on a breakpoint's line number opening it.
 */
@OptIn(ExperimentalTestApi::class)
class BreakpointEditorTest {
  private val breakpoint =
    LineBreakpoint(
      JsonPrimitive("b1"),
      "/Main.java",
      1,
      enabled = true,
      temporary = false,
      generalDescription = "Line breakpoint",
    )

  private fun showBalloon(
    logging: Boolean = false,
    enabled: MutableList<Boolean> = mutableListOf(),
    done: MutableList<BreakpointSettings> = mutableListOf(),
    test: androidx.compose.ui.test.ComposeUiTest.() -> Unit,
  ) =
    showUi(
      500,
      400,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          BreakpointEditorBalloon(
            breakpoint,
            logging,
            onEnabled = { enabled += it },
            onDone = { done += it },
            modifier = Modifier.testTag("balloon"),
          )
        }
      },
      test,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * A suspending breakpoint shows the title, Enabled, Suspend with All and Thread, the condition,
   * More and Done; no logging rows until Suspend is unchecked.
   */
  @Test
  fun rowsAndTheLoggingRowsOnceSuspendIsOff() {
    val done = mutableListOf<BreakpointSettings>()
    showBalloon(done = done) {
      listOf("Line breakpoint", "Enabled", "Suspend:", "All", "Thread", "Condition:", "Done")
        .forEach {
          onNodeWithText(it).assertExists()
        }
      onNodeWithText("More", substring = true).assertExists()
      onAllNodesWithText("Log:").assertCountEquals(0)
      onNodeWithText("Suspend:").performClick()
      listOf(
          "Log:",
          "\"Breakpoint hit\" message",
          "Stack trace",
          "Evaluate and log:",
          "Remove once hit",
        )
        .forEach { onNodeWithText(it).assertExists() }
      onNodeWithText("\"Breakpoint hit\" message").performClick()
      onNodeWithText("Done").performClick()
    }
    assertEquals(1, done.size)
    assertEquals(false, done[0].suspend)
    assertEquals(true, done[0].logMessage)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Enabled is sent at once; Escape in the condition field closes with the typed condition.
   */
  @Test
  fun enabledAtOnceAndEscapeSaves() {
    val enabled = mutableListOf<Boolean>()
    val done = mutableListOf<BreakpointSettings>()
    showBalloon(enabled = enabled, done = done) {
      onNodeWithText("Enabled").performClick()
      assertEquals(listOf(false), enabled)
      val field = onAllNodes(hasSetTextAction()).onFirst()
      field.performClick()
      field.performTextInput("i > 1")
      field.performKeyInput { pressKey(Key.Escape) }
    }
    assertEquals(listOf("i > 1"), done.map { it.condition })
    assertEquals(false, done[0].enabled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Opened by Add Logging Breakpoint: Suspend off and the "Breakpoint hit" message on, the logging
   * rows shown.
   */
  @Test
  fun addLoggingOpensWithLoggingOn() {
    val done = mutableListOf<BreakpointSettings>()
    showBalloon(logging = true, done = done) {
      onNodeWithText("Log:").assertExists()
      onNodeWithText("Done").performClick()
    }
    assertEquals(false, done[0].suspend)
    assertEquals(true, done[0].logMessage)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * A right click on the line number of a line with a breakpoint opens the editor for it, not the
   * gutter menu (EditBreakpointAction.ContextAction is the icon's right-click action).
   */
  @Test
  fun rightClickOnABreakpointOpensTheEditor() {
    val edited = mutableListOf<String>()
    var menus = 0
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _ -> },
        undo = {},
        redo = {},
        lookupKey = {},
        gutterAreaMenu = { _, _ -> menus++ },
        editBreakpoint = { edited += it },
      )
    val file =
      EditorFile(
        "/Main.java",
        "class Main {\n  int a;\n}\n",
        emptyList(),
        emptyList(),
        editable = true,
      )
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
        listOf(emptyMap()),
        emptyMap(),
      )
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.size(300.dp, 200.dp).testTag("editor"),
            breakpoints = listOf(breakpoint),
          )
        }
      },
    ) {
      // Line 2's number, as BreakpointHoverTest.
      onNodeWithTag("editor").performMouseInput {
        moveTo(Offset(15.dp.toPx(), 32.dp.toPx()))
        press(MouseButton.Secondary)
        release(MouseButton.Secondary)
      }
      waitForIdle()
    }
    assertEquals(listOf("\"b1\""), edited)
    assertEquals(0, menus)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * A click outside the balloon closes it and saves what was changed, as BreakpointEditor's
   * saveProperties runs on every close (live, Escape with nothing focused closed it unsaved).
   */
  @Test
  fun aClickOutsideSavesTheFields() {
    val closed = mutableListOf<BreakpointSettings?>()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _ -> },
        undo = {},
        redo = {},
        lookupKey = {},
        closeBreakpointEditor = { closed += it },
      )
    val file =
      EditorFile(
        "/Main.java",
        "class Main {\n  int a;\n}\n",
        emptyList(),
        emptyList(),
        editable = true,
      )
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
        listOf(emptyMap()),
        emptyMap(),
      )
    showUi(
      600,
      500,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.size(600.dp, 500.dp).testTag("editor"),
            breakpoints = listOf(breakpoint),
            breakpointEditor = BreakpointEditorRequest(breakpoint.id.toString()),
          )
        }
      },
    ) {
      onNodeWithText("Suspend:").performClick()
      onNodeWithTag("editor").performMouseInput { click(Offset(550.dp.toPx(), 480.dp.toPx())) }
      waitForIdle()
    }
    assertEquals(listOf(false), closed.map { it?.suspend })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * Sizes measured on JetBrains Client's balloon (gutter-icons.md, "measured against JetBrains
   * Client"): 416 wide with its 16 long pointer on top, 252 high with the suspend rows only, the
   * condition field 385 wide (391 with its border insets), and the title row 5 below the body's
   * top.
   */
  @Test
  fun sizesAsJetBrainsClient() {
    showBalloon {
      val balloon = onNodeWithTag("balloon").getBoundsInRoot()
      assertEquals(416.dp, balloon.width)
      assertEquals(16.dp + 252.dp, balloon.height)
      val field = onAllNodes(hasSetTextAction()).onFirst().getBoundsInRoot()
      // The client's combo bounds (x 6, 391 wide) include its 3 border inset on each side.
      assertEquals(385.dp, field.width)
      assertEquals(8.dp + 9.dp, field.left - balloon.left)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/449
   *
   * The client's Enabled and Suspend are a text-less `JBCheckBox` (28 wide, box ink 4..20) with the
   * label as its own component 33 from the check box's left (a plain settings check box has its
   * label at 28). The rows start 4 inside the body's 8 inset.
   */
  @Test
  fun enabledAndSuspendLabelsStart33FromTheirCheckBoxes() {
    showBalloon {
      val balloon = onNodeWithTag("balloon").getBoundsInRoot()
      for (label in listOf("Enabled", "Suspend:")) {
        val text = onNodeWithText(label, useUnmergedTree = true).getBoundsInRoot()
        assertEquals(8.dp + 4.dp + 33.dp, text.left - balloon.left, label)
      }
    }
  }

  private val file =
    EditorFile(
      "/Main.java",
      "class Main {\n  int a;\n}\n",
      emptyList(),
      emptyList(),
      editable = true,
    )
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(emptyMap()),
      emptyMap(),
    )

  /** The balloon in its editor, its fields on [documents] (`condition`, `log`). */
  private fun showWithDocuments(
    actions: EditorActions,
    documents: () -> Map<String, EditorFile>,
    lookup: () -> Lookup? = { null },
    logging: Boolean = false,
    open: () -> Boolean = { true },
    test: androidx.compose.ui.test.ComposeUiTest.() -> Unit,
  ) =
    showUi(
      600,
      500,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.size(600.dp, 500.dp).testTag("editor"),
            breakpoints = listOf(breakpoint),
            breakpointEditor =
              if (open()) BreakpointEditorRequest(breakpoint.id.toString(), logging) else null,
            embeddedEditors = documents(),
            embeddedLookup = lookup(),
          )
        }
      },
      test,
    )

  private fun document(field: ExpressionField, text: String) =
    file.copy(path = field.name, text = text, caret = text.length)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * Each field edits its own backend document: opened when the field shows, its text and editor key
   * saved by Done, closed when the balloon goes.
   */
  @Test
  fun theFieldsEditTheirDocumentsAndDoneSavesTheirText() {
    val opened = mutableListOf<ExpressionField>()
    val closed = mutableListOf<String>()
    val saved = mutableListOf<BreakpointSettings?>()
    var open by mutableStateOf(true)
    var documents by
      mutableStateOf(
        ExpressionField.entries.associate { it.name to document(it, "") },
      )
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _ -> },
        undo = {},
        redo = {},
        openExpressionEditor = { _, field, onShown ->
          opened += field
          onShown(field.name)
        },
        closeExpressionEditor = { closed += it },
        closeBreakpointEditor = {
          saved += it
          open = false
        },
      )
    showWithDocuments(actions, { documents }, open = { open }) {
      waitForIdle()
      assertEquals(listOf(ExpressionField.CONDITION), opened)
      onNodeWithText("Suspend:").performClick()
      waitForIdle()
      assertEquals(listOf(ExpressionField.CONDITION, ExpressionField.LOG), opened)
      documents =
        mapOf(
          "CONDITION" to document(ExpressionField.CONDITION, "a > 1"),
          "LOG" to document(ExpressionField.LOG, "a + 2"),
        )
      waitForIdle()
      onNodeWithText("Done").performClick()
      waitForIdle()
    }
    val settings = requireNotNull(saved.single())
    assertEquals("a > 1" to "a + 2", settings.condition to settings.logExpression)
    assertEquals("CONDITION" to "LOG", settings.conditionEditor to settings.logExpressionEditor)
    assertEquals(setOf("CONDITION", "LOG"), closed.toSet())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * With the condition's completion popup open, Enter takes its item and the balloon stays
   * (BreakpointEditor's doneAction is disabled); once it is gone, Enter is Done.
   */
  @Test
  fun enterTakesTheFieldsLookupItemThenCloses() {
    val lookupKeys = mutableListOf<LookupKey>()
    val saved = mutableListOf<BreakpointSettings?>()
    var lookup by mutableStateOf<Lookup?>(null)
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _ -> },
        undo = {},
        redo = {},
        lookupKey = { lookupKeys += it },
        openExpressionEditor = { _, field, onShown -> onShown(field.name) },
        closeBreakpointEditor = { saved += it },
      )
    val documents = mapOf("CONDITION" to document(ExpressionField.CONDITION, "a.to"))
    showWithDocuments(actions, { documents }, { lookup }) {
      waitForIdle()
      lookup =
        Lookup(
          "CONDITION",
          listOf(LookupItem("1", "toString", "toString", "()", "String", null, false, false)),
          0,
          "to",
          true,
          null,
        )
      waitForIdle()
      lookupKeys.clear()
      onNodeWithTag("conditionField").performKeyInput { pressKey(Key.Enter) }
      waitForIdle()
      assertEquals(listOf(LookupKey.ACCEPT), lookupKeys)
      assertEquals(0, saved.size)
      lookup = null
      waitForIdle()
      onNodeWithTag("conditionField").performKeyInput { pressKey(Key.Enter) }
      waitForIdle()
      assertEquals(listOf("a.to"), saved.map { it?.condition })
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * The balloon opens with the focus in the condition, or in the log expression for Add Logging
   * Breakpoint (XLightBreakpointPropertiesPanel's focus listener), and the document that replaces
   * the plain field keeps it.
   */
  @Test
  fun theFocusStartsInTheFieldTheClientPicks() {
    for ((logging, field) in listOf(false to "CONDITION", true to "LOG")) {
      val focused = mutableListOf<String?>()
      val shows = mutableMapOf<ExpressionField, (String) -> Unit>()
      val actions =
        EditorActions(
          type = {},
          key = {},
          moveCaret = { _, _ -> },
          undo = {},
          redo = {},
          openExpressionEditor = { _, opened, onShown -> shows[opened] = onShown },
          focusEmbedded = { focused += it },
        )
      val documents = ExpressionField.entries.associate { it.name to document(it, "") }
      showWithDocuments(actions, { documents }, logging = logging) {
        waitForIdle()
        shows.forEach { (opened, show) -> show(opened.name) }
        waitForIdle()
        assertEquals(field, focused.lastOrNull())
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * A changed field saves its document's expression, language kept; one that has not caught up with
   * the text is not used, and an unchanged field sends nothing.
   */
  @Test
  fun aChangedFieldSavesItsDocumentsExpression() {
    fun expression(text: String, mode: String) = buildJsonObject {
      put("expression", text)
      put("language", buildJsonObject { put("id", "JAVA") })
      put("customInfo", JsonNull)
      put("mode", mode)
    }
    val settings = Breakpoints.settingsOf(breakpoint)
    val document = expression("a > 1", "EXPRESSION")
    val typed = settings.copy(condition = "a > 1")
    assertEquals(
      listOf(BreakpointChange("setConditionExpression", document)),
      Breakpoints.changes(breakpoint, typed, document),
    )
    val late = Breakpoints.changes(breakpoint, typed, expression("a >", "EXPRESSION")).single()
    assertEquals(document, late.value)
    val saved = breakpoint.copy(logExpression = expression("a", "EXPRESSION"))
    assertEquals(
      emptyList(),
      Breakpoints.changes(
        saved,
        Breakpoints.settingsOf(saved),
        logExpressionDocument = expression("a", "CODE_FRAGMENT"),
      ),
    )
  }
}
