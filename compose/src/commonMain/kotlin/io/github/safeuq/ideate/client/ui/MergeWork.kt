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
) {
  /** Null while the texts are being compared. */
  var round by mutableStateOf<MergeRound?>(null)
    private set

  /** The file changed while the user merged: this round has its new text on the left. */
  var isNewRound by mutableStateOf(false)
    private set

  /** Apply is on its way to the backend. */
  var isApplying by mutableStateOf(false)

  /** Why the last Apply did nothing, for a message. */
  var failure by mutableStateOf<String?>(null)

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

  private suspend fun roundOf(left: String, base: String, right: String) =
    withContext(Dispatchers.Default) { MergeRound(left, base, right) }
}

/** One comparison of three texts and what the user made of it. Compares when made. */
internal class MergeRound(left: String, base: String, right: String) {
  val left = DocumentLines.of(left)
  val right = DocumentLines.of(right)
  val leftLines = left.split('\n')
  val rightLines = right.split('\n')
  val model = MergeModel(left, base, right)

  /** Goes up with every change of the result or its carets. */
  var revision by mutableIntStateOf(0)
    private set

  val editor = OwnTextEditor(model.state.value.text, edited = model::edit, changed = { revision++ })

  init {
    // `scrollToFirstChange`.
    model.state.value.changes.firstOrNull()?.let { change ->
      val starts = DocumentLines.of(editor.session.text).starts
      editor.act { moveCaret(starts.getOrElse(change.start) { text.length }) }
    }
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
