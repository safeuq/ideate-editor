package io.github.safeuq.ideate.client.session

/**
 * What the Recent Locations popup shows of a place: [text] is up to five lines, the first of them
 * line [firstLine] of the file, with the place's own line at [placeLine]. [highlights] are in
 * [text]'s offsets.
 */
data class PlaceText(
  val firstLine: Int,
  val placeLine: Int,
  val text: String,
  val highlights: List<Highlight> = emptyList(),
  val tabSize: Int = IndentGuides.TAB_SIZE,
)

/** [time]: when the caret was there, in milliseconds since 1970. */
data class ShownPlace(
  val id: Int,
  val path: String,
  val offset: Int,
  val text: PlaceText,
  val time: Long,
) {
  val name
    get() = path.substringAfterLast('/')
}

/**
 * The places Recent Locations lists, as `IdeDocumentHistoryImpl` keeps them (`getBackPlaces`,
 * `getChangePlaces`): where the caret was before it went elsewhere, and where text was changed.
 * They are only in memory. Back and Forward are the backend's and have a history of their own.
 *
 * A place moves with the text while its file is open. When the file closes, only the lines the
 * popup shows are kept, not the file's text (D89). On the rd thread.
 */
class RecentPlaces {
  private class Place(val id: Int, var path: String, var offset: Int, val time: Long) {
    /** Of a closed file. */
    var kept: PlaceText? = null
  }

  private val visited = ArrayDeque<Place>()
  private val edited = ArrayDeque<Place>()
  private var newestId = 0

  /** The file of the tab in use; its caret's place is left when another one is shown. */
  private var shownPath: String? = null

  /** The tab of [path] is shown now. */
  fun tabShown(path: String, openFile: (String) -> EditorFile?) {
    val before = shownPath?.takeIf { it != path }?.let(openFile)
    if (before != null) left(before, before.caret)
    shownPath = path
  }

  /** The caret goes from its place in [file] to [target]: that counts when it is another line. */
  fun moves(file: EditorFile, target: Int) {
    val from = minOf(file.caret, target).coerceIn(0, file.text.length)
    val to = maxOf(file.caret, target).coerceIn(from, file.text.length)
    if (file.text.indexOf('\n', from) in from until to) left(file, file.caret)
  }

  /** The caret leaves [offset] of [file]. */
  fun left(file: EditorFile, offset: Int) = add(visited, file, offset)

  /** [file]'s text was changed, and the caret is at [offset] after it. */
  fun changed(file: EditorFile, offset: Int) = add(edited, file, offset)

  private fun add(places: ArrayDeque<Place>, file: EditorFile, offset: Int) {
    val last = places.lastOrNull()
    if (last?.path == file.path && isNear(file.text, last.offset, offset)) places.removeLast()
    places.addLast(Place(++newestId, file.path, offset, System.currentTimeMillis()))
    if (places.size > LIMIT) places.removeFirst()
  }

  /** The text of the open file [path] changed by [edits], each in the text the one before left. */
  fun textChanged(path: String, edits: List<EditSession.TextEdit>) {
    // A file read from the disk again: the offsets stay, as good as they are.
    for (edit in edits) if (!edit.wholeText)
      for (place in placesOf(path)) place.offset = edit.shift(place.offset, place.offset).first
  }

  /** [file]'s tab closes. */
  fun closed(file: EditorFile) {
    if (shownPath == file.path) {
      left(file, file.caret)
      shownPath = null
    }
    for (place in placesOf(file.path)) place.kept = textAt(file, place.offset)
  }

  fun renamed(old: String, new: String) {
    if (shownPath == old) shownPath = new
    for (place in placesOf(old)) place.path = new
  }

  fun deleted(path: String) {
    for (places in listOf(visited, edited)) places.removeAll { isIn(it.path, path) }
  }

  /** The popup's Delete: the place goes, and the others on its line that it stood for. */
  fun remove(shown: ShownPlace, openFile: (String) -> EditorFile?) {
    val key = lineOf(shown)
    for (places in listOf(visited, edited)) places.removeAll { place ->
      shownOf(place, openFile)?.let(::lineOf) == key
    }
  }

  /** The newest first, one for each line, at most [SHOWN]; [openFile] gives a file with a tab. */
  fun shown(onlyEdited: Boolean, openFile: (String) -> EditorFile?): List<ShownPlace> =
    (if (onlyEdited) edited else visited)
      .asReversed()
      .asSequence()
      .mapNotNull { shownOf(it, openFile) }
      .distinctBy(::lineOf)
      .take(SHOWN)
      .toList()

  private fun shownOf(place: Place, openFile: (String) -> EditorFile?): ShownPlace? {
    val file = openFile(place.path)
    val text = if (file != null) textAt(file, place.offset) else place.kept
    return text?.let { ShownPlace(place.id, place.path, place.offset, it, place.time) }
  }

  private fun lineOf(shown: ShownPlace) = shown.path to shown.text.firstLine + shown.text.placeLine

  /** The files without a tab, for asking whether they are still there. */
  fun closedPaths(openFile: (String) -> EditorFile?): Set<String> =
    (visited + edited).map { it.path }.filter { openFile(it) == null }.toSet()

  private fun placesOf(path: String) = (visited + edited).filter { it.path == path }

  private fun isIn(path: String, folder: String) = path == folder || path.startsWith("$folder/")

  companion object {
    /** `editor.navigation.history.stack.size`. */
    private const val LIMIT = 150
    /** `ide.max.recent.locations`. */
    private const val SHOWN = 25
    /** Lines before and after the place's own. */
    private const val AROUND = 2
    private const val LONGEST_LINE = 1000
    /** Closer than this, a new place takes the last one's row. */
    private const val NEAR_LINES = 4

    private fun isNear(text: String, first: Int, second: Int): Boolean {
      val from = minOf(first, second).coerceIn(0, text.length)
      val to = maxOf(first, second).coerceIn(from, text.length)
      var lines = 0
      for (index in from until to) if (text[index] == '\n' && ++lines == NEAR_LINES) return false
      return true
    }

    /**
     * `RecentLocationsDataModel`: the lines around ([PlaceText]), without blank ones at either end.
     */
    internal fun textAt(file: EditorFile, offset: Int): PlaceText {
      val text = file.text
      val lines = DocumentLines.of(text)
      val count = lines.starts.size
      val line = lines.lineOf(offset.coerceIn(0, text.length))
      // `getLinesRange`: five lines at the file's start too, but four at its end.
      val before = minOf(AROUND, line)
      val after = minOf(AROUND, count - line)
      val from = maxOf(line - 2 * AROUND + after, 0)
      val to = minOf(line + 2 * AROUND - before, count - 1)
      fun isBlank(index: Int) = lines.text(index).isBlank()
      val first = (from..line).first { it == line || !isBlank(it) }
      val last = (to downTo line).first { it == line || !isBlank(it) }
      val shown = StringBuilder()
      val highlights = mutableListOf<Highlight>()
      for (index in first..last) {
        if (index > first) shown.append('\n')
        val start = lines.starts[index]
        val end = start + minOf(lines.text(index).length, LONGEST_LINE)
        val shift = shown.length - start
        for (highlight in file.highlights.touching(start, end)) {
          // `calcItemHighlights`: no warnings, so unused code isn't grey.
          if (highlight.info != null || highlight.start >= end || highlight.end <= start) continue
          highlights +=
            highlight.copy(
              start = maxOf(highlight.start, start) + shift,
              end = minOf(highlight.end, end) + shift,
            )
        }
        shown.append(text, start, end)
      }
      return PlaceText(first, line - first, shown.toString(), highlights, file.tabSize)
    }
  }
}
