package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import com.jetbrains.rd.ide.model.KeyStrokeModel
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxKeyEventType
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.SavedLayout
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf

/**
 * IntelliJ's actions on the tool window in use, frontend actions in JetBrains Client: the menu
 * Window | Active Tool Window. ClientScreen runs them.
 */
internal enum class ToolWindowAction(val actionId: String) {
  /** `HideToolWindowAction` */
  HIDE_ACTIVE("HideActiveWindow"),
  /** `HideAllToolWindowsAction` */
  HIDE_ALL("HideAllWindows"),
  /** `JumpToLastWindowAction` */
  JUMP_TO_LAST("JumpToLastWindow"),
  /** `MaximizeToolWindowAction` */
  MAXIMIZE("MaximizeToolWindow"),
  RESIZE_LEFT("ResizeToolWindowLeft"),
  RESIZE_RIGHT("ResizeToolWindowRight"),
  RESIZE_UP("ResizeToolWindowUp"),
  RESIZE_DOWN("ResizeToolWindowDown");

  /** Disabled without a tool window that has the focus. */
  val needsWindow: Boolean
    get() = this >= MAXIMIZE

  /**
   * Whether this makes a window on [side] larger, as `ResizeToolWindowAction.stretch`: "Stretch to
   * Left" makes the left window smaller and the right one larger. Null: disabled there, e.g. to the
   * top for a window at the side.
   */
  fun grows(side: Side): Boolean? =
    when (this) {
      RESIZE_LEFT -> if (side == Side.BOTTOM) null else side == Side.RIGHT
      RESIZE_RIGHT -> if (side == Side.BOTTOM) null else side == Side.LEFT
      RESIZE_UP -> true.takeIf { side == Side.BOTTOM }
      RESIZE_DOWN -> false.takeIf { side == Side.BOTTOM }
      else -> null
    }

  companion object {
    fun of(actionId: String) = entries.firstOrNull { it.actionId == actionId }
  }
}

/**
 * The actions of the Resize group that work on a window on [side] (`ResizeToolWindowAction.update`,
 * `MaximizeToolWindowAction.update`), by id; with the text where it is another one now.
 */
internal fun resizeActions(side: Side, maximized: Boolean): Map<String, String?> =
  ToolWindowAction.entries.filter { it.grows(side) != null }.associate { it.actionId to null } +
    (ToolWindowAction.MAXIMIZE.actionId to
      if (maximized) IdeateBundle.message("toolwindow.resize.restore") else null)

/** `ToolWindowManagerEx.layoutToRestoreLater`: the open windows, their places and the sizes. */
internal class HiddenLayout(
  val open: List<ToolWindow>,
  val buttonsLayout: SavedLayout?,
  val weights: PaneWeights,
)

/** Whether [event] presses the keymap's `FocusEditor`, Escape in IntelliJ's keymaps. */
internal fun isFocusEditorKey(event: KeyEvent): Boolean =
  event.type == KeyEventType.KeyDown && keyStrokeOf(event)?.let(::isFocusEditorKey) == true

private fun isFocusEditorKey(stroke: KeyStrokeModel): Boolean =
  "FocusEditor" in KeymapShortcuts.actionIdsFor(stroke)

/** The same for a key a painted panel sent back; both sides use the bits of `InputEvent`. */
internal fun isFocusEditorKey(event: LxKeyEvent): Boolean =
  event.type == LxKeyEventType.Pressed &&
    isFocusEditorKey(
      KeyStrokeModel(KeyStrokeText.UNDEFINED_CHAR, event.keyCode, event.modifiers, false),
    )
