package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.ui.LocalBackHandler
import io.github.safeuq.ideate.client.ui.LocalBackOfPopup
import io.github.safeuq.ideate.client.ui.LocalKeyboardIsNotOutside
import io.github.safeuq.ideate.client.ui.LocalKeyboardOfPopup
import io.github.safeuq.ideate.client.ui.LocalPopupKeepsKeyboard
import io.github.safeuq.ideate.client.ui.LocalPopupMovesAtOnce
import io.github.safeuq.ideate.client.ui.LocalPopupProperties
import io.github.safeuq.ideate.client.ui.LocalTitleBarArea
import io.github.safeuq.ideate.client.ui.PHONE_SMALLEST_SIDE
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.ZoomedLayer
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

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

  /** [docks] as in [AppPopup]; a host that gives the popup a window of its own ignores it. */
  @Composable
  fun Show(
    position: PopupPositionProvider,
    onDismissRequest: (() -> Unit)?,
    focusable: Boolean,
    frame: PopupFrame?,
    docks: Boolean,
    content: @Composable () -> Unit,
  )

  /** Gives the focus to the window the popups belong to, from one that stays open. */
  fun focusOwner() = Unit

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
  /** Set for a dialog, which has a window like any other and stays while another app is used. */
  val dialog: DialogFrame? = null,
  val onResized: (DpSize) -> Unit = {},
)

/** A place that leaves only [mostHeight] px for a popup, which gets lower when it is higher. */
interface RoomLimit {
  fun mostHeight(anchorBounds: IntRect, windowSize: IntSize): Int
}

/**
 * A dialog that doesn't block the window it belongs to (`DialogWrapper.setModal(false)`). It is
 * hidden while a dialog that blocks is open in that window (deviation D75, docs/deviations.md).
 */
class DialogFrame(
  /** The least size the user can give it. */
  val minimum: DpSize,
  /** Where it was when it closed last; null: in the middle of its owner. */
  val bounds: WindowBounds?,
  val onClosed: (WindowBounds) -> Unit,
  /** Another number brings the window to the front (`DialogWrapper.toFront`). */
  val toFront: Int,
  val keys: WindowKeys,
)

/**
 * The main window's shortcuts, which work in a dialog that doesn't block it: [preview] before the
 * focused view gets a key, [unhandled] for one no view took.
 */
class WindowKeys(val preview: (KeyEvent) -> Boolean, val unhandled: (KeyEvent) -> Boolean)

/**
 * The height in px a menu has in the window: without the bars and the soft keyboard. Null where a
 * popup has the screen (the desktop), whose height it gets when it is measured. Set by the
 * outermost popup, as an Android popup gets no insets to work it out from.
 */
internal val LocalPopupRoom = compositionLocalOf<Int?> { null }

@Composable
private fun popupRoom(): Int {
  val density = LocalDensity.current
  val insets = WindowInsets.safeDrawing
  val height = LocalWindowInfo.current.containerSize.height
  return (height - insets.getTop(density) - insets.getBottom(density)).coerceAtLeast(0)
}

/** Compose's own popup, drawn inside the window. */
object WindowLayerPopupHost : PopupHost {
  @Composable
  override fun Show(
    position: PopupPositionProvider,
    onDismissRequest: (() -> Unit)?,
    focusable: Boolean,
    frame: PopupFrame?,
    docks: Boolean,
    content: @Composable () -> Unit,
  ) {
    val typedOver = !focusable && onDismissRequest != null
    val back = remember { PopupBack() }
    val dismissOnBack = back.handlers.isEmpty()
    val ofPlatform = LocalPopupProperties.current
    val room = LocalPopupRoom.current ?: popupRoom()
    if (!docks)
      return Popup(
        LocalDockPlace.current?.let { InDockRoom(position, it.room) } ?: position,
        onDismissRequest,
        ofPlatform(PopupProperties(focusable = focusable, dismissOnBackPress = dismissOnBack)),
      ) {
        if (typedOver) LocalKeyboardIsNotOutside.current()
        if (focusable) LocalKeyboardOfPopup.current()
        ZoomedLayer {
          CompositionLocalProvider(LocalPopupRoom provides room) {
            if (focusable) back.Content(content) else content()
          }
        }
      }
    // One Popup for both places, so the content keeps its state when the phone is turned.
    val dockPlace = LocalDockPlace.current ?: dockPlace()
    val place = (position as? LinePlacement)?.let { dockPlace?.below(it) } ?: dockPlace
    var height by remember { mutableIntStateOf(0) }
    var contentTop by remember { mutableIntStateOf(0) }
    // Not seen before its line is scrolled to its place (issue 1064). Once seen it stays.
    val isSeen = remember { booleanArrayOf(false) }
    val hasCovered = remember { booleanArrayOf(false) }
    var hasWaited by remember { mutableStateOf(false) }
    val coversLine by rememberUpdatedState {
      place?.line?.coversLine(height, place.dock.bottom) == true
    }
    if (position is LinePlacement)
      LaunchedEffect(Unit) {
        withTimeoutOrNull(LONGEST_SCROLL_MS) {
          snapshotFlow { height > 0 && !coversLine() }.first { it }
          // On Android the editor's window shows the scrolled code some frames after this one.
          repeat(FRAMES_BEHIND) { withFrameNanos {} }
        }
        hasWaited = true
      }
    if (place?.dock?.isAtBottom == true)
      DisposableEffect(place.dock.bottom) {
        val top = { place.dock.bottom - height }
        dockTops += top
        onDispose { dockTops -= top }
      }
    Popup(
      place ?: position,
      onDismissRequest,
      // Android keeps a clipped popup out of the navigation bar's area.
      ofPlatform(
        PopupProperties(
          focusable = focusable,
          dismissOnBackPress = dismissOnBack,
          clippingEnabled = place == null,
        ),
      ),
    ) {
      if (typedOver) LocalKeyboardIsNotOutside.current()
      if (place != null) LocalPopupMovesAtOnce.current()
      // The keyboard that closes isn't the popup's: the main window would keep its area blank.
      if (focusable && place?.dock?.keyboardCloses != true) LocalKeyboardOfPopup.current()
      ZoomedLayer {
        CompositionLocalProvider(
          LocalDock provides place?.dock,
          LocalDockPlace provides dockPlace,
          LocalPopupRoom provides room,
          LocalWindowTop provides { place?.let { it.top(height) - contentTop } ?: 0 },
        ) {
          Box(
            if (place == null) Modifier
            else
              with(LocalDensity.current) {
                Modifier.width(place.width.toDp())
                  .heightIn(max = place.mostHeight.toDp())
                  .onSizeChanged { height = it.height }
                  .onGloballyPositioned { contentTop = it.positionInWindow().y.roundToInt() }
                  .drawWithContent {
                    if (coversLine()) hasCovered[0] = true
                    if (!hasCovered[0] || hasWaited) isSeen[0] = true
                    if (isSeen[0]) drawContent()
                  }
              },
            propagateMinConstraints = true,
          ) {
            if (focusable) back.Content(content) else content()
          }
        }
      }
    }
  }
}

/**
 * [LocalBackHandler] in a popup that has the focus: the platform sends Back to the popup's window
 * and not to the main one. Android's `Popup` also takes Escape before its content and closes (issue
 * 955), so while the content has a handler, e.g. for its search, the popup leaves both keys to it.
 * Without one it closes as before.
 */
private class PopupBack {
  val handlers = mutableStateListOf<() -> Unit>()
  private var pressed: Key? = null

  @Composable
  fun Content(content: @Composable () -> Unit) {
    if (handlers.isNotEmpty()) LocalBackOfPopup.current { handlers.lastOrNull()?.invoke() }
    CompositionLocalProvider(
      LocalBackHandler provides { enabled, onBack -> Handle(enabled, onBack) },
    ) {
      Box(Modifier.onKeyEvent(::onKey), propagateMinConstraints = true) { content() }
    }
  }

  @Composable
  private fun Handle(enabled: Boolean, onBack: () -> Unit) {
    val latest by rememberUpdatedState(onBack)
    if (enabled)
      DisposableEffect(Unit) {
        val handler = { latest() }
        handlers += handler
        onDispose { handlers -= handler }
      }
  }

  /** A key no view took. One whose press a view did take isn't for the handler either. */
  private fun onKey(event: KeyEvent): Boolean {
    if (event.key != Key.Escape && event.key != Key.Back) return false
    if (event.type == KeyEventType.KeyDown) {
      if (handlers.isEmpty()) return false
      pressed = event.key
    } else {
      if (pressed != event.key) return false
      pressed = null
      handlers.lastOrNull()?.invoke()
    }
    return true
  }
}

/**
 * A docked popup's lower edge at [bottom] px of the main window, and what its frame leaves free
 * under its last row: [bottomBar] px, the navigation bar's height, or 0 over the soft keyboard.
 * [keyboardCloses]: the soft keyboard is still closing behind it ([DocksWhereKeyboardCloses]).
 *
 * Not [isAtBottom]: it is as wide as the window too, but right below a line ([LinePlacement]) and
 * ends at [bottom] at the lowest. Only a list at the bottom has its first entry lowest
 * ([isDockedAtBottom]).
 */
data class Dock(
  val bottomBar: Int,
  val bottom: Int,
  val isAtBottom: Boolean = true,
  val keyboardCloses: Boolean = false,
)

/**
 * Set in a popup that is docked: flush against the left, right and lower edge of a small screen
 * (docs/plans/docked-popups.md). Null in every other popup, also in one a docked popup opens.
 */
val LocalDock = compositionLocalOf<Dock?> { null }

/** In a popup: it is docked at the lower edge, so its list is upside down (deviation D100). */
@Composable internal fun isDockedAtBottom(): Boolean = LocalDock.current?.isAtBottom == true

/**
 * The place of the docked popup around: one it opens that docks too, e.g. a value's whole text over
 * its tree, goes there, as an Android popup gets no insets to work it out from.
 */
private val LocalDockPlace = compositionLocalOf<DockPlace?> { null }

/**
 * In a docked popup: how far its window is under the main one's top, in px. An Android popup is a
 * window of its own, and a popup of a line in it is placed in the main window (issue 1092).
 */
internal val LocalWindowTop = compositionLocalOf { { 0 } }

/** A popup whose line hasn't come to its place after this long is shown all the same. */
private const val LONGEST_SCROLL_MS = 500L

/** The two windows do not show the same frame: on a phone the editor was about 45 ms behind. */
private const val FRAMES_BEHIND = 3

/** The first child lowest, the next ones over it. */
internal object BottomUp : Arrangement.Vertical {
  override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
    var top = totalSize
    sizes.forEachIndexed { index, size ->
      top -= size
      outPositions[index] = top
    }
  }
}

/**
 * The upper edge of each popup that is docked now, in px of the main window. shortcut: one list for
 * the app, which has docks only in its one window (Android); a second window with docks needs its
 * own.
 */
private val dockTops = mutableStateListOf<() -> Int>()

/**
 * For a row between the text and the window's lower edge, e.g. the breadcrumbs: while a docked
 * popup covers a part of it, it is only [background], the editor's, and takes no presses. The popup
 * would cut through the row; this way the text seems to end at the popup, and nothing changes its
 * place. A row wholly over the popup stays as it is. [above]: how far it covers what is over the
 * row, e.g. 1 dp for the lower line of the editor's frame.
 */
internal fun Modifier.blankUnderDock(background: Color, above: Dp = 0.dp): Modifier = composed {
  var bottom by remember { mutableFloatStateOf(0f) }
  // Read only while drawing and at a press, so a list that gets longer composes nothing again.
  val isCut = { dockTops.any { top -> top() < bottom } }
  onGloballyPositioned { bottom = it.positionInWindow().y + it.size.height }
    .drawWithContent {
      if (!isCut()) return@drawWithContent drawContent()
      val top = above.toPx()
      drawRect(background, Offset(0f, -top), Size(size.width, size.height + top))
    }
    .pointerInput(Unit) {
      awaitPointerEventScope {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          if (isCut()) event.changes.forEach { it.consume() }
        }
      }
    }
}

/** The rows a docked popup shouldn't cut, in px of the main window: the editor windows' tabs. */
private val uncutRows = mutableStateListOf<() -> IntRange>()

/** A docked popup that would cut this row can end at its lower edge instead: [uncutDockTop]. */
internal fun Modifier.uncutByDock(): Modifier = isIn(uncutRows)

/** The status bar while it shows, in px of the main window. */
private val statusBars = mutableStateListOf<() -> IntRange>()

/** For the status bar: a popup below a line ([LinePlacement]) doesn't cover it. */
internal fun Modifier.endsLinePopups(): Modifier = isIn(statusBars)

/** Keeps this row's upper and lower edge in [rows] while it shows. */
private fun Modifier.isIn(rows: MutableList<() -> IntRange>): Modifier = composed {
  var place by remember { mutableStateOf(IntRange.EMPTY) }
  DisposableEffect(rows) {
    val row = { place }
    rows += row
    onDispose { rows -= row }
  }
  onGloballyPositioned {
    val top = it.positionInWindow().y.roundToInt()
    place = top..top + it.size.height
  }
}

/** [top], or the lower edge of the row a docked popup with this upper edge would cut. */
internal fun uncutDockTop(top: Int): Int =
  uncutRows.map { it() }.firstOrNull { top > it.first && top < it.last }?.last ?: top

/**
 * Where a docked popup goes, in px of the main window: over [Dock.bottom], or below the [line], as
 * wide as the window.
 */
private data class DockPlace(
  val width: Int,
  val mostHeight: Int,
  val dock: Dock,
  val line: LinePlacement? = null,
  /** How high a popup over the [line] can go. */
  val highest: Int = 0,
) : PopupPositionProvider {
  /** The window without the soft keyboard or navigation bar. */
  val room = IntSize(width, dock.bottom - dock.bottomBar)

  /** The place below [line], in what this one leaves over the status bar and navigation bar. */
  fun below(line: LinePlacement): DockPlace {
    val bottom =
      minOf(dock.bottom - dock.bottomBar, statusBars.minOfOrNull { it().first } ?: Int.MAX_VALUE)
    val windowTop = dock.bottom - mostHeight
    return DockPlace(
      width,
      line.mostHeight(windowTop, bottom),
      dock.copy(bottomBar = 0, bottom = bottom, isAtBottom = false),
      line,
      windowTop,
    )
  }

  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ) = IntOffset(0, top(popupContentSize.height))

  fun top(height: Int): Int = line?.top(height, highest, dock.bottom) ?: (dock.bottom - height)
}

/**
 * [position] for a popup that a docked one opens. A docked popup may reach out of the window, so
 * Android tells the popups in it that they have 200000 px each way, and none went above its button
 * (issue 1129). Only [room] is there.
 */
internal data class InDockRoom(val position: PopupPositionProvider, val room: IntSize) :
  PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ) = position.calculatePosition(anchorBounds, room, layoutDirection, popupContentSize)
}

/**
 * For a popup that belongs to a line of the code and docks: on a small screen it is as wide as the
 * window and right below that line; [elsewhere] is its place on every other one. All in px of the
 * main window.
 */
internal data class LinePlacement(
  val elsewhere: PopupPositionProvider,
  /** The line's upper and lower edge. */
  val line: IntRange,
  /**
   * The editor's lower edge. The popup ends there at the lowest, or, when it is too high for that,
   * right at the dock: the keyboard or the status bar. So it cuts no row between the two.
   */
  val editorBottom: Int,
  /**
   * How high the line's lower edge can be scrolled. With less room below the line than the popup
   * needs, the editor scrolls the line up. Null for a popup that must not scroll the code: it goes
   * above the line then, as it does in an editor too low for that.
   */
  val highest: Int?,
  /** What it needs below the line. */
  val leastRoom: Int,
  /** The room for five rows: with less than that, and more text, it goes above the line. */
  val fiveRows: Int,
  /** Its height changes while it is open: the room alone counts for its side of the line. */
  val isSteady: Boolean = false,
) : PopupPositionProvider by elsewhere, RoomLimit {
  override fun mostHeight(anchorBounds: IntRect, windowSize: IntSize): Int =
    (elsewhere as? RoomLimit)?.mostHeight(anchorBounds, windowSize) ?: Int.MAX_VALUE

  /** Whether the editor scrolls the line up when the popup needs more room, down to [dock]. */
  fun scrolls(dock: Int): Boolean = highest != null && dock - highest >= fiveRows

  /**
   * Whether a popup [height] px high is still over its line, which the editor has yet to scroll.
   */
  fun coversLine(height: Int, dock: Int): Boolean =
    scrolls(dock) && bottom(height, dock) - height < line.last - 1

  /** The line's lower edge, or the editor's first line's when it is scrolled out over the top. */
  private val under = maxOf(line.last, highest ?: line.last)

  /** Where a popup [height] px high ends at the lowest: [editorBottom], or [dock] if too high. */
  fun bottom(height: Int, dock: Int): Int {
    val top = if (scrolls(dock)) highest!! else under
    return if (height <= editorBottom - top) minOf(editorBottom, dock) else dock
  }

  fun mostHeight(windowTop: Int, dock: Int): Int {
    val below = editorBottom - under
    val above = line.first - windowTop
    return when {
      scrolls(dock) -> maxOf(below, minOf(leastRoom, dock - highest!!))
      !isSteady -> maxOf(dock - under, above, 0)
      !isBelow(0, windowTop) -> above
      else -> if (below >= fiveRows) below else maxOf(dock - under, 0)
    }
  }

  fun top(height: Int, windowTop: Int, dock: Int): Int =
    when {
      // Where the line will be once the editor has scrolled it up.
      scrolls(dock) -> minOf(under, bottom(height, dock) - height)
      isBelow(height, windowTop) -> under
      else -> line.first - height
    }

  /**
   * Where the line can't go up: over the editor's lower edge if the popup fits there, else above
   * the line. One that fits on neither side goes down to the dock if there is more room.
   */
  private fun isBelow(height: Int, windowTop: Int): Boolean {
    val above = line.first - windowTop
    val least = if (isSteady) minOf(fiveRows, above) else height
    return editorBottom - under >= least || least > above
  }
}

/**
 * The [DockPlace] in this window, or null when it isn't a small screen: narrower than a phone's 600
 * dp and taller than wide. The soft keyboard doesn't change the window's size, so opening it
 * undocks nothing. To be called in the window itself: an Android popup gets no insets.
 */
@Composable
private fun dockPlace(keyboard: Int = softKeyboardHeight()): DockPlace? {
  val window = LocalWindowInfo.current.containerSize
  val density = LocalDensity.current
  if (!isNarrowWindow() || window.height <= window.width) return null
  val navigationBar = WindowInsets.navigationBars.getBottom(density)
  val bottom = window.height - keyboard
  // The main toolbar's lower edge; it draws into the title bar's area where there is one.
  val titleBar = LocalTitleBarArea.current
  val toolbarBottom =
    with(density) {
      if (titleBar != null) maxOf(titleBar.height, Islands.toolbarHeight).roundToPx()
      else WindowInsets.safeDrawing.getTop(density) + Islands.toolbarHeight.roundToPx()
    }
  return DockPlace(
    window.width,
    (bottom - toolbarBottom).coerceAtLeast(0),
    Dock(if (keyboard > 0) 0 else navigationBar, bottom),
  )
}

/**
 * For an [AppPopup] that takes the focus and has no field at first: Android closes the soft
 * keyboard then, so the popup docks at the window's lower edge at once instead of over the keyboard
 * first. A keyboard that opens later moves it up.
 */
@Composable
internal fun DocksWhereKeyboardCloses(popup: @Composable () -> Unit) {
  val keyboard = softKeyboardHeight()
  var hasClosed by remember { mutableStateOf(false) }
  if (keyboard == 0) SideEffect { hasClosed = true }
  val place =
    LocalDockPlace.current
      ?: dockPlace(if (hasClosed) keyboard else 0)?.let {
        it.copy(dock = it.dock.copy(keyboardCloses = !hasClosed))
      }
  CompositionLocalProvider(LocalDockPlace provides place, popup)
}

/**
 * Where a dialog goes in a window of its own that covers the screen: in the middle of what [insets]
 * leave, or, if it [docks] and the screen is small, at the lower edge as a docked popup
 * ([LocalDock]). [contentModifier] is for the box around the dialog alone.
 */
@Composable
fun DialogPlace(
  docks: Boolean,
  insets: WindowInsets,
  modifier: Modifier = Modifier,
  contentModifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val place = if (docks) dockPlace() else null
  val density = LocalDensity.current
  val under = place?.let { LocalWindowInfo.current.containerSize.height - it.dock.bottom } ?: 0
  Box(
    modifier
      .fillMaxSize()
      .then(
        if (place == null) Modifier.windowInsetsPadding(insets)
        else Modifier.padding(bottom = with(density) { under.toDp() }),
      ),
    contentAlignment = if (place == null) Alignment.Center else Alignment.BottomCenter,
  ) {
    Box(
      contentModifier.then(
        if (place == null) Modifier
        else Modifier.fillMaxWidth().heightIn(max = with(density) { place.mostHeight.toDp() }),
      ),
      propagateMinConstraints = place != null,
    ) {
      ZoomedLayer {
        CompositionLocalProvider(
          LocalDock provides place?.dock,
          LocalDockPlace provides place,
          content = content,
        )
      }
    }
  }
}

/** Whether this window is narrower than a phone's 600 dp; to be called in it, not in a popup. */
@Composable
internal fun isNarrowWindow(): Boolean =
  with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } <
    PHONE_SMALLEST_SIDE

/**
 * Whether a popup that docks does so in this window, so never on the desktop, where popups are
 * windows of their own; as [dockPlace], to be called in it.
 */
@Composable
internal fun isDockingWindow(): Boolean =
  !LocalPopupHost.current.framesPopups && dockPlace() != null

/**
 * The height of the soft keyboard at the window's lower edge in px, or 0. A floating keyboard's
 * inset is the navigation bar's, or a strip a little higher.
 */
@Composable
internal fun softKeyboardHeight(): Int {
  val density = LocalDensity.current
  return WindowInsets.ime.getBottom(density).takeIf {
    it > WindowInsets.navigationBars.getBottom(density)
  } ?: 0
}

val LocalPopupHost = staticCompositionLocalOf<PopupHost> { WindowLayerPopupHost }

/**
 * A popup through [LocalPopupHost]; use it instead of [Popup] for the app's menus and popups. One
 * that [docks] leaves its [position] on a small screen and sits at the lower edge ([LocalDock]), or
 * below its line if the position is a [LinePlacement].
 */
@Composable
fun AppPopup(
  position: PopupPositionProvider,
  onDismissRequest: (() -> Unit)? = null,
  focusable: Boolean = true,
  frame: PopupFrame? = null,
  docks: Boolean = false,
  content: @Composable () -> Unit,
) = LocalPopupHost.current.Show(position, onDismissRequest, focusable, frame, docks, content)

/**
 * A focusable popup drawn inside the window on every platform, with [AppPopup]s of its own. One
 * that [docks] does so where an [AppPopup] would, so not on the desktop. A text field in it has the
 * focus from the start ([LocalPopupKeepsKeyboard]).
 */
@Composable
fun LayerPopup(
  position: PopupPositionProvider,
  onDismissRequest: () -> Unit,
  docks: Boolean = false,
  content: @Composable () -> Unit,
) {
  val host = LocalPopupHost.current
  val properties = LocalPopupProperties.current(PopupProperties(focusable = true))
  if (docks && host === WindowLayerPopupHost)
    host.Show(position, onDismissRequest, focusable = true, frame = null, docks = true) {
      LocalPopupKeepsKeyboard.current()
      content()
    }
  else
    Popup(position, onDismissRequest, properties) {
      ZoomedLayer { host.Content(content) }
    }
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
  /**
   * The window's top and bottom, px from the parent's top: a hint at a line stays between them, on
   * the side with more room if it fits on neither (docs/deviations.md D127). Null: only the screen
   * counts, or on Android the window.
   */
  private val window: IntRange? = null,
) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset {
    val x = anchorBounds.left + offset.x
    var y = anchorBounds.top + offset.y
    if (window != null) {
      val top = anchorBounds.top + window.first
      val lowest = anchorBounds.top + window.last - popupContentSize.height
      val yAbove = (if (above) y else y - flipBy) - popupContentSize.height
      val yUnder = if (above) y + flipBy else y
      // What is left on each side; less than 0: it doesn't fit there.
      val roomAbove = yAbove - top
      val roomUnder = lowest - yUnder
      val goesAbove =
        if (above) roomAbove >= 0 || roomAbove > roomUnder
        else roomUnder < 0 && (roomAbove >= 0 || roomAbove > roomUnder)
      y = (if (goesAbove) yAbove else minOf(yUnder, lowest)).coerceAtLeast(top)
    } else if (above) {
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
