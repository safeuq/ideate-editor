package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow

/** What Replace in Files did with one match. */
sealed interface FileReplacement {
  /** [change] is made, or is to be made; null when the text stays the same. */
  data class Change(val change: TextChange?, val oldText: String, val newText: String) :
    FileReplacement

  /** The replacement can't be built from the match, e.g. "No group 2". */
  data class Malformed(val message: String) : FileReplacement

  /** The match isn't where the search found it; nothing is replaced. */
  data object Moved : FileReplacement

  /** The file didn't open. */
  data object NotOpened : FileReplacement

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
