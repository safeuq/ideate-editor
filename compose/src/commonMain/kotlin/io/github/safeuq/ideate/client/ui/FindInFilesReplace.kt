package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import kotlinx.serialization.json.JsonElement

/** What Replace in Files did with one match, or with the chosen matches of one file. */
sealed interface FileReplacement {
  /** [change] is made, or is to be made; null when the text stays the same. */
  data class Change(val change: TextChange?, val oldText: String, val newText: String) :
    FileReplacement

  /**
   * Each match of the file with its change, from the first in the text to the last. Their places
   * are the ones before any of them is made.
   */
  data class Changes(val made: List<Pair<FindInFilesRow, Change>>) : FileReplacement

  /** The replacement can't be built from the match, e.g. "No group 2". */
  data class Malformed(val message: String) : FileReplacement

  /** The match isn't where the search found it; nothing is replaced. */
  data object Moved : FileReplacement

  /** The file didn't open. */
  data object NotOpened : FileReplacement

  /** The backend didn't answer in time, e.g. since the connection is gone. */
  data object NoAnswer : FileReplacement

  /** The file is read-only: it isn't opened or changed. */
  data object ReadOnly : FileReplacement

  /** The backend didn't take the change: the text is as it was. */
  data object Refused : FileReplacement
}

private fun FindInFilesQuery.options() = FindOptions(query, matchCase, wholeWords, regex)

/**
 * The change replacing [row]'s match in its file's [text]: `ReplaceInProjectManager.replaceUsage`
 * with `getStringToReplace`, which searches again at the match's place. JetBrains Client's range
 * moves with the edits after the search; ours is the place the search found, so the line must be
 * the same one too.
 */
fun replacementInFile(text: String, row: FindInFilesRow, query: FindInFilesQuery): FileReplacement {
  val replace = requireNotNull(query.replacement) { "Not a replace query" }
  val range = row.navigationOffset until row.navigationOffset + row.length
  val options = query.options()
  val found = (findAll(text, options) as? FindResult.Matches)?.ranges.orEmpty()
  if (range !in found || text.take(range.first).count { it == '\n' } != row.line)
    return FileReplacement.Moved
  return when (val built = replacementFor(text, range, options, replace, query.preserveCase)) {
    is Replacement.Malformed -> FileReplacement.Malformed(built.message)
    is Replacement.Text ->
      FileReplacement.Change(
        trimmedChange(text, range.first, range.last + 1, built.value),
        text.substring(range),
        built.value,
      )
  }
}

/** [replacementInFile] for each of [rows], or what is wrong with the first that has none. */
fun replacementsInFile(
  text: String,
  rows: List<FindInFilesRow>,
  query: FindInFilesQuery,
): FileReplacement {
  val made =
    rows
      .sortedBy { it.navigationOffset }
      .map { row ->
        val replacement = replacementInFile(text, row, query)
        row to (replacement as? FileReplacement.Change ?: return replacement)
      }
  return FileReplacement.Changes(made)
}

/**
 * Where [caret] is after [change]: before it, it stays; inside or after, it moves with the text.
 */
fun caretAfterChange(caret: Int, change: TextChange): Int {
  val end = change.offset + change.oldText.length
  return when {
    caret >= end -> caret + change.newText.length - change.oldText.length
    else -> minOf(caret, change.offset + change.newText.length)
  }
}

/** [rows] once [replaced] is: it is gone, and the matches after it in its file moved. */
fun rowsAfterReplace(
  rows: List<FindInFilesRow>,
  replaced: FindInFilesRow,
  done: FileReplacement.Change,
): List<FindInFilesRow> {
  val moved = done.newText.length - done.oldText.length
  val lines = done.newText.count { it == '\n' } - done.oldText.count { it == '\n' }
  return rows
    .filter { it !== replaced }
    .map {
      if (it.fileId != replaced.fileId || it.navigationOffset < replaced.navigationOffset) it
      else
        it.copy(
          navigationOffset = it.navigationOffset + moved,
          line = it.line + lines,
          mergedOffsets = it.mergedOffsets.map { start -> start + moved },
        )
    }
}

/**
 * What changed from [before] to [after]. Of several places it can be at, the one that ends at
 * [caret]: an "a" typed in front of "apfel" isn't inside the match.
 */
fun typedChange(before: String, after: String, caret: Int): TextChange? {
  val tail = after.substring(caret.coerceIn(0, after.length))
  val end = if (before.endsWith(tail)) before.length - tail.length else before.length
  return trimmedChange(before, 0, end, after.dropLast(before.length - end))
}

/**
 * [rows] of the file [fileId] after [change] was typed: the matches behind it moved, and one it is
 * in has another length, as JetBrains Client's range markers do.
 */
fun rowsAfterTyping(
  rows: List<FindInFilesRow>,
  fileId: JsonElement,
  change: TextChange,
): List<FindInFilesRow> {
  val end = change.offset + change.oldText.length
  val moved = change.newText.length - change.oldText.length
  val lines = change.newText.count { it == '\n' } - change.oldText.count { it == '\n' }
  fun place(start: Int) = if (start >= end) start + moved else start
  return rows.map { row ->
    if (row.fileId != fileId) return@map row
    val start = row.navigationOffset
    val matchEnd = start + row.length
    // One length for all matches of a line: then it stays.
    val isInside =
      change.offset in start..<matchEnd && end in start + 1..matchEnd && row.mergedOffsets.size == 1
    row.copy(
      navigationOffset = place(start),
      line = if (start >= end) row.line + lines else row.line,
      length = if (isInside) row.length + moved else row.length,
      mergedOffsets = row.mergedOffsets.map(::place),
    )
  }
}

/** What is left to say after a Replace: a wrong replacement text, or what wasn't replaced. */
data class ReplaceOutcome(val malformed: String? = null, val problem: String? = null)

/**
 * `myReplaceSelectedButton`'s loop: [rows] file by file, from the last to the first. [replaceIn]
 * does one file; [onReplaced] hears of each that is done. A file that can't be changed doesn't keep
 * the others from it, but a wrong replacement text and a backend that doesn't answer end it.
 */
suspend fun replaceInFiles(
  rows: List<FindInFilesRow>,
  replaceIn: suspend (List<FindInFilesRow>) -> FileReplacement,
  onReplaced: (FileReplacement.Changes) -> Unit,
): ReplaceOutcome {
  var replaced = 0
  var problem: String? = null
  for (ofFile in rows.groupBy { it.fileId }.values.reversed()) {
    val path = ofFile.first().shortenPresentablePath
    val done = replaceIn(ofFile)
    when (done) {
      is FileReplacement.Changes -> {
        replaced += done.made.size
        onReplaced(done)
      }
      is FileReplacement.Malformed -> return ReplaceOutcome(malformed = done.message)
      is FileReplacement.Change -> error("replaceIn answers for a file, not for a match")
      FileReplacement.Moved -> problem = IdeateBundle.message("find.in.files.replace.moved", path)
      FileReplacement.ReadOnly ->
        problem = IdeateBundle.message("find.in.files.replace.read.only", path)
      FileReplacement.Refused ->
        problem = IdeateBundle.message("find.in.files.replace.refused", path)
      FileReplacement.NotOpened,
      FileReplacement.NoAnswer ->
        problem = IdeateBundle.message("find.in.files.replace.not.opened", path)
    }
    if (done == FileReplacement.NoAnswer) break
  }
  if (problem != null && rows.size > 1)
    problem = IdeateBundle.message("find.in.files.replace.partly", replaced, rows.size, problem)
  return ReplaceOutcome(problem = problem)
}

/**
 * Why Replace All can't use its replacement, tried on the first row's line as
 * `FindPopupPanel.getValidationInfo` tries the first result; null when it can.
 */
fun replaceAllProblem(row: FindInFilesRow, query: FindInFilesQuery): String? {
  val line = row.chunks.joinToString("") { it.text }
  val options = query.options()
  val match = (findAll(line, options) as? FindResult.Matches)?.ranges?.firstOrNull() ?: return null
  val built = replacementFor(line, match, options, query.replacement.orEmpty(), query.preserveCase)
  return (built as? Replacement.Malformed)?.message
}

/**
 * `ReplaceInProjectManager.showReplaceAllConfirmDialog`'s question; [matches] and [files] are the
 * counts shown, e.g. "1000+".
 */
fun replaceAllQuestion(query: FindInFilesQuery, matches: String, files: String): String {
  fun shown(text: String) =
    if (text.length < LONGEST_SHOWN) text
    else text.take(LONGEST_SHOWN / 2) + "…" + text.takeLast(LONGEST_SHOWN / 2 - 1)
  return IdeateBundle.message(
    "find.in.files.replace.all.question",
    matches,
    shown(query.query),
    files,
    shown(query.replacement.orEmpty()),
  )
}

/**
 * Whether [row]'s match is back in [text] once the backend answered [made]: it refused the change.
 */
fun replacementRefused(
  text: String,
  row: FindInFilesRow,
  query: FindInFilesQuery,
  made: FileReplacement.Change,
): Boolean =
  !text.startsWith(made.newText, row.navigationOffset) &&
    replacementInFile(text, row, query) is FileReplacement.Change

private const val LONGEST_SHOWN = 400
