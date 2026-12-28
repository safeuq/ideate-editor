package io.github.safeuq.ideate.client.session

/**
 * What [handOver] shows, which fields have taken their value from the new session so far, and
 * whether all have.
 */
data class HandOverResult(val shown: SessionState, val switched: Set<String>, val done: Boolean)

/**
 * One panel of the screen: when [filled] says the new session (first argument) has sent it, [carry]
 * stops using the old one (second argument).
 */
private class PanelField(
  val name: String,
  val filled: (SessionState, SessionState) -> Boolean,
  val carry: (SessionState, SessionState) -> SessionState,
)

private val panelFields =
  listOf(
    PanelField("projectName", { new, _ -> new.project.projectName != null }) { old, new ->
      new.copy(project = new.project.copy(projectName = old.project.projectName))
    },
    PanelField("tree", { new, old -> new.tree.shows(old.tree) }) { old, new ->
      new.copy(tree = old.tree)
    },
    PanelField("tabIcons", { new, _ -> new.tabIcons.isNotEmpty() }) { old, new ->
      new.copy(tabIcons = old.tabIcons)
    },
    PanelField(
      "splitters",
      { new, _ -> new.editors.isNotEmpty() || new.awaited.isNotEmpty() },
    ) { old, new ->
      new.copy(splitters = old.splitters, previewLayouts = old.previewLayouts)
    },
    PanelField("selectedEditor", { new, _ -> new.selectedEditor != null }) { old, new ->
      new.copy(selectedEditor = old.selectedEditor)
    },
    PanelField("consoles", { new, _ -> new.consoles.isNotEmpty() }) { old, new ->
      new.copy(consoles = old.consoles)
    },
    PanelField("buildTrees", { new, _ -> new.toolWindowsState.buildTrees.isNotEmpty() }) { old, new
      ->
      new.copy(
        toolWindowsState = new.toolWindowsState.copy(buildTrees = old.toolWindowsState.buildTrees),
      )
    },
    PanelField("changesView", { new, _ -> new.changesView != null }) { old, new ->
      new.copy(changesView = old.changesView)
    },
    PanelField("scheme", { new, _ -> new.scheme != null }) { old, new ->
      new.copy(scheme = old.scheme)
    },
    PanelField("structure", { new, _ -> new.structure.nodes.isNotEmpty() }) { old, new ->
      new.copy(structure = old.structure)
    },
    // The backend registers its tool windows one by one.
    PanelField(
      "toolWindows",
      { new, old ->
        new.toolWindowsState.toolWindows
          .map { it.id }
          .containsAll(old.toolWindowsState.toolWindows.map { it.id })
      },
    ) { old, new ->
      new.copy(
        toolWindowsState =
          new.toolWindowsState.copy(toolWindows = old.toolWindowsState.toolWindows),
      )
    },
    PanelField("debug", { new, _ -> new.debug.tabs.isNotEmpty() }) { old, new ->
      new.copy(
        debug = new.debug.withSessions(old.debug).copy(debugConsoles = old.debug.debugConsoles),
      )
    },
    PanelField("projectViews", { new, _ -> new.projectViews.options.isNotEmpty() }) { old, new ->
      new.copy(projectViews = new.projectViews.withPanes(old.projectViews))
    },
    PanelField("backendViews", { new, _ -> new.toolWindowsState.backendViews.isNotEmpty() }) {
      old,
      new ->
      new.copy(
        toolWindowsState =
          new.toolWindowsState.copy(backendViews = old.toolWindowsState.backendViews),
      )
    },
    PanelField("statusWidgets", { new, _ -> new.statusWidgets.isNotEmpty() }) { old, new ->
      new.copy(statusWidgets = old.statusWidgets)
    },
    PanelField("breadcrumbs", { new, _ -> new.breadcrumbs.isNotEmpty() }) { old, new ->
      new.copy(breadcrumbs = old.breadcrumbs)
    },
    PanelField("tasks", { new, _ -> new.tasks.isNotEmpty() }) { old, new ->
      new.copy(tasks = old.tasks)
    },
    // A new tab starts blank until the backend's screen arrives (`initialState`). A restored one
    // stays blank until it is selected, which it can only be once it shows.
    PanelField(
      "terminals",
      { new, old ->
        val tabs = if (old.terminalWindowTabs.isEmpty()) new.terminals else new.terminalWindowTabs
        tabs.any { tab -> tab.restored || tab.screen.lines.any { it.text.isNotEmpty() } }
      },
    ) { old, new ->
      new.copy(terminals = old.terminals)
    },
    PanelField("terminalsReady", { new, _ -> new.terminalsReady }) { old, new ->
      new.copy(terminalsReady = old.terminalsReady)
    },
    PanelField("searchAvailable", { new, _ -> new.searchAvailable }) { old, new ->
      new.copy(searchAvailable = old.searchAvailable)
    },
  )

private val alwaysSent =
  setOf("projectName", "tree", "tabIcons", "splitters", "selectedEditor", "scheme", "terminals")

internal val handOverFieldNames: Set<String>
  get() = panelFields.map { it.name }.toSet()

/**
 * What the screen shows while a new session catches up after a reconnect: each panel of [before]
 * (the old session's last state) until [current] has its first value for it, then [current] for
 * good ([switched] remembers which, from the last result). Each open editor stays as it was, but
 * not editable, until [current]'s editor for that path is editable. Popups, menus, failures and the
 * like always come from [current]. The tab of a [TextDiff] goes: only its session has the texts.
 *
 * [settled]: [current] has finished loading, so a panel it never sent a value for (e.g. a console
 * that no longer exists, or breadcrumbs of a file that is gone) takes [current]'s value, and an
 * editor [current] doesn't have is dropped. The panels in [alwaysSent] (the project name, the tree,
 * the terminals…) arrive a few seconds after loading, so they wait for their value until [forced]
 * (a long time after loading: the value must be one that never comes, e.g. a deleted folder).
 */
fun handOver(
  before: SessionState,
  current: SessionState,
  switched: Set<String>,
  settled: Boolean = false,
  forced: Boolean = false,
): HandOverResult {
  val previous = before.withoutTextDiffs()
  val nowSwitched = switched.toMutableSet()
  var shown = current
  for (field in panelFields) {
    if (
      forced ||
        (settled && field.name !in alwaysSent) ||
        field.name in nowSwitched ||
        field.filled(current, previous)
    )
      nowSwitched += field.name
    else shown = field.carry(previous, shown)
  }
  val currentEditors = current.editors.associateBy { it.path }
  val kept = previous.editors.filter { !settled || it.path in currentEditors }
  // The text arrives before the highlighting: an editor that had colors waits for them too.
  fun ready(old: EditorFile) =
    currentEditors[old.path]?.takeIf {
      if (it.path in current.pictures) current.pictures[it.path] != PictureFile.Loading
      else it.editable && (old.highlights.isEmpty() || it.highlights.isNotEmpty())
    }
  val carried = kept.map { old -> ready(old) ?: old.copy(editable = false) }
  val carriedPaths = previous.editors.map { it.path }.toSet()
  val editorsDone = kept.all { ready(it) != null }
  val loaded = current.pictures.filterValues { it != PictureFile.Loading }
  shown =
    shown
      .copy(
        editors = carried + current.editors.filter { it.path !in carriedPaths },
        pictures = current.pictures + previous.pictures + loaded,
      )
      // The windows have a tab for each of these editors.
      .settled()
  val done = editorsDone && nowSwitched.size == panelFields.size
  return HandOverResult(shown, nowSwitched, done)
}

/**
 * Whether this tree shows every row [old] showed (by file path), so it can replace it without rows
 * disappearing: the reconnected session opens the same folders again as their rows arrive.
 */
private fun ProjectTree.shows(old: ProjectTree): Boolean {
  if (nodes.isEmpty()) return false
  val visible = visibleRows().mapNotNull { (node, _) -> node.path }.toSet()
  return old.visibleRows().all { (node, _) -> node.path == null || node.path in visible }
}
