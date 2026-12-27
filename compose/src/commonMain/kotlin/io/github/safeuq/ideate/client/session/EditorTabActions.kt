package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.IdeateBundle

/** The tool window the focus is in and how many tabs its header has, e.g. `("Run", 2)`. */
data class ToolWindowFocus(val id: String, val tabs: Int = 0)

/**
 * The actions of Window | Editor Tabs besides [SplitActions], from IntelliJ's `EditorTabsGroup`:
 * `TabNavigationActionBase`, `CloseEditorsActionBase`, `CloseAllEditorsAction`,
 * `CloseAllEditorsButActiveAction`, `ReopenClosedTabAction` and `TabListAction`.
 *
 * With the focus in a tool window ([ToolWindowsState.toolWindowFocus]) there is no editor window in
 * their context: the closing ones then count the tabs of all editor windows. Pinned tabs close only
 * with [CLOSE] and [CLOSE_ALL].
 */
enum class EditorTabActions(
  val id: String,
  val label: String,
  /** The text in a split, for the one part. */
  private val labelInGroup: String = label,
) {
  NEXT("NextTab", IdeateBundle.message("terminal.tab.menu.next")),
  PREVIOUS("PreviousTab", IdeateBundle.message("terminal.tab.menu.previous")),
  /** `PinActiveTabAction.EW`: the editor's tab, also with the focus in a tool window. */
  PIN("PinActiveEditorTab", IdeateBundle.message("action.pin.tab")),
  /** `KeepTabOpenAction`: a preview becomes a normal tab. */
  KEEP_OPEN("KeepTabOpen", IdeateBundle.message("editor.tabs.keep.open")),
  CLOSE("CloseContent", IdeateBundle.message("terminal.menu.close.tab")),
  CLOSE_OTHERS("CloseAllEditorsButActive", IdeateBundle.message("editor.tabs.close.others")),
  CLOSE_ALL(
    "CloseAllEditors",
    IdeateBundle.message("editor.tabs.close.all"),
    IdeateBundle.message("editor.tabs.close.all.in.group"),
  ),
  CLOSE_UNPINNED(
    "CloseAllUnpinnedEditors",
    IdeateBundle.message("editor.tabs.close.unpinned"),
    IdeateBundle.message("editor.tabs.close.unpinned.in.group"),
  ),
  CLOSE_LEFT("CloseAllToTheLeft", IdeateBundle.message("editor.tabs.close.left")),
  CLOSE_RIGHT("CloseAllToTheRight", IdeateBundle.message("editor.tabs.close.right")),
  CLOSE_READ_ONLY(
    "CloseAllReadonly",
    IdeateBundle.message("editor.tabs.close.read.only"),
    IdeateBundle.message("editor.tabs.close.read.only.in.group"),
  ),
  REOPEN("ReopenClosedTab", IdeateBundle.message("editor.tabs.reopen.closed")),
  SHOW_HIDDEN("TabList", IdeateBundle.message("editor.tabs.show.hidden"));

  /** The text in the menu now, e.g. "Close All Tabs In Group". */
  fun labelNow(state: SessionState): String =
    if (this == PIN && state.splitters.currentWindow.isSelectedPinned)
      IdeateBundle.message("action.unpin.tab")
    else if (state.toolWindowsState.toolWindowFocus == null && state.splitters.inSplitter())
      labelInGroup
    else label

  fun isOn(state: SessionState): Boolean {
    val window = state.splitters.currentWindow
    val focus = state.toolWindowsState.toolWindowFocus
    return when (this) {
      NEXT,
      PREVIOUS -> (focus?.tabs ?: window.paths.size) > 1
      PIN -> window.selected != null
      KEEP_OPEN -> window.selected != null && window.selected == window.preview
      // As IntelliJ, also with only pinned ones beside it.
      CLOSE_OTHERS -> window.paths.size > 1
      CLOSE -> focus != null || window.selected != null
      REOPEN -> window.closed.isNotEmpty() || focus != null && lastOpenedFile(state) != null
      SHOW_HIDDEN -> focus == null && window.id in state.toolWindowsState.windowsWithHiddenTabs
      else -> tabsToClose(state).isNotEmpty()
    }
  }

  /** What a closing action closes, but [CLOSE], which depends on the tool window. */
  fun tabsToClose(state: SessionState): List<EditorTab> {
    val current = state.splitters.currentWindow
    val isInEditor = state.toolWindowsState.toolWindowFocus == null
    val windows =
      if (isInEditor || this == CLOSE_OTHERS) listOf(current) else state.splitters.orderedWindows
    return windows.flatMap { window ->
      val paths = window.paths
      when (this) {
        CLOSE_OTHERS -> window.othersToClose(window.selected)
        CLOSE_ALL -> paths
        CLOSE_UNPINNED -> window.unpinned
        CLOSE_LEFT -> paths.takeWhile { it != window.selected } - window.pinned
        CLOSE_RIGHT -> paths.takeLastWhile { it != window.selected } - window.pinned
        CLOSE_READ_ONLY ->
          window.unpinned.filter { state.editorIn(window.id, it)?.readOnly == true }
        else -> emptyList()
      }.map { EditorTab(window.id, it) }
    }
  }

  companion object {
    /** `ReopenClosedTabAction.getLastHistoryFile`. */
    fun lastOpenedFile(state: SessionState): RecentFile? =
      state.recentFiles.byKind[RecentFileKind.RECENTLY_OPENED]?.firstOrNull()
  }
}
