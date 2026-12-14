package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

class UnifiedLineNumbersTest {
  // Logged live for vcs-demo "Fix the greeting" Main.java (2026-12-01): leftSegments
  // [0-4/0-4, 4-5/4-5, 6-9/5-8], rightSegments [0-4/0-4, 5-6/4-5, 6-9/5-8].
  private val numbers =
    UnifiedLineNumbers(
      left = listOf(DiffChange(0, 4, 0, 4), DiffChange(4, 5, 4, 5), DiffChange(6, 9, 5, 8)),
      right = listOf(DiffChange(0, 4, 0, 4), DiffChange(5, 6, 4, 5), DiffChange(6, 9, 5, 8)),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/210
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/277
   *
   * Each unified line gets the plan's left and right numbers.
   */
  @Test
  fun `each unified line gets the plan's left and right numbers`() {
    val table = (3..6).map { line -> Triple(line, numbers.left(line), numbers.right(line)) }
    assertEquals(
      listOf(Triple(3, 4, 4), Triple(4, 5, null), Triple(5, null, 5), Triple(6, 6, 6)),
      table,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/210
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/277
   *
   * The largest numbers size the columns.
   */
  @Test
  fun `the largest numbers size the columns`() {
    assertEquals(8 to 8, numbers.maxLeft to numbers.maxRight)
  }
}
