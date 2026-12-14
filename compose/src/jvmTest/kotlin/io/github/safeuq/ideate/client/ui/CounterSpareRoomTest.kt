package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** `counterSpareRoom` matches IntelliJ's `CounterLabel.getWidthAdditionForAlignmemt` logic. */
class CounterSpareRoomTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/349
   *
   * Empty counter spare room matches example.
   */
  @Test
  fun emptyCounterSpareRoomMatchesExample() {
    // Widest "+8" = 14, real text "" = 0 → spare = 14
    assertEquals(14, counterSpareRoom(14, 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/349
   *
   * Counter plus one spare room matches example.
   */
  @Test
  fun counterPlusOneSpareRoomMatchesExample() {
    // Widest "+8" = 14, real text "+1" = 11 → spare = 3
    assertEquals(3, counterSpareRoom(14, 11))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/349
   *
   * Real text wider than widest gives zero.
   */
  @Test
  fun realTextWiderThanWidestGivesZero() {
    // Real text wider than widest → spare = 0
    assertEquals(0, counterSpareRoom(14, 20))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/349
   *
   * Equal widths gives zero.
   */
  @Test
  fun equalWidthsGivesZero() {
    assertEquals(0, counterSpareRoom(14, 14))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/349
   *
   * Non empty text spare is not widest.
   */
  @Test
  fun nonEmptyTextSpareIsNotWidest() {
    // With "+1", spare should be 3, not 14 (the widest).
    // This test fails if the function returns widestTextWidth for any input.
    assertEquals(3, counterSpareRoom(14, 11))
  }
}
