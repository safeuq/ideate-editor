package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.GutterIcon
import io.github.safeuq.ideate.client.session.GutterIcons
import io.github.safeuq.ideate.client.session.LineBreakpoint
import io.github.safeuq.ideate.client.session.LineBreakpointTypes
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.UiTheme
import io.github.safeuq.ideate.client.ui.theme.editorFont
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
        moveCaret = { _, _ -> },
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
