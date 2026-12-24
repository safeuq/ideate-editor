package io.github.safeuq.ideate.client.session

import com.intellij.diff.comparison.ByLineRt
import com.intellij.diff.comparison.CancellationChecker
import com.intellij.diff.comparison.ComparisonMergeUtil
import com.intellij.diff.comparison.ComparisonPolicy
import com.intellij.diff.comparison.DiffTooBigException
import com.intellij.diff.fragments.MergeLineFragment
import com.intellij.diff.tools.util.text.LineOffsetsImpl
import com.intellij.diff.util.MergeConflictType
import com.intellij.diff.util.MergeRange
import com.intellij.diff.util.MergeRangeUtil
import com.intellij.diff.util.Side
import com.intellij.diff.util.ThreeSide
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One change of a merge, as IntelliJ's `TextMergeChange`: its lines in the three texts are
 * [fragment], those in the result [start] until [end].
 */
internal data class MergeChange(
  val type: MergeConflictType,
  val fragment: MergeLineFragment,
  val start: Int,
  val end: Int,
  val resolvedSides: Set<Side> = emptySet(),
  /**
   * One side of a conflict was taken: the other one's arrow appends (`isOnesideAppliedConflict`).
   */
  val oneSideTaken: Boolean = false,
) {
  val isConflict
    get() = type.type == MergeConflictType.Type.CONFLICT

  val isResolved
    get() = resolvedSides.size == 2

  /** Whether [side] still has its arrow and Ignore (`createAcceptOperation`). */
  fun hasActions(side: Side) = type.isChange(side) && side !in resolvedSides

  fun resolved() = copy(resolvedSides = setOf(Side.LEFT, Side.RIGHT))
}

/** The result's [lines] and what became of the [changes], which are in the order of the text. */
internal data class MergeState(val lines: List<String>, val changes: List<MergeChange>) {
  val text: String by lazy { lines.joinToString("\n") }

  val conflictsLeft
    get() = changes.count { it.isConflict && !it.isResolved }

  val changesLeft
    get() = changes.count { !it.isResolved }
}

/**
 * A merge of [left] and [right], which both came out of [base]: IntelliJ's `MergeConflictModel` and
 * `MergeModelBase` without its `Document` and `UndoManager` (docs/plans/merge-window.md). The
 * result starts as [base], and every change waits for an action. Each action is one step for
 * [undo].
 *
 * The comparison runs in the constructor, so make it off the UI thread. After that it belongs to
 * one thread.
 */
internal class MergeModel(
  left: String,
  base: String,
  right: String,
  /** The result starts with the changes of both sides that are no conflict. */
  startsMerged: Boolean = false,
) {
  private val texts = listOf(left, base, right)
  private val textLines = texts.map { it.split('\n') }

  private val mutableState = MutableStateFlow(MergeState(textLines[1], compared()))
  val state: StateFlow<MergeState> = mutableState.asStateFlow()

  private val start = state.value
  private val undoStates = ArrayDeque<MergeState>()
  private val redoStates = ArrayDeque<MergeState>()
  /** The offset behind the last letter typed: one typed there belongs to the same step. */
  private var typedUntil: Int? = null

  init {
    if (startsMerged)
      mutableState.value =
        start.changes.indices.fold(start) { state, index ->
          if (start.changes[index].isConflict) state else state.settled(index, ThreeSide.BASE)
        }
  }

  val canUndo
    get() = undoStates.isNotEmpty()

  val canRedo
    get() = redoStates.isNotEmpty()

  /** `MergeDiffBuilder.rediff`. */
  private fun compared(): List<MergeChange> {
    val (left, base, right) = textLines
    val ranges =
      try {
        ByLineRt.merge(left, base, right, ComparisonPolicy.DEFAULT, CancellationChecker.EMPTY)
      } catch (_: DiffTooBigException) {
        listOf(MergeRange(0, left.size, 0, base.size, 0, right.size))
      }
    val offsets = texts.map { LineOffsetsImpl.create(it) }
    return ByLineRt.convertIntoMergeLineFragments(ranges).map {
      MergeChange(
        MergeRangeUtil.getLineMergeType(it, texts, offsets, ComparisonPolicy.DEFAULT),
        it,
        it.getStartLine(ThreeSide.BASE),
        it.getEndLine(ThreeSide.BASE),
      )
    }
  }

  /**
   * The arrow of [side] (`replaceChange`): its lines replace the result's, or go behind the other
   * side's when that one was taken before. With [only] (Ctrl-click) a conflict is done with it.
   */
  fun accept(index: Int, side: Side, only: Boolean = false) = step {
    it.accepted(index, side, only)
  }

  /** The cross of [side] (`ignoreChange`); with [both] (Ctrl-click) for a conflict's two sides. */
  fun ignore(index: Int, side: Side, both: Boolean = false) = step {
    val change = it.changes[index]
    val ignored =
      if (!change.isConflict || both) change.resolved()
      else change.copy(resolvedSides = change.resolvedSides + side)
    it.with(index, ignored)
  }

  /** Whether the magic wand can settle this conflict (`canResolveChangeAutomatically`). */
  fun canResolve(index: Int): Boolean =
    state.value.changes[index].isConflict && state.value.canSettle(index, ThreeSide.BASE)

  /** The magic wand of one conflict. */
  fun resolve(index: Int) = step { it.settled(index, ThreeSide.BASE) }

  /** Whether [applyNonConflicting] of [side] would do something (`hasNonConflictedChanges`). */
  fun hasNonConflicting(side: ThreeSide): Boolean =
    state.value.run { changes.indices.any { !changes[it].isConflict && canSettle(it, side) } }

  /** Takes the changes of [side] that are no conflict; BASE stands for both sides. */
  fun applyNonConflicting(side: ThreeSide) = step { before ->
    before.changes.indices.fold(before) { state, index ->
      if (state.changes[index].isConflict) state else state.settled(index, side)
    }
  }

  /** Whether [resolveAll] would do something (`hasAutoResolvableConflictedChanges`). */
  val canResolveAny
    get() = state.value.run { changes.indices.any { canSettle(it, ThreeSide.BASE) } }

  /** The toolbar's magic wand: all that needs no decision (`resolveAllChangesAutomatically`). */
  fun resolveAll() = step { before ->
    before.changes.indices.fold(before) { state, index -> state.settled(index, ThreeSide.BASE) }
  }

  /**
   * Every change that is done gets its lines of [base] back and waits again
   * (`MergeThreesideViewer.resetChanges`); what was typed elsewhere stays.
   */
  fun reset() = step { before ->
    before.changes.indices.fold(before) { state, index ->
      val change = state.changes[index]
      if (!change.isResolved) return@fold state
      val fragment = change.fragment
      val after =
        state.replaced(
          index,
          textLines[1].subList(
            fragment.getStartLine(ThreeSide.BASE),
            fragment.getEndLine(ThreeSide.BASE),
          ),
        )
      after.with(
        index,
        after.changes[index].copy(resolvedSides = emptySet(), oneSideTaken = false),
      )
    }
  }

  /** Accept Left or Accept Right: the whole text of [side] (`acceptRevisionForSide`). */
  fun acceptAll(side: Side) = step {
    start.changes.indices.fold(start) { state, index -> state.accepted(index, side, only = true) }
  }

  /**
   * The edits of one action in the result, each in the text the one before left
   * (`processDocumentChange`). Letters typed one behind the other are one step for [undo].
   */
  fun edit(edits: List<OwnEdit>) {
    val before = state.value
    val after = edits.fold(before) { state, edit -> state.edited(edit) }
    val typed =
      edits.singleOrNull()?.takeIf {
        it.removedLength == 0 && it.inserted.length == 1 && it.inserted != "\n"
      }
    if (typed != null && typedUntil == typed.offset) mutableState.value = after else step { after }
    typedUntil = typed?.let { it.offset + 1 }
  }

  fun undo() = move(undoStates, redoStates)

  fun redo() = move(redoStates, undoStates)

  private fun move(from: ArrayDeque<MergeState>, to: ArrayDeque<MergeState>) {
    val next = from.removeLastOrNull() ?: return
    to += state.value
    mutableState.value = next
    typedUntil = null
  }

  private fun step(change: (MergeState) -> MergeState) {
    val before = state.value
    val after = change(before)
    typedUntil = null
    if (after == before) return
    undoStates += before
    redoStates.clear()
    mutableState.value = after
  }

  private fun MergeState.with(index: Int, change: MergeChange) =
    copy(changes = changes.toMutableList().also { it[index] = change })

  private fun MergeState.accepted(index: Int, side: Side, only: Boolean): MergeState {
    val change = changes[index]
    if (side in change.resolvedSides) return this
    if (!change.type.isChange(side)) return with(index, change.resolved())
    val from = side.select(ThreeSide.LEFT, ThreeSide.RIGHT)
    val other = side.select(ThreeSide.RIGHT, ThreeSide.LEFT)
    val fragment = change.fragment
    val taken =
      side
        .select(textLines[0], textLines[2])
        .subList(fragment.getStartLine(from), fragment.getEndLine(from))
    val kept = if (change.oneSideTaken) lines.subList(change.start, change.end) else emptyList()
    val after = replaced(index, kept + taken)
    val done =
      !change.isConflict || only || fragment.getStartLine(other) == fragment.getEndLine(other)
    return after.with(
      index,
      after.changes[index].let {
        if (done) it.resolved()
        else it.copy(resolvedSides = it.resolvedSides + side, oneSideTaken = true)
      },
    )
  }

  /**
   * The change's lines become [content] and the later changes move. IntelliJ finds the new places
   * from the document's event, where deleting the text's first lines puts the change one line too
   * low (`updateRangeOnModification`), so that the other side is appended in the wrong place.
   */
  private fun MergeState.replaced(index: Int, content: List<String>): MergeState {
    val (_, _, start, end) = changes[index]
    val moved = content.size - (end - start)
    return MergeState(
      lines.subList(0, start) + content + lines.subList(end, lines.size),
      changes.mapIndexed { at, change ->
        when {
          at < index -> change
          at == index -> change.copy(end = start + content.size)
          else -> change.copy(start = change.start + moved, end = change.end + moved)
        }
      },
    )
  }

  private fun MergeState.canSettle(index: Int, side: ThreeSide): Boolean {
    val change = changes[index]
    val untouched =
      lines.subList(change.start, change.end) ==
        textLines[1].subList(
          change.fragment.getStartLine(ThreeSide.BASE),
          change.fragment.getEndLine(ThreeSide.BASE),
        )
    return untouched &&
      if (change.isConflict)
        side == ThreeSide.BASE && change.type.canBeResolved() && change.resolvedSides.isEmpty()
      else !change.isResolved && change.type.isChange(side)
  }

  /** `resolveChangeAutomatically`; this state when the change needs a decision. */
  private fun MergeState.settled(index: Int, side: ThreeSide): MergeState {
    if (!canSettle(index, side)) return this
    val change = changes[index]
    if (!change.isConflict) {
      val both = if (change.type.isChange(Side.LEFT)) Side.LEFT else Side.RIGHT
      return accepted(index, side.select(Side.LEFT, both, Side.RIGHT), only = false)
    }
    val (left, base, right) =
      ThreeSide.map { at ->
        at
          .select(textLines[0], textLines[1], textLines[2])
          .subList(change.fragment.getStartLine(at), change.fragment.getEndLine(at))
          .joinToString("\n")
      }
    val content = ComparisonMergeUtil.tryResolveConflict(left, base, right) ?: return this
    val after = replaced(index, if (content.isEmpty()) emptyList() else content.split("\n"))
    return after.with(index, after.changes[index].resolved())
  }

  // shortcut: every key press splits the whole text; use DocumentLines when large files are slow.
  private fun MergeState.edited(edit: OwnEdit): MergeState {
    val (offset, removedLength, inserted) = edit
    require(offset >= 0 && removedLength >= 0 && offset + removedLength <= text.length) {
      "The edit at $offset, -$removedLength, is outside the text of ${text.length}"
    }
    val removed = text.substring(offset, offset + removedLength)
    val first = text.lineBreaks(0, offset)
    val last = first + removed.lineBreaks(0, removedLength) + 1
    val shift = inserted.lineBreaks(0, inserted.length) - (last - first - 1)
    return MergeState(
      text.replaceRange(offset, offset + removedLength, inserted).split('\n'),
      changes.map { change ->
        val (start, end) = movedRange(change.start, change.end, first, last, shift)
        change.copy(start = start, end = end)
      },
    )
  }

  private fun String.lineBreaks(from: Int, to: Int) = (from until to).count { this[it] == '\n' }

  /**
   * Where the lines [start] until [end] are after the lines [first] until [last] became [shift]
   * more (`DiffUtil.updateRangeOnModification`).
   */
  private fun movedRange(start: Int, end: Int, first: Int, last: Int, shift: Int): Pair<Int, Int> =
    when {
      end <= first -> start to end
      start >= last -> start + shift to end + shift
      start <= first && end >= last -> start to end + shift
      // The edit goes over the range's edge: what is left of it outside the edit.
      start >= first && end <= last -> last + shift to last + shift
      start < first -> start to first
      else -> last + shift to end + shift
    }
}
