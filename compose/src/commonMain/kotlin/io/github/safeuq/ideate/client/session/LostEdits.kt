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
  var places = emptyList<IntRange>()
  for (edit in edits) places = places.after(edit)
  if (places.isEmpty()) return listOf(LostEdit(file))
  var left = LostEdit.MAX_KEPT_CHARACTERS
  return places.map { place ->
    val typed = text.substring(place)
    val kept =
      typed.take(left).let {
        // Not half of a character such as an emoji.
        if (it.length < typed.length && it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1)
        else it
      }
    left -= kept.length
    val line = 1 + text.substring(0, place.first).count { it == '\n' }
    LostEdit(file, line, kept, shortened = kept.length < typed.length)
  }
}

/** Where these places of typed text are after [edit], with the text it put in as one more. */
private fun List<IntRange>.after(edit: EditSession.TextEdit): List<IntRange> {
  val removedEnd = edit.offset + edit.removedLength
  val growth = edit.insertedLength - edit.removedLength
  // Exclusive ends: a place can shrink to nothing.
  val before = map { it.first to minOf(it.last + 1, edit.offset) }
  val behind = map { maxOf(it.first, removedEnd) + growth to it.last + 1 + growth }
  val inserted = edit.offset to edit.offset + edit.insertedLength
  val places = mutableListOf<IntRange>()
  for ((start, end) in
    (before + inserted + behind)
      .filter { it.first < it.second }
      .sortedBy {
        it.first
      }) {
    val last = places.lastOrNull()
    if (last != null && last.last + 1 >= start)
      places[places.lastIndex] = last.first until maxOf(end, last.last + 1)
    else places += start until end
  }
  return places
}
