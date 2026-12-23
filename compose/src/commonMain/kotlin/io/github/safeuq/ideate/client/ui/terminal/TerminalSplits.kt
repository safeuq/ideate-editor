package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.terminal.TerminalTabOrigin
import io.github.safeuq.ideate.client.session.terminal.TerminalTabPlace
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.theme.Islands

/**
 * A part of the Terminal window: a [TerminalCell], or a [TerminalSplit] of two parts.
 * `InternalDecoratorImpl` is both, by its `mode` (`SINGLE` and `CELL`, or `VERTICAL_SPLIT` and
 * `HORIZONTAL_SPLIT`).
 */
sealed interface TerminalDecorator

/** A part with a header and tabs of its own, as a cell's `ContentManager`: [ids], in order. */
class TerminalCell : TerminalDecorator {
  val tabsState = TerminalTabsState()

  /** The cell's content, for the keyboard focus. */
  val focus = FocusRequester()
  var ids by mutableStateOf(emptyList<String>())
    internal set

  /** This cell's tabs among the window's [open] ones. */
  fun tabs(open: List<TerminalTabState>) = ids.mapNotNull { id -> open.firstOrNull { it.id == id } }
}

/** Two parts with a divider between them; [stacked]: [first] above [second], else beside it. */
class TerminalSplit(val stacked: Boolean, first: TerminalDecorator, second: TerminalDecorator) :
  TerminalDecorator {
  var first by mutableStateOf(first)
    internal set

  var second by mutableStateOf(second)
    internal set

  var proportion by mutableFloatStateOf(0.5f)
}

/**
 * How the Terminal window is split, from `InternalDecoratorImpl`: one cell at first. It lives above
 * the window, so it stays while the window is hidden. shortcut: a restart brings the tabs back in
 * one cell, as JetBrains Client does, but in the order they were opened, not the cells' order;
 * store them by cell when that is missed.
 */
class TerminalSplits {
  var root: TerminalDecorator by mutableStateOf(TerminalCell())
    private set

  /** The cell that has the focus, or had it last: new tabs from elsewhere open there. */
  var active by mutableStateOf(root as TerminalCell)
    private set

  /** Grows when [active] is to take the keyboard focus. */
  var focusRequests by mutableIntStateOf(0)
    private set

  /** The cells, first to last (`getOrderedCells`). */
  val cells: List<TerminalCell>
    get() = cellsOf(root)

  /**
   * Each terminal's view, by tab id. A view moves with its tab when the cells change, so it keeps
   * its scroll position and selection, as IntelliJ moves the component.
   */
  private val views = mutableMapOf<String, @Composable (@Composable () -> Unit) -> Unit>()

  internal fun view(id: String) = views.getOrPut(id) { movableContentOf { view -> view() } }

  fun cellOf(id: String): TerminalCell? = cells.firstOrNull { id in it.ids }

  /** [cell] has the focus now. */
  fun focused(cell: TerminalCell) {
    if (cell in cells) active = cell
  }

  /** Makes [cell] the active one and gives it the focus. */
  fun activate(cell: TerminalCell) {
    check(cell in cells) { "The cell isn't in the window any more" }
    active = cell
    focusRequests++
  }

  /**
   * Brings the cells up to date with the window's [tabs]: a new tab goes where its origin says
   * ([TerminalTabState.origin]), else to the active cell; restored ones to the front of the first.
   * A cell whose last tab is gone goes too.
   */
  fun settle(tabs: List<TerminalTabState>) {
    val known = cells.flatMap { it.ids }.toSet()
    val (restored, opened) = tabs.filter { it.id !in known }.partition { it.restored }
    if (restored.isNotEmpty())
      cells.first().let { it.ids = restored.map { tab -> tab.id } + it.ids }
    for (tab in opened) {
      val origin = tab.origin
      val cell = origin?.let { cellOf(it.tabId) } ?: active
      when (origin?.place) {
        TerminalTabPlace.RIGHT -> split(cell, tab.id, stacked = false)
        TerminalTabPlace.DOWN -> split(cell, tab.id, stacked = true)
        else -> {
          cell.ids += tab.id
          activate(cell)
        }
      }
    }
    val open = tabs.map { it.id }.toSet()
    views.keys.retainAll(open)
    for (cell in cells) if (!open.containsAll(cell.ids)) cell.ids = cell.ids.filter { it in open }
    cells.filter { it.ids.isEmpty() }.forEach(::remove)
  }

  /** Split and Move Right or Down: tab [id] leaves its cell for a new one. */
  fun splitAndMove(id: String, stacked: Boolean) {
    val cell = checkNotNull(cellOf(id)) { "No terminal tab $id" }
    check(cell.ids.size > 1) { "The cell's only tab can't leave it" }
    cell.ids -= id
    // `moveContent` adds the other tabs one by one to an empty cell, which selects the first.
    if (cell.tabsState.selectedId == id) cell.tabsState.selectedId = cell.ids.first()
    split(cell, id, stacked)
  }

  /** `splitWithContent`: tab [id] in a new cell after [cell], half and half, active. */
  private fun split(cell: TerminalCell, id: String, stacked: Boolean) {
    val new = TerminalCell()
    new.ids = listOf(id)
    replace(cell, TerminalSplit(stacked, cell, new))
    activate(new)
  }

  /** Unsplit is on for a cell whose sibling is a cell too. */
  fun canUnsplit(cell: TerminalCell): Boolean {
    val parent = parentOf(cell) ?: return false
    return parent.first is TerminalCell && parent.second is TerminalCell
  }

  /** `unsplit`: [cell] and its sibling become one, the first one's tabs first. */
  fun unsplit(cell: TerminalCell) {
    check(canUnsplit(cell)) { "Unsplit is off for this cell" }
    val parent = checkNotNull(parentOf(cell))
    val merged = parent.first as TerminalCell
    val selected = cell.tabsState.selectedId
    merged.ids += (parent.second as TerminalCell).ids
    merged.tabsState.knownIds = merged.ids
    merged.tabsState.selectedId = selected
    replace(parent, merged)
    activate(merged)
  }

  /** Next or Previous Splitter: the focus goes to the cell after or before the active one. */
  fun moveToSplitter(forward: Boolean): Boolean {
    val cells = cells
    if (cells.size == 1) return false
    activate(cells[(cells.indexOf(active) + if (forward) 1 else -1).mod(cells.size)])
    return true
  }

  /**
   * Runs the split action [actionId] (`TW.*`) on tab [tabId], from its menu or its keys; false when
   * it is off there. [open] opens a new terminal.
   */
  fun perform(actionId: String, tabId: String, open: (TerminalTabOrigin) -> Unit): Boolean {
    val cell = cellOf(tabId) ?: return false
    when (actionId) {
      "TW.SplitRight" -> open(TerminalTabOrigin(tabId, TerminalTabPlace.RIGHT))
      "TW.SplitDown" -> open(TerminalTabOrigin(tabId, TerminalTabPlace.DOWN))
      "TW.SplitAndMoveRight",
      "TW.SplitAndMoveDown" -> {
        if (cell.ids.size < 2) return false
        splitAndMove(tabId, stacked = actionId == "TW.SplitAndMoveDown")
      }
      "TW.Unsplit" -> if (canUnsplit(cell)) unsplit(cell) else return false
      "TW.MoveToNextSplitter" -> return moveToSplitter(forward = true)
      "TW.MoveToPreviousSplitter" -> return moveToSplitter(forward = false)
      else -> error("Not a split action: $actionId")
    }
    return true
  }

  /** The cell in the window's top-left corner shows the window's title. */
  fun isTopLeft(cell: TerminalCell) = cells.first() === cell

  /** The cell in the window's top-right corner shows ⋮ and Hide. */
  fun isTopRight(cell: TerminalCell): Boolean {
    var node = root
    while (node is TerminalSplit) node = if (node.stacked) node.first else node.second
    return node === cell
  }

  /** The empty [cell] goes; its sibling takes the room and the focus. The last cell stays. */
  private fun remove(cell: TerminalCell) {
    val parent = parentOf(cell) ?: return
    val sibling = if (parent.first === cell) parent.second else parent.first
    replace(parent, sibling)
    activate(cellsOf(sibling).first())
  }

  private fun parentOf(node: TerminalDecorator, from: TerminalDecorator = root): TerminalSplit? =
    if (from !is TerminalSplit) null
    else if (from.first === node || from.second === node) from
    else parentOf(node, from.first) ?: parentOf(node, from.second)

  private fun replace(old: TerminalDecorator, new: TerminalDecorator) {
    val parent = parentOf(old)
    if (parent == null) root = new
    else if (parent.first === old) parent.first = new else parent.second = new
  }

  private fun cellsOf(node: TerminalDecorator): List<TerminalCell> =
    when (node) {
      is TerminalCell -> listOf(node)
      is TerminalSplit -> cellsOf(node.first) + cellsOf(node.second)
    }
}

/**
 * The cells of [node], each drawn by [cell] as an island of its own, with dividers between them. In
 * JetBrains Client a `OnePixelSplitter` holds the cells, so between two islands there are their
 * insets and its 1-unit divider.
 */
@Composable
internal fun TerminalDecoratorView(
  node: TerminalDecorator,
  modifier: Modifier = Modifier,
  cell: @Composable (TerminalCell, Modifier) -> Unit,
) {
  key(node) {
    when (node) {
      is TerminalCell -> cell(node, modifier)
      is TerminalSplit ->
        SplitPane(
          node.stacked,
          node.proportion,
          onProportion = { node.proportion = it },
          modifier,
          gap =
            if (Islands.panelLine > 0.dp) Islands.panelLineWidth() else Islands.islandGap + 1.dp,
          first = { TerminalDecoratorView(node.first, Modifier.fillMaxSize(), cell) },
          second = { TerminalDecoratorView(node.second, Modifier.fillMaxSize(), cell) },
        )
    }
  }
}
