package io.github.safeuq.ideate.client.session

import kotlinx.serialization.Serializable

/**
 * Text typed into [file] that the backend never confirmed, kept until the user has read it
 * (docs/deviations.md D28), e.g. `Main.java`, line 7, `int count = 0;`. Without a [line] only text
 * was removed. [shortened]: the [text] was longer than [MAX_KEPT_CHARACTERS].
 */
@Serializable
data class LostEdit(
  val file: String,
  val line: Int? = null,
  val text: String = "",
  val shortened: Boolean = false,
) {
  /** Without the text, which must not get into a log. */
  override fun toString() = "LostEdit($file:$line, ${text.length} characters)"

  companion object {
    /** The most characters kept of one file's unconfirmed text. */
    const val MAX_KEPT_CHARACTERS = 20_000
  }
}

/**
 * What the backend hasn't confirmed of the file at [path]. [oldestRequest] is the first edit's: the
 * same one a second later means that the backend is slow or gone. [base] is the text the backend
 * confirmed last, [result] the text with the edits, [savedHash] what [SavedTexts] knows. [project]
 * is the host path of the project it was open in, null before that is known.
 */
class UnconfirmedFile(
  val path: String,
  val oldestRequest: Long,
  val edits: List<LostEdit>,
  val base: String,
  val result: String,
  val savedHash: String?,
  val project: String?,
)

/** What [edits], made one after another, put into [text], as one [LostEdit] for each place. */
internal fun lostEditsOf(
  file: String,
  text: String,
  edits: List<EditSession.TextEdit>,
): List<LostEdit> {
  val places = typedPlaces(edits)
  if (places.isEmpty()) return listOf(LostEdit(file))
  var left = LostEdit.MAX_KEPT_CHARACTERS
  var line = 1
  var counted = 0
  return places.map { place ->
    val typed = text.substring(place)
    val kept =
      typed.take(left).let {
        // Not half of a character such as an emoji.
        if (it.length < typed.length && it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1)
        else it
      }
    left -= kept.length
    while (counted < place.first) if (text[counted++] == '\n') line++
    LostEdit(file, line, kept, shortened = kept.length < typed.length)
  }
}

/**
 * Where the text that [edits] put in is after all of them, from the top down; places that touch are
 * one. Many edits come with many places, e.g. 20 letters at 1000 carets, and typing waits
 * meanwhile: so an edit only moves the places behind it, in two arrays.
 */
private fun typedPlaces(edits: List<EditSession.TextEdit>): List<IntRange> {
  // An edit adds one place at most. The ends are exclusive.
  val starts = IntArray(edits.size)
  val ends = IntArray(edits.size)
  var count = 0
  for (edit in edits) {
    val removedEnd = edit.offset + edit.removedLength
    val growth = edit.insertedLength - edit.removedLength
    var behind = count
    while (behind > 0 && starts[behind - 1] > removedEnd) {
      behind--
      starts[behind] += growth
      ends[behind] += growth
    }
    // Those the edit touches become one with its text.
    var start = edit.offset
    var end = edit.offset + edit.insertedLength
    var first = behind
    while (first > 0 && ends[first - 1] >= edit.offset) {
      first--
      start = minOf(start, starts[first])
      if (ends[first] > removedEnd) end = maxOf(end, ends[first] + growth)
    }
    val next = if (start < end) first + 1 else first
    starts.copyInto(starts, next, behind, count)
    ends.copyInto(ends, next, behind, count)
    count += next - behind
    if (start < end) {
      starts[first] = start
      ends[first] = end
    }
  }
  return List(count) { starts[it] until ends[it] }
}
