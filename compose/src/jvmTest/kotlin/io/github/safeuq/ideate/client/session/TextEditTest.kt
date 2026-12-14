package io.github.safeuq.ideate.client.session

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
}
