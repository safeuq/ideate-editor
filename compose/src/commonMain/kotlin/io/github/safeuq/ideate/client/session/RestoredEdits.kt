package io.github.safeuq.ideate.client.session

import com.intellij.diff.comparison.ByLineRt
import com.intellij.diff.comparison.CancellationChecker
import com.intellij.diff.comparison.ComparisonPolicy
import com.intellij.diff.comparison.DiffTooBigException

/** What putting a file's unconfirmed edits back comes to (docs/plans/unconfirmed-edits.md). */
internal sealed interface Restored {
  /** The text has the edits already. */
  data object Already : Restored

  /** These [changes] put them in: from the first in the text to the last, none touching another. */
  data class Changes(val changes: List<Change>) : Restored

  /** The text changed in the same places, or it can't be told whether it did. */
  data object Conflict : Restored

  data class Change(val offset: Int, val removed: String, val inserted: String) {
    /** Without the text, which must not get into a log. */
    override fun toString() = "Change($offset, -${removed.length}, +${inserted.length})"
  }
}

/** What became of a file's kept edits ([ClientSession.putBack]). */
internal sealed interface PutBack {
  /** They were in the file already. */
  data object Already : PutBack

  /** The backend confirmed them; the first is at [offset]. */
  data class Done(val offset: Int) : PutBack

  /** The file, now with the text [now], changed in the same places, or that can't be told. */
  class Conflict(val now: String) : PutBack

  data object ReadOnly : PutBack

  data object Missing : PutBack

  /** The file didn't open, or the backend refused the edit. */
  data object Refused : PutBack
}

/** A file whose edits the user is asked about ([ClientSession.fileNow]). */
internal sealed interface FileNow {
  data object Missing : FileNow

  /** Too large, no text, or a folder now. */
  data object Unreadable : FileNow

  /** [onDisk] is what was saved, [text] what the open tab has, if there is one. */
  class Text(val text: String, val onDisk: String, val isWritable: Boolean) : FileNow
}

/** What became of a file that was to be created again ([ClientSession.createFile]). */
internal enum class CreatedFile {
  /** It is there, for the backend too. */
  THERE,

  /** A folder or a link has its name now. */
  NAME_TAKEN,

  /** Its folder is missing, and that isn't in the project. */
  NO_FOLDER,
  FAILED,
}

/**
 * How [now] gets the edits that made [result] of [base], as `ApplyPatchUtil.applyContent` applies a
 * patch: already there, applied, or merged. [savedHash] is the [sha256] of the text last known to
 * be on disk.
 *
 * The text the backend had confirmed can be lost too, when it ended before saving. Example: saved
 * `a`, [base] `a b`, [result] `a b c`. With `a` as [now] everything typed goes in. With any other
 * text the missing `b` would look like someone's deletion, so [base] only serves as the common text
 * of a merge when it was saved itself. Without [mayMerge] a text that fits neither is a conflict:
 * the file may be another machine's.
 */
internal fun restoredEdits(
  now: String,
  base: String,
  result: String,
  savedHash: String?,
  mayMerge: Boolean = true,
): Restored =
  when {
    now == result -> Restored.Already
    now == base || sha256(now) == savedHash -> mergedEdits(now, now, result)
    isSaved(now, result) -> Restored.Already
    mayMerge && savedHash == sha256(base) -> mergedEdits(now, base, result)
    else -> Restored.Conflict
  }

/**
 * Whether [now] is [text] as the backend may have saved it: without the trailing spaces of some
 * lines (`TrailingSpacesStripper`), or with a line break added at the end.
 */
private fun isSaved(now: String, text: String): Boolean {
  val lines = text.split('\n')
  var savedLines = now.split('\n')
  if (savedLines.size == lines.size + 1 && now.endsWith('\n')) savedLines = savedLines.dropLast(1)
  return savedLines.size == lines.size &&
    savedLines.zip(lines).all { (ours, theirs) ->
      ours == theirs || ours == theirs.trimEnd(' ', '\t')
    }
}

/** Whether [now], read from the disk, has the edits ([restoredEdits]), whatever else changed. */
internal fun hasEdits(now: String, base: String, result: String, savedHash: String?): Boolean =
  isSaved(now, result) || restoredEdits(now, base, result, savedHash) == Restored.Already

/** What of [result]'s changes to [base] is missing in [now], by whole lines (`ByLineRt.merge`). */
internal fun mergedEdits(now: String, base: String, result: String): Restored {
  val (nowLines, baseLines, resultLines) = listOf(now, base, result).map { it.split('\n') }
  val ranges =
    try {
      ByLineRt.merge(
        nowLines,
        baseLines,
        resultLines,
        ComparisonPolicy.DEFAULT,
        CancellationChecker.EMPTY,
      )
    } catch (_: DiffTooBigException) {
      // Nothing to compare when the text is the common one: one change for all.
      return if (now == base) Restored.Changes(listOf(trimmed(0, now, result)))
      else Restored.Conflict
    }
  val changes = mutableListOf<Restored.Change>()
  for (range in ranges) {
    val ours = nowLines.subList(range.start1, range.end1)
    val common = baseLines.subList(range.start2, range.end2)
    val theirs = resultLines.subList(range.start3, range.end3)
    if (theirs == common || theirs == ours) continue
    if (ours != common) return Restored.Conflict
    changes += lineChange(now, nowLines, range.start1, range.end1, theirs)
  }
  return if (changes.isEmpty()) Restored.Already else Restored.Changes(changes)
}

/** [inserted] instead of the lines [start] until [end] of [text], which are [lines]. */
private fun lineChange(
  text: String,
  lines: List<String>,
  start: Int,
  end: Int,
  inserted: List<String>,
): Restored.Change {
  fun offsetOf(line: Int) = lines.subList(0, line).sumOf { it.length + 1 }
  if (end < lines.size) {
    val offset = offsetOf(start)
    return trimmed(
      offset,
      text.substring(offset, offsetOf(end)),
      inserted.joinToString("") { it + "\n" },
    )
  }
  // The last line has no line break of its own: the one before it comes or goes.
  if (start == 0) return trimmed(0, text, inserted.joinToString("\n"))
  val offset = offsetOf(start) - 1
  return trimmed(offset, text.substring(offset), inserted.joinToString("") { "\n" + it })
}

/** Only what differs: a breakpoint or bookmark in replaced text could be lost. */
private fun trimmed(offset: Int, removed: String, inserted: String): Restored.Change {
  val start = removed.commonPrefixWith(inserted).length
  val end = removed.drop(start).commonSuffixWith(inserted.drop(start)).length
  return Restored.Change(
    offset + start,
    removed.substring(start, removed.length - end),
    inserted.substring(start, inserted.length - end),
  )
}
