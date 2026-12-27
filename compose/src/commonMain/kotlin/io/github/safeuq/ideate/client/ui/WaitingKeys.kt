package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.safeuq.ideate.client.session.DocumentLines
import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.session.InputOrder
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.session.WaitingKey
import io.github.safeuq.ideate.client.session.copiedRanges
import io.github.safeuq.ideate.client.session.copiedText

private const val SELECTING = "WithSelection"
private const val OTHER_HUMPS = "InDifferentHumpsMode"
private val EDITS = setOf("\$Cut", "\$Paste", "EditorPasteSimple")
private val MOVES =
  setOf(
    "EditorLeft",
    "EditorRight",
    "EditorUp",
    "EditorDown",
    "EditorPageUp",
    "EditorPageDown",
    "EditorMoveToPageTop",
    "EditorMoveToPageBottom",
    "EditorLineStart",
    "EditorLineEnd",
    "EditorNextWord",
    "EditorPreviousWord",
    "EditorTextStart",
    "EditorTextEnd",
    "EditorSwapSelectionBoundaries",
  )

/** The actions that start from the carets or the text on the screen ([InputOrder]). */
internal fun needsDrawnText(actionId: String) =
  actionId in EDITS ||
    actionId == "\$Copy" ||
    actionId == "\$SelectAll" ||
    moveOf(actionId) in MOVES

private fun moveOf(actionId: String) = actionId.removeSuffix(SELECTING).removeSuffix(OTHER_HUMPS)

/** Runs the keys that wait for [latest], the view of a file with [changes], once it is drawn. */
@Composable
internal fun WaitingKeys(order: InputOrder, latest: EditorLatest, changes: Int) {
  // Read here, so that a new one composes this again.
  order.toDraw
  SideEffect { order.drawn(latest, changes) { latest.perform(it) } }
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  DisposableEffect(order, latest, lifecycle) {
    val observer = LifecycleEventObserver { _, event ->
      // In the background nothing is drawn, and the letters have to be in the file by then.
      if (event == Lifecycle.Event.ON_PAUSE) order.stopsDrawing(latest)
    }
    lifecycle.addObserver(observer)
    onDispose {
      lifecycle.removeObserver(observer)
      order.stopsDrawing(latest)
    }
  }
}

/** Whether [actionId] waits; in a view that isn't drawn it runs at once on the newest text. */
internal fun waitsForText(
  order: InputOrder,
  latest: EditorLatest,
  actionId: String,
  lifecycle: Lifecycle,
  actions: EditorActions,
  clipboard: ClipboardManager,
  camelWords: Boolean,
  smartHome: Boolean,
): Boolean {
  if (!needsDrawnText(actionId) || !latest.file.editable) return false
  val key =
    WaitingKey(actionId, latest, latest.file.path, edits = actionId in EDITS) { newest ->
      performWithoutRows(actionId, newest, actions, clipboard, camelWords, smartHome)
    }
  if (!order.waits(key, latest.file)) return false
  if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) order.stopsDrawing(latest)
  return true
}

private fun performWithoutRows(
  actionId: String,
  file: EditorFile,
  actions: EditorActions,
  clipboard: ClipboardManager,
  camelWords: Boolean,
  smartHome: Boolean,
) {
  fun copy() {
    val text = copiedText(file.text, file.movedCarets(actions)).ifEmpty { null } ?: return
    clipboard.setText(AnnotatedString(text))
    actions.copied(text)
  }
  fun pasted() = clipboard.getText()?.text?.ifEmpty { null }
  when (actionId) {
    "\$Copy" -> copy()
    "\$Cut" -> {
      copy()
      if (actions.moveCarets != null) actions.cutAtCarets()
      else {
        val range = copiedRanges(file.text, listOf(file.primaryCaret)).values.single()
        if (range.isEmpty()) return
        actions.moveCaret(range.last + 1, range.first, file)
        actions.key(EditorKey.BACKSPACE)
      }
    }
    "\$Paste" -> pasted()?.let(actions.paste)
    "EditorPasteSimple" -> pasted()?.let(actions.pasteSimple)
    "\$SelectAll" -> actions.moveCaret(file.text.length, 0, file)
    else -> {
      val moved =
        file.movedCarets(actions).map {
          movedWithoutRows(actionId, file, it, camelWords, smartHome)
        }
      val moveCarets = actions.moveCarets
      if (moveCarets != null) moveCarets(moved, file)
      else moved.single().let { actions.moveCaret(it.offset, it.anchor, file) }
    }
  }
}

/**
 * Where the key [actionId] takes [caret] in a file that no view draws, so without inline hints.
 *
 * shortcut: soft wraps count as none, and the page keys, which go by the height of the view, leave
 * the caret where it is. Keep the last view's wraps here when someone misses them.
 */
internal fun movedWithoutRows(
  actionId: String,
  file: EditorFile,
  caret: EditorCaret,
  camelWords: Boolean,
  smartHome: Boolean,
): EditorCaret {
  val text = file.text
  val offset = caret.offset
  val extend = actionId.endsWith(SELECTING)
  if (actionId == "EditorSwapSelectionBoundaries")
    return swappedCaret(offset, caret.selectionStart, caret.selectionEnd)?.let {
      caret.copy(offset = it)
    } ?: caret
  val lines = DocumentLines.of(text)
  val visual = VisualLines(lines.starts, text.length, file.foldRegions)
  fun side(right: Boolean) =
    leftRightTarget(offset, caret.selectionStart, caret.selectionEnd, right).takeIf { !extend }
      ?: sideMove(visual, offset, beforeWrap = false, right).offset
  fun vertical(upward: Boolean): Int {
    val start = if (extend) offset else caret.selectionStart
    val end = if (extend) offset else caret.selectionEnd
    val column = visual.columnOf(visual.visualRowOf(offset), offset).toFloat()
    return verticalArrowTarget(visual, text.length, offset, start, end, column, upward).offset
  }
  fun word(forward: Boolean) =
    wordMoveTarget(text, offset, camelWords != (OTHER_HUMPS in actionId), file.foldRegions, forward)
  val target =
    when (moveOf(actionId)) {
      "EditorLeft" -> side(right = false)
      "EditorRight" -> side(right = true)
      "EditorUp" -> vertical(upward = true)
      "EditorDown" -> vertical(upward = false)
      "EditorNextWord" -> word(forward = true)
      "EditorPreviousWord" -> word(forward = false)
      "EditorTextStart" -> 0
      "EditorTextEnd" -> text.length
      "EditorLineStart" -> {
        val line = lines.lineOf(offset)
        val lineText = { index: Int -> text.substring(lines.starts[index], lines.end(index)) }
        lines.starts[line] + homeColumn(lineText, line, offset - lines.starts[line], smartHome)
      }
      "EditorLineEnd" -> {
        val lineStartOf = { at: Int -> lines.starts[lines.lineOf(at)] }
        lineEndMove(visual, text, lineStartOf, visual.visualRowOf(offset), offset).offset
      }
      else -> return caret
    }.coerceIn(0, text.length)
  val anchor = if (extend) caret.anchor else target
  return EditorCaret(caret.id, target, minOf(anchor, target), maxOf(anchor, target))
}
