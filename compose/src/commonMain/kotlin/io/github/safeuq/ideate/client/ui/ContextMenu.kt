package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.jetbrains.rd.ide.model.KeyStrokeModel
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.Menu
import io.github.safeuq.ideate.client.ui.component.SpinningProgress
import io.github.safeuq.ideate.client.ui.component.keep
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** One line of a context menu: plain data, so items can also come from the backend later. */
sealed interface MenuEntry

/**
 * An action. [shortcut]: IntelliJ's text for it, e.g. `⌘C`. [enabled] false shows it greyed out
 * (IntelliJ's disabled text), for actions Ideate can't do yet. [iconPath]: in the icons jar.
 */
data class MenuItem(
  val label: String,
  val shortcut: String? = null,
  val enabled: Boolean = true,
  val iconPath: String? = null,
  /** The backend's action id for items from the backend, e.g. `$Copy`; null for local items. */
  val id: String? = null,
  /** Null: not a toggle. True or false: a toggle (`ToggleActionModel`) and whether it is on. */
  val checked: Boolean? = null,
  /**
   * [shortcut] as a key stroke, for the macOS menu bar's accelerator; only a shortcut of one
   * stroke.
   */
  val keyStroke: KeyStrokeModel? = null,
  /** True: a click runs the item and the menu stays open (IntelliJ's `KeepPopupOnPerform`). */
  val keepOpen: Boolean = false,
  /**
   * An icon between the icon column and the label, as `ElementsChooser` draws a row: check box, the
   * element's icon, its name. Example: the Java icon of a type filter row.
   */
  val labelIconPath: String? = null,
  /** The label's own colour, e.g. a changed file's in the list of hidden tabs. */
  val labelColor: Color? = null,
  /** The whole row's own colour, under the selection. */
  val rowColor: Color? = null,
  /**
   * Runs instead of [onClick] in a [Menu], for a popup that opens at the mouse: gets the place of
   * the press on the screen, or null when a key chose the row.
   */
  val onClickAt: ((Offset?) -> Unit)? = null,
  val onClick: () -> Unit = {},
) : MenuEntry

/**
 * A submenu; it opens in place of the menu, with a row to go back. [iconPath]: the group's icon,
 * which a toolbar shows as a button that opens the items below it.
 */
data class SubMenu(
  val label: String,
  val entries: List<MenuEntry>,
  val enabled: Boolean = true,
  val iconPath: String? = null,
  /** The backend's group id, e.g. `GoToMenu`; null for local submenus. */
  val id: String? = null,
  /**
   * Set: a click on the row runs this and closes the menu, and only the arrow (or the pointer
   * resting on the row, in a cascade) opens [entries]. IntelliJ's intention popup: a click runs the
   * fix, its options are behind the arrow (`ListPopupStep.hasSubstep` with `isFinalChoice`).
   */
  val onClick: (() -> Unit)? = null,
  /** True: a check mark in the icon column (a group that is `Toggleable`). */
  val checked: Boolean = false,
  /** A toolbar draws the small arrow on its button: the action is a popup group itself. */
  val hasArrow: Boolean = false,
) : MenuEntry

data object MenuSeparator : MenuEntry

/** A separator with a title above the group below it (`Separator(text)`), e.g. "Search Scope". */
data class MenuHeading(val label: String) : MenuEntry

/**
 * [content] with a context menu: a right click opens it at the pointer (desktop, Android with a
 * mouse), a long press with a finger opens it in the middle of the screen. On a phone (smallest
 * screen side under 600 dp, Android's tablet line) a right click opens it in the middle too, as
 * there is little room.
 *
 * [entries] is read while the menu shows, so a caller backed by Compose state can fill it in later;
 * while it is null no menu shows, only a spinner after a moment (MenuOrSpinner). [onOpen] gets the
 * press position in [content]'s coordinates first (the editor moves its caret there, as IntelliJ
 * does on a right click), and whether a finger's long press opened it. [opensMenu] false for a
 * press position: [onOpen] runs, but no menu shows (a gutter icon's right-click action that is not
 * a menu). [afterLongPress] follows the finger that opened the menu, e.g. for a drag, until it is
 * up. [reactsAt] false for a press position: the press is [content]'s alone.
 */
@Composable
fun ContextMenuArea(
  entries: () -> List<MenuEntry>?,
  modifier: Modifier = Modifier,
  onOpen: (Offset, byTouch: Boolean) -> Unit = { _, _ -> },
  opensMenu: (Offset) -> Boolean = { true },
  reactsAt: (Offset) -> Boolean = { true },
  propagateMinConstraints: Boolean = false,
  afterLongPress:
    suspend AwaitPointerEventScope.(down: PointerInputChange, closeMenu: () -> Unit) -> Unit =
    { _, _ ->
      consumeUntilUp()
    },
  content: @Composable BoxScope.() -> Unit,
) {
  var open by remember { mutableStateOf<OpenMenu?>(null) }
  // The pointer handler below starts once; it reads the latest callbacks, which see the caller's
  // current state (the editor's gutter icons arrive after the first composition).
  val currentOnOpen by rememberUpdatedState(onOpen)
  val currentOpensMenu by rememberUpdatedState(opensMenu)
  val currentReactsAt by rememberUpdatedState(reactsAt)
  val currentAfterLongPress by rememberUpdatedState(afterLongPress)

  Box(
    modifier.pointerInput(Unit) {
      fun show(position: Offset, byTouch: Boolean) {
        val menu = currentOpensMenu(position)
        currentOnOpen(position, byTouch)
        if (menu) open = OpenMenu(position, byTouch)
      }
      awaitEachGesture {
        // The Initial pass sees the press before [content] does, so a menu gesture can be kept
        // from turning into a tap or a drag there.
        val down =
          awaitPointerEvent(PointerEventPass.Initial).let { event ->
            event.changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
          }
        if (!currentReactsAt(down.position)) return@awaitEachGesture
        if (currentEvent.buttons.isSecondaryPressed) {
          down.consume()
          show(down.position, byTouch = false)
          consumeUntilUp()
          return@awaitEachGesture
        }
        if (down.type != PointerType.Touch) return@awaitEachGesture
        if (!isLongPress(down)) return@awaitEachGesture
        show(down.position, byTouch = true)
        currentAfterLongPress(down) { open = null }
      }
    },
    propagateMinConstraints = propagateMinConstraints,
  ) {
    content()
    open?.let { menu ->
      val centered = !LocalPopupHost.current.framesPopups && (menu.byTouch || isPhoneWindow())
      MenuOrSpinner(menu.anchor, centered, entries, cascade = !centered) { open = null }
    }
  }
}

/** Waits whether [down] is held for the long-press time without moving past the touch slop. */
internal suspend fun AwaitPointerEventScope.isLongPress(down: PointerInputChange): Boolean {
  var released = false
  return withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
    while (!released) {
      val change =
        awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
      released =
        change == null ||
          !change.pressed ||
          (change.position - down.position).getDistance() > viewConfiguration.touchSlop
    }
  } == null
}

/**
 * A menu someone else opened, e.g. the backend's own menu on a right click in the Git log: at
 * [anchor] in px of the window (as ContextMenuArea places its menu), or in the middle of the window
 * when [anchor] is null or the window is a phone's.
 */
@Composable
internal fun MenuAt(
  anchor: Offset?,
  entries: () -> List<MenuEntry>?,
  /** A gutter menu: at [anchor] also on a phone, as a desktop click places it. */
  atAnchorOnPhone: Boolean = false,
  close: () -> Unit,
) {
  val centered = anchor == null || (!atAnchorOnPhone && isPhoneWindow())
  MenuOrSpinner(anchor, centered, entries, cascade = !centered, close = close)
}

/**
 * The menu once [entries] is there. Until then no menu: after [MENU_SPINNER_DELAY] a 32 dp spinner
 * centred on [anchor] (the window's centre when null), as IntelliJ's `Utils.addLoadingIcon` does
 * for a context menu. The spinner goes at the press point even when the menu will open [centered].
 * A tap outside or Escape runs [close], which drops the request.
 */
@Composable
internal fun MenuOrSpinner(
  anchor: Offset?,
  centered: Boolean,
  entries: () -> List<MenuEntry>?,
  cascade: Boolean,
  close: () -> Unit,
) {
  val shown = entries()
  if (shown == null) {
    LoadingSpinnerPopup(anchor, close)
    return
  }
  // No rows (the backend's answer failed, or every row is hidden): no menu, and the request is
  // dropped, as IntelliJ's ActionPopupMenuImpl.show (issue 320); it was an empty 180 × 12 window.
  if (shown.isEmpty()) {
    LaunchedEffect(Unit) { close() }
    return
  }
  AppPopup(
    MenuPosition(anchor ?: Offset.Zero, centered || anchor == null),
    onDismissRequest = close,
  ) {
    Menu(entries, cascade = cascade, close = close)
  }
}

/**
 * Nothing for [MENU_SPINNER_DELAY], then the 32 dp [SpinningProgress] centred on [anchor] (in px
 * from the parent's top left), or on the window's centre when [anchor] is null. A tap outside or
 * Escape runs [close].
 */
@Composable
internal fun LoadingSpinnerPopup(anchor: Offset?, close: () -> Unit) {
  var shown by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(MENU_SPINNER_DELAY)
    shown = true
  }
  if (!shown) return
  AppPopup(SpinnerPosition(anchor), onDismissRequest = close) {
    SpinningProgress(SPINNER_SIZE)
  }
}

/** The registry's `actionSystem.popup.progress.icon.delay`. */
internal const val MENU_SPINNER_DELAY = 500L

/** `AnimatedIcon.Big`. */
private val SPINNER_SIZE = 32.dp

/** Centred on [anchor] from the parent's top left, or on the window when [anchor] is null. */
private class SpinnerPosition(private val anchor: Offset?) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    if (anchor == null)
      return IntOffset(
        (windowSize.width - popupContentSize.width) / 2,
        (windowSize.height - popupContentSize.height) / 2,
      )
    return IntOffset(
      anchorBounds.left + anchor.x.roundToInt() - popupContentSize.width / 2,
      anchorBounds.top + anchor.y.roundToInt() - popupContentSize.height / 2,
    )
  }
}

/** [anchor]: where the menu was asked for, in the menu area's own coordinates. */
private data class OpenMenu(val anchor: Offset, val byTouch: Boolean)

internal val PHONE_SMALLEST_SIDE = 600.dp

/**
 * Whether menus open as on a phone: in the middle of a window under 600 dp, submenus in their
 * place. Never on the desktop, where a menu is a window of its own and has the whole screen.
 */
@Composable
internal fun isPhoneWindow(): Boolean {
  val size = LocalWindowInfo.current.containerSize
  val smallest = with(LocalDensity.current) { minOf(size.width, size.height).toDp() }
  return !LocalPopupHost.current.framesPopups && smallest < PHONE_SMALLEST_SIDE
}

internal suspend fun AwaitPointerEventScope.consumeUntilUp() {
  while (true) {
    val event = awaitPointerEvent(PointerEventPass.Initial)
    event.changes.forEach { it.consume() }
    if (event.changes.none { it.pressed }) return
  }
}

/**
 * At the pointer, moved to stay inside the window (the screen on the desktop, where each popup is
 * its own window); or in the middle of the window.
 */
private class MenuPosition(private val anchor: Offset, private val centered: Boolean) :
  PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    if (centered)
      return IntOffset(
        (windowSize.width - popupContentSize.width) / 2,
        (windowSize.height - popupContentSize.height) / 2,
      )
    var x = anchorBounds.left + anchor.x.roundToInt()
    var y = anchorBounds.top + anchor.y.roundToInt()
    // Like a desktop menu: open to the left or upwards when there is no room right or below.
    if (x + popupContentSize.width > windowSize.width) x -= popupContentSize.width
    if (y + popupContentSize.height > windowSize.height) y -= popupContentSize.height
    return windowSize.keep(x, y, popupContentSize)
  }
}

/**
 * A shortcut as IntelliJ's default keymap shows it: macOS symbols on a Mac (`⌘C`), `Ctrl+C`
 * elsewhere. [mac] and [other] are the two spellings, e.g. `shortcut("⌘C", "Ctrl+C")`.
 */
fun shortcut(mac: String, other: String): String = if (IS_MAC) mac else other

internal val IS_MAC = System.getProperty("os.name").orEmpty().lowercase().startsWith("mac")
