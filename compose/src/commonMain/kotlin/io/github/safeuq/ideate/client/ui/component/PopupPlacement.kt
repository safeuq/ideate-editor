package io.github.safeuq.ideate.client.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/**
 * Shows the app's menus and popups (docs/intellij-look.md section 24). The default is Compose's
 * [Popup], inside the window (Android, tests). The desktop gives each popup its own window, as
 * IntelliJ does, so a menu can go past the window's edge; [PopupPositionProvider]s then get the
 * screen as their `windowSize`, so "keep inside the window" means "keep inside the screen" there.
 */
interface PopupHost {
  /** Whether a [PopupFrame] is honoured: only a popup in a window of its own can be moved. */
  val framesPopups: Boolean
    get() = false

  @Composable
  fun Show(
    position: PopupPositionProvider,
    onDismissRequest: (() -> Unit)?,
    focusable: Boolean,
    frame: PopupFrame?,
    content: @Composable () -> Unit,
  )

  /**
   * [content] of a window, or of a layer in one (a `Popup`, a `Dialog`), with buttons that open
   * popups: a press on a button whose popup is open closes that popup and is not a click. Compose's
   * own popups do that without help.
   */
  @Composable fun Content(content: @Composable () -> Unit) = content()
}

/**
 * A popup the user can resize, and pin (`ComponentPopupBuilder.setResizable`, `setMovable`,
 * `setCancelOnClickOutside`). While [pinned] it stays open when it loses the focus and moves by its
 * title, the upper [titleHeight]; unpinned again it goes back to its anchor. A [movable] popup
 * moves by its title while unpinned too. [size] is the size it opens with, [minimum] when null;
 * [onResized] gets the size after each drag.
 */
class PopupFrame(
  val pinned: Boolean,
  val titleHeight: Dp,
  val minimum: DpSize,
  val size: DpSize?,
  val movable: Boolean = pinned,
  val onResized: (DpSize) -> Unit,
)

/** A place that leaves only [mostHeight] px for a popup, which gets lower when it is higher. */
interface RoomLimit {
  fun mostHeight(anchorBounds: IntRect, windowSize: IntSize): Int
}

/** Compose's own popup, drawn inside the window. */
object WindowLayerPopupHost : PopupHost {
  @Composable
  override fun Show(
    position: PopupPositionProvider,
    onDismissRequest: (() -> Unit)?,
    focusable: Boolean,
    frame: PopupFrame?,
    content: @Composable () -> Unit,
  ) = Popup(position, onDismissRequest, PopupProperties(focusable = focusable), content)
}

val LocalPopupHost = staticCompositionLocalOf<PopupHost> { WindowLayerPopupHost }

/** A popup through [LocalPopupHost]; use it instead of [Popup] for the app's menus and popups. */
@Composable
fun AppPopup(
  position: PopupPositionProvider,
  onDismissRequest: (() -> Unit)? = null,
  focusable: Boolean = true,
  frame: PopupFrame? = null,
  content: @Composable () -> Unit,
) = LocalPopupHost.current.Show(position, onDismissRequest, focusable, frame, content)

/** A focusable popup drawn inside the window on every platform, with [AppPopup]s of its own. */
@Composable
fun LayerPopup(
  position: PopupPositionProvider,
  onDismissRequest: () -> Unit,
  content: @Composable () -> Unit,
) =
  Popup(position, onDismissRequest, PopupProperties(focusable = true)) {
    LocalPopupHost.current.Content(content)
  }

/**
 * [x], [y] moved so a popup of [size] stays inside this area (its top left wins if it can't fit).
 */
internal fun IntSize.keep(x: Int, y: Int, size: IntSize) =
  IntOffset(
    x.coerceIn(0, maxOf(0, width - size.width)),
    y.coerceIn(0, maxOf(0, height - size.height)),
  )

/**
 * A popup at [offset] from its parent's top left (e.g. under the caret line). With no room below it
 * goes above, [flipBy] px higher than its own top (the caret line's height), and with no room there
 * either it stays below, moved up to the window's bottom edge
 * (`AbstractPopup.getLocationAboveEditorLineIfPopupIsClippedAtTheBottom`).
 */
class PopupPlacement(
  private val offset: IntOffset,
  private val flipBy: Int,
  /**
   * Above [offset] first (its bottom at [offset]), under the line ([flipBy] lower) only with no
   * room above: IntelliJ's Parameter Info hint.
   */
  private val above: Boolean = false,
  /** The button that opens it, px in the window, if one does (as [DropDownPosition.button]). */
  val button: IntRect? = null,
) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val x = anchorBounds.left + offset.x
    var y = anchorBounds.top + offset.y
    if (above) {
      y -= popupContentSize.height
      if (y < 0) y += popupContentSize.height + flipBy
    } else if (y + popupContentSize.height > windowSize.height) {
      val yAbove = y - flipBy - popupContentSize.height
      if (yAbove >= 0) y = yAbove
    }
    return windowSize.keep(x, y, popupContentSize)
  }
}

/**
 * A left press without Shift, Ctrl, Alt or Meta, or a finger's: only this one closes the popup of
 * the button it is on without being a click
 * (`StackingPopupDispatcherImpl.needStopFurtherEventProcessing`).
 */
fun isPlainPress(event: PointerEvent): Boolean {
  val keys = event.keyboardModifiers
  val buttons = event.buttons
  return !(buttons.isSecondaryPressed || buttons.isTertiaryPressed) &&
    !(keys.isShiftPressed || keys.isCtrlPressed || keys.isAltPressed || keys.isMetaPressed)
}
