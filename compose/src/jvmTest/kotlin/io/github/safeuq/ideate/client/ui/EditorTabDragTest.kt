package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.DropSide
import io.github.safeuq.ideate.client.session.EditorTab
import io.github.safeuq.ideate.client.session.EditorTabsOptions
import io.github.safeuq.ideate.client.session.EditorsSplitters
import io.github.safeuq.ideate.client.session.TabDrop
import io.github.safeuq.ideate.client.session.TabPlacement
import io.github.safeuq.ideate.client.session.terminal.terminalEditorPath
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.terminal.TerminalCell
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/764
 *
 * Tabs could not be dragged. The places are the ones measured in JetBrains Client
 * (docs/plans/editor-splits.md): two windows of 500 x 400 side by side; the left one has the tabs
 * One, Two and Three, 100 wide each, the right one has Other.
 */
@OptIn(ExperimentalTestApi::class)
class EditorTabDragTest {
  private val states = EditorWindowStates()
  private var drag = EditorTabDrag(states)
  private val drops = mutableListOf<Triple<EditorTab, TabDrop?, Boolean>>()
  private val right: Int

  init {
    val three = EditorsSplitters().open("One").open("Two").open("Three")
    val both = three.split(0, "Other", stacked = false)
    right = both.currentId
    drag.splitters = both
    drag.shown = both.root.parts()
    drag.onDrop = { tab, target, copy -> drops += Triple(tab, target, copy) }
    place(0, 0f)
    place(right, 500f)
  }

  private fun place(window: Int, left: Float) {
    val state = states.of(window)
    state.bounds = Rect(left, 0f, left + 500f, 400f)
    state.tabRow.bounds = Rect(left, 0f, left + 460f, 40f)
    drag.splitters.window(window).paths.forEachIndexed { index, path ->
      state.tabs[path] = index * 100 to 100
    }
  }

  private fun start(path: String, window: Int = 0) {
    val left = states.of(window).tabs.getValue(path).first + states.of(window).bounds.left
    drag.start(DraggedTab(EditorTab(window, path), path, "", false), at(left + 50, 20), Density(1f))
  }

  private fun at(x: Number, y: Number) = Offset(x.toFloat(), y.toFloat())

  @Test
  fun aNeighbourMakesRoomBeforeTheTabCoversIt() {
    val widths = listOf(100, 100)
    assertEquals(0, reorder(0, left = 76f, widths))
    assertEquals(1, reorder(0, left = 77f, widths))
    // Counted from the new place: no jumping back and forth.
    assertEquals(1, reorder(1, left = 77f, widths))
    assertEquals(0, reorder(1, left = 23f, widths))
    assertEquals(2, reorder(0, left = 200f, widths))
    assertEquals(0, reorder(2, left = 0f, widths))
  }

  @Test
  fun theNearestEdgeWithinAFifthIsTheSide() {
    val bounds = Rect(500f, 100f, 1000f, 500f)
    assertEquals(DropSide.LEFT, dropSide(bounds, at(599, 300)))
    assertEquals(null, dropSide(bounds, at(601, 300)))
    assertEquals(DropSide.RIGHT, dropSide(bounds, at(950, 300)))
    assertEquals(DropSide.TOP, dropSide(bounds, at(750, 170)))
    assertEquals(DropSide.BOTTOM, dropSide(bounds, at(750, 430)))
    // In a corner the nearer edge, by its share of the size.
    assertEquals(DropSide.TOP, dropSide(bounds, at(560, 110)))
    assertEquals(DropSide.LEFT, dropSide(bounds, at(510, 160)))
  }

  @Test
  fun inItsRowTheTabChangesPlaces() {
    start("One")
    drag.move(at(140, 21))
    assertEquals(false, drag.isOut)
    assertEquals(listOf<String?>("Two", "One", "Three"), drag.rowOf(0))
    // One is drawn at 90, its place starts at 100.
    assertEquals(-10f, drag.shiftInRow())
    drag.finish(PointerKeyboardModifiers())
    assertEquals(listOf(Triple(EditorTab(0, "One"), TabDrop(0, 1), false)), drops.toList<Any>())
    assertEquals(null, drag.dragged)
  }

  /** The soft keyboard comes back while the finger rests: the filled half ends above it at once. */
  @Test
  fun theFilledHalfFollowsTheWindowsSize() {
    var drawn = emptyList<Rect>()
    showUi(1000, 400, content = { drawn = drag.areas() }) {
      start("Two")
      drag.move(at(980, 200))
      waitForIdle()
      assertEquals(listOf(400f), drawn.map { it.bottom })
      states.of(right).bounds = Rect(500f, 0f, 1000f, 300f)
      waitForIdle()
      assertEquals(listOf(300f), drawn.map { it.bottom })
    }
  }

  @Test
  fun aLittleDownwardsTakesTheTabOut() {
    start("Two")
    drag.move(at(150, 30))
    assertEquals(true, drag.isOut)
    // Back over its row: before the tab under the pointer, the gap in its place.
    drag.move(at(150, 20))
    assertEquals(listOf("One", null, "Three"), drag.rowOf(0))
    drag.move(at(20, 20))
    assertEquals(listOf(null, "One", "Three"), drag.rowOf(0))
  }

  @Test
  fun anEdgeSplitsAndTheMiddleTakesTheTab() {
    start("One")
    drag.move(at(510, 200))
    assertEquals(TabDrop(right, side = DropSide.LEFT), drag.drop)
    val halves = drag.areas()
    assertEquals(500f to 750f, halves.single().left to halves.single().right)
    assertEquals(400f, halves.single().bottom)
    drag.move(at(750, 200))
    assertEquals(TabDrop(right), drag.drop)
    // The blank part of the row, right of the last tab, is the upper edge.
    drag.move(at(800, 20))
    assertEquals(TabDrop(right, side = DropSide.TOP), drag.drop)
    drag.move(at(520, 20))
    assertEquals(TabDrop(right, index = 0), drag.drop)
    assertEquals(emptyList(), drag.areas())
  }

  @Test
  fun theOnlyTabOnItsOwnWindowFillsItWhole() {
    start("Other", right)
    drag.move(at(510, 200))
    assertEquals(TabDrop(right), drag.drop)
    assertEquals(Rect(500f, 0f, 1000f, 400f), drag.areas().last())
    // Elsewhere only its empty row stays filled.
    drag.move(at(10, 200))
    assertEquals(500f, drag.areas().first().left)
    assertEquals(TabDrop(0, side = DropSide.LEFT), drag.drop)
  }

  @Test
  fun outsideAndHiddenWindowsAreNoTarget() {
    start("One")
    drag.move(at(200, 600))
    assertEquals(null, drag.drop)
    drag.shown = listOf(0)
    drag.move(at(750, 200))
    assertEquals(null, drag.drop)
  }

  /** A window of the system at 2000, 100 on the screen; [drag]'s is at 0, 0. */
  private fun otherWindow(): Pair<EditorTabDrag, Int> {
    val docked = drag.splitters.openInDock("Docked")
    val part = docked.currentId
    val all = mutableListOf<EditorTabDrag>()
    val other = EditorTabDrag(states, { all })
    val main = EditorTabDrag(states, { all })
    all += listOf(main, other)
    for (each in all) {
      each.splitters = docked
      each.onDrop = { tab, target, copy -> drops += Triple(tab, target, copy) }
    }
    main.shown = docked.root.parts()
    other.shown = listOf(part)
    other.toScreen = { it + at(2000, 100) }
    other.fromScreen = { it - at(2000, 100) }
    drag = main
    place(part, 0f)
    return other to part
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/938
   *
   * Each window counts with its own place on the screen; the room between them is outside.
   */
  @Test
  fun aPlaceIsInAWindowOrOutsideAll() {
    val (other, _) = otherWindow()
    drag.windowSize = IntSize(1000, 600)
    other.windowSize = IntSize(500, 400)
    val places = listOf(at(999, 599), at(1500, 300), at(2010, 110), at(2010, 90), at(-1, 10))
    assertEquals(listOf(true, false, true, false, false), places.map(drag::isOverAWindow))
    assertEquals(true, other.isOverAWindow(at(-1900, 0)), "asked from the other window")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * Over another window of the system that one shows the place, by its own coordinates, and the
   * first one its places again when the pointer comes back.
   */
  @Test
  fun anotherWindowShowsThePlaceWhileThePointerIsOverIt() {
    val (other, part) = otherWindow()
    start("One")
    drag.move(at(2010, 300))
    assertEquals(null, drag.drop)
    assertEquals(TabDrop(part, side = DropSide.LEFT), other.drop)
    assertEquals(listOf(Rect(0f, 30f, 250f, 400f)), other.areas())
    assertEquals(true, other.isGuest)
    drag.move(at(2020, 120))
    assertEquals(listOf(null, "Docked"), other.rowOf(part))
    drag.move(at(750, 200))
    assertEquals(null, other.dragged)
    assertEquals(TabDrop(right), drag.drop)
    drag.move(at(2020, 120))
    drag.finish(PointerKeyboardModifiers())
    assertEquals(listOf(Triple(EditorTab(0, "One"), TabDrop(part, 0), false)), drops.toList<Any>())
    assertEquals(listOf(null, null), listOf(drag.dragged, other.dragged))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * Escape in the window under the pointer, or in the one the tab came from, puts it back.
   */
  @Test
  fun escapeInEitherWindowPutsTheTabBack() {
    val (other, _) = otherWindow()
    for (window in listOf(other, drag)) {
      start("One")
      drag.move(at(2250, 300))
      window.cancel()
      assertEquals(listOf(null, null), listOf(drag.dragged, other.dragged))
      drag.finish(PointerKeyboardModifiers())
    }
    assertEquals(emptyList(), drops)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/833
   *
   * The Terminal window's cells take a dragged terminal, and only that. A file over them, and any
   * tab outside every place, is dropped outside as before; Escape drops nothing. All cells have a
   * faint colour while a terminal is dragged, also in another window of the system; under the
   * pointer only the cell that takes it has one, a stronger one.
   */
  @Test
  fun aCellOfTheTerminalWindowTakesATerminalOnly() {
    val terminal = terminalEditorPath("shell")
    val (other, part) = otherWindow()
    val opened = drag.splitters.open(terminal, part)
    for (each in listOf(drag, other)) each.splitters = opened
    place(part, 0f)
    val (left, below) = List(2) { TerminalCell() }
    drag.terminalCells[left] = Rect(0f, 400f, 495f, 600f)
    drag.terminalCells[below] = Rect(505f, 400f, 1000f, 600f)
    val terminals = mutableListOf<Pair<String, TerminalCell>>()
    for (each in listOf(drag, other)) each.onTerminalDrop = { id, cell -> terminals += id to cell }

    fun colors() = listOf(left, below).map(drag::terminalColor)
    val hint = "ToolWindow.DragAndDrop.hintBackground"
    val area = "ToolWindow.DragAndDrop.areaBackground"

    start("One")
    drag.move(at(200, 500))
    assertEquals(null, drag.terminalDrop)
    assertEquals(emptyList(), drag.areas())
    assertEquals(listOf(null, null), colors())
    drag.finish(PointerKeyboardModifiers())
    assertEquals(listOf(Triple(EditorTab(0, "One"), null, false)), drops.toList<Any>())
    drops.clear()

    // From the other window of the system: at 2000, 100 on the screen.
    fun startTerminal() {
      val place = states.of(part).tabs.getValue(terminal).first + 50
      other.start(
        DraggedTab(EditorTab(part, terminal), "shell", "", false),
        at(place, 20),
        Density(1f),
      )
    }
    startTerminal()
    assertEquals(listOf(null, null), colors(), "still in its row")
    other.move(at(-1300, 900))
    assertEquals(listOf<String?>(hint, hint), colors())
    other.move(at(-1300, 400))
    assertEquals(below, drag.terminalDrop)
    assertEquals(listOf(null, area), colors())
    // Between the two cells: the nearer one.
    other.move(at(-1498, 400))
    assertEquals(below, drag.terminalDrop)
    other.move(at(-1503, 400))
    assertEquals(left, drag.terminalDrop)
    other.move(at(-1800, 400))
    assertEquals(left, drag.terminalDrop)
    drag.cancel()
    other.finish(PointerKeyboardModifiers())
    assertEquals(null, drag.terminalDrop)
    assertEquals(listOf(null, null), colors())
    assertEquals(emptyList(), terminals)

    startTerminal()
    other.move(at(-1300, 400))
    other.finish(PointerKeyboardModifiers())
    assertEquals(listOf("shell" to below), terminals)
    assertEquals(listOf(null, null), colors())
    assertEquals(null, drag.terminalDrop)
    startTerminal()
    other.move(at(-1300, 900))
    other.finish(PointerKeyboardModifiers())
    assertEquals(1, terminals.size)
    assertEquals(listOf(Triple(EditorTab(part, terminal), null, false)), drops.toList<Any>())
  }

  @Test
  fun aCancelledDragDropsNothing() {
    start("One")
    drag.move(at(750, 200))
    drag.cancel()
    drag.move(at(760, 200))
    drag.finish(PointerKeyboardModifiers())
    assertEquals(emptyList(), drops.toList())
    assertEquals(listOf<String?>("One", "Two", "Three"), drag.rowOf(0))
  }

  /**
   * A finger's long press opens the menu; moved on, the menu closes and the tab is dragged. A
   * second finger puts it back.
   */
  @Test
  fun aFingerDragsAfterALongPress() {
    var closedMenus = 0
    showUi(
      1000,
      400,
      {
        // No menu: the test scene would give it the finger's moves. On Android it is another
        // window.
        val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
        ContextMenuArea(
          entries = { emptyList() },
          Modifier.size(100.dp, 40.dp).onGloballyPositioned { coordinates[0] = it },
          afterLongPress = { down, closeMenu ->
            followTab(
              drag,
              DraggedTab(EditorTab(0, "One"), "One", "", byTouch = true),
              down,
              { coordinates[0] },
              onStart = {
                closedMenus++
                closeMenu()
              },
            )
          },
        ) {}
        EditorTabDragOverlay(drag)
      },
    ) {
      fun hold() {
        onAllNodes(isRoot())[0].performTouchInput {
          down(Offset(50f, 20f))
          advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
          move()
        }
        waitForIdle()
      }
      fun finger(action: TouchInjectionScope.() -> Unit) {
        onAllNodes(isRoot())[0].performTouchInput(action)
        waitForIdle()
      }
      hold()
      assertEquals(0, closedMenus)
      assertEquals(true, drag.isHeld)
      finger { moveTo(Offset(950f, 200f)) }
      assertEquals(1, closedMenus)
      assertEquals(TabDrop(right, side = DropSide.RIGHT), drag.drop)
      finger { down(1, Offset(600f, 200f)) }
      assertEquals(null, drag.dragged)
      finger {
        up(1)
        up()
      }
      assertEquals(emptyList(), drops)
      assertEquals(false, drag.isHeld)

      hold()
      finger { moveTo(Offset(950f, 200f)) }
      finger { up() }
      assertEquals(
        listOf(Triple(EditorTab(0, "One"), TabDrop(right, side = DropSide.RIGHT), false)),
        drops.toList<Any>(),
      )
    }
  }

  /** The tabs One to Four with [pinned] ones first, in their own row; 100 wide each. */
  private fun placeRows(
    vararg pinned: String,
    separatesPinned: Boolean = true,
    placement: TabPlacement = TabPlacement.TOP,
  ) {
    var splitters = drag.splitters.open("Four", 0)
    for (path in pinned) splitters = splitters.withPin(0, path, true)
    drag.splitters =
      splitters.copy(
        options = EditorTabsOptions(separatesPinned = separatesPinned, placement = placement),
      )
    place(0, 0f)
    val height = Islands.tabRowsHeight(drag.rowsOf(0)).value
    val top = if (placement == TabPlacement.BOTTOM) states.of(0).bounds.bottom - height else 0f
    states.of(0).tabRow.bounds = Rect(0f, top, 460f, top + height)
    if (separatesPinned)
      (drag.splitters.window(0).paths - pinned.toSet()).forEachIndexed { index, path ->
        states.of(0).tabs[path] = index * 100 to 100
      }
  }

  /** The middle of the pinned tabs' row, and of the other one. */
  private val upper = 15
  private val lower = 50

  private fun startIn(row: Int, path: String) {
    val left = states.of(0).tabs.getValue(path).first
    drag.start(DraggedTab(EditorTab(0, path), path, "", false), at(left + 50, row), Density(1f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * Each editor window has two rows only while it has pinned and other tabs and the option is on.
   */
  @Test
  fun eachWindowHasItsOwnRows() {
    placeRows("One")
    assertEquals(listOf(2, 1), listOf(0, right).map(drag::rowsOf))
    assertEquals(listOf(1, 0), listOf(0, right).map(drag::pinnedRowSize))
    placeRows("One", "Two", "Three", "Four")
    assertEquals(1 to 4, drag.rowsOf(0) to drag.pinnedRowSize(0))
    drag.splitters = EditorsSplitters().open("One").open("Two")
    placeRows("One", separatesPinned = false)
    assertEquals(1 to 0, drag.rowsOf(0) to drag.pinnedRowSize(0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * Behind the pinned tabs in their row: the gap is there, and only the drop pins the tab.
   */
  @Test
  fun aTabDroppedInTheUpperRowIsPinnedThere() {
    placeRows("One")
    startIn(lower, "Three")
    drag.move(at(300, upper))
    assertEquals(true, drag.isOut)
    assertEquals(listOf("One", null, "Two", "Four"), drag.rowOf(0))
    assertEquals(2 to 2, drag.rowsOf(0) to drag.pinnedRowSize(0))
    assertEquals(setOf("One"), drag.splitters.window(0).pinned)
    drag.finish(PointerKeyboardModifiers())
    val target = TabDrop(0, 1, inPinnedRow = true)
    assertEquals(listOf(Triple(EditorTab(0, "Three"), target, false)), drops.toList<Any>())
    assertEquals(setOf("One", "Three"), drag.splitters.drop(0, "Three", target).window(0).pinned)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * A pinned tab over the first of the others goes behind the pinned ones and stays pinned; over
   * the next one it goes between those two and loses its pin.
   */
  @Test
  fun aPinnedTabGoesToTheLowerRow() {
    placeRows("One", "Two")
    startIn(upper, "Two")
    drag.move(at(50, lower))
    assertEquals(TabDrop(0, 1), drag.drop)
    assertEquals(2, drag.pinnedRowSize(0), "the gap is in the upper row")
    drag.move(at(150, lower))
    assertEquals(TabDrop(0, 2), drag.drop)
    assertEquals(listOf("One", "Three", null, "Four"), drag.rowOf(0))
    assertEquals(1, drag.pinnedRowSize(0))
    // The tab under the pointer made room: the gap keeps its place.
    states.of(0).tabs["Four"] = 200 to 100
    drag.move(at(151, lower))
    assertEquals(TabDrop(0, 2), drag.drop)
    // Behind the last tab the editor is split.
    drag.move(at(400, lower))
    assertEquals(TabDrop(0, side = DropSide.TOP), drag.drop)
    assertEquals(setOf("One"), drag.splitters.drop(0, "Two", TabDrop(0, 2)).window(0).pinned)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * Over the gap between two pinned tabs it stays there, it isn't behind them.
   */
  @Test
  fun theGapBetweenPinnedTabsStays() {
    placeRows("One", "Two")
    startIn(lower, "Three")
    drag.move(at(150, upper))
    assertEquals(TabDrop(0, 1), drag.drop)
    states.of(0).tabs["Two"] = 200 to 100
    drag.move(at(151, upper))
    assertEquals(TabDrop(0, 1), drag.drop)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * The last pinned tab leaves: one row is left at once, and the drag goes on.
   */
  @Test
  fun theUpperRowGoesWithItsLastTab() {
    placeRows("One")
    startIn(upper, "One")
    drag.move(at(50, 200))
    assertEquals(true, drag.isOut)
    assertEquals(1 to 0, drag.rowsOf(0) to drag.pinnedRowSize(0))
    drag.move(at(250, 200))
    assertEquals(TabDrop(0), drag.drop)
    assertEquals("One", drag.dragged?.name)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * A tab changes places in its own row only, and leaves two rows by a tenth of their height.
   */
  @Test
  fun aTabChangesPlacesInItsOwnRow() {
    placeRows("One", "Two")
    startIn(lower, "Four")
    drag.move(at(-10, lower + 5))
    assertEquals(false, drag.isOut)
    assertEquals(listOf<String?>("One", "Two", "Four", "Three"), drag.rowOf(0))
    assertEquals(0f, drag.shiftInRow())
    drag.cancel()
    startIn(upper, "One")
    drag.move(at(250, upper))
    assertEquals(listOf<String?>("Two", "One", "Three", "Four"), drag.rowOf(0))
    assertEquals(2, drag.pinnedRowSize(0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/853
   *
   * What would be filled for a split starts below both rows.
   */
  @Test
  fun aSplitsPlaceIsBelowBothRows() {
    placeRows("One")
    startIn(lower, "Three")
    drag.move(at(490, 200))
    assertEquals(TabDrop(0, side = DropSide.RIGHT), drag.drop)
    assertEquals(Islands.tabRowsHeight(2).value, drag.areas().single().top)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * With the tabs at the bottom the pinned ones' row is the lower one, and a split's place ends
   * above both rows.
   */
  @Test
  fun atTheBottomThePinnedRowIsTheLowerOne() {
    placeRows("One", placement = TabPlacement.BOTTOM)
    val top = states.of(0).tabRow.bounds.top.toInt()
    startIn(top + upper, "Three")
    drag.move(at(300, top + lower))
    assertEquals(TabDrop(0, 1, inPinnedRow = true), drag.drop)
    drag.move(at(50, top + upper))
    assertEquals(TabDrop(0, 1), drag.drop, "before Two in the upper row")
    drag.move(at(490, 200))
    assertEquals(TabDrop(0, side = DropSide.RIGHT), drag.drop)
    assertEquals(top.toFloat(), drag.areas().single().bottom)
    assertEquals(0f, drag.areas().single().top)
  }
}
