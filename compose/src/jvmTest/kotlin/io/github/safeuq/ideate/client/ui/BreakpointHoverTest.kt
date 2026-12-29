package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.RdCaretId
import io.github.safeuq.ideate.client.session.BreakpointClick
import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.EditorShown
import io.github.safeuq.ideate.client.session.GutterIcon
import io.github.safeuq.ideate.client.session.GutterIcons
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.LineBreakpointTypes
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.UiTheme
import io.github.safeuq.ideate.client.ui.theme.editorFont
import io.github.safeuq.ideate.client.ui.theme.editorShown
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/321
 *
 * The pointer over the line number of a line that takes a breakpoint shows JetBrains Client's ghost
 * breakpoint (BreakpointPromoterEditorListener) and, after the tooltip delay, the "Add Breakpoint"
 * tooltip; over a line that takes none, nothing.
 */
class BreakpointHoverTest {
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
      listOf(mapOf("CARET_ROW_COLOR" to 0xFF26282E)),
      emptyMap(),
    )

  private fun hoverSecondLineNumber(
    takes: Boolean,
    tooltips: Int,
    breakpoints: List<LineBreakpoint> = emptyList(),
    interLine: Boolean = false,
    y: Float = 32f,
    tooltip: String = "Add Breakpoint",
    expectedLine: Int = 1,
    shown: EditorFile = file,
    check: androidx.compose.ui.test.ComposeUiTest.() -> Unit = {},
  ) {
    val asked = mutableListOf<Int>()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        lookupKey = {},
        lineTakesBreakpoint = { line, answer ->
          asked += line
          answer(LineBreakpointTypes(takes, interLine))
        },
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
            breakpoints = breakpoints,
          )
        }
      },
    ) {
      onNodeWithTag("editor").performMouseInput {
        // Line 2's number: the numbers column is 8..22 dp from the left, a line about 21 dp high.
        moveTo(Offset(15.dp.toPx(), y.dp.toPx()))
      }
      mainClock.advanceTimeBy(2_000)
      assertEquals(listOf(expectedLine), asked)
      onAllNodesWithText(tooltip).assertCountEquals(tooltips)
      check()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/549
   *
   * A finger's tap on a line number toggles that line's breakpoint; it only moved the caret. Also
   * at the line's top edge, where a mouse click means "between the lines".
   */
  @Test
  fun aFingersTapOnALineNumberTogglesItsBreakpoint() {
    val clicks = mutableListOf<BreakpointClick>()
    val moves = mutableListOf<Int>()
    val long =
      EditorFile("/Main.java", "int a;\n".repeat(60), emptyList(), emptyList(), editable = true)
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { caret, _, _ -> moves += caret },
        undo = {},
        redo = {},
        lookupKey = {},
        breakpointClick = { click, _ -> clicks += click },
      )
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(long, scheme, actions, Modifier.size(300.dp, 200.dp).testTag("editor"))
        }
      },
    ) {
      for (y in listOf(32f, 22f)) {
        onNodeWithTag("editor").performTouchInput { click(Offset(15.dp.toPx(), y.dp.toPx())) }
        mainClock.advanceTimeBy(1_000)
      }
      assertEquals(List(2) { BreakpointClick.Install(1) }, clicks.toList<Any>())
      // A mouse at the same edge, also after a finger: between lines 1 and 2.
      onNodeWithTag("editor").performMouseInput { click(Offset(15.dp.toPx(), 22.dp.toPx())) }
      mainClock.advanceTimeBy(1_000)
      assertEquals<Any>(BreakpointClick.Install(1, interLine = true), clicks.last())
      // A swipe that starts on the numbers scrolls: line 1's place is another line's then.
      onNodeWithTag("editor").performTouchInput {
        swipe(Offset(15.dp.toPx(), 180.dp.toPx()), Offset(15.dp.toPx(), 20.dp.toPx()))
      }
      mainClock.advanceTimeBy(2_000)
      assertEquals(3, clicks.size, "a swipe is no tap")
      onNodeWithTag("editor").performTouchInput { click(Offset(15.dp.toPx(), 32.dp.toPx())) }
      mainClock.advanceTimeBy(1_000)
      val line = (clicks.last() as BreakpointClick.Install).line
      assertTrue(line > 3, "the swipe did not scroll: line $line")
      assertEquals(emptyList(), moves)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/678
   *
   * Temporary Line Breakpoint: one on each line with a caret, once; a line that has one loses it.
   */
  @Test
  fun theKeySetsATemporaryBreakpointOnEachCaretsLine() =
    assertClicksOfTheKey(
      listOf(Key.CtrlLeft, Key.ShiftLeft, Key.AltLeft),
      emptyList(),
      BreakpointClick.Install(1, temporary = true),
      BreakpointClick.Install(3, temporary = true),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1098
   *
   * Line Breakpoint: the same, but a breakpoint that stays; a line that has one loses it.
   */
  @Test
  fun theKeyTogglesTheBreakpointOnEachCaretsLine() {
    val existing =
      LineBreakpoint(JsonPrimitive("b3"), "/Main.java", 3, enabled = true, temporary = false)
    assertClicksOfTheKey(
      listOf(Key.CtrlLeft),
      listOf(existing),
      BreakpointClick.Install(1),
      BreakpointClick.Remove(existing),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1154
   *
   * With Breakpoints Over Line Numbers off the icon is in the icons area, where a click removes the
   * breakpoint and a right click opens its editor. The number stays, and a press on it is no longer
   * about breakpoints.
   */
  @Test
  fun aBreakpointBesideTheNumberIsInTheIconsArea() {
    val existing =
      LineBreakpoint(JsonPrimitive("b1"), "/Main.java", 1, enabled = true, temporary = false)
    val clicks = mutableListOf<BreakpointClick>()
    val edited = mutableListOf<String>()
    val asked = mutableListOf<Int>()
    var menus = 0
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        breakpointClick = { click, _ -> clicks += click },
        lineTakesBreakpoint = { line, _ -> asked += line },
        gutterAreaMenu = { _, _ -> menus++ },
        editBreakpoint = { edited += it },
      )
    editorShown = EditorShown(breakpointsOverLineNumbers = false)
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
            breakpoints = listOf(existing),
          )
        }
      },
    ) {
      fun press(x: Int, button: MouseButton = MouseButton.Primary) {
        onNodeWithTag("editor").performMouseInput {
          click(Offset(x.dp.toPx(), 32.dp.toPx()), button)
        }
        mainClock.advanceTimeBy(1_000)
      }
      fun image() = onNodeWithTag("editor").captureToImage().toPixelMap().buffer.toList()
      val beside = image()
      editorShown = EditorShown()
      waitForIdle()
      val over = image()
      editorShown = EditorShown(breakpointsOverLineNumbers = false)
      waitForIdle()
      val columns = beside.indices.filter { beside[it] != over[it] }.map { it % 300 }
      assertTrue(columns.any { it in 8..22 }, "the number is back: $columns")
      assertTrue(columns.any { it in 24..34 }, "the icon is beside it: $columns")
      press(15)
      assertEquals(emptyList<Any>(), clicks.toList() + asked, "on the number")
      press(29, MouseButton.Secondary)
      assertEquals(listOf("\"b1\"") to 0, edited to menus)
      press(29)
      assertEquals(listOf<Any>(BreakpointClick.Remove(existing)), clicks)
      press(15, MouseButton.Secondary)
      assertEquals(1 to 1, edited.size to menus)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1154
   *
   * The icon's place: with the option on but no line numbers, from the left as any icon; with the
   * option off, at the right edge. A breakpoint between two lines has no icon there.
   */
  @Test
  fun aBreakpointWithoutLineNumbersIsAGutterIcon() {
    val run = GutterIcon(0, listOf("expui/run/run.svg"), id = 1)
    val breakpoints =
      listOf("ON_LINE", "INTER_LINE").map {
        LineBreakpoint(
          JsonPrimitive(it),
          "/Main.java",
          1,
          enabled = true,
          temporary = false,
          placement = it,
        )
      }
    fun placed(shown: EditorShown) =
      withBreakpointIcons(listOf(run), breakpoints, intArrayOf(0, 13), shown).map {
        it.offset to it.alignment
      }
    val runs = 0 to GutterIcons.LEFT
    assertEquals(listOf(runs), placed(EditorShown()))
    assertEquals(listOf(runs, 13 to GutterIcons.LEFT), placed(EditorShown(lineNumbers = false)))
    assertEquals(
      listOf(runs, 13 to GutterIcons.RIGHT),
      placed(EditorShown(breakpointsOverLineNumbers = false)),
    )
  }

  /** F8 with [modifiers] in a file with carets on lines 1, 1 and 3 and with [breakpoints]. */
  private fun assertClicksOfTheKey(
    modifiers: List<Key>,
    breakpoints: List<LineBreakpoint>,
    vararg expected: BreakpointClick,
  ) {
    KeymapManager.loadState("""<active_keymap name="${Keymap.DEFAULT_IDEA_KEYMAP}" />""")
    val clicks = mutableListOf<BreakpointClick>()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        breakpointClick = { click, _ -> clicks += click },
      )
    // Lines of 7 characters: carets on lines 1, 1 and 3.
    val shown =
      EditorFile(
        "/Main.java",
        "int a;\n".repeat(9),
        emptyList(),
        emptyList(),
        editable = true,
        caret = 8,
        otherCarets =
          listOf(10, 22).mapIndexed { index, offset ->
            EditorCaret(RdCaretId(false, index + 2L), offset, offset, offset)
          },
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
            breakpoints = breakpoints,
          )
        }
      },
    ) {
      onNodeWithTag("editor").performMouseInput { click() }
      onNodeWithTag("editor").performKeyInput {
        withKeysDown(modifiers) { pressKey(Key.F8) }
      }
      waitForIdle()
      assertEquals(expected.toList<Any>(), clicks.toList<Any>())
    }
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/549
   *
   * A mouse press in the gutter (a line number, the icon strip, an icon) focuses the editor, so the
   * next arrow key moves its caret; a finger's tap there doesn't, as it would open the keyboard.
   */
  @Test
  fun aMousePressInTheGutterFocusesTheEditorAFingersTapDoesNot() {
    val icon = GutterIcon(0, listOf("expui/gutter/run.svg"), id = 1, hasLeftAction = true)
    val places =
      listOf("number" to Offset(15f, 32f), "strip" to Offset(31f, 32f), "icon" to Offset(31f, 11f))
    for ((name, place) in places) for (mouse in listOf(true, false)) {
      var iconRuns = 0
      val clicks = mutableListOf<BreakpointClick>()
      val actions =
        EditorActions(
          type = {},
          key = {},
          moveCaret = { _, _, _ -> },
          undo = {},
          redo = {},
          lookupKey = {},
          breakpointClick = { click, _ -> clicks += click },
          gutterAction = { _, _ -> iconRuns++ },
        )
      showUi(
        300,
        200,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            EditorView(
              file.copy(gutterIcons = listOf(icon)),
              scheme,
              actions,
              Modifier.size(300.dp, 200.dp).testTag("editor"),
            )
          }
        },
      ) {
        val at = Offset(place.x * density.density, place.y * density.density)
        if (mouse) onNodeWithTag("editor").performMouseInput { click(at) }
        else onNodeWithTag("editor").performTouchInput { click(at) }
        mainClock.advanceTimeBy(1_000)
        assertEquals(if (name == "icon") 1 to 0 else 0 to 1, iconRuns to clicks.size, name)
        val focused = onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty()
        assertEquals(mouse, focused, "$name, mouse: $mouse")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1088
   *
   * A tap in the gutter of the focused editor leaves a closed soft keyboard closed.
   */
  @Test
  fun onlyATapInTheTextOpensTheKeyboard() {
    lateinit var keyboard: EditorTextTarget
    val textInput = { target: EditorTextTarget ->
      keyboard = target
      Modifier
    }
    val actions = EditorActions({}, {}, { _, _, _ -> }, {}, {}, {})
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalEditorTextInput provides textInput,
        ) {
          EditorView(file, scheme, actions, Modifier.size(300.dp, 200.dp))
        }
      },
    ) {
      val opens = { x: Float -> keyboard.opensKeyboardAt(Offset(x * density.density, 11f)) }
      assertEquals(listOf(false, false, true), listOf(15f, 31f, 200f).map(opens))
    }
  }

  @Test fun aLineThatTakesABreakpointShowsTheAddTooltip() = hoverSecondLineNumber(true, 1)

  @Test fun aLineThatTakesNoBreakpointShowsNothing() = hoverSecondLineNumber(false, 0)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/462
   *
   * The top edge of line 2's number (its first pixel row, inside the `(lineHeight − ascent) / 2`
   * band, EditorUtil.yToLogicalLineWithInterLineDetection with the MEDIUM hit area) is between
   * lines 1 and 2: a line whose type may sit there shows "Add Logpoint"
   * (XLogpointInterLineConfigurationProvider), not "Add Breakpoint".
   */
  @Test
  fun theTopEdgeOfALineOffersALogpoint() =
    hoverSecondLineNumber(true, 1, interLine = true, y = 22f, tooltip = "Add Logpoint")

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/462
   *
   * The same spot on a line whose types can't sit between lines: the plain ghost and "Add
   * Breakpoint" (BreakpointPromoterEditorListener.getBreakpointHoverType → ON_LINE_ONLY).
   */
  @Test
  fun theTopEdgeWithoutAnInterLineTypeOffersABreakpoint() =
    hoverSecondLineNumber(true, 1, interLine = false, y = 22f)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/462
   *
   * The bottom edge of line 2 (1.5 dp above line 3, the band is 3 dp at line height 22) is between
   * lines 2 and 3: it asks about line 3.
   */
  @Test
  fun theBottomEdgeOfALineOffersALogpointOnTheNextLine() =
    hoverSecondLineNumber(
      true,
      1,
      interLine = true,
      y = 42.5f,
      tooltip = "Add Logpoint",
      expectedLine = 2,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/321
   *
   * JetBrains Client (Islands Dark) draws the ghost at `Breakpoint.iconHoverAlpha` 0.35: its centre
   * is (92, 49, 50) where a real breakpoint is (219, 92, 92) on the gutter's (25, 26, 28). The
   * theme's value, not the 0.5 default.
   */
  @AfterTest
  fun backToDefaults() {
    LafManager.setCurrentLookAndFeel(LafManager.defaultDarkTheme)
    editorFont = EditorFont()
    editorShown = EditorShown()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/321 */
  @Test fun theGhostFadesTo35PercentInIslandsDark() = ghostAlpha(LafManager.defaultDarkTheme, 0.35f)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/321 (Islands Light sets 0.3) */
  @Test
  fun theGhostFadesTo30PercentInIslandsLight() = ghostAlpha(LafManager.defaultLightTheme, 0.3f)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/485
   *
   * Between lines 1 and 2, line 2's gutter icon moves down with the gap; with lines about as high
   * as the icon it reaches into line 3, whose caret row background must not cover it
   * (EditorGutterComponentImpl.paintComponent: every background, then the icons).
   */
  @Test
  fun aMovedIconStaysOverTheCaretRow() {
    fun iconRows(caret: Int): Int {
      var rows = 0
      hoverSecondLineNumber(
        true,
        1,
        interLine = true,
        y = 14.5f,
        tooltip = "Add Logpoint",
        shown =
          file.copy(
            // In the numbers column, where the tooltip doesn't cover it.
            gutterIcons =
              listOf(GutterIcon(13, listOf("run.svg"), alignment = GutterIcons.LINE_NUMBERS)),
            caret = caret,
            selectionStart = caret,
            selectionEnd = caret,
          ),
      ) {
        val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
        rows =
          (0 until pixels.height).count { y ->
            (0 until pixels.width).any { x -> pixels[x, y] == Color.Red }
          }
      }
      return rows
    }
    editorFont = EditorFont(lineSpacing = 0.8f)
    val whole = iconRows(caret = 0)
    assertTrue(whole > 0, "no icon drawn")
    assertEquals(whole, iconRows(caret = 22))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1008
   *
   * With three digits the line numbers' column is wider than the breakpoint's icon. The icon, its
   * ghost and the ghost between two lines are at its right end, so as far from the icons right of
   * it as with one digit; they were in the column's middle.
   */
  @Test
  fun theIconIsAtTheRightEndOfAWideNumberColumn() {
    fun gapsToTheIcons(lineCount: Int, interLine: Boolean): List<Int> {
      var gaps = emptyList<Int>()
      val text = "class Main {\n" + "  int a;\n".repeat(lineCount - 1)
      val breakpoint =
        LineBreakpoint(
          JsonPrimitive("b3"),
          "/Main.java",
          5,
          enabled = true,
          temporary = false,
          generalDescription = "Line breakpoint",
        )
      hoverSecondLineNumber(
        true,
        1,
        listOf(breakpoint),
        interLine = interLine,
        y = if (interLine) 21.5f else 32f,
        tooltip = if (interLine) "Add Logpoint" else "Add Breakpoint",
        shown = file.copy(text = text, gutterIcons = listOf(GutterIcon(0, listOf("run.svg")))),
      ) {
        val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
        fun columns(rows: IntRange, matches: (Color) -> Boolean) =
          (0 until pixels.width).filter { x ->
            rows.any { y -> matches(pixels[x, (y * density.density).toInt()]) }
          }
        // Line 1's icon, right of the numbers. Then line 6's breakpoint and line 2's ghost, which
        // is
        // paler; the tooltip covers its lower half.
        val icon = columns(0..18) { it == Color.Red }.min()
        val breakpointAt = columns(110..122) { it == Color.Red }.min()
        val ghostAt = columns(14..30) { it != Color.Red && it.red - it.blue > 0.1f }.min()
        gaps = listOf(icon - breakpointAt, icon - ghostAt)
      }
      return gaps
    }
    for (interLine in listOf(false, true)) assertEquals(
      gapsToTheIcons(9, interLine),
      gapsToTheIcons(1000, interLine),
      "$interLine",
    )
  }

  private fun ghostAlpha(theme: UiTheme, expected: Float) {
    LafManager.setCurrentLookAndFeel(theme)
    // A real breakpoint on line 3 gives the icon's own colour next to line 2's ghost.
    val real =
      LineBreakpoint(
        JsonPrimitive("b3"),
        "/Main.java",
        2,
        enabled = true,
        temporary = false,
        generalDescription = "Line breakpoint",
      )
    hoverSecondLineNumber(true, 1, listOf(real)) {
      val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
      fun reddest(top: Float, bottom: Float) =
        (0 until (30 * density.density).toInt())
          .flatMap { x ->
            ((top * density.density).toInt() until (bottom * density.density).toInt()).map { y ->
              pixels[x, y]
            }
          }
          .maxBy { it.red - it.blue }
      val ghost = reddest(21f, 42f)
      val icon = reddest(42f, 63f)
      val gutter = pixels[1, (70 * density.density).toInt()]
      val alpha = (ghost.red - gutter.red) / (icon.red - gutter.red)
      assertEquals(expected, alpha, 0.03f, "ghost $ghost, icon $icon, gutter $gutter")
    }
  }
}
