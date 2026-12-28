package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** The editor area's windows, as `EditorsSplitters` and `EditorWindow` split and merge them. */
class EditorsSplittersTest {
  private val oneTwo = EditorsSplitters().open("one").open("two")

  /** E.g. `[one *two | [*three / four*]]`: `|` side by side; the star is before a selected tab. */
  private fun EditorsSplitters.shown(node: SplitTree<Int> = root): String =
    when (node) {
      is SplitTree.Part ->
        window(node.part).let { window ->
          val tabs = window.paths.joinToString(" ") { if (it == window.selected) "*$it" else it }
          if (window.id == currentId) "($tabs)" else tabs
        }
      is SplitTree.Split ->
        "[${shown(node.first)} ${if (node.stacked) "/" else "|"} ${shown(node.second)}]"
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The new window has only the split file and the focus; a split of a window nests there.
   */
  @Test
  fun aSplitShowsTheFileInAWindowOfItsOwn() {
    val right = oneTwo.split(0, "two", stacked = false)
    assertEquals("[one *two | (*two)]", right.shown())
    assertEquals("[[one *two / (*one)] | *two]", right.split(0, "one", stacked = true).shown())
    assertFailsWith<IllegalStateException> { EditorsSplitters().split(0, "one", stacked = false) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Split and Move takes the tab along, and the only tab can't leave.
   */
  @Test
  fun splitAndMoveTakesTheTabAlong() {
    assertEquals("[*one | (*two)]", oneTwo.splitAndMove(0, "two", stacked = false).shown())
    val one = EditorsSplitters().open("one")
    assertFailsWith<IllegalStateException> { one.splitAndMove(0, "one", stacked = false) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/764
   *
   * A tab dropped on a side of an editor window gets a new window there and leaves its old one.
   */
  @Test
  fun aTabDroppedOnASideSplitsThere() {
    fun dropped(side: DropSide, copy: Boolean = false) =
      oneTwo.drop(0, "two", TabDrop(0, side = side), copy).shown()
    assertEquals("[(*two) | *one]", dropped(DropSide.LEFT))
    assertEquals("[*one | (*two)]", dropped(DropSide.RIGHT))
    assertEquals("[(*two) / *one]", dropped(DropSide.TOP))
    assertEquals("[*one / (*two)]", dropped(DropSide.BOTTOM))
    assertEquals("[one *two / (*two)]", dropped(DropSide.BOTTOM, copy = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/764
   *
   * A tab dropped on a row goes to that place; a window left without tabs goes. The only tab
   * dropped on its own window stays, and a file that is already there gets no second tab.
   */
  @Test
  fun aTabDroppedOnARowGoesToThatPlace() {
    val three = oneTwo.open("three")
    assertEquals("(*three one two)", three.drop(0, "three", TabDrop(0, index = 0)).shown())
    assertEquals("(two three *one)", three.drop(0, "one", TabDrop(0, index = 2)).shown())
    val split = three.splitAndMove(0, "three", stacked = false)
    assertEquals("(*three one two)", split.drop(1, "three", TabDrop(0, index = 0)).shown())
    assertEquals("(one two *three)", split.drop(1, "three", TabDrop(0)).shown())
    assertEquals("[*two | (*one three)]", split.drop(0, "one", TabDrop(1, index = 0)).shown())
    for (side in DropSide.entries + null) assertEquals(
      split,
      split.drop(1, "three", TabDrop(1, side = side)),
    )
    val both = oneTwo.split(0, "two", stacked = false)
    assertEquals("[*one | (*two)]", both.drop(0, "two", TabDrop(1, index = 0)).shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The opposite window is the only other one of the same split; the turned split keeps its tabs.
   */
  @Test
  fun aTabGoesToTheOppositeWindow() {
    val split = oneTwo.split(0, "two", stacked = false)
    assertEquals(listOf(1), split.siblings(0))
    assertEquals("[*two | (two *one)]", split.moveToOpposite(0, "one").shown())
    assertEquals("(two *one)", split.closeTab(0, "two").moveToOpposite(0, "one").shown())
    assertEquals("[one *two / (*two)]", split.changeOrientation(1).shown())
    assertEquals(emptyList(), oneTwo.siblings(0))
    val nested = split.split(1, "two", stacked = true)
    assertEquals(listOf(1, 2), nested.siblings(0))
    assertEquals("[one *two | [*two | (*two)]]", nested.changeOrientation(2).shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A file opens in the current window; one that is open only elsewhere is shown there.
   */
  @Test
  fun aFileOpensInTheCurrentWindowUnlessItIsOpenElsewhere() {
    val split = oneTwo.split(0, "two", stacked = false)
    assertEquals("[one *two | (two *three)]", split.open("three").shown())
    assertEquals("[(*one two) | *two]", split.open("one").shown())
    assertEquals("[one *two | (*two)]", split.open("two").shown())
    assertEquals("[one *two | (*two three)]", split.open("three", select = false).shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Closing a window's last tab removes the window; its neighbour gets the room and the focus. The
   * last window stays, empty.
   */
  @Test
  fun aWindowGoesWithItsLastTab() {
    val nested = oneTwo.split(0, "two", stacked = false).split(1, "one", stacked = true)
    assertEquals("[one *two | [*two / (*one)]]", nested.shown())
    assertEquals("[one *two | (*two)]", nested.closeTab(2, "one").shown())
    assertEquals("[one *two | (*one)]", nested.closeTab(1, "two").shown())
    assertEquals("()", EditorsSplitters().open("one").closeTab(0, "one").shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A deleted file goes out of every window. One it leaves empty shows another open file.
   */
  @Test
  fun aClosedFileGoesOutOfAllWindows() {
    val split = oneTwo.split(0, "two", stacked = false)
    assertEquals("[*one | (*one)]", split.closeFile("two").shown())
    assertEquals("[*two | (*two)]", split.closeFile("one").shown())
    val same = EditorsSplitters().open("one").split(0, "one", stacked = false)
    assertEquals("()", same.closeFile("one").shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Unsplit takes over the neighbours' other files, each right after the selected tab
   * (`addComposite`), and keeps the tab that is shown. Unsplit All repeats it.
   */
  @Test
  fun unsplitTakesOverTheOtherTabs() {
    val split = oneTwo.split(0, "two", stacked = false).open("three").open("four")
    assertEquals("[one *two | (two three *four)]", split.shown())
    assertEquals("(one *two four three)", split.unsplit(0).shown())
    assertEquals("(two three *four one)", split.unsplit(1).shown())
    val nested = split.split(1, "five", stacked = true)
    assertEquals("[one *two | (two three *four five)]", nested.unsplit(1).shown())
    assertEquals("(two three *four one five)", nested.unsplitAll(1).shown())
    assertFalse(nested.unsplitAll(1).inSplitter())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/763
   *
   * `editor.normalize.splits`: the parts in a row share its room evenly after a split, a close and
   * an unsplit (`normalizeProportionsIfNeed`). A divider of the other direction ends the row, and
   * without the setting every divider stays.
   */
  @Test
  fun equalizedParts() {
    fun EditorsSplitters.proportions() = root.splits().map { it.proportion }
    val set = oneTwo.copy(settings = SplitSettings(equalizes = true))
    val three = set.split(0, "two", stacked = false).split(1, "two", stacked = false)
    assertEquals(listOf(1 / 3f, 0.5f), three.proportions())
    assertEquals(listOf(1 / 4f, 1 / 3f, 0.5f), three.split(2, "two", stacked = false).proportions())
    val leftwards = set.split(0, "one", stacked = false).split(0, "one", stacked = false)
    assertEquals(listOf(1 - 1 / 3f, 0.5f), leftwards.proportions())
    val row = three.withProportion(0 to 1, 0.8f)
    assertEquals(listOf(0.8f, 0.5f), row.split(2, "two", stacked = true).proportions().take(2))
    val four = three.split(2, "two", stacked = false)
    assertEquals(listOf(1 / 3f, 0.5f), four.closeTab(3, "two").proportions())
    assertEquals(listOf(1 / 3f, 0.5f), four.unsplit(3).proportions())
    val plain = oneTwo.split(0, "two", stacked = false).split(1, "two", stacked = false)
    assertEquals(listOf(0.5f, 0.5f), plain.proportions())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/763
   *
   * Without `editor.open.inactive.splitter` a file opens in the current window, although another
   * one has it.
   */
  @Test
  fun aFileOpensInTheCurrentWindow() {
    val split = oneTwo.splitAndMove(0, "two", stacked = false)
    assertEquals("[(*one) | *two]", split.open("one").shown())
    val set = split.copy(settings = SplitSettings(prefersOpenTab = false))
    assertEquals("[*one | (two *one)]", set.open("one").shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Next and Previous Splitter go round; Open in Right Split uses the window that is there.
   */
  @Test
  fun splittersInOrder() {
    val split = oneTwo.split(0, "two", stacked = false).split(0, "one", stacked = true)
    assertEquals(2, split.currentId)
    assertEquals(1, split.moveToSplitter(forward = true).currentId)
    assertEquals(0, split.moveToSplitter(forward = false).currentId)
    assertEquals(0, split.setCurrentWindow(1).moveToSplitter(forward = true).currentId)
    assertEquals("[one *two | (*three)]", oneTwo.openInRightSplit("three").shown())
    val left = oneTwo.split(0, "two", stacked = false).setCurrentWindow(0)
    assertEquals("[one *two | (two *three)]", left.openInRightSplit("three").shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A divider is found by the windows beside it, so it moves on while others move too.
   */
  @Test
  fun aDividerMovesAlone() {
    val split = oneTwo.split(0, "two", stacked = false).split(1, "one", stacked = true)
    val outer = split.root as SplitTree.Split
    val moved = split.withProportion(outer.divider, 0.3f).withProportion(1 to 2, 0.7f)
    val root = moved.root as SplitTree.Split
    assertEquals(0.3f, root.proportion)
    assertEquals(0.7f, (root.second as SplitTree.Split).proportion)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A diff alone in its half stays in sight: a file opened from it goes to the other half.
   */
  @Test
  fun aFileOpenedFromADiffKeepsTheDiffInSight() {
    val split = EditorsSplitters().open("one").open("diff").splitAndMove(0, "diff", stacked = true)
    val after = split.settled(listOf("one", "diff", "two"), "two") { it == "diff" }
    assertEquals("[(one *two) / *diff]", after.shown())
    val beside = split.settled(listOf("one", "diff", "two"), "two")
    assertEquals("[*one / (diff *two)]", beside.shown())
  }

  private fun file(path: String) = EditorFile(path, "", emptyList(), emptyList())

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The session's many places set only the open files and the selected one; the windows follow.
   */
  @Test
  fun theWindowsFollowTheOpenFiles() {
    val state = SettledState(MutableStateFlow(SessionState()))
    state.update { it.copy(editors = listOf(file("one"), file("two")), selectedEditor = "two") }
    assertEquals("(one *two)", state.value.splitters.shown())

    state.update { it.withSplitters(it.splitters.split(0, "two", stacked = false)) }
    state.update { it.copy(editors = it.editors + file("three"), selectedEditor = "three") }
    assertEquals("[one *two | (two *three)]", state.value.splitters.shown())

    // The backend closed it: it leaves both windows, and the emptied one shows another file.
    state.update { it.copy(editors = listOf(file("one")), selectedEditor = "one") }
    assertEquals("[*one | (*one)]", state.value.splitters.shown())

    // Closed by the user, a window goes with its only tab.
    state.update { it.withSplitters(it.splitters.open("one", 0)) }
    state.update { it.copy(editors = it.editors + file("four"), selectedEditor = "four") }
    state.update { it.withSplitters(it.splitters.closeTab(0, "one")) }
    assertEquals("[(*four) | *one]", state.value.splitters.shown())
    state.update { it.withoutEditor("four") }
    assertEquals("(*one)", state.value.splitters.shown())
    assertEquals("one", state.value.selectedEditor)

    state.update { it.copy(editors = emptyList(), selectedEditor = null) }
    assertEquals("()", state.value.splitters.shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * Back in one window, the tabs have that window's order, not the one from before the split.
   */
  @Test
  fun theLastWindowKeepsItsOrder() {
    val state = SettledState(MutableStateFlow(SessionState()))
    state.update { it.copy(editors = listOf(file("one"), file("two")), selectedEditor = "two") }
    state.update { it.withSplitters(it.splitters.split(0, "two", stacked = false)) }
    state.update { it.withSplitters(it.splitters.closeTab(0, "two").moveToOpposite(0, "one")) }
    assertEquals("(two *one)", state.value.splitters.shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A file whose text hasn't come yet is selected already; closing another doesn't undo that.
   */
  @Test
  fun aFileStillLoadingStaysSelected() {
    val state =
      SettledState(
        MutableStateFlow(SessionState(editors = listOf(file("one")), selectedEditor = "two")),
      )
    state.update { it.withoutEditor("one") }
    assertEquals("two", state.value.selectedEditor)
    state.update { it.copy(editors = listOf(file("two"))) }
    assertEquals("(*two)", state.value.splitters.shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * An editor the backend opened gets its path later, and keeps its place in every window.
   */
  @Test
  fun aRenamedFileKeepsItsPlace() {
    val split = oneTwo.split(0, "one", stacked = true)
    assertEquals("[1 *two / (*1)]", split.rename("one", "1").shown())
  }

  /** All windows of the system: the main one, then the docks, e.g. `one *two || (*two)`. */
  private fun EditorsSplitters.shownAll() =
    (listOf(root) + docked.values).joinToString(" || ") { shown(it) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * Open in New Window shows the file in a dock too; what is split, merged or gone round there
   * leaves the main window's tree alone, and the other way round.
   */
  @Test
  fun aDockHasATreeOfItsOwn() {
    val docked = oneTwo.openInDock("two")
    assertEquals("one *two || (*two)", docked.shownAll())
    assertEquals("one *two || *two || (*two)", docked.openInDock("two").shownAll())
    assertFalse(docked.inSplitter())
    val split = docked.open("three").split(1, "three", stacked = false)
    assertEquals("one *two || [two *three | (*three)]", split.shownAll())
    assertEquals(true, split.inSplitter())
    assertFalse(split.inSplitter(0))
    assertEquals(listOf(1), split.siblings(2))
    assertEquals("one *two || [two *three / (*three)]", split.changeOrientation(2).shownAll())
    assertEquals("one *two || [(two *three) | *three]", split.moveToSplitter(true).shownAll())
    assertEquals("one *two || (*three two)", split.unsplitAll(2).shownAll())
    val moved = split.withProportion(1 to 2, 0.3f)
    assertEquals(0.3f, (moved.docked.getValue(1) as SplitTree.Split).proportion)
    assertEquals(split.root, moved.root)

    val both = split.split(0, "one", stacked = false)
    assertEquals("[one *two | (*one)] || [two *three | *three]", both.shownAll())
    assertEquals("(*one two) || [two *three | *three]", both.unsplitAll(3).shownAll())
    assertEquals(0, both.moveToSplitter(forward = true).currentId)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * A dock goes with its last tab, the main window stays, empty; the focus goes to the main window.
   */
  @Test
  fun aDockGoesWithItsLastTab() {
    val docked = oneTwo.openInDock("two")
    assertEquals("(one *two)", docked.closeTab(1, "two").shownAll())
    assertEquals("(one *two) || *two", docked.setCurrentWindow(0).shownAll())
    val split = docked.split(1, "two", stacked = true)
    assertEquals("one *two || (*two)", split.closeTab(2, "two").shownAll())
    val alone = docked.closeTab(0, "one").closeTab(0, "two")
    assertEquals(" || (*two)", alone.shownAll())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * A file closed everywhere leaves all trees: a half shows another file of its own tree, a dock
   * that has none goes.
   */
  @Test
  fun aClosedFileGoesOutOfTheDocksToo() {
    assertEquals("(*one)", oneTwo.openInDock("two").closeFile("two").shownAll())
    assertEquals("*two || (*two)", oneTwo.openInDock("two").closeFile("one").shownAll())
    val split = oneTwo.openInDock("two").open("three").split(1, "two", stacked = false)
    assertEquals("*one || [*three | (*three)]", split.closeFile("two").shownAll())
    val onlyInDock = EditorsSplitters().open("one").openInDock("two")
    assertEquals(" || (*two)", onlyInDock.closeFile("one").shownAll())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * A new file opens in the window with the focus. A diff alone in a dock stays in sight: the file
   * goes to the main window.
   */
  @Test
  fun aNewFileOpensWhereTheFocusIs() {
    val docked = oneTwo.openInDock("two")
    val files = listOf("one", "two", "three")
    assertEquals("one *two || (two *three)", docked.settled(files, "three").shownAll())
    assertEquals(
      "(one two *three) || *two",
      docked.setCurrentWindow(0).settled(files, "three").shownAll(),
    )
    assertEquals(
      "(one two *three) || *two",
      docked.settled(files, "three") { it == "two" }.shownAll(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * A file open only in a dock is open: it isn't closed with the main window's last tab, and the
   * main window doesn't take it.
   */
  @Test
  fun aFileOnlyInADockStaysOpen() {
    val state = SettledState(MutableStateFlow(SessionState()))
    state.update { it.copy(editors = listOf(file("one"), file("two")), selectedEditor = "two") }
    state.update { it.withSplitters(it.splitters.openInDock("two")) }
    state.update { it.withSplitters(it.splitters.closeTab(0, "two")) }
    assertEquals("*one || (*two)", state.value.splitters.shownAll())
    state.update { it.withSplitters(it.splitters.closeTab(0, "one")) }
    assertEquals(" || (*two)", state.value.splitters.shownAll())
    assertEquals(listOf("two"), state.value.editors.map { it.path })
    assertEquals("two", state.value.selectedEditor)
  }

  /** The dividers' places, outside in and first to last. */
  private fun EditorsSplitters.proportions() = root.splits().map { it.proportion }

  private fun EditorsSplitters.moved(goals: Map<SplitTree.Split<Int>, Float>) =
    goals.entries.fold(this) { splitters, (split, proportion) ->
      splitters.withProportion(split.divider, proportion)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/762
   *
   * Maximize Editor moves every divider around the window away from it, also one it was dragged
   * past; the others stay. When all are there it is Normalize Splits: all of them to the middle.
   */
  @Test
  fun maximizeMovesTheDividersAroundTheWindow() {
    // [0 | [1 / 2]], and 0 split once more: [[0 | 3] | [1 / 2]].
    val split =
      oneTwo
        .split(0, "two", stacked = false)
        .split(1, "two", stacked = true)
        .split(0, "one", stacked = false)
    assertEquals(listOf(0.5f, 0.5f, 0.5f), split.proportions())
    val maximized = split.moved(split.maximizedOrEven(2))
    assertEquals(listOf(0.1f, 0.5f, 0.1f), maximized.proportions())
    assertFalse(split.isMaximized(2))
    assertEquals(true, maximized.isMaximized(2))
    assertFalse(maximized.isMaximized(1))
    assertEquals(
      listOf(0.5f, 0.5f, 0.5f),
      maximized.moved(maximized.maximizedOrEven(2)).proportions(),
    )
    assertFalse(oneTwo.isMaximized(0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/761
   *
   * Stretch moves the nearest divider of its direction by 50, unless a side would get smaller
   * than 10.
   */
  @Test
  fun stretchMovesTheNearestDivider() {
    val split = oneTwo.split(0, "two", stacked = false).split(1, "two", stacked = true)
    fun stretched(side: DropSide, length: Float, from: EditorsSplitters = split) =
      from.moved(from.stretched(2, side) { length }).proportions()
    assertEquals(listOf(0.5f, 0.4f), stretched(DropSide.TOP, 500f))
    assertEquals(listOf(0.5f, 0.6f), stretched(DropSide.BOTTOM, 500f))
    assertEquals(listOf(0.4f, 0.5f), stretched(DropSide.LEFT, 500f))
    assertEquals(listOf(0.6f, 0.5f), stretched(DropSide.RIGHT, 500f))
    assertEquals(listOf(0.5f, 0.5f), stretched(DropSide.LEFT, 120f), "60 is too small")
    assertEquals(listOf(0.1f, 0.5f), stretched(DropSide.LEFT, 124f), "0.1 is the least")
    assertEquals(emptyMap(), oneTwo.stretched(0, DropSide.LEFT) { 500f })
    assertEquals(
      emptyMap(),
      oneTwo.split(0, "two", stacked = false).stretched(0, DropSide.TOP) { 500f },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/847
   *
   * Files not used lately go first, then the one not used for the longest time; the selected tab
   * goes last. A terminal stays and doesn't count.
   */
  @Test
  fun theTabsOverTheLimitAreTheOldestOnes() {
    val window = EditorWindow(0, listOf("a", "terminal", "b", "c", "d"), selected = "a")
    fun closing(limit: Int, kept: String? = null) =
      window.tabsOverLimit(
        limit,
        recent = listOf("d", "b", "c", "a"),
        isCounted = { it != "terminal" },
        canClose = { it != kept },
      )
    assertEquals(emptyList(), closing(4))
    assertEquals(listOf("c"), closing(3))
    assertEquals(listOf("c", "b", "d"), closing(1))
    assertEquals(listOf("b", "d"), closing(2, kept = "c"))
    assertEquals(
      listOf("b", "c"),
      window.tabsOverLimit(2, listOf("a", "d"), { it != "terminal" }, { true }),
      "not in the recent files",
    )
  }

  private fun EditorsSplitters.pinned(id: Int = 0) = window(id).pinned

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/851
   *
   * A pinned tab changes places with the first unpinned one, and stays there without its pin. A new
   * tab goes behind the pinned ones.
   */
  @Test
  fun pinnedTabsComeFirst() {
    val three = oneTwo.open("three")
    val pinned = three.withPin(0, "three", true)
    assertEquals("(*three two one)", pinned.shown())
    assertEquals("(*three two one)", pinned.withPin(0, "three", false).shown())
    val both = pinned.withPin(0, "one", true)
    assertEquals("(*three one two)", both.shown())
    assertEquals("(three one *new two)", both.open("new").shown())
    val restored =
      EditorsSplitters.of(
        SplitTree.Part(EditorWindow(0, listOf("a", "b"), "a", pinned = setOf("b"))),
        0,
      )
    assertEquals("(b *a)", restored.shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/851
   *
   * The pin goes along to a new window, with a merge, a rename and a reopened tab, and not to the
   * opposite window.
   */
  @Test
  fun aPinGoesWithItsTab() {
    val pinned = oneTwo.withPin(0, "two", true)
    val split = pinned.split(0, "two", stacked = false)
    assertEquals(setOf("two"), split.pinned(1))
    val moved = pinned.splitAndMove(0, "two", stacked = false)
    assertEquals(emptySet<String>() to setOf("two"), moved.pinned() to moved.pinned(1))
    val merged = moved.unsplit(0)
    assertEquals("(two *one)" to setOf("two"), merged.shown() to merged.pinned())
    assertEquals(
      emptySet(),
      oneTwo.withPin(0, "one", true).split(0, "two", false).moveToOpposite(0, "one").pinned(1),
    )
    assertEquals(setOf("new"), pinned.rename("two", "new").pinned())
    val closed = pinned.rememberClosed(0, "two").closeTab(0, "two")
    assertEquals(emptySet(), closed.pinned())
    assertEquals(setOf("two"), closed.reopenClosed(0, select = true).pinned())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/851
   *
   * Dropped among the pinned tabs a tab is pinned, behind them it is not.
   */
  @Test
  fun aTabDroppedAmongPinnedOnesIsPinned() {
    val tabs = oneTwo.open("three").withPin(0, "one", true)
    assertEquals(setOf("one", "three"), tabs.drop(0, "three", TabDrop(0, index = 0)).pinned())
    assertEquals(setOf("one"), tabs.drop(0, "three", TabDrop(0, index = 1)).pinned())
    assertEquals(emptySet(), tabs.drop(0, "one", TabDrop(0, index = 2)).pinned())
    assertEquals(setOf("one"), tabs.drop(0, "one", TabDrop(0, index = 0)).pinned())
    assertEquals(setOf("one"), tabs.drop(0, "one", TabDrop(0, side = DropSide.RIGHT)).pinned(1))
    // Issue 853: behind them, but in their own row.
    val inTheirRow = tabs.drop(0, "three", TabDrop(0, index = 1, inPinnedRow = true))
    assertEquals(setOf("one", "three"), inTheirRow.pinned())
    // In front of a pinned one it stays there, it doesn't go behind it.
    assertEquals("(*three one two)", tabs.drop(0, "three", TabDrop(0, index = 0)).shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/851
   *
   * The tab limit leaves a pinned tab open, though it counts.
   */
  @Test
  fun aPinnedTabStaysOverTheLimit() {
    val window = EditorWindow(0, listOf("a", "b", "c"), selected = "c", pinned = setOf("a"))
    assertEquals(listOf("b"), window.tabsOverLimit(2, listOf("c", "b", "a"), { true }, { true }))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * Without tabs nobody sees that a file is open in another window as well: it opens here.
   */
  @Test
  fun withoutTabsAFileOpensInTheCurrentWindow() {
    val split = oneTwo.splitAndMove(0, "two", stacked = false)
    val none = split.copy(options = EditorTabsOptions(placement = TabPlacement.NONE))
    assertEquals("[*one | (two *one)]", none.open("one").shown())
  }
}
