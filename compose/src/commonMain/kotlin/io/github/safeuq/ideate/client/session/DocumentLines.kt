package io.github.safeuq.ideate.client.session

import kotlin.math.ceil

/**
 * How a text came out of [before]: at [start], [insertedLength] characters stand where
 * [removedLength] were. Example: `x` typed into "ab" after the a: `TextChange("ab", 1, 0, 1)`.
 */
class TextChange(
  val before: String,
  val start: Int,
  val removedLength: Int,
  val insertedLength: Int,
) {
  /** This change and then one more at [offset] of the text it made; one range around both. */
  fun then(offset: Int, removed: Int, inserted: Int): TextChange {
    val first = minOf(start, offset)
    val length = maxOf(start + insertedLength, offset + removed) - first
    return TextChange(
      before,
      first,
      length - insertedLength + removedLength,
      length - removed + inserted,
    )
  }

  companion object {
    private const val BLOCK = 4096

    /** The change from [before] to [after] found by comparing them, which takes longer. */
    fun between(before: String, after: String): TextChange {
      val shorter = minOf(before.length, after.length)
      val start = same(shorter) { from, to -> before.sameAt(from, after, from, to - from) }
      val end =
        same(shorter - start) { from, to ->
          before.sameAt(before.length - to, after, after.length - to, to - from)
        }
      return TextChange(before, start, before.length - start - end, after.length - start - end)
    }

    /**
     * How many of [most] characters are the same, by [isSame] of a range of them. Whole blocks
     * first: the platform compares two strings many times faster than a loop does, most of all on
     * Android.
     */
    private inline fun same(most: Int, isSame: (Int, Int) -> Boolean): Int {
      var same = 0
      while (same + BLOCK <= most && isSame(same, same + BLOCK)) same += BLOCK
      while (same < most && isSame(same, same + 1)) same++
      return same
    }

    private fun String.sameAt(at: Int, other: String, otherAt: Int, length: Int) =
      if (length == 1) this[at] == other[otherAt]
      else substring(at, at + length) == other.substring(otherAt, otherAt + length)
  }
}

/**
 * This text with [inserted] in place of [start, end). `replaceRange` and `+` go through a builder:
 * on Android the first copies character by character, the second grows to twice the text; `concat`
 * makes the new text at once.
 */
@Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
internal fun String.replaced(start: Int, end: Int, inserted: String): String {
  val upToChange = (substring(0, start) as java.lang.String).concat(inserted)
  return if (end == length) upToChange else (upToChange as java.lang.String).concat(substring(end))
}

/**
 * Where each line of [text] starts, and how wide it is; line i is `text[starts[i] until end(i)]`,
 * without its line break.
 *
 * As IntelliJ's `EditorSizeManager` with its `myLineWidths`: an edit changes only the lines it
 * touches, and the widest line is found among the widths, so that a key press in a large file
 * doesn't read the file.
 */
class DocumentLines
private constructor(
  val text: String,
  val starts: IntArray,
  /** How many wide characters ([isWide]) each line has. */
  private val wideCounts: IntArray,
  private val tabCounts: IntArray,
) {
  val count
    get() = starts.size

  fun end(line: Int) = if (line + 1 < starts.size) starts[line + 1] - 1 else text.length

  fun lineOf(offset: Int): Int =
    starts.binarySearch(offset).let { if (it >= 0) it else -it - 2 }.coerceIn(0, count - 1)

  fun text(line: Int) = text.substring(starts[line], end(line))

  /**
   * The width of [line] in columns, where a wide character takes [wideColumns] and a tab [tabSize].
   *
   * shortcut: a tab in the middle of a line is often narrower, so such a line comes out a few
   * columns too wide; count its stops when the room behind the longest line looks wrong.
   */
  fun columns(line: Int, wideColumns: Float, tabSize: Int = 1): Int {
    val length = end(line) - starts[line] + tabCounts[line] * (tabSize - 1).coerceAtLeast(0)
    val wide = wideCounts[line]
    return if (wide == 0) length else length + ceil(wide * (wideColumns - 1f)).toInt()
  }

  /** The most [columns] of a line. */
  fun longest(wideColumns: Float, tabSize: Int = 1): Int {
    var longest = 0
    for (line in starts.indices) longest = maxOf(longest, columns(line, wideColumns, tabSize))
    return longest
  }

  /** The lines after [change], which made [after] out of [text]. */
  private fun changed(after: String, change: TextChange): DocumentLines {
    val moved = after.length - text.length
    val first = lineOf(change.start)
    val last = lineOf(change.start + change.removedLength)
    val read = read(after, starts[first], end(last) + moved)
    val kept = count - last - 1
    val newStarts = IntArray(first + read.count + kept)
    val newWide = IntArray(newStarts.size)
    val newTabs = IntArray(newStarts.size)
    starts.copyInto(newStarts, 0, 0, first)
    wideCounts.copyInto(newWide, 0, 0, first)
    tabCounts.copyInto(newTabs, 0, 0, first)
    read.starts.copyInto(newStarts, first)
    read.wideCounts.copyInto(newWide, first)
    read.tabCounts.copyInto(newTabs, first)
    for (line in 0 until kept) newStarts[first + read.count + line] =
      starts[last + 1 + line] + moved
    wideCounts.copyInto(newWide, first + read.count, last + 1)
    tabCounts.copyInto(newTabs, first + read.count, last + 1)
    return DocumentLines(after, newStarts, newWide, newTabs)
  }

  companion object {
    /**
     * The lines of [text]. With the ones [previous] to an edit only the changed lines are read;
     * [change] says which these are when it starts from [previous]'s text, else the texts are
     * compared.
     */
    fun of(text: String, previous: DocumentLines? = null, change: TextChange? = null) =
      if (previous == null) read(text, 0, text.length)
      else previous.changed(text, changeFrom(previous.text, text, change))

    /** [change] when it started from [before], the very string; else what a comparison finds. */
    internal fun changeFrom(before: String, after: String, change: TextChange?): TextChange =
      change?.takeIf { it.before === before } ?: TextChange.between(before, after)

    /** The lines from the line start [from] to the line end [to]. */
    private fun read(text: String, from: Int, to: Int): DocumentLines {
      var count = 1
      for (index in from until to) if (text[index] == '\n') count++
      val starts = IntArray(count)
      val wideCounts = IntArray(count)
      val tabCounts = IntArray(count)
      var line = 0
      starts[0] = from
      for (index in from until to) {
        val character = text[index]
        if (character == '\n') starts[++line] = index + 1
        else if (character == '\t') tabCounts[line]++ else if (isWide(character)) wideCounts[line]++
      }
      return DocumentLines(text, starts, wideCounts, tabCounts)
    }
  }
}
