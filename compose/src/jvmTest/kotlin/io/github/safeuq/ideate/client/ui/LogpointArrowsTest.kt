package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/461
 *
 * The arrow keys move between the editor and a logpoint's "Log:" box as JetBrains Client's
 * `XLogpointCaretBackForthHandler` (Up, Down, Left, Right) does.
 */
class LogpointArrowsTest {
  // Line 1 has the box above it and an indent of 2.
  private val text = "class Main {\n  int a;\n}\n"
  private val boxes = setOf(1)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/461
   *
   * Down from the line above enters the box at the caret's column less the indent; left of the
   * indent it does not.
   */
  @Test
  fun downEntersTheBoxBelowRightOfItsIndent() {
    assertEquals(
      LogpointArrows.IntoBox(1, 2),
      LogpointArrows.intoBox("EditorDown", text, 4, false, boxes),
    )
    assertNull(LogpointArrows.intoBox("EditorDown", text, 1, false, boxes))
    assertNull(LogpointArrows.intoBox("EditorDown", text, 4, true, boxes))
    assertNull(LogpointArrows.intoBox("EditorDown", text, 15, false, boxes))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/461
   *
   * Up from the breakpoint's line enters the box above it; Left at the line start enters it at the
   * end; Right at the end of the line above enters it at the start.
   */
  @Test
  fun upLeftAndRightEnterTheBox() {
    // Offset 17 is "  int a;" column 4.
    assertEquals(
      LogpointArrows.IntoBox(1, 2),
      LogpointArrows.intoBox("EditorUp", text, 17, false, boxes),
    )
    assertEquals(
      LogpointArrows.IntoBox(1, Int.MAX_VALUE),
      LogpointArrows.intoBox("EditorLeft", text, 13, false, boxes),
    )
    assertNull(LogpointArrows.intoBox("EditorLeft", text, 14, false, boxes))
    assertEquals(
      LogpointArrows.IntoBox(1, 0),
      LogpointArrows.intoBox("EditorRight", text, 12, false, boxes),
    )
    assertNull(LogpointArrows.intoBox("EditorRight", text, 11, false, boxes))
    assertNull(LogpointArrows.intoBox("EditorUpWithSelection", text, 17, false, boxes))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/461
   *
   * Out of the box: Down to the breakpoint's line and Up to the line above, at the field's column
   * plus the indent; Left at the field's start to the end of the line above; Right at its end to
   * the start of the breakpoint's line. Elsewhere the field moves its own caret.
   */
  @Test
  fun theArrowsLeaveTheBox() {
    assertEquals(17, LogpointArrows.outOfBox(Key.DirectionDown, 2, 5, text, 1))
    assertEquals(4, LogpointArrows.outOfBox(Key.DirectionUp, 2, 5, text, 1))
    assertEquals(12, LogpointArrows.outOfBox(Key.DirectionLeft, 0, 5, text, 1))
    assertNull(LogpointArrows.outOfBox(Key.DirectionLeft, 1, 5, text, 1))
    assertEquals(13, LogpointArrows.outOfBox(Key.DirectionRight, 5, 5, text, 1))
    assertNull(LogpointArrows.outOfBox(Key.DirectionRight, 4, 5, text, 1))
    // Past the line's end the caret stops at the end, as without virtual space.
    assertEquals(21, LogpointArrows.outOfBox(Key.DirectionDown, 40, 50, text, 1))
    // No line above the first.
    assertNull(LogpointArrows.outOfBox(Key.DirectionUp, 0, 0, text, 0))
  }
}
