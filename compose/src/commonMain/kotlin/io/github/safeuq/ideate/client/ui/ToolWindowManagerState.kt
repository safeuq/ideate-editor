@file:OptIn(kotlinx.coroutines.FlowPreview::class)

package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import io.github.safeuq.ideate.client.session.BackendToolWindow
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.IdeateLayout
import io.github.safeuq.ideate.client.session.SavedLayout
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.ToolWindowDefaultLayoutManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Phone upright shows one of these at a time; swipes move between them. */
internal enum class Page {
  LEFT,
  /** The editor, or the bottom tool windows in its place. */
  MIDDLE,
  RIGHT,
}

internal fun Side.page() =
  when (this) {
    Side.LEFT -> Page.LEFT
    Side.RIGHT -> Page.RIGHT
    Side.BOTTOM -> Page.MIDDLE
  }

/** How long the layout restore waits for the backend's tool windows to be listed. */
private const val LAYOUT_WAIT_MS = 5000L

/**
 * Where the tool windows are and which show, as `ToolWindowManagerState` keeps it for IntelliJ's
 * `ToolWindowManagerImpl`; [ToolWindowLayoutEffects] reads it from the project's file and writes it
 * there.
 *
 * One class, not single variables in ClientScreen, for the reason EditorViewState.kt gives: the
 * Android compiler needs a register for each (issue 754).
 */
internal class ToolWindowManagerState {
  var page by mutableStateOf(Page.MIDDLE)

  /** Phone upright: the middle page shows the bottom windows instead of the editor. */
  var showBottom by mutableStateOf(false)

  /** Phone sideways: the side whose window shows beside the editor; null: the editor alone. */
  var compactPage by mutableStateOf<Side?>(null)

  /**
   * Window ids, most recently used first, as JetBrains Client's <recentWindows>:
   * ["Structure", "Project"]. COMPACT shows the side's window that comes first here.
   */
  var recent by mutableStateOf(emptyList<String>())

  /**
   * The project's layout as read from JetBrains Client's file: the bars take its places and order.
   */
  var buttonsLayout by mutableStateOf<SavedLayout?>(null)

  /** The window Resize ▸ Maximize Tool Window maximized, with its size before, in dp at 100 %. */
  var maximized by mutableStateOf<Pair<String, Float>?>(null)

  /**
   * The project whose layout was read from JetBrains Client's workspace file; saving waits for it.
   */
  var layoutRestoredFor by mutableStateOf<String?>(null)

  /**
   * Saved open windows the backend hadn't listed within LAYOUT_WAIT_MS (a plugin removed, Commit in
   * a project without version control, or just a slow backend), by id with the place the file gave
   * them. One that comes later opens then (ToolWindowLayoutEffects' late restore); the ones still
   * missing when the layout is next saved are written closed, so the next open doesn't wait for
   * them.
   */
  var neverListed by mutableStateOf<Map<String, Place>>(emptyMap())

  /**
   * IntelliJ's "Remember size for each tool window", read with the layout; while on, each window's
   * own width by id, e.g. {"Commit": 0.4, "Project": 0.2}.
   */
  var rememberSizeForEachWindow by mutableStateOf(false)
  var windowWeights by mutableStateOf<Map<String, Float>>(emptyMap())

  /**
   * A layout of Window | Layouts asked for while the project's own is still on its way, which would
   * replace it. Also before the project is known; a switch to another project drops it.
   */
  var isLayoutWanted by mutableStateOf(false)

  fun touched(window: ToolWindow) {
    if (recent.firstOrNull() != window.id) recent = listOf(window.id) + (recent - window.id)
  }

  /**
   * Phone upright on a page whose side has no open window (e.g. LEFT after Project closed): back to
   * the editor. Used after a restore and after a rotation.
   */
  fun leaveEmptyPage(windows: ToolWindowState) {
    val side =
      when (page) {
        Page.LEFT -> Side.LEFT
        Page.RIGHT -> Side.RIGHT
        Page.MIDDLE -> Side.BOTTOM.takeIf { showBottom }
      }
    if (side != null && windows.openOn(side).isEmpty()) {
      page = Page.MIDDLE
      showBottom = false
    }
  }

  /** Opens and closes the [windows] as [saved] has them, with its places and sizes. */
  fun showWindows(
    saved: SavedLayout,
    toolWindows: List<BackendToolWindow>,
    windows: ToolWindowState,
    panes: PaneSizes,
  ) {
    windowWeights = saved.windowWeights
    buttonsLayout = saved
    // Built here with the layout just read, not the previous composition's buttons, so a moved
    // window opens on its saved side.
    val buttons = toolWindowButtons(toolWindows, saved)
    panes.weights = saved.toPaneWeights(panes.weights, buttons)
    val known = buttons.byPlace.values.flatten() + buttons.more
    val knownIds = known.map { it.id }.toSet()
    neverListed =
      (saved.visible - knownIds).mapNotNull { id -> saved.places[id]?.let { id to it } }.toMap()
    windows.restore(
      known.filter { it.id in saved.visible }.associate { it.place.name to it.id },
      buttons,
    )
  }
}

/** Reads the project's tool window layout into [manager], and saves what changes there. */
@Composable
internal fun ToolWindowLayoutEffects(
  manager: ToolWindowManagerState,
  state: SessionState,
  session: ClientSession,
  windows: ToolWindowState,
  panes: PaneSizes,
  buttons: ToolWindowButtons,
  layout: ScreenLayout,
  windowsRestored: Boolean,
  awaitWindowPlace: suspend (projectId: String) -> Unit,
) {
  val latestToolWindows = rememberUpdatedState(state.toolWindowsState.toolWindows)
  val latestButtons = rememberUpdatedState(buttons)
  LaunchedEffect(state.project.projectId) {
    val projectId = state.project.projectId ?: return@LaunchedEffect
    if (manager.layoutRestoredFor == projectId) return@LaunchedEffect
    val isScreenUsed = manager.layoutRestoredFor != null
    if (isScreenUsed) manager.isLayoutWanted = false
    awaitWindowPlace(projectId)
    // The previous project's sides and order must not apply to this one while its file is read.
    manager.buttonsLayout = null
    // Nothing saved: the defaults, or the older connection-keyed panes rememberPaneWeights read.
    // ponytail: parsed off the main thread; the tabs' own read still runs on the session's.
    val saved =
      if (windowsRestored && !isScreenUsed) null
      else
        withContext(Dispatchers.IO) { session.savedLayout() }
          ?: ToolWindowDefaultLayoutManager.layoutForNewProject(isScreenUsed)
    manager.neverListed = emptyMap()
    manager.rememberSizeForEachWindow =
      withContext(Dispatchers.IO) { session.rememberSizeForEachToolWindow() }
    manager.buttonsLayout = saved
    if (saved != null) {
      // The backend's windows (Commit, Problems View) come some time after the client's own: wait
      // for every saved one, at most LAYOUT_WAIT_MS, so none is left closed. After a project switch
      // the other project's windows would stay that long: the late restore opens those that come.
      withTimeoutOrNull(LAYOUT_WAIT_MS) {
        snapshotFlow { toolWindowButtons(latestToolWindows.value, saved) }
          .first { buttons ->
            val ids = (buttons.byPlace.values.flatten() + buttons.more).map { it.id }.toSet()
            ids.isNotEmpty() && (isScreenUsed || ids.containsAll(saved.visible))
          }
      }
      manager.showWindows(saved, latestToolWindows.value, windows, panes)
      manager.recent = saved.recent
      val ideate = saved.ideate
      manager.page =
        when (ideate?.portraitPage) {
          Side.LEFT -> Page.LEFT
          Side.RIGHT -> Page.RIGHT
          Side.BOTTOM,
          null -> Page.MIDDLE
        }
      manager.showBottom = ideate?.portraitPage == Side.BOTTOM
      manager.leaveEmptyPage(windows)
      manager.compactPage = ideate?.compactPage
      ideate?.compactWidth?.let { panes.weights = panes.weights.copy(compact = it) }
    }
    panes.changeProject(manager.layoutRestoredFor, projectId)
    manager.layoutRestoredFor = projectId
  }
  // A late restore: a saved open window the backend lists only after LAYOUT_WAIT_MS (a slow
  // backend still indexing) opens at its place when it comes, instead of being written closed.
  LaunchedEffect(buttons) {
    if (manager.neverListed.isEmpty()) return@LaunchedEffect
    val arrived =
      (buttons.byPlace.values.flatten() + buttons.more).filter { it.id in manager.neverListed }
    if (arrived.isEmpty()) return@LaunchedEffect
    for (window in arrived) {
      // Only into an empty place: a window the user opened while waiting stays.
      if (window.place !in windows.open) windows.open(window)
    }
    manager.neverListed = manager.neverListed - arrived.map { it.id }.toSet()
  }
  // "Remember size for each tool window" on: a side takes its new window's own width when the
  // window changes, and a drag is recorded for the window shown (nextSideWeights). Starts from no
  // windows, so the restored ones take their own widths too.
  LaunchedEffect(manager.layoutRestoredFor, manager.rememberSizeForEachWindow) {
    if (!manager.rememberSizeForEachWindow || manager.layoutRestoredFor == null)
      return@LaunchedEffect
    var previousWindows = emptyMap<Side, List<String>>()
    var previousWeights = panes.weights
    snapshotFlow { sideWindows(windows) to panes.weights }
      .collect { (currentWindows, currentWeights) ->
        val (nextWeights, nextWindowWeights) =
          nextSideWeights(
            previousWindows,
            currentWindows,
            previousWeights,
            currentWeights,
            manager.windowWeights,
          )
        manager.windowWeights = nextWindowWeights
        previousWindows = currentWindows
        previousWeights = nextWeights
        if (nextWeights != currentWeights) panes.weights = nextWeights
      }
  }
  // Every layout writes the open windows (`visible`), each split's `sideWeight` and
  // <recentWindows>. WIDE also writes the widths (`unified_weights`, each window's `weight`), so
  // a phone's sizes never reach JetBrains Client; PORTRAIT and COMPACT write instead Ideate's own
  // component, e.g. <portrait page="left"/> <compact width="0.42" page="bottom"/>. Runs only once
  // this project's layout was restored: after a project switch, nothing of the old project's
  // screen is saved into the new project's file while the restore waits.
  LaunchedEffect(manager.layoutRestoredFor, state.project.projectId, layout) {
    if (manager.layoutRestoredFor == null || manager.layoutRestoredFor != state.project.projectId)
      return@LaunchedEffect
    // The buttons are read when saving, not when this started: a window the backend lists later
    // and that was opened and closed again must be written closed.
    snapshotFlow {
        listOf(
          windows.saved(),
          panes.weights,
          latestButtons.value,
          manager.buttonsLayout?.grouped,
          manager.buttonsLayout?.orders,
          manager.buttonsLayout?.moreSide,
          manager.recent,
          manager.page,
          manager.showBottom,
          manager.compactPage,
        )
      }
      .drop(1)
      .debounce(PaneWeights.SAVE_DELAY_MS)
      .collect {
        val wide =
          savedLayout(
            windows,
            panes.weights,
            latestButtons.value,
            manager.neverListed,
            if (manager.rememberSizeForEachWindow) manager.windowWeights else emptyMap(),
            manager.buttonsLayout?.hiddenButtons.orEmpty(),
            manager.buttonsLayout?.grouped.orEmpty(),
            manager.buttonsLayout?.orders.orEmpty(),
            manager.buttonsLayout?.moreSide,
          )
        val saved =
          if (layout == ScreenLayout.WIDE) wide.copy(recent = manager.recent)
          else {
            val portraitPage =
              when {
                manager.page == Page.LEFT -> Side.LEFT
                manager.page == Page.RIGHT -> Side.RIGHT
                manager.showBottom -> Side.BOTTOM
                else -> null
              }
            wide.copy(
              unifiedWeights = emptyMap(),
              windowWeights = emptyMap(),
              recent = manager.recent,
              ideate = IdeateLayout(portraitPage, panes.weights.compact, manager.compactPage),
            )
          }
        withContext(Dispatchers.IO) { session.saveLayout(saved) }
      }
  }
  // After a rotation: the open windows stay; a phone held upright on a page with nothing open
  // goes to the editor.
  LaunchedEffect(layout) {
    if (layout != ScreenLayout.PORTRAIT) return@LaunchedEffect
    manager.leaveEmptyPage(windows)
  }
}

/**
 * [current] with the sizes from the file: the unified weights, and each split from the first
 * window's `sideWeight` (or 1 minus the second's). Windows go by their buttons' places.
 */
private fun SavedLayout.toPaneWeights(
  current: PaneWeights,
  buttons: ToolWindowButtons,
): PaneWeights {
  val known = buttons.byPlace.values.flatten() + buttons.more
  fun split(side: Side, default: Float): Float {
    val onSide = known.filter { it.place.side == side }
    onSide
      .firstOrNull { !it.place.split && it.id in visible }
      ?.let { window ->
        sideWeights[window.id]?.let {
          return it
        }
      }
    onSide
      .firstOrNull { it.place.split && it.id in visible }
      ?.let { window ->
        sideWeights[window.id]?.let {
          return 1f - it
        }
      }
    return default
  }
  val fixed =
    PaneWeights.from(
      mapOf(
        "left" to (unifiedWeights["left"] ?: current.left),
        "right" to (unifiedWeights["right"] ?: current.right),
        "bottom" to (unifiedWeights["bottom"] ?: current.bottom),
        "leftSplit" to split(Side.LEFT, current.leftSplit),
        "rightSplit" to split(Side.RIGHT, current.rightSplit),
        "bottomSplit" to split(Side.BOTTOM, current.bottomSplit),
      ),
    )
  return fixed.copy(compact = current.compact)
}
