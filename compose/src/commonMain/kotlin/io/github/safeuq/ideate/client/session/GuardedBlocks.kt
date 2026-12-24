package io.github.safeuq.ideate.client.session

/**
 * The places of a text that take no edit, as `GuardedBlocksImpl` keeps them for a Unified diff: the
 * lines of the other revision, and the very end of the text, where the last line break is made up
 * (`UnifiedDiffViewer.apply`). Each block goes from its first offset to the one behind its last
 * character; the line break after it is outside. Example, with "10" changed to "100":
 * ```
 * int b = 10;     deleted, guarded
 * int b = 100;    the file's line, takes letters from its column 0 on
 * ```
 */
class GuardedBlocks private constructor(private val blocks: List<IntRange>) {
  /**
   * Whether an edit of the text from [start] until [end] is refused. Touching a block is enough, at
   * either end (`GuardedBlocksImpl.getRangeGuard`, blocks greedy on both sides).
   */
  fun refuses(start: Int, end: Int): Boolean = blocks.any { start <= it.last && end >= it.first }

  /**
   * The blocks after an edit they let through, until the backend's next comparison: those behind it
   * move with the text.
   */
  fun movedBy(edits: List<EditSession.TextEdit>): GuardedBlocks =
    GuardedBlocks(
      edits.fold(blocks) { moved, edit ->
        val shift = edit.insertedLength - edit.removedLength
        moved.map { if (it.first > edit.offset) it.first + shift..it.last + shift else it }
      },
    )

  /**
   * The file's own text: [text] without the blocks and without the made-up last line break
   * (`UnifiedFragmentBuilder.appendText` ends every part with one).
   */
  fun fileText(text: String): String = buildString {
    var next = 0
    for (block in blocks) {
      if (next < block.first) append(text, next, block.first)
      // With the line break behind it.
      next = block.last + 1
    }
    if (next < text.length) append(text, next, text.length)
  }
    .removeSuffix("\n")

  /** Where the file has what is at [offset] of the text, outside of the blocks. */
  fun fileOffset(offset: Int): Int =
    offset - blocks.filter { it.last < offset }.sumOf { it.last + 1 - it.first }

  companion object {
    /** [fileLines]: the segments of the side that is edited, `UnifiedDiffState.masterSide`'s. */
    fun of(text: String, fileLines: List<DiffChange>): GuardedBlocks {
      val blocks = mutableListOf<IntRange>()
      var lineStart = 0
      var lastGuarded = -2
      text.split('\n').forEachIndexed { line, content ->
        val lineEnd = lineStart + content.length
        if (fileLines.none { line in it.start1 until it.end1 }) {
          if (lastGuarded == line - 1) blocks[blocks.lastIndex] = blocks.last().first..lineEnd
          else blocks += lineStart..lineEnd
          lastGuarded = line
        }
        lineStart = lineEnd + 1
      }
      return GuardedBlocks(blocks + listOf(text.length..text.length))
    }
  }
}
