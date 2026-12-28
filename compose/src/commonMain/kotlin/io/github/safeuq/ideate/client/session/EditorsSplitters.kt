package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.terminal.terminalIdOf
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** The tab of [path] in the [EditorWindow] with the id [window]. */
@Serializable data class EditorTab(val window: Int, val path: String)

/** How far `Splitter.setProportion` lets an editor divider go. */
private const val MIN_PROPORTION = 0.1f
private const val MAX_PROPORTION = 0.9f

/** One step of `StretchSplitAction`, and what is left at least of the part that shrinks, in dp. */
private const val STRETCH_STEP = 50f
private const val STRETCH_LEAST = 10f

/**
 * A side of an editor window: a dragged tab splits there (`TabsUtil.getDropSideFor`), or Stretch
 * moves the divider that way.
 */
enum class DropSide {
  LEFT,
  TOP,
  RIGHT,
  BOTTOM,
}

/**
 * Where a dragged tab lands in the editor window [window]: in a new one on its [side], or in its
 * tab row before the tab at [index], not counting the dragged one; with neither after the selected
 * tab. [inPinnedRow]: behind the last tab of the pinned ones' own row.
 */
data class TabDrop(
  val window: Int,
  val index: Int? = null,
  val side: DropSide? = null,
  val inPinnedRow: Boolean = false,
)

/** A closed tab and the place it had among its window's tabs. */
data class ClosedTab(val path: String, val index: Int, val isPinned: Boolean = false)

/** One part of the editor area, from IntelliJ's `EditorWindow`: its tabs, the [selected] one. */
@Serializable
data class EditorWindow(
  val id: Int,
  val paths: List<String> = emptyList(),
  val selected: String? = null,
  /** `removedTabs`: the tabs the user closed here, the last one at the end. */
  @Transient val closed: List<ClosedTab> = emptyList(),
  /** `EditorComposite.isPinned`: the paths of the pinned tabs. */
  val pinned: Set<String> = emptySet(),
  /**
   * `EditorComposite.isPreview`: the tab the next opened file replaces; a window has one at most.
   */
  val preview: String? = null,
  /** [paths] in the order of their titles; null: not sorted. [settled] keeps it. */
  @Transient private val sorted: List<String>? = null,
) {
  /** `JBTabsImpl.getTabs`: the tabs as the row shows them; [paths] keeps the user's order. */
  val tabs: List<String>
    get() = sorted?.let { order -> order.filter { it in paths } + (paths - order.toSet()) } ?: paths

  /** `JBTabsImpl.sortTabsAlphabetically`: the pinned ones and the others each on their own. */
  fun sortedBy(titleOf: ((path: String) -> String)?): EditorWindow {
    val order = titleOf?.let {
      val byTitle = paths.sortedWith { one, other -> naturalCompare(it(one), it(other)) }
      byTitle.filter { path -> path in pinned } + byTitle.filter { path -> path !in pinned }
    }
    return if (order == sorted) this else copy(sorted = order)
  }

  /** `addComposite`: a new tab goes to [index], or right after the selected one. */
  fun add(path: String, select: Boolean = true, index: Int? = null): EditorWindow =
    copy(
      paths =
        if (path in paths) paths
        else
          paths.toMutableList().apply {
            add(index?.coerceIn(0, size) ?: indexForNewTab(paths, selected), path)
          },
      selected = if (select || selected == null) path else selected,
    )

  fun remove(
    path: String,
    rule: TabAfterClosing = TabAfterClosing.LEFT,
    lastUsed: List<String> = emptyList(),
  ): EditorWindow =
    copy(
      paths = paths - path,
      pinned = pinned - path,
      preview = preview.takeIf { it != path },
      selected =
        if (selected == path) tabToSelectAfterClose(tabs, tabs.indexOf(path), rule, lastUsed)
        else selected,
    )

  /**
   * `EditorWindow.doTrimSize` and `getTabClosingOrder`: the tabs to close so that at most [limit]
   * stay. First the files that aren't in [recent] (the last used one first), then the ones not used
   * for the longest time, the selected tab last. The tabs [isCounted] leaves out stay and don't
   * count; pinned ones and the ones [canClose] refuses stay, but count.
   */
  fun tabsOverLimit(
    limit: Int,
    recent: List<String>,
    isCounted: (path: String) -> Boolean,
    canClose: (path: String) -> Boolean,
  ): List<String> {
    val counted = paths.filter(isCounted)
    val order = (counted - recent.toSet()) + recent.asReversed().filter { it in counted }
    return (order.filter { it != selected } + order.filter { it == selected })
      .filter { it !in pinned && canClose(it) }
      .take((counted.size - limit).coerceAtLeast(0))
  }

  /** `setFilePinned`; the tab is open here. */
  fun withPin(path: String, isPinned: Boolean): EditorWindow {
    require(path in paths) { "Not open in window $id: $path" }
    return copy(
      pinned = if (isPinned) pinned + path else pinned - path,
      preview = preview.takeUnless { isPinned && it == path },
    )
  }

  /** The tab of [path] is the preview from now on, at the place of the one before it. */
  fun withPreview(path: String): EditorWindow {
    require(path in paths && path !in pinned) { "No preview in window $id: $path" }
    val others = paths - path
    val place = others.indexOf(preview)
    val order = if (place < 0) paths else others.toMutableList().apply { add(place, path) }
    return copy(paths = order, preview = path)
  }

  /**
   * `JBTabsImpl.groupPinnedFirst`: each pinned tab behind an unpinned one changes places with the
   * first unpinned one, e.g. `a b C` is `C b a`. A tab that is unpinned stays where it is.
   */
  fun pinnedFirst(): EditorWindow {
    if (pinned.isEmpty()) return this
    val order = paths.toMutableList()
    var firstUnpinned = order.indexOfFirst { it !in pinned }
    if (firstUnpinned < 0) return this
    for (index in firstUnpinned + 1..order.lastIndex) {
      if (order[index] !in pinned) continue
      order[index] = order[firstUnpinned].also { order[firstUnpinned] = order[index] }
      firstUnpinned++
    }
    return copy(paths = order)
  }

  /** `CloseAllEditorsButActiveAction.closeAllExcept`: the tabs that close when [path] stays. */
  fun othersToClose(path: String?): List<String> = unpinned.filter { it != path }

  val isSelectedPinned: Boolean
    get() = selected in pinned

  val unpinned: List<String>
    get() = paths.filter { it !in pinned }
}

/** IntelliJ's advanced settings for splits, with its defaults. */
data class SplitSettings(
  /**
   * `editor.normalize.splits`: a split, a close and an unsplit give the parts in a row even room.
   */
  val equalizes: Boolean = false,
  /** `editor.open.inactive.splitter`: a file open in another part is shown there. */
  val prefersOpenTab: Boolean = true,
)

/**
 * The windows of the editor area and how they are split, from IntelliJ's `EditorsSplitters` and
 * `EditorWindow`. The client alone knows of them (docs/plans/editor-splits.md). There is always a
 * window; it is empty when no file is open.
 *
 * [root] is the main window's tree. [docked] has one more for each window of the system that shows
 * only editors (`DockableEditorTabbedContainer`, docs/plans/editor-windows.md), e.g. `{1:
 * Part(1)}`: the dock with the id 1 shows the editor window 1. All trees share [windows],
 * [currentId] and the ids. A dock is never empty, it goes with its last tab.
 */
data class EditorsSplitters(
  val root: SplitTree<Int> = SplitTree.Part(0),
  val docked: Map<Int, SplitTree<Int>> = emptyMap(),
  val windows: Map<Int, EditorWindow> = mapOf(0 to EditorWindow(0)),
  val currentId: Int = 0,
  private val nextId: Int = 1,
  /** The editor window last used in each dock the focus has left; null: in the main window. */
  private val lastIn: Map<Int?, Int> = emptyMap(),
  val settings: SplitSettings = SplitSettings(),
  /** The Editor Tabs page. */
  val options: EditorTabsOptions = EditorTabsOptions(),
  /**
   * The files that were selected, the last one at the end. shortcut: empty after a start, and
   * IntelliJ's isn't; read `EditorHistoryManager`'s entries when someone misses them.
   */
  val lastUsed: List<String> = emptyList(),
) {
  /** `currentWindow`: the one that has the focus, or had it last. */
  val currentWindow: EditorWindow
    get() = window(currentId)

  /** `getOrderedWindows` of the main window, then of the docks. */
  val orderedWindows: List<EditorWindow>
    get() = (listOf(root) + docked.values).flatMap { it.parts() }.map(::window)

  /** The dock editor window [id] is in; null: the main window. */
  fun dockOf(id: Int): Int? = docked.entries.firstOrNull { id in it.value.parts() }?.key

  /** The dock the user works in; null: the main window. */
  val activeDock: Int?
    get() = dockOf(currentId)

  /** The main window's tree or a dock's: the one window [id] is in. */
  private fun treeOf(id: Int): SplitTree<Int> = dockOf(id)?.let(docked::getValue) ?: root

  /** [tree] in the place of [treeOf] window [id]. */
  private fun withTree(id: Int, tree: SplitTree<Int>): EditorsSplitters =
    dockOf(id)?.let { copy(docked = docked + (it to tree)) } ?: copy(root = tree)

  /**
   * The current editor window of the dock [dock] (null: of the main window): [currentId], or the
   * one used last there while the focus is in another window of the system.
   */
  fun currentIn(dock: Int?): Int {
    val ids = (if (dock == null) root else docked.getValue(dock)).parts()
    return listOf(currentId, lastIn[dock]).firstOrNull { it in ids } ?: ids.first()
  }

  private val mainWindowId: Int
    get() = currentIn(null)

  /** What [currentIn] answers once the focus is in another window. */
  private fun leaving(): Map<Int?, Int> = lastIn + (dockOf(currentId) to currentId)

  fun window(id: Int): EditorWindow = checkNotNull(windows[id]) { "No editor window $id" }

  fun windowsWith(path: String): List<EditorWindow> = orderedWindows.filter { path in it.paths }

  private fun update(window: EditorWindow) =
    copy(windows = windows + (window.id to window.pinnedFirst()))

  /** `EditorWindow.setFilePinned`: the tab of [path] in window [id]. */
  fun withPin(id: Int, path: String, isPinned: Boolean): EditorsSplitters =
    update(window(id).withPin(path, isPinned))

  /** The tab of [path] in window [id] is its preview; the one before is an open tab still. */
  fun withPreview(id: Int, path: String): EditorsSplitters = update(window(id).withPreview(path))

  /** The tab of [path] is a normal one in window [id], or in every window. */
  fun kept(path: String, id: Int? = null): EditorsSplitters =
    if (windows.values.none { it.preview == path && (id == null || it.id == id) }) this
    else
      copy(
        windows =
          windows.mapValues { (_, window) ->
            if (window.preview == path && (id == null || window.id == id))
              window.copy(preview = null)
            else window
          },
      )

  fun setCurrentWindow(id: Int): EditorsSplitters =
    copy(currentId = window(id).id, lastIn = leaving())

  /**
   * `EditorsSplitters.getOrCreateCurrentWindow`: another window only when [path] is open there and
   * not here, and only one of the same tree. Open in a dock alone, a file opened from the main
   * window gets a tab there too. Without [SplitSettings.prefersOpenTab], or without tabs, it is
   * always the current one.
   */
  fun windowToOpen(path: String): EditorWindow =
    if (
      !settings.prefersOpenTab ||
        options.placement == TabPlacement.NONE ||
        path in currentWindow.paths
    )
      currentWindow
    else treeOf(currentId).parts().map(::window).firstOrNull { path in it.paths } ?: currentWindow

  /**
   * `FileEditorManagerImpl.getOrCreateCurrentWindow`: a diff alone in its window ([isSingleton])
   * stays in sight, and a new file opens in the window beside it. Alone in its dock, it sends the
   * file to the main window.
   */
  private fun windowForNew(isSingleton: (path: String) -> Boolean): Int {
    val only = currentWindow.paths.singleOrNull()
    if (only == null || !isSingleton(only)) return currentId
    return siblings(currentId).firstOrNull() ?: mainWindowId
  }

  /**
   * Opens [path] in window [id]; with [select] it is the one to look at. With [isPinned] it is
   * pinned before the tabs are put in order, so that it stays at [index] among the pinned ones.
   */
  fun open(
    path: String,
    id: Int = windowToOpen(path).id,
    select: Boolean = true,
    index: Int? = null,
    isPinned: Boolean = false,
  ): EditorsSplitters {
    val added = window(id).add(path, select, index ?: placeAtTheEnd(window(id)))
    val opened = update(if (isPinned) added.withPin(path, true) else added)
    return if (select) opened.setCurrentWindow(id) else opened
  }

  private fun placeAtTheEnd(window: EditorWindow) =
    window.paths.size.takeIf { options.opensAtTheEnd }

  private fun EditorWindow.without(path: String) = remove(path, options.afterClosing, lastUsed)

  /**
   * `split`: a new window after [id], or before it with [newFirst], with only [path]; it is the
   * current one. The tab is pinned there if it is pinned in [id].
   */
  fun split(
    id: Int,
    path: String,
    stacked: Boolean,
    newFirst: Boolean = false,
    isPinned: Boolean = path in window(id).pinned,
  ): EditorsSplitters {
    check(window(id).paths.isNotEmpty()) { "An empty editor window can't be split" }
    return withTree(id, treeOf(id).split(id, nextId, stacked, newFirst))
      .withNewWindow(path, isPinned)
      .equalizedAround(id)
  }

  /** `openFileInNewWindow`: a dock with only [path], which stays where it is open too. */
  fun openInDock(path: String, isPinned: Boolean = false): EditorsSplitters =
    copy(docked = docked + (nextId to SplitTree.Part(nextId))).withNewWindow(path, isPinned)

  /**
   * `DockManagerImpl.createNewDockContainerFor`: the dragged tab of [path] leaves window [from] for
   * a dock of its own; with [copy] it stays there too. A pinned tab stays pinned.
   */
  fun dropInDock(from: Int, path: String, copy: Boolean): EditorsSplitters =
    (if (copy) this else closeTab(from, path)).openInDock(path, path in window(from).pinned)

  private fun withNewWindow(path: String, isPinned: Boolean = false) =
    copy(
      windows =
        windows +
          (nextId to
            EditorWindow(
              nextId,
              listOf(path),
              path,
              pinned = setOfNotNull(path.takeIf { isPinned }),
            )),
      currentId = nextId,
      nextId = nextId + 1,
      lastIn = leaving(),
    )

  /** Split and Move: [path] leaves window [id], which keeps at least one tab. */
  fun splitAndMove(id: Int, path: String, stacked: Boolean): EditorsSplitters {
    check(window(id).paths.size > 1) { "The window's only tab can't leave it" }
    val isPinned = path in window(id).pinned
    return update(window(id).without(path)).split(id, path, stacked, isPinned = isPinned)
  }

  /**
   * `DockableEditorTabbedContainer.add`: the dragged tab of [path] leaves window [from] for
   * [target]; with [copy] it stays there too. The only tab dropped on its own window stays.
   *
   * A pinned tab stays pinned, but not when it lands between unpinned ones of a row; one dropped
   * before a pinned tab, or in the pinned ones' own row, is pinned.
   */
  fun drop(from: Int, path: String, target: TabDrop, copy: Boolean = false): EditorsSplitters {
    if (target.window == from && window(from).paths.size == 1) return this
    val left = if (copy) this else closeTab(from, path)
    val wasPinned = path in window(from).pinned
    val side = target.side
    if (side == null) {
      val row = left.window(target.window)
      val next = target.index?.let(row.tabs::getOrNull)
      val isBeforePinned = next in row.pinned
      val isAfterPinned = target.index?.let { row.tabs.getOrNull(it - 1) } in row.pinned
      val isPinned =
        if (target.index == null) wasPinned
        else
          target.inPinnedRow || isBeforePinned || wasPinned && (target.index == 0 || isAfterPinned)
      val index = target.index?.let { next?.let(row.paths::indexOf) ?: row.paths.size }
      return left.open(path, target.window, index = index, isPinned = isPinned)
    }
    return left.split(
      target.window,
      path,
      stacked = side == DropSide.TOP || side == DropSide.BOTTOM,
      newFirst = side == DropSide.LEFT || side == DropSide.TOP,
      isPinned = wasPinned,
    )
  }

  /** `openInRightSplit`: the window right of the current one, or a new one there. */
  fun openInRightSplit(path: String): EditorsSplitters {
    val right =
      treeOf(currentId).parentOf(currentId)?.second?.parts()?.first()?.takeIf { it != currentId }
    return if (right == null) split(currentId, path, stacked = false) else open(path, right)
  }

  /** `getSiblings`: the windows that share a split with window [id]. */
  fun siblings(id: Int): List<Int> = treeOf(id).parentOf(id)?.parts().orEmpty() - id

  /** The other windows of the tree window [id] is in. */
  fun windowsBeside(id: Int): List<Int> = treeOf(id).parts() - id

  /** `MoveEditorToOppositeTabGroupAction`: [path] goes from window [id] to its only sibling. */
  fun moveToOpposite(id: Int, path: String): EditorsSplitters =
    closeTab(id, path).open(path, siblings(id).single())

  /** `changeOrientation`: the split window [id] is in turns, side by side or one over the other. */
  fun changeOrientation(id: Int): EditorsSplitters {
    val tree = treeOf(id)
    val parent = tree.parentOf(id) ?: return this
    return withTree(id, tree.replace(parent, parent.copy(stacked = !parent.stacked)))
  }

  /**
   * Closes one tab. The window goes with its last one (`removeFromSplitter`), and so does a dock
   * (`DockableEditorTabbedContainer.closeIfEmpty`).
   */
  fun closeTab(id: Int, path: String): EditorsSplitters {
    val closed = update(window(id).without(path))
    if (closed.window(id).paths.isNotEmpty()) return closed
    val tree = treeOf(id)
    val parent = tree.parentOf(id) ?: return dockOf(id)?.let(closed::withoutDock) ?: closed
    val sibling = checkNotNull(tree.siblingOf(id))
    val left =
      closed
        .withTree(id, tree.remove(id))
        .copy(
          windows = closed.windows - id,
          currentId = if (currentId == id) sibling.parts().first() else currentId,
        )
    // As IntelliJ: not when the outermost divider goes.
    return if (tree.parentOf(parent) == null) left else left.equalizedAround(left.currentId)
  }

  /**
   * `EditorWindow.normalizeProportionsIfNeed`: the dividers around window [id], from the inside to
   * the first one of the other direction, go where all parts in the row have the same room, e.g. to
   * 0.5, then 1/3, then 1/4 for the last of four.
   */
  private fun equalizedAround(id: Int): EditorsSplitters {
    if (!settings.equalizes) return this
    val around = splitsAround(id).asReversed()
    return around
      .takeWhile { it.stacked == around.first().stacked }
      .foldIndexed(this) { index, splitters, split ->
        val share = 1f / (index + 2)
        splitters.withProportion(
          split.divider,
          if (id in split.first.parts()) 1 - share else share,
        )
      }
  }

  private fun withoutDock(dock: Int): EditorsSplitters {
    val ids = docked.getValue(dock).parts().toSet()
    return copy(
      docked = docked - dock,
      windows = windows - ids,
      currentId = if (currentId in ids) mainWindowId else currentId,
    )
  }

  /** The main window alone, with its own current window. */
  fun withoutDocks(): EditorsSplitters = docked.keys.fold(this, EditorsSplitters::withoutDock)

  /** The user is about to close [path] in window [id]: Reopen Closed Tab brings it back. */
  fun rememberClosed(id: Int, path: String): EditorsSplitters {
    val window = window(id)
    val tab = ClosedTab(path, window.paths.indexOf(path), path in window.pinned)
    return update(window.copy(closed = (window.closed + tab).takeLast(CLOSED_TABS)))
  }

  /** `EditorWindow.restoreClosedTab`: the last closed tab of window [id] at its old place. */
  fun reopenClosed(id: Int, select: Boolean): EditorsSplitters {
    val window = window(id)
    val tab = window.closed.last()
    return update(window.copy(closed = window.closed.dropLast(1)))
      .open(tab.path, id, select, tab.index)
      .let { if (tab.isPinned) it.withPin(id, tab.path, true) else it }
  }

  /**
   * `closeFileInWindows`: the file is gone or closed everywhere. A window it leaves empty shows
   * another file open in its tree, so the split stays; a dock without one goes.
   */
  fun closeFile(path: String): EditorsSplitters =
    docked.keys.fold(closeFileIn(root, path) ?: withEmptyMain()) { splitters, dock ->
      splitters.closeFileIn(docked.getValue(dock), path) ?: splitters.withoutDock(dock)
    }

  /** Null when [tree] has no other file. */
  private fun closeFileIn(tree: SplitTree<Int>, path: String): EditorsSplitters? {
    val inTree = tree.parts().map(::window)
    val next =
      inTree.firstNotNullOfOrNull { window -> window.paths.find { it != path } } ?: return null
    return inTree
      .filter { path in it.paths }
      .fold(this) { splitters, window ->
        val left = window.without(path)
        splitters.update(if (left.paths.isEmpty()) left.add(next) else left)
      }
  }

  private fun withEmptyMain(): EditorsSplitters {
    val id = mainWindowId
    return copy(
      root = SplitTree.Part(id),
      windows = windows - root.parts().toSet() + (id to EditorWindow(id)),
    )
  }

  /** Whether the tree of window [id] is split; [hasOneWindow] looks at all of them. */
  fun inSplitter(id: Int = currentId): Boolean = treeOf(id) is SplitTree.Split

  /** Then its tabs are the open files, in their order. */
  val hasOneWindow: Boolean
    get() = windows.size == 1

  /** `unsplit`: the tabs of the windows beside [id] come over, except files already open here. */
  fun unsplit(id: Int): EditorsSplitters {
    val tree = treeOf(id)
    val parent = tree.parentOf(id) ?: return this
    val siblings = parent.parts() - id
    val merged =
      siblings
        .flatMap { other -> window(other).run { paths.map { it to (it in pinned) } } }
        .fold(window(id)) { window, (path, isPinned) ->
          if (path in window.paths) window
          else
            window.add(path, select = false, placeAtTheEnd(window)).run {
              if (isPinned) withPin(path, true) else this
            }
        }
        .pinnedFirst()
    return withTree(id, tree.replace(parent, SplitTree.Part(id)))
      .copy(windows = windows - siblings.toSet() + (id to merged), currentId = id)
      .equalizedAround(id)
  }

  fun unsplitAll(id: Int): EditorsSplitters {
    var splitters = this
    while (splitters.inSplitter(id)) splitters = splitters.unsplit(id)
    return splitters
  }

  /** Next or Previous Splitter, round and round in the tree of the current window. */
  fun moveToSplitter(forward: Boolean): EditorsSplitters {
    val ids = treeOf(currentId).parts()
    return setCurrentWindow(ids[(ids.indexOf(currentId) + if (forward) 1 else -1).mod(ids.size)])
  }

  fun withProportion(divider: Pair<Int, Int>, proportion: Float): EditorsSplitters =
    withTree(divider.first, treeOf(divider.first).withProportion(divider, proportion))

  /** `getSplittersToMaximize`: the dividers around window [id] that can still move away from it. */
  private fun toMaximize(id: Int): Map<SplitTree.Split<Int>, Float> =
    splitsAround(id)
      .associateWith { if (id in it.first.parts()) MAX_PROPORTION else MIN_PROPORTION }
      .filter { (split, goal) ->
        if (goal == MAX_PROPORTION) split.proportion < goal else split.proportion > goal
      }

  private fun splitsAround(id: Int) = treeOf(id).splits().filter { id in it.parts() }

  /** Then the action is Normalize Splits. */
  fun isMaximized(id: Int): Boolean = inSplitter(id) && toMaximize(id).isEmpty()

  /**
   * `MaximizeEditorInSplitAction`: where the dividers go so that window [id] is as large as it can
   * be. All of them go to the middle when it already is.
   */
  fun maximizedOrEven(id: Int): Map<SplitTree.Split<Int>, Float> =
    toMaximize(id).ifEmpty { treeOf(id).splits().associateWith { 0.5f } }

  /** `StretchSplitAction.findSplitter`: the divider that moves to [side]. */
  fun splitToStretch(id: Int, side: DropSide): SplitTree.Split<Int>? =
    splitsAround(id).lastOrNull {
      it.stacked == (side == DropSide.TOP || side == DropSide.BOTTOM)
    }

  /**
   * `StretchSplitAction.moveDivider`: the nearest divider goes a step to [side]. [lengthOf]: both
   * parts of a split together, in dp.
   */
  fun stretched(
    id: Int,
    side: DropSide,
    lengthOf: (SplitTree.Split<Int>) -> Float,
  ): Map<SplitTree.Split<Int>, Float> {
    val split = splitToStretch(id, side) ?: return emptyMap()
    val isToFirst = side == DropSide.LEFT || side == DropSide.TOP
    val length = lengthOf(split)
    val shrinking = length * if (isToFirst) split.proportion else 1 - split.proportion
    if (shrinking <= STRETCH_STEP + STRETCH_LEAST) return emptyMap()
    val step = STRETCH_STEP / length * if (isToFirst) -1 else 1
    return mapOf(split to (split.proportion + step).coerceIn(MIN_PROPORTION, MAX_PROPORTION))
  }

  /**
   * The file got another name, e.g. an editor the backend opened before its path was known. Where
   * [new] has its restored tab already, the placeholder [old] just goes.
   */
  fun rename(old: String, new: String): EditorsSplitters {
    if (windowsWith(new).isNotEmpty()) return closeFile(old)
    return copy(
      windows =
        windows.mapValues { (_, window) ->
          window.copy(
            paths = window.paths.map { if (it == old) new else it },
            selected = if (window.selected == old) new else window.selected,
            closed = window.closed.map { if (it.path == old) it.copy(path = new) else it },
            pinned = window.pinned.mapTo(LinkedHashSet()) { if (it == old) new else it },
            preview = if (window.preview == old) new else window.preview,
          )
        },
      lastUsed = lastUsed.map { if (it == old) new else it },
    )
  }

  /**
   * These windows with exactly the [open] files: one that is gone leaves every window, a new one
   * goes to the current window. [selected] is what the current window shows, once it is open.
   */
  fun settled(
    open: List<String>,
    selected: String?,
    isSingleton: (path: String) -> Boolean = { false },
  ): EditorsSplitters {
    val shown = windows.values.flatMap { it.paths }.toSet()
    var splitters = (shown - open.toSet()).fold(this, EditorsSplitters::closeFile)
    splitters =
      (open - shown).fold(splitters) { current, path ->
        current.open(path, current.windowForNew(isSingleton), select = false)
      }
    if (selected in open && selected != null && selected != splitters.currentWindow.selected)
      splitters =
        if (selected in shown) splitters.open(selected)
        else splitters.open(selected, splitters.windowsWith(selected).first().id)
    // One window has the order of the list of open files.
    return if (splitters.hasOneWindow) splitters.update(splitters.currentWindow.copy(paths = open))
    else splitters
  }

  /** [sortedBy] for all windows, and [selected] as the last used file of the [open] ones. */
  fun inStep(open: List<String>, selected: String?, titleOf: (String) -> String) =
    copy(
      windows =
        windows.mapValues { it.value.sortedBy(titleOf.takeIf { options.sortsAlphabetically }) },
      lastUsed =
        if (selected == null || selected == lastUsed.lastOrNull()) lastUsed
        else lastUsed.filter { it != selected && it in open } + selected,
    )

  companion object {
    /** shortcut: IntelliJ keeps as many as the tab limit; when someone misses older ones. */
    private const val CLOSED_TABS = 10

    /** The saved [windows], split as they were, and those of each of the [docks]. */
    fun of(
      windows: SplitTree<EditorWindow>,
      currentId: Int,
      docks: List<SplitTree<EditorWindow>> = emptyList(),
    ): EditorsSplitters {
      val byId =
        (listOf(windows) + docks).flatMap { it.parts() }.associate { it.id to it.pinnedFirst() }
      return EditorsSplitters(
        windows.map { it.id },
        docks.associate { dock -> dock.parts()[0].id to dock.map { it.id } },
        windows = byId,
        currentId = currentId,
        nextId = byId.keys.max() + 1,
      )
    }
  }
}

/** This state with [SessionState.splitters] in step with its open files and the selected one. */
internal fun SessionState.settled(): SessionState {
  val open = editors.map { it.path }
  val stillAwaited = awaited - open.toSet()
  val titles by lazy(LazyThreadSafetyMode.NONE) { tabTitles() }
  val settled =
    splitters
      .settled(open + stillAwaited, selectedEditor) { it in diffs }
      .inStep(open + stillAwaited, selectedEditor) { titles.getValue(it) }
  return if (settled == splitters && stillAwaited == awaited) this
  else copy(splitters = settled, awaited = stillAwaited)
}

/** What a restart brings back: the main window's files, without those only a dock shows. */
internal fun SessionState.inMainWindow(): SessionState =
  if (splitters.docked.isEmpty()) this else withSplitters(splitters.withoutDocks())

/** What the tab of [path] in [window] shows. */
fun SessionState.editorIn(window: Int, path: String?): EditorFile? = path?.let {
  windowEditors[EditorTab(window, it)] ?: editors.firstOrNull { file -> file.path == it }
}

/**
 * The strips over and under the text of [path] in [window]; none while its editor is on the way.
 */
fun SessionState.stripsIn(window: Int, path: String): List<EditorStrip> =
  if (windowStrips.keys.any { it.path == path }) windowStrips[EditorTab(window, path)].orEmpty()
  else editorStrips[path].orEmpty()

/** `SplitAction.forbidSplitFor`: a terminal and a diff are one component, not for two windows. */
fun SessionState.canSplit(path: String): Boolean = terminalIdOf(path) == null && path !in diffs

/** IntelliJ's `SplitAction`s and `SplitterAction`s, with their texts of `ActionsBundle`. */
enum class SplitActions(
  val id: String,
  val label: String,
  /** Where a Stretch moves the divider. */
  val stretch: DropSide? = null,
) {
  SPLIT_RIGHT("SplitVertically", IdeateBundle.message("editor.tabs.split.right")),
  MOVE_RIGHT("MoveTabRight", IdeateBundle.message("editor.tabs.split.move.right")),
  SPLIT_DOWN("SplitHorizontally", IdeateBundle.message("editor.tabs.split.down")),
  MOVE_DOWN("MoveTabDown", IdeateBundle.message("editor.tabs.split.move.down")),
  MOVE_OPPOSITE("MoveEditorToOppositeTabGroup", IdeateBundle.message("editor.tabs.move.opposite")),
  OPEN_OPPOSITE("OpenEditorInOppositeTabGroup", IdeateBundle.message("editor.tabs.open.opposite")),
  STRETCH_TOP("StretchSplitToTop", IdeateBundle.message("editor.tabs.stretch.top"), DropSide.TOP),
  STRETCH_LEFT(
    "StretchSplitToLeft",
    IdeateBundle.message("editor.tabs.stretch.left"),
    DropSide.LEFT,
  ),
  STRETCH_BOTTOM(
    "StretchSplitToBottom",
    IdeateBundle.message("editor.tabs.stretch.bottom"),
    DropSide.BOTTOM,
  ),
  STRETCH_RIGHT(
    "StretchSplitToRight",
    IdeateBundle.message("editor.tabs.stretch.right"),
    DropSide.RIGHT,
  ),
  CHANGE_ORIENTATION(
    "ChangeSplitOrientation",
    IdeateBundle.message("editor.tabs.change.orientation"),
  ),
  MAXIMIZE(
    "MaximizeEditorInSplit",
    IdeateBundle.message("editor.tabs.maximize") +
      "/" +
      IdeateBundle.message("editor.tabs.normalize"),
  ),
  UNSPLIT("Unsplit", IdeateBundle.message("editor.tabs.unsplit")),
  UNSPLIT_ALL("UnsplitAll", IdeateBundle.message("editor.tabs.unsplit.all")),
  NEXT("NextSplitter", IdeateBundle.message("editor.tabs.next.splitter")),
  PREVIOUS("PrevSplitter", IdeateBundle.message("editor.tabs.previous.splitter"));

  /** The action's `update` for [path] in [window]. */
  fun isOn(state: SessionState, window: EditorWindow, path: String?): Boolean =
    when (this) {
      SPLIT_RIGHT,
      SPLIT_DOWN -> path != null && state.canSplit(path)
      MOVE_RIGHT,
      MOVE_DOWN -> path != null && window.paths.size > 1
      MOVE_OPPOSITE -> path != null && state.splitters.siblings(window.id).size == 1
      OPEN_OPPOSITE ->
        path != null && state.canSplit(path) && state.splitters.siblings(window.id).size == 1
      // On in a text editor only.
      STRETCH_TOP,
      STRETCH_LEFT,
      STRETCH_BOTTOM,
      STRETCH_RIGHT ->
        path != null &&
          state.canSplit(path) &&
          state.splitters.splitToStretch(window.id, checkNotNull(stretch)) != null
      else -> state.splitters.inSplitter(window.id)
    }

  /** The text in the menu now: Maximize Editor or Normalize Splits, whichever it does. */
  fun labelNow(state: SessionState): String =
    when {
      this != MAXIMIZE || !isOnNow(state) -> label
      state.splitters.isMaximized(state.splitters.currentId) ->
        IdeateBundle.message("editor.tabs.normalize")
      else -> IdeateBundle.message("editor.tabs.maximize")
    }

  /** [isOn] for the selected file of the current window. */
  fun isOnNow(state: SessionState): Boolean =
    state.splitters.currentWindow.let { isOn(state, it, it.selected) }

  /** The tab's menu has Unsplit All only when it differs from Unsplit. */
  fun isShownInTabMenu(state: SessionState, window: EditorWindow, path: String): Boolean =
    isOn(state, window, path) &&
      (this != UNSPLIT_ALL || state.splitters.windowsBeside(window.id).size > 1)
}

/**
 * This state after the user changed the windows: a file in none of them is closed, and one that is
 * not open yet is awaited.
 */
internal fun SessionState.withSplitters(splitters: EditorsSplitters): SessionState {
  val open = editors.filter { splitters.windowsWith(it.path).isNotEmpty() }
  return copy(
    splitters = splitters,
    editors =
      if (splitters.hasOneWindow) open.sortedBy { splitters.currentWindow.paths.indexOf(it.path) }
      else open,
    awaited = splitters.windows.values.flatMap { it.paths }.toSet() - editors.map { it.path },
    selectedEditor = splitters.currentWindow.selected,
  )
}

/**
 * The session's state. Many places change the open files or the selected one; [settled] runs at
 * each change, so none of them has to know of the windows.
 */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
internal class SettledState(
  private val flow: MutableStateFlow<SessionState>,
  /**
   * Files got a new tab in a window, or their tab a new name; called once the change is in. A tab
   * that gets its first name instead of [UNNAMED] counts as new.
   */
  private val onNewTabs: (tabs: List<EditorTab>, areRenamed: Boolean) -> Unit = { _, _ -> },
) : MutableStateFlow<SessionState> by flow {
  override var value: SessionState
    get() = flow.value
    set(value) {
      val before = flow.value
      val settled = settle(before, value)
      flow.value = settled
      tellNewTabs(before, settled)
    }

  override fun compareAndSet(expect: SessionState, update: SessionState): Boolean =
    settle(expect, update).let { settled ->
      flow.compareAndSet(expect, settled).also { if (it) tellNewTabs(expect, settled) }
    }

  override fun tryEmit(value: SessionState): Boolean {
    this.value = value
    return true
  }

  override suspend fun emit(value: SessionState) {
    this.value = value
  }

  private fun tellNewTabs(before: SessionState, after: SessionState) {
    if (after.splitters === before.splitters) return
    val new =
      after.splitters.windows.flatMap { (id, window) ->
        (window.paths - before.splitters.windows[id]?.paths.orEmpty().toSet()).map {
          EditorTab(id, it)
        }
      }
    if (new.isNotEmpty()) {
      val isRenamed = after.renamedFiles !== before.renamedFiles
      onNewTabs(new, isRenamed && !after.renamedFiles.last().first.startsWith(UNNAMED))
    }
  }

  /** Most changes touch neither, e.g. a console's text. */
  private fun settle(before: SessionState, after: SessionState): SessionState =
    if (
      after.editors === before.editors &&
        after.awaited === before.awaited &&
        after.selectedEditor == before.selectedEditor &&
        after.splitters === before.splitters
    )
      after
    else
      after.settled().let { settled ->
        val previews = settled.previewLayouts.following(settled.splitters)
        if (previews == settled.previewLayouts) settled else settled.copy(previewLayouts = previews)
      }
}

/** The start of a file's name until the backend tells its path, e.g. `document-938`. */
internal const val UNNAMED = "document-"

/** The open file [old] is [new] now: its tab stays where it is, in every window. */
internal fun SessionState.withRenamedFile(old: String, new: String): SessionState {
  fun of(path: String) = if (path == old) new else path
  fun EditorFile.renamed() = if (path == old) copy(path = new) else this
  return copy(
    renamedFiles = renamedFiles + (old to new),
    editors = editors.map { it.renamed() },
    selectedEditor = selectedEditor?.let(::of),
    splitters = splitters.rename(old, new),
    awaited = awaited.mapTo(LinkedHashSet(), ::of),
    windowEditors =
      windowEditors.entries.associate { (tab, file) ->
        tab.copy(path = of(tab.path)) to file.renamed()
      },
    embeddedEditors = embeddedEditors.mapValues { it.value.renamed() },
    previewLayouts = previewLayouts.mapKeys { (tab, _) -> tab.copy(path = of(tab.path)) },
    windowStrips = windowStrips.mapKeys { (tab, _) -> tab.copy(path = of(tab.path)) },
    editorStrips = editorStrips.mapKeys { of(it.key) },
    tabIcons = tabIcons.mapKeys { of(it.key) },
    pictures = pictures.mapKeys { of(it.key) },
    previewFiles = previewFiles.mapValues { of(it.value) },
  )
}

internal fun <V> MutableMap<String, V>.rename(old: String, new: String) {
  if (old in this) this[new] = getValue(old).also { remove(old) }
}

internal fun <V> MutableMap<EditorTab, V>.renameTabs(old: String, new: String) {
  for (tab in keys.filter { it.path == old }) this[tab.copy(path = new)] =
    getValue(tab).also { remove(tab) }
}
