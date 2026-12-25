package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.terminal.terminalIdOf
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable

/** The tab of [path] in the [EditorWindow] with the id [window]. */
@Serializable data class EditorTab(val window: Int, val path: String)

/** One part of the editor area, from IntelliJ's `EditorWindow`: its tabs, the [selected] one. */
@Serializable
data class EditorWindow(
  val id: Int,
  val paths: List<String> = emptyList(),
  val selected: String? = null,
) {
  /** `addComposite`: a new tab goes right after the selected one. */
  fun add(path: String, select: Boolean = true): EditorWindow =
    copy(
      paths =
        if (path in paths) paths
        else paths.toMutableList().apply { add(indexForNewTab(paths, selected), path) },
      selected = if (select || selected == null) path else selected,
    )

  fun remove(path: String): EditorWindow =
    copy(
      paths = paths - path,
      selected =
        if (selected == path) tabToSelectAfterClose(paths, paths.indexOf(path)) else selected,
    )
}

/**
 * The windows of the editor area and how they are split, from IntelliJ's `EditorsSplitters` and
 * `EditorWindow`. The client alone knows of them (docs/plans/editor-splits.md). There is always a
 * window; it is empty when no file is open.
 */
data class EditorsSplitters(
  val root: SplitTree<Int> = SplitTree.Part(0),
  val windows: Map<Int, EditorWindow> = mapOf(0 to EditorWindow(0)),
  val currentId: Int = 0,
  private val nextId: Int = 1,
) {
  /** `currentWindow`: the one that has the focus, or had it last. */
  val currentWindow: EditorWindow
    get() = window(currentId)

  /** `getOrderedWindows`. */
  val orderedWindows: List<EditorWindow>
    get() = root.parts().map(::window)

  fun window(id: Int): EditorWindow = checkNotNull(windows[id]) { "No editor window $id" }

  fun windowsWith(path: String): List<EditorWindow> = orderedWindows.filter { path in it.paths }

  private fun update(window: EditorWindow) = copy(windows = windows + (window.id to window))

  fun setCurrentWindow(id: Int): EditorsSplitters = copy(currentId = window(id).id)

  /** `getOrCreateCurrentWindow`: another window only when [path] is open there and not here. */
  fun windowToOpen(path: String): EditorWindow =
    if (path in currentWindow.paths) currentWindow
    else windowsWith(path).firstOrNull() ?: currentWindow

  /**
   * `FileEditorManagerImpl.getOrCreateCurrentWindow`: a diff alone in its window ([isSingleton])
   * stays in sight, and a new file opens in the window beside it.
   */
  private fun windowForNew(isSingleton: (path: String) -> Boolean): Int {
    val only = currentWindow.paths.singleOrNull()
    if (only == null || !isSingleton(only)) return currentId
    return root.parentOf(currentId)?.parts()?.firstOrNull { it != currentId } ?: currentId
  }

  /** Opens [path] in window [id]; with [select] it is the one to look at. */
  fun open(
    path: String,
    id: Int = windowToOpen(path).id,
    select: Boolean = true,
  ): EditorsSplitters {
    val opened = update(window(id).add(path, select))
    return if (select) opened.setCurrentWindow(id) else opened
  }

  /** `split`: a new window after [id] with only [path]; it is the current one. */
  fun split(id: Int, path: String, stacked: Boolean): EditorsSplitters {
    check(window(id).paths.isNotEmpty()) { "An empty editor window can't be split" }
    return copy(
      root = root.split(id, nextId, stacked),
      windows = windows + (nextId to EditorWindow(nextId, listOf(path), path)),
      currentId = nextId,
      nextId = nextId + 1,
    )
  }

  /** Split and Move: [path] leaves window [id], which keeps at least one tab. */
  fun splitAndMove(id: Int, path: String, stacked: Boolean): EditorsSplitters {
    check(window(id).paths.size > 1) { "The window's only tab can't leave it" }
    return update(window(id).remove(path)).split(id, path, stacked)
  }

  /** `openInRightSplit`: the window right of the current one, or a new one there. */
  fun openInRightSplit(path: String): EditorsSplitters {
    val right = root.parentOf(currentId)?.second?.parts()?.first()?.takeIf { it != currentId }
    return if (right == null) split(currentId, path, stacked = false) else open(path, right)
  }

  /** `getSiblings`: the windows that share a split with window [id]. */
  fun siblings(id: Int): List<Int> = root.parentOf(id)?.parts().orEmpty() - id

  /** `MoveEditorToOppositeTabGroupAction`: [path] goes from window [id] to its only sibling. */
  fun moveToOpposite(id: Int, path: String): EditorsSplitters =
    closeTab(id, path).open(path, siblings(id).single())

  /** `changeOrientation`: the split window [id] is in turns, side by side or one over the other. */
  fun changeOrientation(id: Int): EditorsSplitters {
    val parent = root.parentOf(id) ?: return this
    return copy(root = root.replace(parent, parent.copy(stacked = !parent.stacked)))
  }

  /** Closes one tab. The window goes with its last one (`removeFromSplitter`). */
  fun closeTab(id: Int, path: String): EditorsSplitters {
    val closed = update(window(id).remove(path))
    val sibling = root.siblingOf(id)
    if (closed.window(id).paths.isNotEmpty() || sibling == null) return closed
    return closed.copy(
      root = root.remove(id),
      windows = closed.windows - id,
      currentId = if (currentId == id) sibling.parts().first() else currentId,
    )
  }

  /**
   * `closeFileInWindows`: the file is gone or closed everywhere. A window it leaves empty shows
   * another open file, so the split stays.
   */
  fun closeFile(path: String): EditorsSplitters {
    val next =
      orderedWindows.firstNotNullOfOrNull { window -> window.paths.find { it != path } }
        ?: return copy(
          root = SplitTree.Part(currentId),
          windows = mapOf(currentId to EditorWindow(currentId)),
        )
    return windowsWith(path).fold(this) { splitters, window ->
      val left = window.remove(path)
      splitters.update(if (left.paths.isEmpty()) left.add(next) else left)
    }
  }

  fun inSplitter(): Boolean = root is SplitTree.Split

  /** `unsplit`: the tabs of the windows beside [id] come over, except files already open here. */
  fun unsplit(id: Int): EditorsSplitters {
    val parent = root.parentOf(id) ?: return this
    val siblings = parent.parts() - id
    val merged =
      siblings
        .flatMap { window(it).paths }
        .fold(window(id)) { window, path -> window.add(path, select = false) }
    return copy(
      root = root.replace(parent, SplitTree.Part(id)),
      windows = windows - siblings.toSet() + (id to merged),
      currentId = id,
    )
  }

  fun unsplitAll(id: Int): EditorsSplitters {
    var splitters = this
    while (splitters.inSplitter()) splitters = splitters.unsplit(id)
    return splitters
  }

  /** Next or Previous Splitter, round and round. */
  fun moveToSplitter(forward: Boolean): EditorsSplitters {
    val ids = root.parts()
    return setCurrentWindow(ids[(ids.indexOf(currentId) + if (forward) 1 else -1).mod(ids.size)])
  }

  fun withProportion(divider: Pair<Int, Int>, proportion: Float): EditorsSplitters =
    copy(root = root.withProportion(divider, proportion))

  /** The file got another name, e.g. an editor the backend opened before its path was known. */
  fun rename(old: String, new: String): EditorsSplitters =
    copy(
      windows =
        windows.mapValues { (_, window) ->
          window.copy(
            paths = window.paths.map { if (it == old) new else it },
            selected = if (window.selected == old) new else window.selected,
          )
        },
    )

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
      splitters = splitters.open(selected)
    // One window has the order of the list of open files.
    return if (splitters.inSplitter()) splitters
    else splitters.update(splitters.currentWindow.copy(paths = open))
  }

  companion object {
    /** The saved [windows], split as they were. */
    fun of(windows: SplitTree<EditorWindow>, currentId: Int): EditorsSplitters {
      val byId = windows.parts().associateBy { it.id }
      return EditorsSplitters(windows.map { it.id }, byId, currentId, byId.keys.max() + 1)
    }
  }
}

/** This state with [SessionState.splitters] in step with its open files and the selected one. */
internal fun SessionState.settled(): SessionState {
  val open = editors.map { it.path }
  val stillAwaited = awaited - open.toSet()
  val settled = splitters.settled(open + stillAwaited, selectedEditor) { it in diffs }
  return if (settled == splitters && stillAwaited == awaited) this
  else copy(splitters = settled, awaited = stillAwaited)
}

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
enum class SplitActions(val id: String, val label: String) {
  SPLIT_RIGHT("SplitVertically", IdeateBundle.message("editor.tabs.split.right")),
  MOVE_RIGHT("MoveTabRight", IdeateBundle.message("editor.tabs.split.move.right")),
  SPLIT_DOWN("SplitHorizontally", IdeateBundle.message("editor.tabs.split.down")),
  MOVE_DOWN("MoveTabDown", IdeateBundle.message("editor.tabs.split.move.down")),
  MOVE_OPPOSITE("MoveEditorToOppositeTabGroup", IdeateBundle.message("editor.tabs.move.opposite")),
  OPEN_OPPOSITE("OpenEditorInOppositeTabGroup", IdeateBundle.message("editor.tabs.open.opposite")),
  CHANGE_ORIENTATION(
    "ChangeSplitOrientation",
    IdeateBundle.message("editor.tabs.change.orientation"),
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
      else -> state.splitters.inSplitter()
    }

  /** [isOn] for the selected file of the current window. */
  fun isOnNow(state: SessionState): Boolean =
    state.splitters.currentWindow.let { isOn(state, it, it.selected) }

  /** The tab's menu has Unsplit All only when it differs from Unsplit. */
  fun isShownInTabMenu(state: SessionState, window: EditorWindow, path: String): Boolean =
    isOn(state, window, path) && (this != UNSPLIT_ALL || state.splitters.windows.size > 2)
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
      if (splitters.inSplitter()) open
      else open.sortedBy { splitters.currentWindow.paths.indexOf(it.path) },
    awaited = splitters.windows.values.flatMap { it.paths }.toSet() - editors.map { it.path },
    selectedEditor = splitters.currentWindow.selected,
  )
}

/**
 * The session's state. Many places change the open files or the selected one; [settled] runs at
 * each change, so none of them has to know of the windows.
 */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
internal class SettledState(private val flow: MutableStateFlow<SessionState>) :
  MutableStateFlow<SessionState> by flow {
  override var value: SessionState
    get() = flow.value
    set(value) {
      flow.value = settle(flow.value, value)
    }

  override fun compareAndSet(expect: SessionState, update: SessionState): Boolean =
    flow.compareAndSet(expect, settle(expect, update))

  override fun tryEmit(value: SessionState): Boolean {
    this.value = value
    return true
  }

  override suspend fun emit(value: SessionState) {
    this.value = value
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
