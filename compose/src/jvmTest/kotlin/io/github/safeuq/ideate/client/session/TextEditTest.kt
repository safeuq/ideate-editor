package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdTextModificationKind.LeftSide
import com.jetbrains.rd.ide.model.RdTextModificationKind.RightSide
import io.github.safeuq.ideate.client.session.EditSession.TextEdit
import kotlin.test.Test
import kotlin.test.assertEquals

class TextEditTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/373
   *
   * Inserting at the end leaves the range alone.
   */
  @Test
  fun insertingAtTheEndLeavesTheRangeAlone() {
    // Recorded case: `;` at 209..210, then Enter and "    int co" typed at 210. The `;` highlight
    // must stay `;`.
    assertEquals(209 to 210, TextEdit(210, 0, 5).shift(209, 210))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/373
   *
   * Inserting at the start moves the range.
   */
  @Test
  fun insertingAtTheStartMovesTheRange() =
    assertEquals(215 to 218, TextEdit(210, 0, 5).shift(210, 213))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/373
   *
   * Inserting inside grows the range.
   */
  @Test
  fun insertingInsideGrowsTheRange() = assertEquals(208 to 213, TextEdit(209, 0, 2).shift(208, 211))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/373
   *
   * Replacing the end keeps the replacement inside.
   */
  @Test
  fun replacingTheEndKeepsTheReplacementInside() =
    assertEquals(200 to 206, TextEdit(203, 2, 3).shift(200, 205))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/373
   *
   * Deleting the whole range leaves an empty range.
   */
  @Test
  fun deletingTheWholeRangeLeavesAnEmptyRange() =
    assertEquals(200 to 200, TextEdit(200, 10, 0).shift(203, 208))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/373
   *
   * An empty range at the insertion point moves.
   */
  @Test
  fun anEmptyRangeAtTheInsertionPointMoves() =
    assertEquals(212 to 212, TextEdit(210, 0, 2).shift(210, 210))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/521
   *
   * Reformat Code indents a method folded to one line: "\n " becomes "\n ", sent as four spaces
   * inserted at the end of the fold " { " (57..64). The fold takes them in.
   */
  @Test
  fun anInsertionCutFromTheEndOfTheRangeStaysInIt() {
    assertEquals(57 to 68, TextEdit(64, 0, 4, RightSide).shift(57, 64))
    // What starts there is pushed right as before.
    assertEquals(68 to 74, TextEdit(64, 0, 4, RightSide).shift(64, 70))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/521
   *
   * The same at the start of a range.
   */
  @Test
  fun anInsertionCutFromTheStartOfTheRangeStaysInIt() {
    assertEquals(64 to 74, TextEdit(64, 0, 4, LeftSide).shift(64, 70))
    assertEquals(57 to 64, TextEdit(64, 0, 4, LeftSide).shift(57, 64))
    assertEquals(68 to 68, TextEdit(64, 0, 4, LeftSide).shift(64, 64))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/521
   *
   * A range whose first part is replaced starts after the replacement
   * (`RangeMarkerImpl.applyChange`, "Replacing prefix"); before, it took the replacement in.
   */
  @Test
  fun replacingTheStartLeavesTheReplacementOutside() =
    assertEquals(206 to 211, TextEdit(200, 5, 6).shift(203, 210))
}
