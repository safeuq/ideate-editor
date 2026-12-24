package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

class GuardedBlocksTest {
  // Lines 1 and 2 are the old revision's, line 3 and the others the file's.
  private val text = "int a;\nint b = 10;\nint c = 10;\nint b = 100;\nint d;\n"
  private val blocks =
    GuardedBlocks.of(text, listOf(DiffChange(0, 1, 0, 1), DiffChange(3, 5, 1, 3)))
  private val deleted = text.indexOf("int b = 10;")
  private val below = text.indexOf("int b = 100;")

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * What JetBrains Client does around a deleted line (measured 2026-12-25, diff-viewer.md).
   */
  @Test
  fun `an edit is refused where it touches a deleted line`() {
    val edits =
      listOf(
        "typed at the start of a deleted line" to (deleted to deleted),
        "typed between two deleted lines" to
          (text.indexOf("int c") - 1 to text.indexOf("int c") - 1),
        "typed at the end of a deleted line" to (below - 1 to below - 1),
        "Backspace at the start of the line below" to (below - 1 to below),
        "Delete at the end of the line above" to (deleted - 1 to deleted),
        "a selection from the file's line into a deleted one" to (2 to deleted + 3),
        "a selection over the deleted lines" to (2 to below + 3),
        "typed at the very end" to (text.length to text.length),
        "Enter at the end of the line above" to (deleted - 1 to deleted - 1),
        "typed at the start of the line below" to (below to below),
        "a selection inside the file's line" to (below to below + 12),
      )
    assertEquals(
      edits.take(8).map { it.first },
      edits.filter { (_, range) -> blocks.refuses(range.first, range.second) }.map { it.first },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * Until the next comparison the blocks move with the edits before them, and only with those.
   */
  @Test
  fun `the deleted lines move with an edit above them`() {
    val above = blocks.movedBy(listOf(EditSession.TextEdit(deleted - 1, 0, 4)))
    val changed = text.replaceRange(deleted - 1, deleted - 1, "\nabc")
    val moved = changed.indexOf("int b = 10;")
    assertEquals(
      listOf(false, true, true, false),
      listOf(moved - 1, moved, changed.length, changed.indexOf("int b = 100;")).map {
        above.refuses(it, it)
      },
    )
    val under = blocks.movedBy(listOf(EditSession.TextEdit(below, 3, 0)))
    assertEquals(
      listOf(true, false, true),
      listOf(below - 1, below, text.length - 3).map { under.refuses(it, it) },
    )
  }
}
