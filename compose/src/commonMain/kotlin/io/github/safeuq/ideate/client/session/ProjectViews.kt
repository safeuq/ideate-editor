package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.ProjectViewModel
import com.jetbrains.codeWithMe.model.RdProjectViewBePane
import com.jetbrains.codeWithMe.model.RdProjectViewPaneBase
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeControlContainer
import com.jetbrains.ide.model.uiautomation.BeDynamicControlContainer
import com.jetbrains.ide.model.uiautomation.BeTreeGrid
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.ide.model.IconModel
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.SequentialLifetimes
import io.github.safeuq.ideate.client.ui.MenuEntry

/**
 * One entry of the Project tool window's view selector (docs/tool-windows.md): a pane, e.g.
 * `ProjectPane` "Project", `PackagesPane` "Packages", or one scope of the `Scope` pane, e.g. subId
 * `Scope 'Project Files'; set:Project Files; class …ProjectFilesScope` "Project Files".
 */
data class ProjectViewOption(
  val paneId: String,
  val subId: String?,
  val name: String,
  val iconPath: String?,
)

/**
 * The selector's entries, the current one, the current pane's tree when the backend draws it, and
 * the window's options.
 */
data class ProjectViews(
  val options: List<ProjectViewOption> = emptyList(),
  val current: ProjectViewOption? = null,
  /**
   * Packages and Scopes rows (a BeTreeGrid, not `RdProjectViewItem`s); ids are the client's own.
   * Empty while the Project pane is current: that tree is [SessionState.tree].
   */
  val tree: ProjectTree = ProjectTree(),
  /**
   * The current pane's Lux panel when the backend paints the pane itself: the welcome project's
   * "Projects and Files" (`NonModalWelcomeScreenProjectPane`, a `BeneluxView`). Null otherwise.
   */
  val panel: LuxDialog? = null,
  /** The rows of Project's ⋮ > Behavior that are on. */
  val projectBehavior: Set<ProjectBehavior> = emptySet(),
  /** Enable Preview Tab: a file chosen in Project opens in a tab the next one replaces. */
  val opensPreviews: Boolean = false,
  /** `AbstractRdProjectViewPane.dndEnabled`: Project's rows can be dragged. */
  val projectRowsDrag: Boolean = false,
  /** Project's ⋮ > Appearance and Sort By, as the backend last sent them. */
  val projectViewGroups: List<MenuEntry> = emptyList(),
) {
  /** The panes of [views] with this one's options, which don't come with the panes. */
  fun withPanes(views: ProjectViews) =
    copy(options = views.options, current = views.current, tree = views.tree, panel = views.panel)
}

/**
 * Follows `ProjectViewModel.panes` and `currentPane` for the selector, and the current pane's
 * BeTreeGrid when it is a [RdProjectViewBePane]. Called on the protocol thread.
 */
internal class ProjectViewPanes(
  private val iconPath: (IconModel) -> String?,
  /** The Lux component with this id, e.g. a `BeneluxView`'s panel; null when it isn't there. */
  private val luxComponent: (Int) -> Any?,
  private val log: (String) -> Unit,
  private val publish: (ProjectViews) -> Unit,
) {
  private var host: LuxPanelHost? = null
  private var model: ProjectViewModel? = null
  private val panes = mutableListOf<RdProjectViewPaneBase>()
  /** The scope picked in the Scopes pane; the backend doesn't say which one it shows. */
  private val subIds = mutableMapOf<String, String>()
  private var views = ProjectViews()
  private val treeLifetimes = SequentialLifetimes(Lifetime.Eternal)
  private val rows =
    BeTreeRows(iconPath) { tree ->
      views = views.copy(tree = tree)
      publish(views)
    }

  fun bind(solutionLifetime: Lifetime, projectView: ProjectViewModel) {
    model = projectView
    projectView.panes.view(solutionLifetime) { paneLifetime, _, pane ->
      panes += pane
      // As JetBrains Client's ThinClientProjectViewHostProtocolListener: a pane the backend marks
      // as the default is shown when it arrives, e.g. the welcome project's "Projects and Files".
      if (pane.isDefaultPane && pane.id != PROJECT_PANE_ID) {
        // The backend keeps the current pane across connections: it may name this pane before
        // the pane arrives, and setting the same id again doesn't fire.
        if ((projectView.currentPane.value as String?) == pane.id)
          showTree(pane as? RdProjectViewBePane)
        else projectView.currentPane.set(pane.id)
      } else if ((projectView.currentPane.value as String?) == pane.id) {
        showTree(pane as? RdProjectViewBePane)
      }
      if (pane is RdProjectViewBePane)
        pane.subIds.advise(paneLifetime) { ids ->
          if (pane.id !in subIds) ids.firstOrNull()?.let { subIds[pane.id] = it.subId }
          update()
        }
      update()
      paneLifetime.onTermination {
        panes -= pane
        update()
      }
    }
    // The backend asks for a pane (ProjectViewModel.activate), e.g. after Select In.
    projectView.activate.advise(solutionLifetime) { paneId ->
      if (panes.any { it.id == paneId }) projectView.currentPane.set(paneId)
    }
    projectView.currentPane.advise(solutionLifetime) { paneId ->
      showTree(panes.firstOrNull { it.id == paneId } as? RdProjectViewBePane)
      update()
    }
    solutionLifetime.onTermination { treeLifetimes.terminateCurrent() }
  }

  /** Shows [option]'s pane (and scope) in the Project tool window. */
  fun choose(option: ProjectViewOption) {
    val projectView = model ?: return
    val pane = panes.firstOrNull { it.id == option.paneId } ?: return
    if (option.subId != null && pane is RdProjectViewBePane) {
      subIds[pane.id] = option.subId
      pane.setSubId.fire(option.subId)
    }
    if (projectView.currentPane.value != pane.id) projectView.currentPane.set(pane.id) else update()
  }

  /**
   * Selects the row of file [path] in the current pane when the backend draws it
   * (`ThinClientProjectViewSelectInTargetOnBeControl.selectIn`); false in the Project pane. With no
   * row for it there, the Project pane shows and [inProjectPane] runs, as
   * `ProjectViewSelectInGroupTarget` goes on to the next pane; null: this pane stays, as
   * `SelectInProjectViewImpl.selectInCurrentTarget` does.
   */
  fun selectFile(lifetime: Lifetime, path: String, inProjectPane: (() -> Unit)?): Boolean {
    val current = model?.currentPane?.value
    val pane = panes.firstOrNull { it.id == current } as? RdProjectViewBePane ?: return false
    pane.expandByPath.start(lifetime, path).result.advise(lifetime) { answer ->
      if (runCatching { answer.unwrap() }.getOrNull() == true) return@advise
      log("Pane $current has no row for $path")
      if (inProjectPane == null || panes.none { it.id == PROJECT_PANE_ID }) return@advise
      model?.currentPane?.set(PROJECT_PANE_ID)
      inProjectPane()
    }
    return true
  }

  fun toggle(nodeId: Int) = rows.toggle(nodeId)

  fun select(nodeId: Int) = rows.select(nodeId)

  /** Double tap or Enter: the backend opens the file or class of the selected row. */
  fun open(nodeId: Int) = rows.open(nodeId)

  private fun update() {
    val options =
      panes
        .sortedBy { it.weight }
        .flatMap { pane ->
          val icon = pane.icon?.let(iconPath)
          val scopes = (pane as? RdProjectViewBePane)?.subIds?.valueOrNull.orEmpty()
          if (scopes.isEmpty()) listOf(ProjectViewOption(pane.id, null, pane.name, icon))
          else scopes.map { ProjectViewOption(pane.id, it.subId, it.name, it.icon?.let(iconPath)) }
        }
    val paneId = model?.currentPane?.value
    val current =
      options.firstOrNull { it.paneId == paneId && it.subId == subIds[paneId] }
        ?: options.firstOrNull { it.paneId == paneId }
    views = views.copy(options = options, current = current)
    publish(views)
  }

  private fun showTree(pane: RdProjectViewBePane?) {
    val treeLifetime = treeLifetimes.next()
    rows.clear()
    host = null
    views = views.copy(tree = ProjectTree(), panel = null)
    pane ?: return
    // control → BeDynamicControlContainer → BeContextActionBehavior → BeBehaviorControl →
    // BeTreeGrid
    fun find(control: BeControl) {
      when (control) {
        is BeTreeGrid -> rows.show(treeLifetime, control)
        is BeneluxView -> showPanel(treeLifetime, control)
        is BeDynamicControlContainer -> control.content.advise(treeLifetime, ::find)
        is BeControlContainer -> find(control.content)
        else -> Unit
      }
    }
    pane.control.advise(treeLifetime, ::find)
  }

  /**
   * A pane the backend paints: its `LxPanel`, shown as JetBrains Client's `BeneluxViewControl`
   * does. It is drawn once it has a screen, a place and `visible`; its size is the tool window's
   * ([resizePanel]) when its layout source is the frontend, else what it asks for.
   */
  private fun showPanel(panelLifetime: Lifetime, view: BeneluxView) {
    val panel = luxComponent(view.luxId) as? LxPanel
    if (panel == null) {
      log("Project view pane: no Lux panel ${view.luxId}")
      return
    }
    val panelHost = LuxPanelHost(panel, panelLifetime, view.luxId, log)
    host = panelHost
    panelLifetime.onTermination { if (host === panelHost) host = null }
    val surface = panelHost.surface
    views = views.copy(panel = surface)
    publish(views)
  }

  /** The tool window's content area; see [LuxPanelHost.resize]. */
  fun resizePanel(x: Int, y: Int, width: Int, height: Int) = host?.resize(x, y, width, height)

  /** Asks the backend to paint the pane's panel again, whole. */
  fun repaintPanel() = host?.repaint()

  /** A tap, a scroll or a key for the pane's panel. */
  fun panelEvent(event: LxEvent) = host?.event(event)
}

/** `RdProjectViewAsyncPane` "ProjectPane": the Project view, which [ClientSession] draws itself. */
internal const val PROJECT_PANE_ID = "ProjectPane"
