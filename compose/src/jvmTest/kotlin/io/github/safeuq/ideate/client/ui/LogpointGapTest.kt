package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.AddedLogpointBox
import io.github.safeuq.ideate.client.session.BreakpointClick
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.LookupItem
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonPrimitive

/**
 * A logpoint whose box shows gets a block inlay above its line, as JetBrains Client's
 * `XLogpointEditor`: the "Log:" box plus 8 high, with the breakpoint's icon centred on it in the
 * gutter.
 */
@OptIn(ExperimentalTestApi::class)
class LogpointGapTest {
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
      listOf(mapOf("CARET_COLOR" to 0xFFCED0D6)),
      emptyMap(),
    )
  private val logpoint =
    LineBreakpoint(
      JsonPrimitive("b2"),
      "/Main.java",
      1,
      enabled = true,
      temporary = false,
      suspendPolicy = "NONE",
      logMessage = true,
      typeId = """{"id":"java-line"}""",
      supportsInterLinePlacement = true,
    )

  private fun withLogpoint(
    moved: MutableList<Int> = mutableListOf(),
    saved: MutableList<Pair<String, String>> = mutableListOf(),
    clicks: MutableList<BreakpointClick> = mutableListOf(),
    typed: MutableList<Char> = mutableListOf(),
    shown: EditorFile = file,
    check: ComposeUiTest.() -> Unit,
  ) {
    val actions =
      EditorActions(
        type = { typed += it },
        key = {},
        moveCaret = { offset, _, _ -> moved += offset },
        undo = {},
        redo = {},
        breakpointClick = { click, _ -> clicks += click },
        saveLogpointExpression = { key, text, _ -> saved += key to text },
      )
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            shown,
            scheme,
            actions,
            Modifier.size(300.dp, 200.dp).testTag("editor"),
            breakpoints = listOf(logpoint),
            logpointBoxes = setOf(logpoint.id.toString()),
          )
        }
      },
      check,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * The logpoint's icon sits in the gutter centred on the gap above its line, not on the line.
   */
  @Test
  fun theIconIsCentredOnTheGapAboveTheLine() = withLogpoint {
    val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
    // The no-suspend icon's red ring: the red pixels in the line numbers column.
    val red =
      (0 until (30 * density.density).toInt())
        .flatMap { x -> (0 until pixels.height).map { y -> y to pixels[x, y] } }
        .filter { (_, color) -> color.red - color.blue > 0.3f }
        .map { (y, _) -> y / density.density }
    val centre = (red.min() + red.max()) / 2
    // Line 1 ends at about 21; the gap is about 21 + 40 high, so its centre is near 51.5.
    assertEquals(51.5f, centre, 2.5f, "red from ${red.min()} to ${red.max()}")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/460
   *
   * A click below the gap lands on the logpoint's line: the gap pushes it down.
   */
  @Test
  fun aClickBelowTheGapLandsOnTheLogpointsLine() {
    val moved = mutableListOf<Int>()
    withLogpoint(moved) {
      onNodeWithTag("editor").performMouseInput { click(Offset(60.dp.toPx(), 92.dp.toPx())) }
      waitForIdle()
      // "  int a;" runs from offset 13 to 21.
      assertEquals(true, moved.isNotEmpty() && moved.last() in 13..21, "moved to $moved")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * The gap holds the "Log:" box: caption, placeholder, and the box starts at the line's first
   * non-space character (`XLogpointInlayLayoutManager.getXOffsetPosition`).
   */
  @Test
  fun theGapHoldsTheLogBoxAtTheLinesIndent() = withLogpoint {
    onNodeWithText("Log:").assertExists()
    onNodeWithText("Enter expression to log").assertExists()
    val box = onNodeWithTag("logpointBox").getBoundsInRoot()
    val line = onNodeWithTag("editor").getBoundsInRoot()
    // Line 1 is "  int a;": two spaces in, right of the gutter.
    val textLeft = box.left - line.left
    assertEquals(true, textLeft.value > 20f, "box at $textLeft")
    // The box's measured height is the layout's: the field's line plus the fixed parts.
    val field = onNodeWithTag("logpointField").getBoundsInRoot()
    val fieldHeight = (field.bottom - field.top).value.roundToInt()
    assertEquals(
      LogpointBoxLayout.boxHeight(fieldHeight).toFloat(),
      (box.bottom - box.top).value,
      0.5f,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * The gap is the box's own height plus 8 (`XLogpointInlayLayoutManager.preferredLayoutSize`), at
   * any editor line height: 62 at 22 and 64 at 24, as measured in JetBrains Client.
   */
  @Test
  fun theGapIsTheBoxPlus8AtEveryLineHeight() {
    assertEquals(62, LogpointBoxLayout.inlayHeight(22, 1f))
    assertEquals(64, LogpointBoxLayout.inlayHeight(24, 1f))
    assertEquals(54, LogpointBoxLayout.boxHeight(22))
    assertEquals(56, LogpointBoxLayout.boxHeight(24))
    assertEquals(11, LogpointBoxLayout.labelX)
    assertEquals(1, LogpointBoxLayout.labelY)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * A click in the gap belongs to the box's panel: the caret stays.
   */
  @Test
  fun aClickInTheGapMovesNoCaret() {
    val moved = mutableListOf<Int>()
    withLogpoint(moved) {
      onNodeWithTag("editor").performMouseInput { click(Offset(250.dp.toPx(), 24.dp.toPx())) }
      waitForIdle()
      assertEquals(emptyList(), moved)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * Typing in the box saves the text (`setupSaveTypedExpressionEvery(500)`).
   */
  @Test
  fun typingInTheBoxSavesTheExpression() {
    val saved = mutableListOf<Pair<String, String>>()
    withLogpoint(saved = saved) {
      onNodeWithTag("logpointField").performClick()
      onNodeWithTag("logpointField").performTextInput("total")
      mainClock.advanceTimeBy(600)
      waitForIdle()
      assertEquals(listOf(logpoint.id.toString() to "total"), saved)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * Keys typed in the box go to the box only: the editor around it (whose key handler sees them
   * first) types nothing into the document.
   */
  @Test
  fun keysInTheBoxDoNotReachTheDocument() {
    val typed = mutableListOf<Char>()
    withLogpoint(typed = typed) {
      onNodeWithTag("logpointField").performClick()
      onNodeWithTag("logpointField").performKeyInput { pressKey(Key.A) }
      waitForIdle()
      assertEquals(emptyList(), typed)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/450
   *
   * Esc in a box nothing was typed into removes the breakpoint (`shouldRemoveLogpointOnEscape`);
   * after typing it keeps it.
   */
  @Test
  fun escapeInAnUntouchedBoxRemovesTheLogpoint() {
    val clicks = mutableListOf<BreakpointClick>()
    withLogpoint(clicks = clicks) {
      onNodeWithTag("logpointField").performClick()
      onNodeWithTag("logpointField").performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      assertEquals(listOf<BreakpointClick>(BreakpointClick.Remove(logpoint)), clicks)
    }
    clicks.clear()
    withLogpoint(clicks = clicks) {
      onNodeWithTag("logpointField").performClick()
      onNodeWithTag("logpointField").performTextInput("i")
      onNodeWithTag("logpointField").performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      assertEquals(emptyList(), clicks)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/461
   *
   * Down from "class Main {" column 4 puts the caret in the box at column 2 (4 less the indent);
   * after typing "x" there, Up puts the editor's caret on line 0 at column 3 (1 plus the indent).
   */
  @Test
  fun downEntersTheBoxAndUpLeavesIt() {
    val moved = mutableListOf<Int>()
    withLogpoint(moved, shown = file.copy(caret = 4, selectionStart = 4, selectionEnd = 4)) {
      onNodeWithTag("editor").performClick()
      moved.clear()
      onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionDown) }
      waitForIdle()
      onNodeWithTag("logpointField").assertIsFocused()
      onNodeWithTag("logpointField").performTextInput("x")
      onNodeWithTag("logpointField").assertTextEquals("x")
      assertEquals(emptyList(), moved)
      onNodeWithTag("logpointField").performKeyInput { pressKey(Key.DirectionUp) }
      waitForIdle()
      onNodeWithTag("logpointField").assertIsNotFocused()
      assertEquals(listOf(3), moved)
    }
  }

  /** The editor's first line (its top 20 px) as rows of pixels. */
  private fun ComposeUiTest.firstLinePixels(): List<List<Int>> {
    val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
    return (0 until 20).map { y -> (0 until pixels.width).map { x -> pixels[x, y].hashCode() } }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/461
   *
   * With the box focused the editor's caret is not drawn, as an IntelliJ editor without focus draws
   * none: Down from the end of "class Main {" takes the caret off the first line.
   */
  @Test
  fun theEditorsCaretHidesWhileTheBoxHasFocus() {
    withLogpoint(shown = file.copy(caret = 12, selectionStart = 12, selectionEnd = 12)) {
      mainClock.autoAdvance = false
      onNodeWithTag("editor").performClick()
      mainClock.advanceTimeByFrame()
      val withCaret = firstLinePixels()
      onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionDown) }
      mainClock.advanceTimeByFrame()
      mainClock.advanceTimeByFrame()
      onNodeWithTag("logpointField").assertIsFocused()
      assertEquals(
        true,
        withCaret != firstLinePixels(),
        "no caret in the editor while the box has focus",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/472
   *
   * A box a change opened while the file shows takes focus; one there when the view opened doesn't.
   */
  @Test
  fun aNewlyAddedLogpointsBoxTakesFocus() {
    val key = logpoint.id.toString()
    var added by mutableStateOf<AddedLogpointBox?>(AddedLogpointBox(key, 1))
    val actions =
      EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {})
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
            breakpoints = listOf(logpoint),
            logpointBoxes = setOf(key),
            addedLogpointBox = added,
          )
        }
      },
    ) {
      waitForIdle()
      onNodeWithTag("logpointField").assertIsNotFocused()
      added = AddedLogpointBox(key, 2)
      waitForIdle()
      onNodeWithTag("logpointField").assertIsFocused()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * The box opens its breakpoint's backend document, shows it as an embedded editor, saves its text
   * with the editor key, and closes the document when the box goes.
   */
  @Test
  fun theBoxEditsTheBackendDocumentAndClosesIt() {
    val key = logpoint.id.toString()
    val opened = mutableListOf<String>()
    val closed = mutableListOf<String>()
    val saved = mutableListOf<Triple<String, String, String?>>()
    var document by mutableStateOf(file.copy(path = "kernel:7", text = "a + 1", caret = 0))
    var shown by mutableStateOf(true)
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        saveLogpointExpression = { breakpoint, text, editorKey ->
          saved += Triple(breakpoint, text, editorKey)
        },
        openExpressionEditor = { breakpoint, _, onShown ->
          opened += breakpoint
          onShown("kernel:7")
        },
        closeExpressionEditor = { closed += it },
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
            breakpoints = if (shown) listOf(logpoint) else emptyList(),
            logpointBoxes = if (shown) setOf(key) else emptySet(),
            embeddedEditors = mapOf("kernel:7" to document),
          )
        }
      },
    ) {
      waitForIdle()
      assertEquals(listOf(key), opened)
      document = document.copy(text = "a + 12")
      mainClock.advanceTimeBy(600)
      waitForIdle()
      assertEquals(Triple(key, "a + 12", "kernel:7"), saved.last())
      shown = false
      waitForIdle()
      assertEquals(listOf("kernel:7"), closed)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * A new box takes focus before its document arrives; the document's editor then keeps it, and Esc
   * still removes the logpoint (the swap is not a focus loss).
   */
  @Test
  fun theDocumentArrivingKeepsTheNewBoxsFocus() {
    val key = logpoint.id.toString()
    val focusedEditors = mutableListOf<String?>()
    val clicks = mutableListOf<BreakpointClick>()
    var show: ((String) -> Unit)? = null
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        breakpointClick = { click, _ -> clicks += click },
        openExpressionEditor = { _, _, onShown -> show = onShown },
        focusEmbedded = { focusedEditors += it },
      )
    var added by mutableStateOf<AddedLogpointBox?>(null)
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
            breakpoints = listOf(logpoint),
            logpointBoxes = setOf(key),
            addedLogpointBox = added,
            embeddedEditors =
              mapOf("kernel:7" to file.copy(path = "kernel:7", text = "", caret = 0)),
          )
        }
      },
    ) {
      waitForIdle()
      added = AddedLogpointBox(key, 1)
      waitForIdle()
      onNodeWithTag("logpointField").assertIsFocused()
      requireNotNull(show)("kernel:7")
      waitForIdle()
      assertEquals("kernel:7", focusedEditors.lastOrNull())
      onRoot().performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      assertEquals(listOf<BreakpointClick>(BreakpointClick.Remove(logpoint)), clicks)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Going back to an editor window left the keyboard in the file's "Log:" box: the box looked new.
   * One that opens while the other window is current takes no focus here, then or later.
   */
  @Test
  fun anOldBoxTakesNoFocusWhenItsWindowBecomesCurrent() {
    val key = logpoint.id.toString()
    var added by mutableStateOf(AddedLogpointBox(key, 1))
    var current by mutableStateOf(true)
    val focused = mutableListOf<String?>()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        openExpressionEditor = { _, _, onShown -> onShown("kernel:7") },
        focusEmbedded = { focused += it },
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
            Modifier.size(300.dp, 200.dp),
            breakpoints = listOf(logpoint),
            logpointBoxes = setOf(key),
            addedLogpointBox = added,
            isCurrentWindow = current,
            embeddedEditors = mapOf("kernel:7" to file.copy(path = "kernel:7", caret = 0)),
          )
        }
      },
    ) {
      waitForIdle()
      current = false
      waitForIdle()
      current = true
      waitForIdle()
      current = false
      added = AddedLogpointBox(key, 2)
      waitForIdle()
      current = true
      waitForIdle()
      assertEquals(emptyList(), focused.filterNotNull())
      added = AddedLogpointBox(key, 3)
      waitForIdle()
      assertEquals("kernel:7", focused.lastOrNull())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * The field's completion popup belongs to the field: Enter takes its selected item.
   */
  @Test
  fun theFieldsLookupTakesEnter() {
    val key = logpoint.id.toString()
    val keys = mutableListOf<String>()
    var show: ((String) -> Unit)? = null
    val actions =
      EditorActions(
        type = {},
        key = { keys += "key $it" },
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        lookupKey = { keys += "lookup $it" },
        openExpressionEditor = { _, _, onShown -> show = onShown },
      )
    var added by mutableStateOf<AddedLogpointBox?>(null)
    var lookup by mutableStateOf<Lookup?>(null)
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
            breakpoints = listOf(logpoint),
            logpointBoxes = setOf(key),
            addedLogpointBox = added,
            embeddedEditors =
              mapOf("kernel:7" to file.copy(path = "kernel:7", text = "a.to", caret = 4)),
            embeddedLookup = lookup,
          )
        }
      },
    ) {
      waitForIdle()
      added = AddedLogpointBox(key, 1)
      waitForIdle()
      requireNotNull(show)("kernel:7")
      waitForIdle()
      lookup =
        Lookup(
          "kernel:7",
          listOf(LookupItem("1", "toString", "toString", "()", "String", null, false, false)),
          0,
          "to",
          true,
          null,
        )
      waitForIdle()
      keys.clear()
      // The popup is a second root; the key goes to the editor's.
      onAllNodes(isRoot())[0].performKeyInput { pressKey(Key.Enter) }
      waitForIdle()
      assertEquals(listOf("lookup ACCEPT"), keys)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/444
   *
   * The document's text starts where the client's does: padding 12 plus `EditorComponent`'s 2, not
   * 12 plus the embedded editor's own 4.
   */
  @Test
  fun theDocumentsTextStartsAsTheClients() {
    val embeddedInset =
      gutterRight(
          0f,
          0,
          false,
          false,
          isConsole = false,
          isEmbedded = true,
          0f,
          1f,
          GutterScale.of(EditorFont()),
        )
        .gutterWidth
    assertEquals(
      (LogpointBoxLayout.PADDING_LEFT + LogpointBoxLayout.TEXT_INSET).toFloat(),
      LogpointBoxLayout.editorPaddingLeft(embeddedInset.toInt()) + embeddedInset,
    )
  }
}
