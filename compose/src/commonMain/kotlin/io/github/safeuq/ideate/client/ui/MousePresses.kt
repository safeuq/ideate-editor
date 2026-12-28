package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.MouseStroke
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf

/**
 * `JBTabsImpl`'s mouse wheel listener: an upright turn over a row of tabs scrolls it sideways. A
 * sideways turn, e.g. of two fingers on a trackpad, is left to [scroll] itself.
 */
internal fun Modifier.wheelScrollsSideways(scroll: ScrollState): Modifier =
  pointerInput(scroll) {
    // Compose's own steps for a turn of 1: `MacOSCocoaConfig`, and Android's scroll factor.
    // shortcut: Linux and Windows scroll by the window's size there; do so once it feels wrong.
    val step = (if (IS_MAC) 10.dp else 64.dp).toPx()
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.first()
        val delta = change.scrollDelta
        if (event.type != PointerEventType.Scroll || delta.x != 0f || delta.y == 0f) continue
        scroll.dispatchRawDelta(delta.y * step)
        change.consume()
      }
    }
  }

/** Counts a mouse's clicks, as AWT does for `MouseEvent.getClickCount`. */
internal class MousePresses {
  /** The last press with its modifiers; null when it wasn't a mouse's. */
  var stroke: MouseStroke? = null
    private set

  private var position = Offset.Zero
  private var time = 0L

  /** Let go at [released]: a click, not the end of a drag. */
  fun isClick(released: Offset, viewConfiguration: ViewConfiguration): Boolean =
    (released - position).getDistance() <= viewConfiguration.touchSlop

  /** [event] is a press; its stroke, or null for a finger. */
  fun pressed(event: PointerEvent, viewConfiguration: ViewConfiguration): MouseStroke? {
    val change = event.changes.first()
    val buttons = event.buttons
    val button =
      when {
        change.type != PointerType.Mouse -> null
        buttons.isForwardPressed -> 5
        buttons.isBackPressed -> 4
        buttons.isTertiaryPressed -> 2
        buttons.isSecondaryPressed -> 3
        buttons.isPrimaryPressed -> 1
        else -> null
      }
    val before = stroke
    val again =
      before != null &&
        before.button == button &&
        // Side buttons have no double click (`patchClickCount`).
        before.button <= 3 &&
        change.uptimeMillis - time <= viewConfiguration.doubleTapTimeoutMillis &&
        (change.position - position).getDistance() <= viewConfiguration.touchSlop
    position = change.position
    time = change.uptimeMillis
    stroke = button?.let {
      MouseStroke(
        it,
        modifiersOf(event.keyboardModifiers),
        if (again) checkNotNull(before).clicks + 1 else 1,
      )
    }
    return stroke
  }
}

/** The wheel turned; in an editor only with a modifier held, else it scrolls. */
internal fun wheelStrokeOf(event: PointerEvent, plain: Boolean = false): MouseStroke? {
  val change = event.changes.first()
  val modifiers = modifiersOf(event.keyboardModifiers)
  if (change.type != PointerType.Mouse || modifiers == 0 && !plain || change.scrollDelta.y == 0f)
    return null
  val button = if (change.scrollDelta.y > 0) MouseStroke.WHEEL_DOWN else MouseStroke.WHEEL_UP
  return MouseStroke(button, modifiers, 1)
}

/**
 * `MouseShortcutPanel`: [onStroke] gets each click when it is let go, up to a double one, and each
 * turn of the wheel at once. Nothing for a finger, whose taps no keymap has.
 */
internal fun Modifier.recordsMouseStrokes(
  doubleClick: Boolean,
  onStroke: (MouseStroke) -> Unit,
): Modifier = composed {
  val currentOnStroke by rememberUpdatedState(onStroke)
  pointerInput(doubleClick) {
    val presses = MousePresses()
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent()
        when (event.type) {
          PointerEventType.Press -> presses.pressed(event, viewConfiguration)
          PointerEventType.Release ->
            presses.stroke?.takeIf { it.clicks <= if (doubleClick) 2 else 1 }?.let(currentOnStroke)
          PointerEventType.Scroll -> wheelStrokeOf(event, plain = true)?.let(currentOnStroke)
          else -> continue
        }
        event.changes.forEach { it.consume() }
      }
    }
  }
}

/**
 * `IdeMouseEventDispatcher.dispatchMouseEvent` for the window: a side button's press and a click of
 * the middle button run their actions wherever no view below took them. [context] is null while
 * nothing may run, e.g. under a dialog.
 *
 * shortcut: the left and right buttons run theirs in the editor only, as rows and buttons act on
 * them without consuming them; add them once those do.
 */
internal fun Modifier.runsMouseShortcuts(context: () -> KeyContext?): Modifier = composed {
  val currentContext by rememberUpdatedState(context)
  pointerInput(Unit) {
    val presses = MousePresses()
    var isTaken = false
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.first()
        val stroke =
          when (event.type) {
            PointerEventType.Press -> {
              isTaken = change.isConsumed
              presses.pressed(event, viewConfiguration)?.takeIf { it.button > 3 }
            }
            PointerEventType.Release ->
              presses.stroke?.takeIf {
                it.button == 2 && presses.isClick(change.position, viewConfiguration)
              }
            else -> null
          }
        if (stroke == null || isTaken || change.isConsumed) continue
        currentContext()?.let { KeymapDispatcher.dispatch(stroke, it) }
      }
    }
  }
}

/** `OpenInRightSplitAction`, one of a list's shortcuts for its row. */
internal const val OPEN_IN_RIGHT_SPLIT = "OpenInRightSplit"

/** Open Tab in New Window, ⇧F4 (`EditSourceInNewWindowAction`). */
internal const val OPEN_IN_NEW_WINDOW = "EditSourceInNewWindow"

/** `FileEditorManagerImpl.getOpenMode` for a key: ⇧F4 opens in a window of its own. */
internal fun opensInNewWindow(event: KeyEvent): Boolean =
  event.type == KeyEventType.KeyDown &&
    keyStrokeOf(event)?.let(KeymapShortcuts::actionIdsFor).orEmpty().contains(OPEN_IN_NEW_WINDOW)

/** `AllIcons.Actions.SplitVertically`. */
internal const val SPLIT_ICON = "expui/general/splitVertically.svg"

/** `FileEditorManagerImpl.getOpenMode` for a key: ⇧Enter opens in the right split. */
internal fun opensInRightSplit(event: KeyEvent): Boolean =
  keyStrokeOf(event)?.let(KeymapShortcuts::actionIdsFor).orEmpty().contains(OPEN_IN_RIGHT_SPLIT)

/**
 * `FileEditorManagerImpl.getOpenMode` for a click: Alt+double click runs [open], and the row below
 * doesn't get that press. After [clicks] 1 already, as
 * `OpenInRightSplitAction.overrideDoubleClickWithOneClick`. Null: the row has nothing to open.
 */
internal fun Modifier.opensInRightSplit(clicks: Int = 2, open: (() -> Unit)?): Modifier = composed {
  val currentOpen by rememberUpdatedState(open)
  pointerInput(clicks) {
    val presses = MousePresses()
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.type != PointerEventType.Press) continue
        val stroke = presses.pressed(event, viewConfiguration) ?: continue
        val action = currentOpen ?: continue
        if (
          stroke.clicks == clicks &&
            OPEN_IN_RIGHT_SPLIT in KeymapShortcuts.mouseActionIds(stroke.copy(clicks = 2))
        ) {
          event.changes.forEach { it.consume() }
          action()
        }
      }
    }
  }
}

/** `CtrlMouseHandler.getCtrlMouseAction`: a click with [modifiers] held would go somewhere. */
internal fun showsLink(modifiers: Int): Boolean =
  modifiers != 0 &&
    KeymapShortcuts.mouseActionIds(MouseStroke(1, modifiers, 1)).count {
      it == "GotoDeclaration" || it == "GotoTypeDeclaration" || it == "GotoImplementation"
    } == 1

internal fun modifiersOf(event: KeyEvent): Int =
  modifiersOf(event.isShiftPressed, event.isCtrlPressed, event.isMetaPressed, event.isAltPressed)

internal fun modifiersOf(modifiers: PointerKeyboardModifiers): Int =
  modifiersOf(
    modifiers.isShiftPressed,
    modifiers.isCtrlPressed,
    modifiers.isMetaPressed,
    modifiers.isAltPressed,
  )

private fun modifiersOf(shift: Boolean, control: Boolean, meta: Boolean, alt: Boolean): Int =
  (if (shift) KeyStrokeText.SHIFT else 0) or
    (if (control) KeyStrokeText.CONTROL else 0) or
    (if (meta) KeyStrokeText.META else 0) or
    (if (alt) KeyStrokeText.ALT else 0)
