package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import io.github.safeuq.ideate.client.session.DiffFolding
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.TextChange
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.ui.terminal.TerminalPlace

/**
 * Where each open file's editor is scrolled to. In IntelliJ that belongs to the file's `Editor`
 * (`ScrollingModelImpl`), one component for as long as its tab is open. Here a view can go and be
 * built anew: a phone turned, an upright phone's bottom window shown instead. So the place is kept
 * outside of [EditorView].
 */
class EditorPlaces {
  private val byPath = mutableMapOf<String, EditorPlace>()
  private val diffs = mutableMapOf<String, DiffPlace>()

  /** The size of the window's text editor when it was last laid out. */
  internal var viewport = IntSize.Zero

  /** The strips on the screen that scroll sideways ([EditorStrips]). */
  internal val strips = mutableListOf<TabRowScroll>()

  internal fun stripScrollsAt(down: Offset, dragX: Float): Boolean = strips.any {
    it.contains(down) && it.canScroll(dragX)
  }

  private val pictures = mutableMapOf<String, PicturePlace>()

  internal fun ofPicture(path: String): PicturePlace = pictures.getOrPut(path) { PicturePlace() }

  private val terminals = mutableMapOf<String, TerminalPlace>()

  internal fun ofTerminal(path: String): TerminalPlace =
    terminals.getOrPut(path) { TerminalPlace() }

  internal fun of(path: String): EditorPlace = byPath.getOrPut(path) { EditorPlace() }

  /** The diff tab at [path] while it shows the sides [sideKeys]; another file starts anew. */
  internal fun ofDiff(path: String, sideKeys: List<String>): DiffPlace =
    diffs[path]?.takeIf { it.sideKeys == sideKeys } ?: DiffPlace(sideKeys).also { diffs[path] = it }

  /**
   * [SidewaysScroll.scrollsAt] for the sides of the diff on the screen; the others have no room.
   */
  internal fun diffScrollsAt(down: Offset, dragX: Float): Boolean =
    diffs.values.any { diff -> diff.scrolls.any { it.scrollsAt(down, dragX) } }

  /**
   * [path] is in this window now and was in [other]'s: with [isCopy] in both, each with its own
   * place from now on (`EditorWindow.split`). A diff, a picture and a terminal only move.
   */
  internal fun takeFrom(other: EditorPlaces, path: String, isCopy: Boolean) {
    if (path in byPath || path in diffs || path in pictures || path in terminals) return
    if (isCopy) {
      other.byPath[path]?.let { byPath[path] = it.copy() }
      return
    }
    other.byPath.remove(path)?.let { byPath[path] = it }
    other.diffs.remove(path)?.let { diffs[path] = it }
    other.pictures.remove(path)?.let { pictures[path] = it }
    other.terminals.remove(path)?.let { terminals[path] = it }
  }

  /** The file [old] has the path [new] now and stays where it is scrolled to. */
  internal fun rename(old: String, new: String) {
    byPath.remove(old)?.let { byPath[new] = it }
    pictures.remove(old)?.let { pictures[new] = it }
  }

  /** Forgets the files that aren't [open] any more. */
  fun keep(open: Set<String>) {
    byPath.keys.retainAll(open)
    diffs.keys.retainAll(open)
    pictures.keys.retainAll(open)
    terminals.keys.retainAll(open)
  }
}

internal class EditorPlace(val listState: LazyListState = LazyListState()) {
  /** The rows [listState] counts in; null before the first layout. */
  var rows: ShownRows? = null

  /** The last `EditorFile.caretToShow` the view scrolled to. */
  var caretShown = 0

  /** The caret offset the view was just scrolled to for [caretShown]; -1 once that is laid out. */
  var caretScrolledTo = -1

  /** The caret the view last followed: focus or a new view alone doesn't scroll to it again. */
  var caretFollowed: FollowedCaret? = null

  /** The heading a link in another file's preview led to, until this file's preview shows it. */
  var headingToShow: String? by mutableStateOf(null)

  /** The find bar of this file, open or not. */
  val find = FindBarState()

  /** The view's top edge in the window. */
  var top by mutableFloatStateOf(0f)

  /** The caret's row, from [top] on; it can be out of view. Null before the first layout. */
  var caretRow: ClosedFloatingPointRange<Float>? by mutableStateOf(null)

  /**
   * The place in the text at the view's top edge, also between two lines' starts while a line is
   * partly out of view (`MarkdownPreviewFileEditor.followEditor`); null before the first layout.
   */
  fun topOffset(): Float? {
    val index = listState.firstVisibleItemIndex
    val offset = listState.firstVisibleItemScrollOffset
    val (visual, mapper) = rows?.let { it.visual to it.mapper } ?: return null
    if (index >= visual.rowCount) return null
    val y = mapper.scrollY(index, offset)
    val row = mapper.yToVisualLine(y).coerceIn(0, visual.rowCount - 1)
    val start = visual.row(row).start
    val next = if (row + 1 < visual.rowCount) visual.row(row + 1).start else start
    val hidden = (y - mapper.visualLineToY(row)).toFloat() / mapper.lineHeight
    return start + hidden.coerceIn(0f, 1f) * (next - start)
  }

  /** For the same file in another window: scrolled the same, and the caret's line in view. */
  fun copy(): EditorPlace {
    val (row, offset) =
      Snapshot.withoutReadObservation {
        listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
      }
    return EditorPlace(LazyListState(row, offset)).also {
      it.rows = rows
      it.caretShown = caretShown
      // No caret is there, so the first one is followed like one that moved.
      it.caretFollowed = FollowedCaret(row = -1, offset = -1, isBeforeWrap = false)
    }
  }
}

/** What the rows were made of when they were last shown. */
internal class ShownRows(
  val text: String,
  val caret: Int,
  val folds: List<FoldRegion>,
  val visual: VisualLines,
  val visions: Map<Int, List<Highlight>>,
  val mapper: EditorCoordinateMapper,
) {
  /** Folds or code vision came, went, opened or closed: more than typing changes by itself. */
  fun hasOtherFoldsOrVisionsThan(other: ShownRows): Boolean =
    folds.collapsed() != other.folds.collapsed() || visions.ids() != other.visions.ids()

  /**
   * Where [newText] differs: from the first to the second offset in [text]. [change] tells it
   * without a comparison when it starts from [text].
   */
  private fun changeTo(newText: String, change: TextChange?): Pair<Int, Int> {
    val made = DocumentLines.changeFrom(text, newText, change)
    return made.start to made.start + made.removedLength
  }

  /**
   * The text changed right at the caret, as typing does (`EditorImpl.beforeChangedUpdate`). A caret
   * that stays at [caretNow] can be in the new part: on a redo the backend's comes before the text.
   */
  fun isChangedAtCaret(newText: String, change: TextChange?, caretNow: Int): Boolean {
    val (start, end) = changeTo(newText, change)
    return caret in start..end ||
      (caret == caretNow && caret in start..end + newText.length - text.length)
  }

  /** Where [offset] is in [newText]; an offset in the changed part goes to its start. */
  fun offsetIn(newText: String, change: TextChange?, offset: Int): Int {
    val (start, end) = changeTo(newText, change)
    return when {
      offset <= start -> offset
      offset >= end -> offset + newText.length - text.length
      else -> start
    }
  }

  private fun List<FoldRegion>.collapsed() = filterNot { it.expanded }.mapTo(HashSet()) { it.id }

  private fun Map<Int, List<Highlight>>.ids() = values.flatten().mapTo(HashSet()) { it.id }
}

internal data class FollowedCaret(val row: Int, val offset: Int, val isBeforeWrap: Boolean)

/** The same for a diff tab, whose viewer IntelliJ also keeps while the tab is open. */
internal class DiffPlace(val sideKeys: List<String>) {
  val listStates = sideKeys.map { LazyListState() }
  val scrolls = sideKeys.map { SidewaysScroll() }

  /** The folds the user opened or closed, or that took their state from the ones before. */
  val foldStates = mutableStateMapOf<Long, Boolean>()
  private var blocks = emptyList<DiffFolds.Block>()
  private var folding: DiffFolding? = null

  fun isExpanded(id: Long): Boolean = foldStates[id] ?: (folding?.isExpanded != false)

  /**
   * New [blocks], e.g. after an edit made another change. Their states come from the old ones
   * ([DiffFolds.carried]), or from the setting when that has changed
   * (`FoldingModelSupport.updateContext`, called before each `install`).
   */
  fun showBlocks(blocks: List<DiffFolds.Block>, folding: DiffFolding?) {
    // "do not rewrite cache by initial state": none while a side's text is missing.
    if (blocks.isEmpty() || (blocks == this.blocks && folding == this.folding)) return
    val states =
      if (folding?.isExpanded == this.folding?.isExpanded)
        DiffFolds.carried(this.blocks, ::isExpanded, blocks)
      else emptyMap()
    foldStates.clear()
    foldStates.putAll(states)
    this.blocks = blocks
    this.folding = folding
  }
}
