package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.intellij.diff.util.Side
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.MergeModel
import io.github.safeuq.ideate.client.session.MergeOperation
import io.github.safeuq.ideate.client.session.MergeState
import io.github.safeuq.ideate.client.session.OwnTextEditor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A merge the user is at, kept outside the window that shows it, so that a new connection finds it
 * as it was. [path] is the file; the texts are the file's now, the one both came from, and the one
 * to bring in.
 */
internal class MergeWork(
  val path: String,
  private val left: String,
  private val base: String,
  private val right: String,
  /** What to know before Apply: a line under the title. */
  val note: String? = null,
  /** Why the text couldn't go back by itself: also a line, until the next Apply. */
  failure: String? = null,
  /** The file is gone: Apply creates it again. */
  isDeleted: Boolean = false,
  /** The file's text on disk, where that is known. */
  val onDisk: String? = null,
  /** See [MergeModel]. */
  private val startsMerged: Boolean = false,
) {
  var isDeleted by mutableStateOf(isDeleted)

  /** Null while the texts are being compared. */
  var round by mutableStateOf<MergeRound?>(null)
    private set

  /** The file changed while the user merged: this round has its new text on the left. */
  var isNewRound by mutableStateOf(false)
    private set

  /** Apply is on its way to the backend. */
  var isApplying by mutableStateOf(false)

  /** Why the last Apply, or what came before the window, did nothing. */
  var failure by mutableStateOf(failure)

  suspend fun compare() {
    if (round == null) round = roundOf(left, base, right)
  }

  /**
   * The file has the text [now] instead of the one that was merged: merge the result so far into
   * it.
   */
  suspend fun startAgain(now: String) {
    val before = checkNotNull(round) { "There is no round to go on from" }
    val result = before.editor.session.text
    round = roundOf(now, before.left.text, result)
    isNewRound = true
  }

  /** The file was deleted while the user merged: what is left is the result so far. */
  suspend fun fileDeleted() {
    val before = checkNotNull(round) { "There is no round to go on from" }
    round = roundOf("", "", before.editor.session.text, startsMerged = true)
    isDeleted = true
  }

  private suspend fun roundOf(
    left: String,
    base: String,
    right: String,
    startsMerged: Boolean = this.startsMerged,
  ) = withContext(Dispatchers.Default) { MergeRound(left, base, right, startsMerged) }
}

/** One comparison of three texts and what the user made of it. Compares when made. */
internal class MergeRound(
  left: String,
  base: String,
  right: String,
  startsMerged: Boolean = false,
) {
  val left = DocumentLines.of(left)
  val right = DocumentLines.of(right)
  val leftLines = left.split('\n')
  val rightLines = right.split('\n')
  val model = MergeModel(left, base, right, startsMerged)

  /** Goes up with every change of the result or its carets. */
  var revision by mutableIntStateOf(0)
    private set

  /** Goes up when the result has to show its caret; not 0, for the first change at the start. */
  var caretToShow by mutableIntStateOf(1)
    private set

  /** The text the other two scroll with, 0 to 2: the one last touched, at first the result. */
  var leader by mutableIntStateOf(1)

  val editor = OwnTextEditor(model.state.value.text, edited = model::edit, changed = { revision++ })

  init {
    // `scrollToFirstChange`.
    if (state.changes.isNotEmpty()) show(0)
  }

  /** `doScrollToChange`: the result's caret goes to a change, and the texts with it. */
  private fun show(change: Int) {
    val starts = DocumentLines.of(editor.session.text).starts
    editor.act { moveCaret(starts.getOrElse(state.changes[change].start) { text.length }) }
    leader = 1
    caretToShow++
  }

  /**
   * The change that Next or Previous Difference goes to: from the result's caret to one that is not
   * done (`PrevNextDifferenceIterableBase`). Null without one, which disables the button.
   */
  private fun difference(forward: Boolean): Int? {
    revision
    val waiting = state.changes.indices.filter { !state.changes[it].isResolved }
    val line = DocumentLines.of(editor.session.text).starts.lineOf(editor.session.caret)
    val ranges = waiting.map { state.changes[it].run { start..<end } }
    return DiffGeometry.nextDifference(ranges, line, state.lines.size, forward)?.let(waiting::get)
  }

  fun hasDifference(forward: Boolean) = difference(forward) != null

  /** False when there is none. */
  fun nextDifference(forward: Boolean): Boolean {
    show(difference(forward) ?: return false)
    return true
  }

  /**
   * Many changes at once; then the first one that is left is shown (`applyNonConflictedChanges`).
   */
  fun actOnAll(action: MergeModel.() -> Unit) {
    act(keepsCaret = true, action)
    state.changes.indexOfFirst { !it.isResolved }.takeIf { it >= 0 }?.let(::show)
  }

  val state: MergeState
    get() = model.state.value

  /** Something was chosen or typed (`getContentModified`). */
  val isModified
    get() = model.canUndo

  fun act(keepsCaret: Boolean = false, action: MergeModel.() -> Unit) {
    model.action()
    editor.show(model.state.value.text, keepsCaret)
    revision++
  }

  /** A click on a gutter icon; [withCtrl] settles a conflict with it. */
  fun run(operation: MergeOperation, change: Int, side: Side, withCtrl: Boolean) =
    act(keepsCaret = true) {
      when (operation) {
        MergeOperation.ACCEPT -> accept(change, side, only = withCtrl)
        MergeOperation.IGNORE -> ignore(change, side, both = withCtrl)
        MergeOperation.RESOLVE -> resolve(change)
      }
    }
}
