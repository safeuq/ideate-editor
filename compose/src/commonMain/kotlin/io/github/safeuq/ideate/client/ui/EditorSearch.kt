package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.VisualLines
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/** The find bar's query and its Cc, W and .* toggles (IntelliJ's `FindModel`). */
data class FindOptions(
  val query: String,
  val matchCase: Boolean = false,
  val wholeWords: Boolean = false,
  val regex: Boolean = false,
)

sealed interface FindResult {
  /** Match ranges in text order, `last` inclusive. */
  data class Matches(val ranges: List<IntRange>) : FindResult

  /** An invalid regex; [message] is the pattern parser's description, e.g. "Unclosed group". */
  data class BadPattern(val message: String) : FindResult
}

/**
 * Every match of [options] in [text], as `FindManagerImpl.findString` finds them one after another:
 * a plain search goes on after the last match's end (so `aa` in `aaaa` gives 2 matches, at 0 and
 * 2), whole words want no Java identifier character on either side, and a regex runs with
 * `MULTILINE` (and `CASE_INSENSITIVE` unless Cc is on), skipping empty matches. An empty query
 * finds nothing.
 */
fun findAll(text: CharSequence, options: FindOptions): FindResult {
  val query = options.query
  if (query.isEmpty()) return FindResult.Matches(emptyList())
  fun isWord(range: IntRange) =
    !options.wholeWords ||
      ((range.first == 0 || !Character.isJavaIdentifierPart(text[range.first - 1])) &&
        (range.last + 1 >= text.length || !Character.isJavaIdentifierPart(text[range.last + 1])))
  val ranges = mutableListOf<IntRange>()
  if (options.regex) {
    val flags = Pattern.MULTILINE or (if (options.matchCase) 0 else Pattern.CASE_INSENSITIVE)
    val pattern =
      try {
        Pattern.compile(query, flags)
      } catch (badPattern: PatternSyntaxException) {
        return FindResult.BadPattern(badPattern.description)
      }
    val matcher = pattern.matcher(text)
    while (matcher.find()) {
      if (matcher.end() > matcher.start()) {
        val range = matcher.start() until matcher.end()
        if (isWord(range)) ranges += range
      }
    }
  } else {
    val string = text.toString()
    var from = 0
    while (true) {
      val start = string.indexOf(query, from, ignoreCase = !options.matchCase)
      if (start < 0) break
      val range = start until start + query.length
      if (isWord(range)) {
        ranges += range
        from = range.last + 1
      } else from = start + 1
    }
  }
  return FindResult.Matches(ranges)
}

/** The match to show first: the first starting at or after [caret], else the first of all. */
fun currentIndex(ranges: List<IntRange>, caret: Int): Int =
  ranges.indexOfFirst { it.first >= caret }.takeIf { it >= 0 } ?: 0

/**
 * The query the find bar opens with (`EditorSearchSession`'s initial text): the selection when it
 * is on one line, else the session's last query.
 */
fun findBarOpenQuery(selection: String, lastQuery: String): String =
  if (selection.isNotEmpty() && '\n' !in selection) selection else lastQuery

/**
 * The sideways scroll that shows the text from [start] to [end] (pixels from the line's start) in a
 * view [width] wide now scrolled to [scrollX], at most [max]: unchanged when it is already shown,
 * else just far enough, as `ScrollingModel.scrollToCaret` does for a caret off to the side.
 */
fun sidewaysScrollToShow(
  scrollX: Float,
  start: Float,
  end: Float,
  width: Float,
  max: Float,
): Float =
  when {
    start < scrollX -> start
    end > scrollX + width -> minOf(end - width, start)
    else -> scrollX
  }.coerceIn(0f, maxOf(0f, max))

/**
 * The x of [range]'s two ends on visual [row], by drawn column, so a collapsed fold earlier on the
 * row counts as its placeholder, not as the text it hides.
 */
internal fun matchXs(
  visual: VisualLines,
  row: Int,
  range: IntRange,
  charWidth: Float,
): Pair<Float, Float> =
  visual.columnOf(row, range.first) * charWidth to visual.columnOf(row, range.last + 1) * charWidth
