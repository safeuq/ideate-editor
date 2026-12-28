package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.TextDrop
import io.github.safeuq.ideate.client.session.TextDropBetween
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.theme.editorShown

/** An editor whose selected text the mouse drags, or that such text is dropped in. */
internal class SelectionDrag(
  /** The file as it is now: the text can change during the drag. */
  val file: () -> EditorFile,
  /** The editor's corner in the window, in px. */
  val origin: () -> Offset,
  /** The pointer's place in the text, null outside it. */
  val offsetAt: (Offset) -> Int?,
  val focus: () -> Unit,
  /** Null where the text can't be changed. */
  val drop: ((TextDrop) -> Unit)?,
  /** For text of another file; null as [drop]. */
  val dropFrom: ((TextDropBetween) -> Unit)?,
) {
  val canDrag: Boolean
    get() = file().let { it.otherCarets.isEmpty() && it.selectionStart < it.selectionEnd }

  /** What letting this text go at [position] of [target] does, null for nothing. */
  fun dropAt(target: SelectionDrag, position: Offset, copies: Boolean): (() -> Unit)? {
    if (!canDrag) return null
    val file = file()
    val into = target.file()
    val to = target.offsetAt(position) ?: return null
    if (into.path != file.path) {
      val dropFrom = target.dropFrom ?: return null
      return { dropFrom(TextDropBetween(file, into, to, copies)) }
    }
    val dropHere = target.drop ?: return null
    // The other half of a split can draw the last letter a moment later.
    if (into.text != file.text) return null
    val drop = TextDrop(file.text, file.selectionStart, file.selectionEnd, to, copies)
    return if (drop.changes) ({ dropHere(drop) }) else null
  }
}

/** While this editor shows, text can be dragged from [selection] and dropped there. */
@Composable
internal fun InlineValueLinks.TakesDrops(selection: SelectionDrag) {
  val drag = watchDrag ?: return
  this.selection = selection
  DisposableEffect(this, drag) {
    drag.editors += this@TakesDrops
    onDispose { drag.editors -= this@TakesDrops }
  }
}

/** The other editors in the same window of the system, where positions can be compared. */
private fun InlineValueLinks.otherEditors(): List<InlineValueLinks> =
  watchDrag?.editors.orEmpty().filter { it !== this && it.window === window }

/**
 * `EditorImpl.runMouseDraggedCommand`: from a press in the selection the mouse drags the text, also
 * to another editor in the window; false when it is to select. With "Move code fragments with
 * drag-and-drop" off it always selects.
 *
 * shortcut: the text doesn't scroll by itself at the editor's edge, only by the wheel; when long
 * files need it. No drop in another window of the system; when positions on the screen are known.
 */
internal suspend fun AwaitPointerEventScope.dragsSelection(
  links: InlineValueLinks,
  down: PointerInputChange,
): Boolean {
  val drag = links.watchDrag ?: return false
  val selection = links.selection ?: return false
  val file = selection.file()
  val pressed = selection.offsetAt(down.position) ?: return false
  if (!editorShown.dragAndDrop || pressed !in file.selectionStart until file.selectionEnd)
    return false
  if (drag.target == null && (selection.drop == null || !selection.canDrag)) return false
  val text = file.text.substring(file.selectionStart, file.selectionEnd)
  val origin = selection.origin()
  // The editor under the pointer, and the pointer in it.
  fun editorAt(position: Offset): Pair<InlineValueLinks, Offset> =
    links.otherEditors().firstNotNullOfOrNull { other ->
      other.selection
        ?.let { origin + position - it.origin() }
        ?.takeIf { other.selection?.offsetAt(it) != null }
        ?.let { other to it }
    } ?: (links to position)
  fun dropAt(over: Pair<InlineValueLinks, Offset>, modifiers: PointerKeyboardModifiers) =
    over.first.selection?.let { selection.dropAt(it, over.second, copiesText(modifiers)) }
  followToWatches(
    drag,
    down,
    { origin + it },
    over = { position ->
      drag.overEditor =
        editorAt(position).takeIf {
          drag.reached == null && dropAt(it, currentEvent.keyboardModifiers) != null
        }
    },
    dropped = { position, modifiers ->
      val over = editorAt(position)
      dropAt(over, modifiers)?.let { drop ->
        if (over.first !== links) over.first.selection?.focus?.invoke()
        drop()
      }
    },
  ) {
    // Escape comes to the editor then.
    selection.focus()
    WatchDrag.Dragged(text, iconPath = null, own = null) { it.add(text) }
  }
  return true
}

/** `UIUtil.isControlKeyDown`, and on a Mac ⌥, with which the system copies. */
internal fun copiesText(modifiers: PointerKeyboardModifiers, isMac: Boolean = IS_MAC): Boolean =
  if (isMac) modifiers.isMetaPressed || modifiers.isAltPressed else modifiers.isCtrlPressed

/** Only a plain press, or one with IntelliJ's key for a copy; the others select or add carets. */
internal fun startsTextDrag(modifiers: PointerKeyboardModifiers): Boolean =
  modifiersOf(modifiers).let {
    it == 0 || it == if (IS_MAC) KeyStrokeText.META else KeyStrokeText.CONTROL
  }

/** Escape ends a drag without a drop; true when it did. */
internal fun InlineValueLinks.cancelsDrag(event: KeyEvent): Boolean {
  val drag = watchDrag?.takeIf { it.dragged != null } ?: return false
  if (event.key != Key.Escape || event.type != KeyEventType.KeyDown) return false
  drag.dragged = null
  drag.overEditor = null
  return true
}

/** The caret where the dragged text would go; [placeOf] gives its top left corner in px. */
@Composable
internal fun InlineValueLinks.DropCaret(
  height: Float,
  color: Color,
  placeOf: (Offset) -> Offset?,
) {
  val (editor, pointer) = watchDrag?.overEditor ?: return
  val place = placeOf(pointer)?.takeIf { editor === this } ?: return
  val heightInDp: Dp = with(LocalDensity.current) { height.toDp() }
  Box(
    Modifier.offset { place.round() }
      .testTag("drop caret")
      .size(CARET_WIDTH.dp, heightInDp)
      .background(color),
  )
}

/** `EditorSettingsExternalizable`'s default line cursor width. */
private const val CARET_WIDTH = 2
