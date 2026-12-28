package io.github.safeuq.ideate.client.session

import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.Serializable

/**
 * A code fold region: a `FoldingHighlighterModel` from the backend (id = the highlighter's id,
 * which `FoldRegionStateChangeEvent.backendId` names), with whether it is expanded here.
 */
@Serializable
data class FoldRegion(
  val id: Long,
  val start: Int,
  val end: Int,
  val placeholder: String,
  val expanded: Boolean,
  val groupId: Long? = null,
  val neverExpands: Boolean = false,
)

/** Where the lines of an editor are broken. */
fun interface LineWraps {
  /**
   * The breaks of the row that starts with [line], the text
   * [start, end); their offsets count from [start], so that they stay as they are when text before
   * the line changes. [folded] is the row when collapsed regions are in it.
   */
  fun of(line: Int, start: Int, end: Int, folded: VisualLines.Row?): List<SoftWrap>
}

/**
 * Document lines laid out as visual rows, as IntelliJ's `FoldingModelImpl` and `EditorView` do: a
 * collapsed region's lines become one row, the start line's text up to the region, the placeholder,
 * then the text after the region on its end line. A region inside a collapsed one is hidden with
 * it. Soft wraps break such a row into several ([LineWraps] gives the breaks of a whole one).
 */
class VisualLines(
  private val lineStarts: IntArray,
  private val textLength: Int,
  regions: List<FoldRegion>,
  wrap: LineWraps? = null,
) {
  /**
   * Part of a row: document text [start, end), or a collapsed [region] drawn as its placeholder.
   */
  data class Piece(val start: Int, val end: Int, val region: FoldRegion? = null)

  data class Row(
    val firstLine: Int,
    val lastLine: Int,
    val pieces: List<Piece>,
    /** The soft wrap the row starts with; null for the first row of its lines. */
    val wrap: SoftWrap? = null,
    /** The line goes on in the next row. */
    val endsWithWrap: Boolean = false,
  ) {
    val start
      get() = pieces.first().start

    /** How many characters are drawn. */
    val length
      get() = pieces.sumOf { it.region?.placeholder?.length ?: (it.end - it.start) }

    val isFolded
      get() = pieces.any { it.region != null }

    /** The document offset just after the row's last character. */
    val end
      get() = pieces.last().end

    /** The row's text as drawn: document text with placeholders in place of collapsed regions. */
    fun text(text: String) = buildString {
      pieces.forEach { append(it.region?.placeholder ?: text.substring(it.start, it.end)) }
    }

    /** The column of [offset] in the drawn text; inside a placeholder, the placeholder's start. */
    fun columnOf(offset: Int): Int {
      var column = 0
      for (piece in pieces) {
        val region = piece.region
        if (region == null) {
          if (offset <= piece.end) return column + maxOf(0, offset - piece.start)
          column += piece.end - piece.start
        } else {
          if (offset < piece.end) return column
          column += region.placeholder.length
        }
      }
      return column
    }

    /** The document offset at [column]; a column in a placeholder gives the region's start. */
    fun offsetAt(column: Int): Int {
      var left = column
      for (piece in pieces) {
        val region = piece.region
        if (region == null) {
          if (left <= piece.end - piece.start) return piece.start + left
          left -= piece.end - piece.start
        } else {
          if (left < region.placeholder.length) return piece.start
          left -= region.placeholder.length
        }
      }
      return end
    }

    /** The collapsed region whose placeholder covers [column], if any. */
    fun placeholderAt(column: Int): FoldRegion? {
      var start = 0
      for (piece in pieces) {
        val width = piece.region?.placeholder?.length ?: (piece.end - piece.start)
        if (piece.region != null && column >= start && column < start + width) return piece.region
        start += width
      }
      return null
    }

    /** The placeholders' column ranges, for drawing their boxes. */
    fun placeholderColumns(): List<IntRange> {
      var start = 0
      return pieces.mapNotNull { piece ->
        val width = piece.region?.placeholder?.length ?: (piece.end - piece.start)
        (if (piece.region != null) start until start + width else null).also { start += width }
      }
    }
  }

  /** The collapsed regions that show, outermost only, by start. */
  val collapsed: List<FoldRegion> =
    regions
      .filter { !it.expanded && it.end > it.start }
      .sortedWith(compareBy({ it.start }, { -it.end }))
      .let { sorted ->
        var reach = -1
        sorted.filter { region -> (region.start >= reach).also { if (it) reach = region.end } }
      }

  private val rowOfLine = IntArray(lineStarts.size)
  private val lastRowOfLine = IntArray(lineStarts.size)

  /** By a row's first line, its breaks; null for none. */
  private val wraps = if (wrap == null) null else arrayOfNulls<List<SoftWrap>>(lineStarts.size)

  /** By their first line, the rows with a collapsed region, before they are broken. */
  private val folded = HashMap<Int, Row>()
  val rowCount: Int

  init {
    var count = 0
    var line = 0
    var next = 0
    while (line < lineStarts.size) {
      val first = line
      var foldedRow: Row? = null
      if (next < collapsed.size && collapsed[next].start <= lineEnd(line)) {
        var position = lineStarts[line]
        val pieces = mutableListOf<Piece>()
        while (next < collapsed.size && collapsed[next].start <= lineEnd(line)) {
          val region = collapsed[next++]
          if (region.start < position) continue
          if (region.start > position) pieces += Piece(position, region.start)
          pieces += Piece(region.start, region.end, region)
          position = region.end
          line = lineOf(region.end)
        }
        pieces += Piece(position, maxOf(position, lineEnd(line)))
        foldedRow = Row(first, line, pieces)
        folded[first] = foldedRow
      }
      rowOfLine.fill(count, first, line + 1)
      val breaks = wrap?.of(first, lineStarts[first], lineEnd(line), foldedRow).orEmpty()
      if (breaks.isNotEmpty()) wraps?.set(first, breaks)
      count += breaks.size + 1
      lastRowOfLine.fill(count - 1, first, line + 1)
      line++
    }
    rowCount = count
  }

  /** The rows of the broken lines that were asked for, by first line. */
  private val brokenRows = ConcurrentHashMap<Int, List<Row>>()

  /**
   * Each row is made when it is asked for, as IntelliJ's `VisualLinesIterator` does from the stored
   * wraps: a key press in a large file needs only the ones on the screen.
   */
  val rows: List<Row> =
    object : AbstractList<Row>(), RandomAccess {
      override val size
        get() = rowCount

      override fun get(index: Int): Row {
        if (index !in 0 until rowCount) throw IndexOutOfBoundsException("Row $index of $rowCount")
        val first = firstLineOf(index)
        val breaks = wraps?.get(first) ?: return whole(first)
        return brokenRows.getOrPut(first) { split(whole(first), breaks) }[index - rowOfLine[first]]
      }
    }

  private fun whole(first: Int) =
    folded[first] ?: Row(first, first, listOf(Piece(lineStarts[first], lineEnd(first))))

  /** The first line of [row]: the lines a fold joins have the same [rowOfLine]. */
  private fun firstLineOf(row: Int): Int {
    var low = 0
    var high = lineStarts.size - 1
    while (low < high) {
      val middle = (low + high) / 2
      if (lastRowOfLine[middle] < row) low = middle + 1 else high = middle
    }
    return low
  }

  private fun split(whole: Row, breaks: List<SoftWrap>): List<Row> {
    val wraps = breaks.map { it.copy(offset = it.offset + whole.start) }
    val rows = ArrayList<Row>(wraps.size + 1)
    val only = whole.pieces.singleOrNull()
    if (only != null && only.region == null) {
      // Nearly every line; a list that can grow for each row would take most of the time.
      for (index in 0..wraps.size) {
        val start = if (index == 0) only.start else wraps[index - 1].offset
        val end = if (index == wraps.size) only.end else wraps[index].offset
        rows +=
          Row(
            whole.firstLine,
            whole.lastLine,
            listOf(Piece(start, end)),
            wraps.getOrNull(index - 1),
            endsWithWrap = index < wraps.size,
          )
      }
      return rows
    }
    var pieces = mutableListOf<Piece>()
    var next = 0
    fun endRow() {
      rows +=
        whole.copy(
          pieces = pieces,
          wrap = wraps.getOrNull(next - 1),
          endsWithWrap = next < wraps.size,
        )
      pieces = mutableListOf()
    }
    for (piece in whole.pieces) {
      var start = piece.start
      while (next < wraps.size && wraps[next].offset < piece.end) {
        val offset = wraps[next].offset
        check(piece.region == null || offset == piece.start) { "A soft wrap inside a fold" }
        if (offset > start) pieces += Piece(start, offset)
        endRow()
        next++
        start = offset
      }
      if (start < piece.end || pieces.isEmpty()) pieces += piece.copy(start = start)
    }
    endRow()
    return rows
  }

  private fun lineEnd(line: Int) =
    if (line + 1 < lineStarts.size) lineStarts[line + 1] - 1 else textLength

  private fun lineOf(offset: Int): Int =
    lineStarts
      .binarySearch(offset)
      .let { if (it >= 0) it else -it - 2 }
      .coerceIn(0, lineStarts.size - 1)

  fun rowOfLine(line: Int) = rowOfLine[line.coerceIn(0, lineStarts.size - 1)]

  /** The last row of [line]; the same as [rowOfLine] without soft wraps. */
  fun lastRowOfLine(line: Int) = lastRowOfLine[line.coerceIn(0, lineStarts.size - 1)]

  /**
   * The row [offset] is drawn on. At a soft wrap two rows meet: the one that starts there, or with
   * [beforeWrap] the one that ends there.
   */
  fun visualRowOf(offset: Int, beforeWrap: Boolean = false): Int {
    val line = lineOf(offset)
    var low = rowOfLine(line)
    var high = lastRowOfLine(line)
    while (low < high) {
      val middle = (low + high + 1) / 2
      val start = rows[middle].start
      if (start < offset || start == offset && !beforeWrap) low = middle else high = middle - 1
    }
    return low
  }

  fun lineOfRow(row: Int) = firstLineOf(row.coerceIn(0, rowCount - 1))

  /** True for a line inside a collapsed region that is not the first line of its row. */
  fun isHidden(line: Int) = firstLineOf(rowOfLine(line)) != line

  fun row(row: Int) = rows[row]

  /**
   * A change marker's lines as visual rows: a line hidden in a fold goes to the fold's row, as
   * IntelliJ's `offsetToVisualLine`; an empty range (a deletion) stays empty.
   */
  fun rowRange(range: ChangeLines): ChangeLines {
    val first = rowOfLine(range.line1)
    val last = if (range.isEmpty) first else lastRowOfLine(range.line2 - 1) + 1
    return range.copy(line1 = first, line2 = last)
  }

  fun text(row: Int, text: String) = rows[row].text(text)

  fun columnOf(row: Int, offset: Int) = rows[row].columnOf(offset)

  fun offsetAt(row: Int, column: Int) = rows[row].offsetAt(column)

  /** Whether a caret at [offset] in [row] stands before the soft wrap that ends the row. */
  fun isBeforeWrap(row: Int, offset: Int) = rows[row].endsWithWrap && offset == rows[row].end

  fun placeholderAt(row: Int, column: Int) = rows[row].placeholderAt(column)
}

object Folding {
  /**
   * The expanded states to set when [region] is toggled to [expanded]: regions of its group go with
   * it (IntelliJ's `FoldingGroup`); a `neverExpands` region does not expand.
   */
  fun toggle(regions: List<FoldRegion>, region: FoldRegion, expanded: Boolean): Map<Long, Boolean> {
    val members =
      if (region.groupId == null) listOf(region)
      else regions.filter { it.groupId == region.groupId }
    return members
      .filter { it.expanded != expanded && !(expanded && it.neverExpands) }
      .associate { it.id to expanded }
  }

  /**
   * The collapsed regions a caret at [offset] is inside, to expand: IntelliJ's caret listener
   * expands a folded region the caret moves into.
   */
  fun toExpandForCaret(regions: List<FoldRegion>, offset: Int): Map<Long, Boolean> =
    regions
      .filter { !it.expanded && !it.neverExpands && offset > it.start && offset < it.end }
      .flatMap { toggle(regions, it, true).entries }
      .associate { it.key to it.value }

  /**
   * Where the caret goes once [changes] are applied: the start of the outermost collapsed region
   * the caret is strictly inside, as `FoldingModelImpl.onFoldProcessingEnd` (`offsetToUse =
   * collapsedAtSaved.getStartOffset()`); null when it stays. Without it [toExpandForCaret] would
   * expand the region just collapsed.
   */
  fun caretAfterCollapse(regions: List<FoldRegion>, changes: Map<Long, Boolean>, caret: Int): Int? =
    regions
      .filter { !(changes[it.id] ?: it.expanded) && caret > it.start && caret < it.end }
      .maxByOrNull { it.end - it.start }
      ?.start

  /**
   * Collapse Region (⌘-) at a caret on [line]: the innermost expanded region that holds the line,
   * as `CollapseRegionAction`.
   */
  fun collapseAt(regions: List<FoldRegion>, line: Int, lineOf: (Int) -> Int): Map<Long, Boolean> {
    val region =
      regions
        .filter { it.expanded && lineOf(it.start) <= line && lineOf(it.end) >= line }
        .minByOrNull { it.end - it.start } ?: return emptyMap()
    return toggle(regions, region, false)
  }

  /** Expand Region (⌘=) at a caret on [line]: the collapsed regions that start or end there. */
  fun expandAt(regions: List<FoldRegion>, line: Int, lineOf: (Int) -> Int): Map<Long, Boolean> =
    regions
      .filter { !it.expanded && (lineOf(it.start) == line || lineOf(it.end) == line) }
      .flatMap { toggle(regions, it, true).entries }
      .associate { it.key to it.value }

  /**
   * Toggle Folding at a [caret]: the only region that starts on its line, else the innermost around
   * it, as `ExpandCollapseToggleAction`.
   */
  fun toggleAt(regions: List<FoldRegion>, caret: Int, lineOf: (Int) -> Int): Map<Long, Boolean> {
    val region =
      onlyRegionOfLine(regions, lineOf(caret), lineOf)
        ?: regionsAround(regions, caret).firstOrNull()
        ?: return emptyMap()
    return toggle(regions, region, !region.expanded)
  }

  /**
   * Expand or Collapse Recursively (⌥⌘=, ⌥⌘-) at a [caret]: the caret's region and every one inside
   * it, as `BaseFoldingHandler.getFoldRegionsForCaret`.
   */
  fun recursively(
    regions: List<FoldRegion>,
    caret: Int,
    expanded: Boolean,
    lineOf: (Int) -> Int,
  ): Map<Long, Boolean> {
    val root =
      onlyRegionOfLine(regions, lineOf(caret), lineOf)?.takeIf { expanded || it.expanded }
        ?: regionsAround(regions, caret).firstOrNull { it.expanded != expanded }
        ?: return emptyMap()
    return set(regions, regions.filter { it.start >= root.start && it.end <= root.end }) {
      expanded
    }
  }

  /**
   * Expand to Level 1…5 (the caret's region, [caret] null: Expand All to Level, the whole file):
   * the regions above [level] open and those on it close; deeper ones stay as they are, as
   * `BaseExpandToLevelAction`.
   */
  fun toLevel(
    regions: List<FoldRegion>,
    level: Int,
    caret: Int?,
    lineOf: (Int) -> Int,
  ): Map<Long, Boolean> {
    val root = caret?.let {
      onlyRegionOfLine(regions, lineOf(it), lineOf)
        ?: regionsAround(regions, it).firstOrNull()
        ?: return emptyMap()
    }
    // Inside the root only; its own level is 0. Without a root the outermost regions have level 0.
    val inside =
      if (root == null) regions else regions.filter { it.start >= root.start && it.end <= root.end }
    val parents = ArrayDeque<FoldRegion>()
    val levels = LinkedHashMap<FoldRegion, Int>()
    for (region in inside.sortedWith(compareBy({ it.start }, { -it.end }))) {
      while (parents.isNotEmpty() && region.end > parents.last().end) parents.removeLast()
      levels[region] = parents.size
      parents.addLast(region)
    }
    return set(regions, levels.filterValues { it <= level }.keys) { levels.getValue(it) < level }
  }

  /** `FoldingUtil.findFoldRegionStartingAtLine`: null too when several start on [line]. */
  private fun onlyRegionOfLine(regions: List<FoldRegion>, line: Int, lineOf: (Int) -> Int) =
    regions.singleOrNull {
      lineOf(it.start) == line
    }

  /** `FoldingUtil.getFoldRegionsAtOffset`: the regions around [offset], innermost first. */
  private fun regionsAround(regions: List<FoldRegion>, offset: Int) =
    regions
      .filter { offset >= it.start && offset <= it.end }
      .sortedWith(compareBy({ -it.start }, { it.end }))

  /** Each of [chosen] set in turn with its group; what is that way already is left out. */
  private fun set(
    regions: List<FoldRegion>,
    chosen: Collection<FoldRegion>,
    expanded: (FoldRegion) -> Boolean,
  ): Map<Long, Boolean> {
    val states = regions.associateTo(HashMap()) { it.id to it.expanded }
    val groups = regions.filter { it.groupId != null }.groupBy { it.groupId }
    for (region in chosen) {
      val expand = expanded(region)
      for (member in groups[region.groupId] ?: listOf(region)) if (!(expand && member.neverExpands))
        states[member.id] = expand
    }
    return regions
      .filter { states.getValue(it.id) != it.expanded }
      .associate { it.id to states.getValue(it.id) }
  }

  fun all(regions: List<FoldRegion>, expanded: Boolean): Map<Long, Boolean> =
    regions
      .filter { it.expanded != expanded && !(expanded && it.neverExpands) }
      .associate { it.id to expanded }

  /**
   * The fold anchors by start line, as `EditorGutterComponentImpl.paintFoldingTree` in the new UI:
   * regions over more than one line; the end lines get none (`isFoldingEndingsShown` is off by
   * default). The outermost region wins a line.
   */
  fun anchors(regions: List<FoldRegion>, lineOf: (Int) -> Int): Map<Int, FoldRegion> {
    val result = HashMap<Int, FoldRegion>()
    regions
      .filter { lineOf(it.start) != lineOf(it.end) }
      .sortedByDescending { it.end - it.start }
      .forEach { result.putIfAbsent(lineOf(it.start), it) }
    return result
  }
}
