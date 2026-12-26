package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxKeyEventType
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import io.github.safeuq.ideate.client.session.LuxDialog
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What the user does in a dialog, on its way to the backend, while some of its buttons may stand
 * elsewhere or behind the arrow ([row]).
 *
 * The backend has the focus, also on a button that is hidden here. Enter, Space and Down are the
 * arrow's then and open its list. Which button has the focus is known only from the painting, so
 * after a key that moves it everything waits until the backend has painted: Tab, Tab, Space typed
 * quickly must not press a button nobody sees.
 */
internal class DialogRowInput(
  private val dialog: LuxDialog,
  private val scope: CoroutineScope,
  private val send: (LxEvent) -> Unit,
) {
  /** The row placed anew; null while the dialog is shown as the backend painted it. */
  var row: DialogRow? = null

  /** Whether the arrow's list is open. */
  val listOpen = mutableStateOf(false)

  /**
   * How far right of its place in the backend the button used last stands, in backend pixels; null
   * for anything outside the row. A list that opens next belongs to it.
   */
  var shift: Float? = null
    private set

  private val waiting = ArrayDeque<LxEvent>()
  private var holding = false

  /**
   * [LuxButtons.paints] when the focus was last sent on: until that changes, it can be anywhere.
   */
  private var focusSentAt: Int? = null

  fun send(event: LxEvent) {
    if (holding) waiting += event else deliver(event)
  }

  /** The arrow's list: a click on [cell] where the backend painted it, unless it's gone by now. */
  fun press(cell: DialogCell) {
    val stillThere =
      dialog.buttons.shown.any { it.button?.copy(focused = false) == cell.copy(focused = false) }
    if (!stillThere || !cell.enabled) return
    val x = cell.bounds.center.x.roundToInt()
    val y = cell.bounds.center.y.roundToInt()
    for (type in
      listOf(LxMouseEventType.Pressed, LxMouseEventType.Released, LxMouseEventType.Clicked)) {
      val held = if (type == LxMouseEventType.Pressed) BUTTON1_DOWN else 0
      send(
        LxMouseEvent(type, x, y, dialog.x + x, dialog.y + y, 1, false, BUTTON1, false, held),
      )
    }
  }

  private fun deliver(event: LxEvent) {
    val focused = dialog.buttons.shown.firstNotNullOfOrNull { it.button?.takeIf { it.focused } }
    val hidden = row?.hidden.orEmpty()
    if (event is LxMouseEvent) shift = shiftAt(Offset(event.x.toFloat(), event.y.toFloat()))
    if (event is LxKeyEvent && hidden.isNotEmpty()) {
      val onHidden = focused != null && hidden.any { it.bounds == focused.bounds }
      if (event.presses() && dialog.buttons.paints == focusSentAt) return
      if (onHidden && (event.presses() || event.keyCode == KEY_DOWN)) {
        if (event.type == LxKeyEventType.Pressed) listOpen.value = true
        return
      }
    }
    if (event is LxKeyEvent) shift = focused?.let { shiftAt(it.bounds.center) }
    val before = dialog.buttons.paints
    send.invoke(event)
    if (event is LxKeyEvent && hidden.isNotEmpty() && event.movesFocus(focused != null))
      holdUntilPainted(before)
  }

  /**
   * shortcut: a backend that paints nothing within [WAIT_MILLIS] gets the rest without Enter and
   * Space, which are lost then; keep them if that ever happens on a slow connection.
   */
  private fun holdUntilPainted(before: Int) {
    holding = true
    focusSentAt = before
    scope.launch {
      withTimeoutOrNull(WAIT_MILLIS) {
        snapshotFlow { dialog.buttons.paints }.first { it != before }
        delay(PAINT_SETTLES_MILLIS)
      }
      holding = false
      while (!holding) deliver(waiting.removeFirstOrNull() ?: break)
    }
  }

  private fun shiftAt(point: Offset): Float? =
    row?.pieces?.firstOrNull { it.source.contains(point) }?.let { it.left - it.source.left }

  /** Enter or Space alone, which press the focused button; one with Ctrl or ⌘ is a shortcut. */
  private fun LxKeyEvent.presses() =
    modifiers and (CTRL or META or ALT) == 0 &&
      if (type == LxKeyEventType.Typed) keyChar == '\n' || keyChar == ' '
      else keyCode == KEY_ENTER || keyCode == ' '.code

  /** Tab; Left and Right go from button to button (`DialogWrapper.focusButton`). */
  private fun LxKeyEvent.movesFocus(fromButton: Boolean) =
    type == LxKeyEventType.Pressed &&
      (keyCode == KEY_TAB || fromButton && (keyCode == KEY_LEFT || keyCode == KEY_RIGHT))
}

private const val WAIT_MILLIS = 1000L

/** The backend may paint the lost and the new focus in two batches. */
private const val PAINT_SETTLES_MILLIS = 100L

private const val KEY_TAB = 9
private const val KEY_LEFT = 37
private const val KEY_RIGHT = 39
private const val KEY_DOWN = 40
