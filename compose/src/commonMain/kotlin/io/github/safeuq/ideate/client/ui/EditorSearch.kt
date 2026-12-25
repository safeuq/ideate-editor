package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesScope
import io.github.safeuq.ideate.client.session.VisualLines
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/** The find bar's query and its Cc, W and .* toggles (IntelliJ's `FindModel`). */
data class FindOptions(
  val query: String,
  val matchCase: Boolean = false,
  val wholeWords: Boolean = false,
  val regex: Boolean = false,
  val context: SearchContext = SearchContext.ANYWHERE,
) {
  /** The same search in the file at [path] for the Find window; it ignores Search In Selection. */
  fun inFile(path: String) =
    FindInFilesQuery(
      query,
      matchCase,
      wholeWords,
      regex,
      context,
      scope = FindInFilesScope.File(path),
    )
}

/** The filter menu's Search Scope, with its name in `FindModel.SearchContext`. */
enum class SearchContext(val findModelName: String) {
  ANYWHERE("ANY"),
  IN_COMMENTS("IN_COMMENTS"),
  IN_STRING_LITERALS("IN_STRING_LITERALS"),
  EXCEPT_COMMENTS("EXCEPT_COMMENTS"),
  EXCEPT_STRING_LITERALS("EXCEPT_STRING_LITERALS"),
  EXCEPT_COMMENTS_AND_STRING_LITERALS("EXCEPT_COMMENTS_AND_STRING_LITERALS"),
}

/**
 * [ranges] in text order, with those that touch or overlap joined: a string with an escape comes as
 * three tokens, e.g. `[3..5, 6..7, 8..9]` → `[3..9]`.
 */
fun joinedRanges(ranges: List<IntRange>): List<IntRange> {
  val joined = mutableListOf<IntRange>()
  for (range in ranges.sortedBy { it.first }) {
    val last = joined.lastOrNull()
    if (last != null && range.first <= last.last + 1)
      joined[joined.lastIndex] = last.first..maxOf(last.last, range.last)
    else joined += range
  }
  return joined
}

/**
 * [matches] that [context] and Search In Selection leave: [comments] and [strings] are the file's
 * tokens ([joinedRanges]); [selection] null searches everywhere, and an empty one finds nothing. A
 * match counts as in a comment when all of it is (`CommentsAndLiteralsSearcher`).
 */
fun matchesInScope(
  matches: List<IntRange>,
  context: SearchContext,
  comments: List<IntRange>,
  strings: List<IntRange>,
  selection: IntRange?,
): List<IntRange> {
  fun IntRange.isIn(tokens: List<IntRange>): Boolean {
    val at = tokens.binarySearchBy(first) { it.first }.let { if (it >= 0) it else -it - 2 }
    return at >= 0 && last <= tokens[at].last
  }
  return matches.filter {
    (selection == null || (it.first >= selection.first && it.last <= selection.last)) &&
      when (context) {
        SearchContext.ANYWHERE -> true
        SearchContext.IN_COMMENTS -> it.isIn(comments)
        SearchContext.IN_STRING_LITERALS -> it.isIn(strings)
        SearchContext.EXCEPT_COMMENTS -> !it.isIn(comments)
        SearchContext.EXCEPT_STRING_LITERALS -> !it.isIn(strings)
        SearchContext.EXCEPT_COMMENTS_AND_STRING_LITERALS -> !it.isIn(comments) && !it.isIn(strings)
      }
  }
}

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
 * `SearchResults.getOccurrenceAtCaret`: the first of [ranges] with [caret] in it or at its edge.
 */
fun matchAt(ranges: List<IntRange>, caret: Int): IntRange? = ranges.firstOrNull {
  caret in it.first..it.last + 1
}

/**
 * The current match after a search found [ranges] (`SearchResults.updateCursor`): one that touches
 * the [old] one, else the next from the [caret], else the first.
 */
fun currentAfterSearch(ranges: List<IntRange>, old: IntRange?, caret: Int): IntRange? {
  val kept =
    if (old == null) matchAt(ranges, caret)
    else
      ranges.firstOrNull { it.first == old.first }
        ?: ranges.lastOrNull { it.first <= old.last + 1 && it.last + 1 >= old.first }
  return kept ?: ranges.getOrNull(currentIndex(ranges, caret))
}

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
  columns: RowColumns,
  hints: RowHints = RowHints.NONE,
): Pair<Float, Float> {
  val first = visual.columnOf(row, range.first)
  val end = visual.columnOf(row, range.last + 1)
  return columns.x(first) + hints.textShift(first) to columns.x(end) + hints.endShift(end)
}
