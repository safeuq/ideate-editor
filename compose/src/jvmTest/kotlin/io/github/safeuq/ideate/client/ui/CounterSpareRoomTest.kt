package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** `counterSpareRoom` matches IntelliJ's `CounterLabel.getWidthAdditionForAlignmemt` logic. */
class CounterSpareRoomTest {
  @Test
  fun emptyCounterSpareRoomMatchesExample() {
    // Widest "+8" = 14, real text "" = 0 → spare = 14
    assertEquals(14, counterSpareRoom(14, 0))
  }

  @Test
  fun counterPlusOneSpareRoomMatchesExample() {
    // Widest "+8" = 14, real text "+1" = 11 → spare = 3
    assertEquals(3, counterSpareRoom(14, 11))
  }

  @Test
  fun realTextWiderThanWidestGivesZero() {
    // Real text wider than widest → spare = 0
    assertEquals(0, counterSpareRoom(14, 20))
  }

  @Test
  fun equalWidthsGivesZero() {
    assertEquals(0, counterSpareRoom(14, 14))
  }

  @Test
  fun nonEmptyTextSpareIsNotWidest() {
    // With "+1", spare should be 3, not 14 (the widest).
    // This test fails if the function returns widestTextWidth for any input.
    assertEquals(3, counterSpareRoom(14, 11))
  }
}
