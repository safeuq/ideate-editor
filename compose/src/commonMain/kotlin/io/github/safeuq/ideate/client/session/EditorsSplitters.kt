package io.github.safeuq.ideate.client.session

/** One part of the editor area, from IntelliJ's `EditorWindow`: its tabs, the [selected] one. */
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
}
