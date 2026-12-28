package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DropSide
import io.github.safeuq.ideate.client.session.EditorTab
import io.github.safeuq.ideate.client.session.EditorsSplitters
import io.github.safeuq.ideate.client.session.TabDrop
import io.github.safeuq.ideate.client.session.TabPlacement
import io.github.safeuq.ideate.client.session.terminal.terminalIdOf
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.terminal.TerminalCell
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import kotlin.math.abs

/** The tab on its way, and how it looks. */
internal class DraggedTab(
  val tab: EditorTab,
  val name: String,
  /** Null: the tabs show no icons. */
  val iconPath: String?,
  val byTouch: Boolean,
)

/**
 * Dragging an editor tab, as IntelliJ's `DragHelper` (in its row) and `DockManagerImpl`'s drag
 * session with `DockableEditorTabbedContainer` (out of it). In its row the tab follows the pointer
 * and the others make room. A little up or down it leaves the row for good: a picture follows the
 * pointer, and [drop] is the place it would land. Everything that ends the drag without a release
 * puts the tab back. All positions are px from the root.
 *
 * Each window of the system has its own, and the gesture stays with the one it began in. Where that
 * one has no place for the tab, it asks [all] the others, the main window first
 * (`DockManagerImpl.findContainerFor`), with the pointer in the screen's points. The one that has a
 * place shows it as the tab's guest until the pointer leaves. shortcut: a row doesn't scroll by
 * itself while a tab is dragged along it, so only the tabs in view can change places; add it when
 * long rows are sorted by hand.
 */
internal class EditorTabDrag(
  private val windows: EditorWindowStates,
  private val all: () -> Collection<EditorTabDrag> = { emptyList() },
) {
  var dragged by mutableStateOf<DraggedTab?>(null)
    private set

  var pointer by mutableStateOf(Offset.Zero)
    private set

  /** Where the tab would land in this window; null: outside its editor windows. */
  var drop by mutableStateOf<TabDrop?>(null)
    private set

  /** The Terminal window's cells on screen, by their place: they take a terminal. */
  val terminalCells = mutableMapOf<TerminalCell, Rect>()

  /** The cell a terminal would land in, where there is no [drop]. */
  var terminalDrop by mutableStateOf<TerminalCell?>(null)
    private set

  /**
   * A terminal is dragged in one of Ideate's windows: the Terminal window shows that it takes it.
   */
  private var hintsAtTerminal by mutableStateOf(false)

  /**
   * `ToolWindowEditorTabDockContainer`: the whole Terminal window has a faint colour during the
   * drag. With the pointer over it only the [cell] that would take the tab has one, a stronger one.
   */
  internal fun terminalColor(cell: TerminalCell): String? =
    when {
      terminalDrop == cell -> "ToolWindow.DragAndDrop.areaBackground"
      terminalDrop == null && hintsAtTerminal -> "ToolWindow.DragAndDrop.hintBackground"
      else -> null
    }

  /** The tab has left its row. */
  var isOut by mutableStateOf(false)
    private set

  /** A finger holds a tab, from its long press on: the page under it doesn't slide. */
  var isHeld = false

  /** From the root to the screen's points, and back. */
  var toScreen: (Offset) -> Offset = { it }
  var fromScreen: (Offset) -> Offset = { it }

  /** This window's, in px. */
  var windowSize = IntSize.Zero

  /** Whether any of Ideate's windows is at [position] of this one. */
  fun isOverAWindow(position: Offset): Boolean {
    val onScreen = toScreen(position)
    return all().any { it.windowSize.toSize().toRect().contains(it.fromScreen(onScreen)) }
  }

  /** The other window's drag that has a place for this one's tab. */
  private var over: EditorTabDrag? = null

  /** The other window's drag whose tab this one has a place for. */
  private var host: EditorTabDrag? = null
  val isGuest
    get() = host != null

  /** Let go over a [drop], or outside every window (null). With `copy` the tab stays too. */
  var onDrop: (EditorTab, TabDrop?, copy: Boolean) -> Unit = { _, _, _ -> }

  /** Let go over a [terminalDrop]: the terminal of this id. */
  var onTerminalDrop: (String, TerminalCell) -> Unit = { _, _ -> }
  var splitters = EditorsSplitters()
  /** The editor windows on screen: a phone with the keyboard open shows only one. */
  var shown: List<Int> = emptyList()

  var density = Density(1f)
  /** The pointer at the start, and its place in the tab. */
  private var pressed = Offset.Zero
  private var grab = Offset.Zero
  /** The dragged tab's width; its row draws it with none once it is out. */
  var width = 0
    private set

  /** Where the row's first tab starts: the row's padding. */
  private var rowStart = 0

  private val areTabsBelow
    get() = splitters.options.placement == TabPlacement.BOTTOM

  private fun paths(window: Int) = splitters.windows[window]?.tabs.orEmpty()

  private fun others(window: Int): List<String> {
    val tab = dragged?.tab ?: return paths(window)
    return if (tab.window == window) paths(window) - tab.path else paths(window)
  }

  private fun widthOf(window: Int, path: String) = windows.of(window).tabs[path]?.second ?: 0

  private fun pinnedIn(window: Int) = splitters.windows[window]?.pinned.orEmpty()

  /** From the root into a row of [window]; the pinned tabs' own one doesn't scroll. */
  private fun inRow(window: Int, x: Float, isPinnedRow: Boolean): Float =
    with(windows.of(window).tabRow) {
      x - bounds.left + (if (isPinnedRow) 0 else scroll?.value ?: 0)
    }

  /**
   * How many of [rowOf] are in the pinned tabs' own row (`splitToPinnedUnpinned`), with the gap
   * right behind the last one. 0: the option is off, or no tab is pinned.
   */
  fun pinnedRowSize(window: Int): Int {
    if (!splitters.options.separatesPinned) return 0
    val row = rowOf(window)
    val pinned = pinnedIn(window)
    val size = row.indexOfLast { it in pinned } + 1
    return if (size in 1..<row.size && row[size] == null) size + 1 else size
  }

  /** One row of tabs, or two while there are pinned and other ones. Each window has its own. */
  fun rowsOf(window: Int): Int = if (pinnedRowSize(window) in 1..<rowOf(window).size) 2 else 1

  private fun isInPinnedRow(window: Int, path: String) =
    rowOf(window).indexOf(path).let { it >= 0 && it < pinnedRowSize(window) }

  /** Which of the [others] share a row with [tab], which is still in it. */
  private fun ownRow(tab: EditorTab): IntRange {
    val others = others(tab.window)
    if (!splitters.options.separatesPinned) return others.indices
    val pinned = pinnedIn(tab.window)
    val count = others.count { it in pinned }
    return if (tab.path in pinned) 0..<count else count..others.lastIndex
  }

  fun start(tab: DraggedTab, position: Offset, density: Density) {
    val window = tab.tab.window
    val (left, width) = windows.of(window).tabs[tab.tab.path] ?: return
    this.density = density
    this.width = width
    pressed = position
    pointer = position
    grab = Offset(inRow(window, position.x, isInPinnedRow(window, tab.tab.path)) - left, 0f)
    rowStart = paths(window).firstNotNullOfOrNull { windows.of(window).tabs[it]?.first } ?: 0
    isOut = false
    drop = TabDrop(window, index = paths(window).indexOf(tab.tab.path))
    dragged = tab
  }

  fun move(position: Offset) {
    val tab = dragged?.tab ?: return
    pointer = position
    if (!isOut) {
      isOut = leavesRow(tab)
      if (isOut && terminalIdOf(tab.path) != null) hintAtTerminal(true)
    }
    drop = if (isOut) dropAt(position) else TabDrop(tab.window, index = placeInRow(tab))
    terminalDrop = if (isOut && drop == null) terminalCellAt(position, tab) else null
    val isElsewhere = isOut && drop == null && terminalDrop == null
    val others = if (isElsewhere) all().filter { it !== this } else emptyList()
    val next = others.firstOrNull { it.takes(tab, it.fromScreen(toScreen(position))) }
    if (over !== next) over?.leave()
    over = next
    next?.show(this)
  }

  private fun show(from: EditorTabDrag) {
    host = from
    pointer = fromScreen(from.toScreen(from.pointer))
    width = from.width
    drop = dropAt(pointer)
    terminalDrop = if (drop == null) from.dragged?.let { terminalCellAt(pointer, it.tab) } else null
    isOut = true
    dragged = from.dragged
  }

  private fun hintAtTerminal(shown: Boolean) = (all() + this).forEach { it.hintsAtTerminal = shown }

  private fun leave() {
    host = null
    dragged = null
    drop = null
    terminalDrop = null
    isOut = false
  }

  /** Lets go; with the copy key the tab stays where it was as well. */
  fun finish(modifiers: PointerKeyboardModifiers) {
    val tab = dragged?.tab ?: return
    val target = over?.drop ?: drop
    val cell = over?.terminalDrop ?: terminalDrop
    // UIUtil.isControlKeyDown: ⌘ on a Mac.
    val copy = isOut && if (IS_MAC) modifiers.isMetaPressed else modifiers.isCtrlPressed
    cancel()
    if (cell != null) onTerminalDrop(checkNotNull(terminalIdOf(tab.path)), cell)
    else onDrop(tab, target, copy)
  }

  /** Escape, a second finger, or the tab is gone: nothing changes. */
  fun cancel() {
    host?.let {
      return it.cancel()
    }
    over?.leave()
    over = null
    hintAtTerminal(false)
    leave()
  }

  // SingleRowLayoutStrategy.Horizontal.isDragOut: a tab cut off at the row's end is out at once.
  // MultiRowLayout.isDragOut has the height of all rows and doesn't ask for the end.
  private fun leavesRow(tab: EditorTab): Boolean {
    val row = windows.of(tab.window).tabRow.bounds
    val rows = rowsOf(tab.window)
    val height = with(density) { Islands.tabRowsHeight(rows).toPx() }
    val right = pressed.x - grab.x + width
    return right + pointer.x - pressed.x < row.left ||
      rows == 1 && right > row.right ||
      abs(pointer.y - pressed.y) > height * DRAG_OUT_RATIO
  }

  /** The dragged tab's left edge in the scrolling row, never outside the row. */
  private fun leftInRow(tab: EditorTab): Float {
    val row = windows.of(tab.window).tabRow.bounds
    val left = (pointer.x - grab.x).coerceIn(row.left, maxOf(row.left, row.right - width))
    return inRow(tab.window, left, isInPinnedRow(tab.window, tab.path))
      .coerceAtLeast(rowStart.toFloat())
  }

  private fun placeInRow(tab: EditorTab): Int {
    val row = ownRow(tab)
    val widths = others(tab.window).slice(row).map { widthOf(tab.window, it) }
    val index = (drop?.index ?: 0) - row.first
    return row.first + reorder(index, leftInRow(tab) - rowStart, widths)
  }

  /** How far the dragged tab is drawn from its place in the row. */
  fun shiftInRow(): Float {
    val tab = dragged?.tab ?: return 0f
    val before =
      others(tab.window).take(drop?.index ?: 0).drop(ownRow(tab).first).sumOf {
        widthOf(tab.window, it)
      }
    return leftInRow(tab) - rowStart - before
  }

  /** The editor window at [position] of this window of the system. */
  fun windowAt(position: Offset): Int? = shown.firstOrNull {
    windows.of(it).bounds.contains(position)
  }

  private fun takes(tab: EditorTab, position: Offset) =
    dropAt(position) != null || terminalCellAt(position, tab) != null

  /**
   * `ToolWindowEditorTabDockContainer`: the whole Terminal window takes a terminal, never a file.
   * Between two cells it is the nearer one.
   */
  private fun terminalCellAt(position: Offset, tab: EditorTab): TerminalCell? {
    val places = terminalCells.values
    if (terminalIdOf(tab.path) == null || places.isEmpty()) return null
    val window = places.reduce { all, place ->
      Rect(
        minOf(all.left, place.left),
        minOf(all.top, place.top),
        maxOf(all.right, place.right),
        maxOf(all.bottom, place.bottom),
      )
    }
    if (!window.contains(position)) return null
    return terminalCells
      .minBy { (_, place) ->
        val nearest =
          Offset(
            position.x.coerceIn(place.left, place.right),
            position.y.coerceIn(place.top, place.bottom),
          )
        (position - nearest).getDistanceSquared()
      }
      .key
  }

  /** `DockableEditorTabbedContainer.processDropOver`. */
  private fun dropAt(position: Offset): TabDrop? {
    // `getContentResponse`: nothing is dropped where there are no tabs.
    if (splitters.options.placement == TabPlacement.NONE) return null
    val id = windowAt(position) ?: return null
    // No other tab there: the whole window, whichever side.
    if (others(id).isEmpty()) return TabDrop(id)
    // `MultiRowLayout.getDropIndexFor`: in the blank part of a row, once more a little below and
    // above.
    val tolerance = with(density) { ROW_TOLERANCE.dp.toPx() }
    for (y in listOf(0f, tolerance, -tolerance)) {
      val (index, isInPinnedRow) = indexInRows(id, position + Offset(0f, y)) ?: continue
      // `DockableEditorTabbedContainer.add` asks for the pointer itself.
      return TabDrop(id, index, inPinnedRow = isInPinnedRow && y == 0f)
    }
    return TabDrop(id, side = dropSide(windows.of(id).bounds, position))
  }

  /**
   * `SingleRowLayout.getDropIndexFor`: before the tab under the pointer; over the gap it stays. Not
   * over a tab: null. Behind the tabs of the pinned ones' own row it is the other row's first
   * place, and true: the tab would be pinned there.
   */
  private fun indexInRows(window: Int, position: Offset): Pair<Int, Boolean>? {
    val state = windows.of(window)
    val bounds = state.tabRow.bounds
    if (position.x < bounds.left || position.x >= bounds.right) return null
    if (position.y < bounds.top || position.y > bounds.bottom) return null
    val others = others(window)
    val pinned = pinnedIn(window)
    val hasTwoRows = rowsOf(window) == 2
    val pinnedCount = if (splitters.options.separatesPinned) others.count { it in pinned } else 0
    val rowHeight = with(density) { (Islands.tabRowsHeight(2) - Islands.tabRowHeight).toPx() }
    val isUpper = position.y - bounds.top < rowHeight
    val isPinnedRow = hasTwoRows && isUpper != areTabsBelow
    val row =
      if (!hasTwoRows) others.indices
      else if (isPinnedRow) 0..<pinnedCount else pinnedCount..others.lastIndex
    val x = inRow(window, position.x, isPinnedRow || !hasTwoRows && pinnedCount > 0)
    val lefts = others.slice(row).map { state.tabs[it] ?: return null }
    val under = lefts.indexOfFirst { (left, width) -> x >= left && x < left + width }
    if (under >= 0) return row.first + under to false
    val current = drop?.takeIf { it.window == window }?.index
    val isOverGap = current in row && x < lefts.lastOrNull().let { it?.run { first + second } ?: 0 }
    return when {
      isOverGap && current != null -> current to false
      isPinnedRow -> pinnedCount to true
      else -> null
    }
  }

  /** What the rows of [window] draw, in order; null is the gap for the dragged tab. */
  fun rowOf(window: Int): List<String?> {
    val tab = dragged?.tab
    val index = drop?.takeIf { it.window == window }?.index
    if (tab == null) return paths(window)
    val others = others(window)
    if (index == null) return others
    val place = index.coerceAtMost(others.size)
    return others.take(place) + (if (isOut) null else tab.path) + others.drop(place)
  }

  fun isAway(window: Int, path: String) = isOut && dragged?.tab == EditorTab(window, path)

  /** The filled parts of the screen: where the tab would land, and the row it left empty. */
  fun areas(): List<Rect> {
    val tab = dragged?.tab
    if (tab == null || !isOut) return emptyList()
    fun rowsHeight(window: Int) = with(density) { Islands.tabRowsHeight(rowsOf(window)).toPx() }
    val emptied =
      windows
        .of(tab.window)
        .bounds
        .takeIf { tab.window in shown && others(tab.window).isEmpty() }
        ?.let {
          val height = rowsHeight(tab.window)
          if (areTabsBelow) it.copy(top = it.bottom - height) else it.copy(bottom = it.top + height)
        }
    val target = drop?.takeIf { it.index == null }
    val area = target?.let {
      val bounds = windows.of(it.window).bounds
      if (others(it.window).isEmpty()) bounds
      else {
        val height = rowsHeight(it.window)
        val editor =
          if (areTabsBelow) bounds.copy(bottom = bounds.bottom - height)
          else bounds.copy(top = bounds.top + height)
        editor.half(it.side)
      }
    }
    return listOfNotNull(emptied, area)
  }
}

/**
 * `DragHelper.processDrag`: a neighbour changes places with the dragged tab once the tab has moved
 * [ROOM_FACTOR] of the neighbour's width off its place. [index] is its place among the others,
 * whose widths are [widths]; [left] is where it is drawn, from the first tab's left edge.
 */
internal fun reorder(index: Int, left: Float, widths: List<Int>): Int {
  var place = index.coerceIn(0, widths.size)
  var start = widths.take(place).sum()
  while (place < widths.size && (left - start) * ROOM_FACTOR >= widths[place]) start +=
    widths[place++]
  while (place > 0 && (start - left) * ROOM_FACTOR >= widths[place - 1]) start -= widths[--place]
  return place
}

/**
 * `TabsUtil.getDropSideFor`: the side whose trapezoid, a fifth of [bounds] deep, holds [position];
 * null in the middle. Between two of them the earlier in the order right, left, bottom, top wins.
 */
internal fun dropSide(bounds: Rect, position: Offset): DropSide? {
  val x = (position.x - bounds.left) / bounds.width
  val y = (position.y - bounds.top) / bounds.height
  val distances =
    listOf(
      DropSide.RIGHT to 1 - x,
      DropSide.LEFT to x,
      DropSide.BOTTOM to 1 - y,
      DropSide.TOP to y,
    )
  return distances.minBy { it.second }.takeIf { it.second < SPLIT_RATIO }?.first
}

/** `TabsUtil.updateBoundsWithDropSide`. */
private fun Rect.half(side: DropSide?): Rect =
  when (side) {
    DropSide.LEFT -> copy(right = center.x)
    DropSide.RIGHT -> copy(left = center.x)
    DropSide.TOP -> copy(bottom = center.y)
    DropSide.BOTTOM -> copy(top = center.y)
    null -> this
  }

/** Follows the pointer that went [down] on [tab]; [coordinates] are the element's own. */
internal suspend fun AwaitPointerEventScope.followTab(
  drag: EditorTabDrag,
  tab: DraggedTab,
  down: PointerInputChange,
  coordinates: () -> LayoutCoordinates?,
  onStart: () -> Unit = {},
) {
  // The tab's row scrolls and the tab moves in it, so each position is turned at once.
  fun inRoot(position: Offset) =
    coordinates()?.takeIf { it.isAttached }?.localToRoot(position) ?: drag.pointer
  val density: Density = this
  drag.isHeld = tab.byTouch
  try {
    followDrag(
      down,
      start = {
        onStart()
        drag.start(tab, inRoot(down.position), density)
      },
      move = { drag.move(inRoot(it)) },
      finish = drag::finish,
      cancel = drag::cancel,
    )
  } finally {
    drag.isHeld = false
  }
}

/** Drags [tab] with the mouse. Inside the tab's `clickable`: a press on its × starts no drag. */
internal fun Modifier.dragsTab(drag: EditorTabDrag, tab: DraggedTab): Modifier = composed {
  val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
  onGloballyPositioned { coordinates[0] = it }
    .pointerInput(drag, tab.tab) {
      awaitEachGesture {
        val down = awaitFirstDown()
        if (down.type == PointerType.Mouse && currentEvent.buttons.isPrimaryPressed)
          followTab(drag, tab, down, { coordinates[0] })
      }
    }
}

/** A dragged tab in its row: shifted to the pointer, or without any width once it has left. */
internal fun Modifier.draggedInRow(drag: EditorTabDrag, tab: EditorTab): Modifier =
  if (drag.dragged?.tab != tab) this
  else
    layout { measurable, constraints ->
      val placeable = measurable.measure(constraints)
      layout(if (drag.isOut) 0 else placeable.width, placeable.height) {
        placeable.placeWithLayer(0, 0, zIndex = 1f) {
          if (drag.isOut) alpha = 0f else translationX = drag.shiftInRow()
        }
      }
    }

/** `TabLabel.paint` of a drop place: the tab's shape in the area's colour. */
@Composable
internal fun TabDropGap(drag: EditorTabDrag, modifier: Modifier) {
  val width = with(LocalDensity.current) { drag.width.toDp() }
  val shape =
    if (Islands.isIslands)
      Modifier.padding(horizontal = tabShapeMargin)
        .padding(top = Islands.editorTabShapeTop)
        .height(Islands.editorTabShapeHeight)
        .background(
          Islands.color(AREA_BACKGROUND),
          RoundedCornerShape(Islands.tabRadius),
        )
    else Modifier.height(Islands.tabRowHeight).background(Islands.color(AREA_BACKGROUND))
  Spacer(modifier.width(width).then(shape))
}

/** The drag of the window [dock] (null: the main one). */
@Composable
internal fun rememberTabDrag(
  shared: SharedByFrames,
  dock: Int?,
  session: ClientSession,
): EditorTabDrag {
  val windows = shared.editorWindows
  val drag = remember(shared) { EditorTabDrag(windows, shared.tabDrags::values) }
  val docks = LocalEditorDock.current
  drag.density = LocalDensity.current
  drag.onDrop = { tab, target, copy ->
    if (target != null) session.dropTab(tab.window, tab.path, target, copy)
    else if (docks != null) {
      val part = windows.of(tab.window).bounds
      val topLeft = drag.toScreen(part.topLeft)
      val size = (drag.toScreen(part.bottomRight) - topLeft).let { Size(it.x, it.y) }
      val place = docks.placeAround(drag.toScreen(drag.pointer), size)
      session.dropTabOutside(tab.window, tab.path, place, copy)
    }
  }
  drag.onTerminalDrop = { id, cell ->
    // `TerminalDockContainer.add`: the tab goes to the split under the pointer. It may be gone.
    if (cell in session.terminalSplits.cells) session.terminalSplits.activate(cell)
    session.moveTerminalToToolWindow(id)
  }
  DisposableEffect(drag) {
    shared.tabDrags[dock] = drag
    onDispose {
      drag.cancel()
      shared.tabDrags.remove(dock)
    }
  }
  return drag
}

/** On the root of [drag]'s window: tells it where that is on the screen. */
@Composable
internal fun Modifier.placesTabDrag(drag: EditorTabDrag): Modifier {
  // A point of the screen isn't zoomed.
  val scale = LocalDensity.current.density / IdeScale.factor
  return onGloballyPositioned { coordinates ->
    val root = coordinates.findRootCoordinates()
    drag.windowSize = root.size
    drag.toScreen = { root.localToScreen(it) / scale }
    drag.fromScreen = { root.screenToLocal(it * scale) }
  }
}

/** On [cell] of the Terminal window: a dragged terminal can be dropped there while it shows. */
@Composable
internal fun Modifier.takesTerminal(drag: EditorTabDrag, cell: TerminalCell): Modifier {
  DisposableEffect(drag, cell) { onDispose { drag.terminalCells -= cell } }
  val color = drag.terminalColor(cell)?.let { Islands.color(it) }
  return onGloballyPositioned { drag.terminalCells[cell] = it.boundsInRoot() }
    .drawWithContent {
      drawContent()
      if (color != null) drawRect(color)
    }
}

/** Over the editor windows while a tab is dragged: the area it would take, and its picture. */
@Composable
internal fun EditorTabDragOverlay(drag: EditorTabDrag) {
  val dragged = drag.dragged ?: return
  var origin by remember { mutableStateOf(Offset.Zero) }
  Box(
    Modifier.fillMaxSize()
      .onGloballyPositioned { origin = it.positionInRoot() }
      // The dragging pointer went down on the tab: a press here is a second finger's.
      .pointerInput(drag) {
        awaitEachGesture {
          awaitFirstDown().consume()
          drag.cancel()
        }
      },
  ) {
    if (!drag.isOut) return@Box
    val density = LocalDensity.current
    for (area in drag.areas()) with(density) {
      Box(
        Modifier.offset { (area.topLeft - origin).round() }
          .size(area.width.toDp(), area.height.toDp())
          .background(Islands.color(AREA_BACKGROUND)),
      )
    }
    if (drag.isGuest) return@Box
    if (LocalEditorDock.current != null) {
      // DragImageDialog: a window of its own, seen over the other windows and outside them.
      AppPopup(CentredOn(drag.pointer - origin), focusable = false) {
        TabPicture(dragged, Modifier)
      }
      return@Box
    }
    TabPicture(
      dragged,
      Modifier.layout { measurable, constraints ->
        val picture = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
          val at = drag.pointer - origin
          val gap = FINGER_GAP.dp.toPx()
          val above = at.y - gap - picture.height
          // Centred on the mouse; a finger would cover it there.
          val top =
            when {
              !dragged.byTouch -> at.y - picture.height / 2f
              above >= 0 -> above
              else -> at.y + gap
            }
          picture.place(Offset(at.x - picture.width / 2f, top).round())
        }
      },
    )
  }
}

/** A popup's middle at [point] of its parent, wherever on the screen that is. */
private class CentredOn(private val point: Offset) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ) = anchorBounds.topLeft + point.round() - popupContentSize.center
}

/** `JBTabsImpl.startDropOver`: the tab's icon and name, without its ×. */
@Composable
private fun TabPicture(dragged: DraggedTab, modifier: Modifier) =
  Row(
    modifier
      .height(Islands.tabRowHeight - 1.dp)
      .background(Islands.color("Label.background"))
      .padding(horizontal = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    dragged.iconPath?.let(LocalIcons.current::painter)?.let {
      Image(it, null, Modifier.size(16.dp))
      Spacer(Modifier.width(5.dp))
    }
    BasicText(
      dragged.name,
      style = LocalClientFonts.current.label(),
      maxLines = 1,
      softWrap = false,
    )
  }

private const val AREA_BACKGROUND = "DragAndDrop.areaBackground"

/** `ide.tabbedPane.dragOutMultiplier`. */
private const val DRAG_OUT_RATIO = .1f

/** `ide.tabbedPane.dragToSplitRatio`. */
private const val SPLIT_RATIO = .2f

/** `TabsUtil.UNSCALED_DROP_TOLERANCE`: this far above or below the row still counts as in it. */
private const val ROW_TOLERANCE = 15

/** `DragHelper.processDrag`: a neighbour gives way a little before the tab covers it. */
private const val ROOM_FACTOR = 1.3f

/** From a finger's middle to the picture. */
private const val FINGER_GAP = 32
