package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeBackendIdeAction
import com.jetbrains.ide.model.uiautomation.BeContextIdTimestampModel
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeControlContainer
import com.jetbrains.ide.model.uiautomation.BeDynamicControlContainer
import com.jetbrains.ide.model.uiautomation.BeGrid
import com.jetbrains.ide.model.uiautomation.BeIdeToolbar
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeTab
import com.jetbrains.ide.model.uiautomation.BeToolWindow
import com.jetbrains.ide.model.uiautomation.BeToolWindowIdTimestampModel
import com.jetbrains.ide.model.uiautomation.BeToolWindowState
import com.jetbrains.ide.model.uiautomation.BeTreeGrid
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.ide.model.ActionBaseModel
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionModelWithId
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.IconModel
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.LxRect
import com.jetbrains.rd.ide.model.ProjectTimestampModel
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.ide.model.toolWindowModel
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.lifetime.SequentialLifetimes
import com.jetbrains.rd.util.reactive.IOptProperty
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.component.swingText

/**
 * What a backend tool window shows (docs/tool-windows.md, section 8): its action toolbar, e.g.
 * Gradle's Reload All Gradle Projects, Execute Gradle Task, Expand All, …, and its tree. [label]:
 * the text of a tab that has only a label, e.g. "Initializing Gradle projects data…".
 */
data class BackendToolWindowView(
  val toolbar: List<MenuEntry> = emptyList(),
  val tree: ProjectTree = ProjectTree(),
  val label: String? = null,
  /** The tabs' names, e.g. `["Main", "Slow"]` in Run; [selectedTab] is the one that shows. */
  val tabs: List<String> = emptyList(),
  val selectedTab: Int = 0,
  /**
   * Per tab: whether it has a close button, as IntelliJ's `ContentTabLabel.canBeClosed`: the tab is
   * closeable (`BeTab.isCloseable`) and so is the window's content
   * (`BeToolWindow.canCloseContents`; false for Database, whose tree has no close button).
   */
  val closeable: List<Boolean> = emptyList(),
  /**
   * Per tab: whether it is pinned (`BeTab.isPinned`). The backend keeps a pinned tab: the next
   * search in Find opens a new one (`UsageViewContentManagerImpl.addContent`).
   */
  val pinned: List<Boolean> = emptyList(),
  /** The selected tab's panel when the backend paints it (Run, Build): a `BeneluxView`. */
  val panel: LuxDialog? = null,
  /**
   * The header's backend actions by kind, e.g. Bookmarks' ⋮ menu ([HeaderActions.GEAR]) and its
   * title button ([HeaderActions.TITLE]).
   */
  val header: Map<HeaderActions, List<MenuEntry>> = emptyMap(),
)

/**
 * The action lists a backend window sends for its header (`BeIdeaToolWindow`), each built as a menu
 * in IntelliJ's [place] for it: the ⋮ menu's `additionalGearActions` (`ToolwindowPopup`), the
 * buttons after the title (`titleActions`) and the header's toolbar (`headerToolbar`), both
 * `ActionPlaces.TOOLWINDOW_TITLE`.
 */
/**
 * Whether Ideate shows this backend header action. JetBrains Client turns each one into a client
 * action (`BackendIdeActionViewControlKt.toAnAction`, intellij.rd.ui); a `FrontendOnly` one, e.g.
 * Structure's Expand All, has no client action behind it, so it becomes a hidden
 * `EmptyAction.createEmptyAction("action.unavailable", null, false)`. Ideate has none either.
 */
internal fun shownOnClient(action: ActionRegistrationModel): Boolean =
  (action as? ActionBaseModel)?.remoteBehaviour != ActionBehaviourSpecificationModel.FrontendOnly

enum class HeaderActions(val place: String) {
  GEAR("ToolwindowPopup"),
  TITLE("ToolwindowTitle"),
  TOOLBAR("ToolwindowTitle"),
}

/**
 * Whether the header shows this view's tabs, as IntelliJ's `TabContentLayout.isToDrawTabs`
 * (platform-impl, com/intellij/openapi/wm/impl/content/TabContentLayout.java, lines 342-359): more
 * than one tab, or one with a non-blank title; a single tab without a name shows the window's title
 * only. `[""]` (Commit, Database): false; `["Main"]`, `["Main", "Slow"]`: true.
 */
fun BackendToolWindowView.hasTabLabels(): Boolean =
  tabs.size > 1 || tabs.singleOrNull()?.isNotBlank() == true

/**
 * The names of [tabs], e.g. `["Main", "Slow"]`; a tab without a name has "". A name that starts
 * with `<html>` is HTML (`ContentTabLabel.setText`), e.g. Data Flow's `field
 * <b><code>side</code></b>`. shortcut: its text only, no bold or code; carry the styles when tabs
 * measure a styled title.
 */
internal fun tabNames(tabs: List<BeTab>) = tabs.map { swingText(it.tabName.text.value).text }

/**
 * The content of the backend's tool windows while Ideate shows them, as JetBrains Client's
 * `FrontendGenericToolWindowFactory` builds it: the selected tab of `BeToolWindow.content`, in it a
 * `BeIdeToolbar` (an action group the backend fills, like any toolbar) and a `BeTreeGrid`. The
 * backend builds a window's content only once the client says it shows (`BeToolWindow.state`).
 * Called on the protocol thread.
 */
internal class BackendToolWindowViews(
  private val iconPath: (IconModel) -> String?,
  /** Keeps the backend's made-up ids alive ([BackendActionIds.registerActions]). */
  private val registerActions: (List<ActionRegistrationModel>) -> Unit,
  /**
   * Asks the backend for a toolbar's actions, as for a menu; the answer comes to [toolbarLoaded].
   */
  private val loadToolbar:
    (windowId: String, groupId: String, place: String, ActionTimestampSetModel) -> Unit,
  private val publish: (Map<String, BackendToolWindowView>) -> Unit,
  /**
   * Asks for the state of one of a window's header action lists, in its kind's place; the entries
   * come to [headerLoaded].
   */
  private val loadHeader:
    (
      windowId: String,
      kind: HeaderActions,
      List<ActionRegistrationModel>,
      ActionTimestampSetModel,
    ) -> Unit =
    { _, _, _, _ ->
    },
  /**
   * The backend set a hidden window Active, e.g. Run when a run starts: show it ([show] true). Or
   * it hid a window on screen, e.g. Build after its last tab closed (IntelliJ's
   * `ToolWindowContentUi.contentRemoved` for a window that hides on empty content): hide it.
   * [focus]: the backend activated it (`ToolWindow.activate`), so it takes the focus, also when it
   * is on screen already, e.g. Problems when an inspection ends.
   */
  private val showRequested: (windowId: String, show: Boolean, focus: Boolean) -> Unit =
    { _, _, _ ->
    },
  /** The Lux component with this id, e.g. a `BeneluxView`'s panel; null when it isn't there. */
  private val luxComponent: (Int) -> Any? = { null },
  private val log: (String) -> Unit = {},
) {
  /** A window on screen: [lifetime] until it hides, [tabLifetimes] for the shown tab's content. */
  private class Shown(val lifetime: LifetimeDefinition) {
    val tabLifetimes = SequentialLifetimes(lifetime)
    var toolbar: BeIdeToolbar? = null
    var tree: BeTreeRows? = null
    /** The tab whose content shows; null before the first. */
    var tab: BeTab? = null
    var host: LuxPanelHost? = null
    /** The `BeneluxView` that holds [host]'s panel, for its `dataId`; see [panelContextId]. */
    var hostControl: BeneluxView? = null
    /** The `dataId` of the shown tab's outermost control that has one; see [refreshHeader]. */
    var contentDataId: Int? = null
    /**
     * The content area the UI last gave ([resizePanel]), for a panel that comes later. The backend
     * can replace a tab's panel in place, e.g. the Git Log's (Lux panel 1, then 2 a moment later,
     * in the same BeGrid): the UI's layout doesn't change, so it doesn't send the area again.
     */
    var area: LxRect? = null
  }

  private var projectId: RdProjectId? = null
  /** Before the screen first said what it shows, a window's state is from before this client. */
  private var isScreenUp = false
  /** The tool window with the focus, as the screen last said ([setFocused]). */
  private var focused: String? = null
  private val models = mutableMapOf<String, BeToolWindow>()
  private val headerActions =
    mutableMapOf<String, Map<HeaderActions, List<ActionRegistrationModel>>>()
  private val shown = mutableMapOf<String, Shown>()
  /** Of [shown], the ones the backend has hidden and the screen hasn't yet. */
  private val hiding = mutableSetOf<String>()
  /** The last tab was closed here ([closeTabs]): the backend is about to hide the window. */
  private val emptied = mutableSetOf<String>()
  /** Shown again by the backend since: the screen's answer to the hiding is out of date. */
  private val returning = mutableSetOf<String>()
  private val views = mutableMapOf<String, BackendToolWindowView>()
  /** Each window's tabs, the one selected last first (`ContentManagerImpl.mySelectionHistory`). */
  private val selectionHistory = mutableMapOf<String, MutableList<BeTab>>()

  fun bind(solutionLifetime: Lifetime, solution: Solution) {
    projectId = solution.projectId
    solution.toolWindowModel.availableToolWindows.view(solutionLifetime) { windowLifetime, id, model
      ->
      models[id] = model.toolWindow
      fun advise(kind: HeaderActions, list: IOptProperty<List<BeBackendIdeAction>>) =
        list.advise(windowLifetime) { actions ->
          // Now, not when the window first shows: that can be long after the ids came.
          registerActions(actions.mapNotNull { it.presentation })
          headerActions[id] =
            headerActions[id].orEmpty() +
              (kind to actions.mapNotNull { it.presentation }.filter(::shownOnClient))
          refreshHeader(id)
        }
      advise(HeaderActions.GEAR, model.additionalGearActions)
      advise(HeaderActions.TITLE, model.titleActions)
      advise(HeaderActions.TOOLBAR, model.headerToolbar)
      // Logged so a live run shows whether the backend asks for a window to show (Run on a run).
      model.toolWindow.state.advise(windowLifetime) { state ->
        log("Tool window $id state $state")
        // A window the backend registers already Active (Run, as a run starts) or sets Active
        // later is to show; one it sets Hidden while on screen is to hide. Our own changes
        // (setShown, hide) come with [shown] already changed, so they ask for nothing.
        val show = state != BeToolWindowState.Hidden
        if (!show && id in shown) hiding += id
        // Hidden and Active in one go, e.g. a hierarchy that replaces the only tab of an open
        // Hierarchy window (`BrowseHierarchyActionBase.createAndAddToPanel`): the window still
        // counts as shown, but the screen is about to hide it.
        val again = show && hiding.remove(id)
        if (again) returning += id
        // `RunContentManagerImpl` focuses Run only when asked to, or when nothing has the focus.
        // The
        // backend itself never has it, so for Run it always says focused.
        val focus =
          state == BeToolWindowState.ActiveAndFocused &&
            id != focused &&
            id != RUN_WINDOW &&
            isScreenUp
        if (show != (id in shown) || again || focus) showRequested(id, show, focus)
      }
      val history = mutableListOf<BeTab>()
      selectionHistory[id] = history
      val content = model.toolWindow.content
      content.selectedIndex.advise(windowLifetime) { index ->
        history.retainAll(content.tabs)
        content.tabs.getOrNull(index)?.let { tab ->
          history.remove(tab)
          history.add(0, tab)
        }
      }
      windowLifetime.onTermination {
        selectionHistory.remove(id)
        models.remove(id)
        headerActions.remove(id)
        hide(id)
      }
    }
  }

  /**
   * The backend tool windows on screen now, e.g. `{"Gradle"}`. Like `FrontendToolWindowHost`, the
   * client sets each window's state: Active while it shows (ActiveAndFocused with the focus),
   * Hidden after; a window never shown isn't told it is hidden.
   */
  fun setShown(ids: Set<String>) {
    isScreenUp = true
    for (id in shown.keys - ids) hide(id)
    returning -= ids
    for (id in ids - shown.keys) {
      val model = models[id] ?: continue
      val window = Shown(LifetimeDefinition())
      shown[id] = window
      tellShown(id)
      model.content.selectedIndex.advise(window.lifetime) { showTab(id) }
      model.content.tabs.advise(window.lifetime) { showTab(id) }
      model.content.tabs.view(window.lifetime) { tabLifetime, _, tab ->
        tab.isPinned.advise(tabLifetime) {
          update(id) { copy(pinned = pinnedTabs(model.content.tabs)) }
        }
      }
      refreshHeader(id)
    }
  }

  /**
   * The focus is in [windowId], or in no tool window. The backend's next ActiveAndFocused is a
   * change, and so arrives, only when the window was set back to Active as the focus left it.
   */
  fun setFocused(windowId: String?) {
    focused = windowId
    emptied.removeAll { !models[it]?.content?.tabs.isNullOrEmpty() }
    // Not one the backend has just hidden or is about to: Active would undo that.
    (shown.keys - hiding - emptied).forEach(::tellShown)
  }

  private fun tellShown(id: String) {
    val state = if (id == focused) BeToolWindowState.ActiveAndFocused else BeToolWindowState.Active
    models[id]?.state?.set(state)
  }

  /**
   * Tells the backend tool window [windowId] is hidden, as the client does when it closes one, e.g.
   * Hierarchy, which Ideate doesn't show: the next action that shows it sets it Active again.
   */
  fun hideOnBackend(windowId: String) {
    if (windowId !in shown) models[windowId]?.state?.set(BeToolWindowState.Hidden)
  }

  fun toggle(windowId: String, nodeId: Int) = shown[windowId]?.tree?.toggle(nodeId)

  /** Selects a row; the toolbar's actions are asked for again, as they depend on the selection. */
  fun select(windowId: String, nodeId: Int) {
    shown[windowId]?.tree?.select(nodeId) ?: return
    refreshToolbar(windowId)
  }

  fun open(windowId: String, nodeId: Int) = shown[windowId]?.tree?.open(nodeId)

  /** The user picked tab [index] of [windowId]; the backend selects it as it would on a click. */
  fun selectTab(windowId: String, index: Int) {
    models[windowId]?.content?.selectedIndex?.set(index)
  }

  /**
   * Pin Tab and Unpin Tab: tab [index] of [windowId], as `ContentImpl.setPinned`. What shows is the
   * model's value, so a pin set or taken back by the backend shows too.
   */
  fun pinTab(windowId: String, index: Int, pinned: Boolean) {
    models[windowId]?.content?.tabs?.getOrNull(index)?.isPinned?.set(pinned)
  }

  private fun pinnedTabs(tabs: List<BeTab>) = tabs.map { it.isPinned.valueOrNull == true }

  /**
   * The user closed the tabs [indices] of [windowId]: removed from `BeTabbedControl.tabs`, an rd
   * list the backend follows (`BeTab` has no close signal). A running process makes the backend ask
   * in its own dialog (Terminate, Disconnect, Cancel). ponytail: after Cancel the backend keeps the
   * run but doesn't give the tab back, so the client shows no tab until the next run or tab change.
   * `CloseContent` was disabled for every context we could build
   * (docs/terminal-and-consoles-spec.md 8.2 addendum); lift when a context works.
   *
   * Then [selected], an index from before, is selected; null: the tab that was, or when that is
   * closed too the one selected before it, else its neighbour
   * (`ContentManagerImpl.doRemoveContent`).
   */
  fun closeTabs(windowId: String, indices: List<Int>, selected: Int?) {
    val content = models[windowId]?.content ?: return
    val tabs = content.tabs
    val closed = indices.mapNotNull(tabs::getOrNull)
    require(closed.all { it.isCloseable } && models[windowId]?.canCloseContents == true) {
      "Tabs $indices of $windowId are not all closeable"
    }
    log("Closing tabs $indices (${closed.map { it.tabName.text.value }}) of $windowId")
    val shown = selected ?: content.selectedIndex.valueOrNull ?: 0
    val before = shown - indices.count { it < shown }
    closed.forEach { tabs.remove(it) }
    // The backend builds a tab's content when it is selected and keeps the old index: tell it.
    val last = selectionHistory[windowId].orEmpty().firstOrNull { it in tabs }
    val next =
      when {
        shown !in indices -> before
        last != null -> tabs.indexOf(last)
        else -> before - 1
      }
    if (tabs.isNotEmpty()) content.selectedIndex.set(next.coerceIn(0, tabs.size - 1))
    else emptied += windowId
  }

  /** The window's content area; see [LuxPanelHost.resize]. */
  fun resizePanel(windowId: String, x: Int, y: Int, width: Int, height: Int) {
    val window = shown[windowId] ?: return
    window.area = LxRect(x, y, width, height)
    window.host?.resize(x, y, width, height)
  }

  fun repaintPanel(windowId: String) = shown[windowId]?.host?.repaint()

  /**
   * The shown window whose Lux panel is [luxId], e.g. `("Version Control", surface)` for the Git
   * log's panel 2. `surface.x` / `surface.y` are the panel's place in Ideate's window in dp (set by
   * [resizePanel]). Null when no shown window has that panel.
   */
  fun panelPlace(luxId: Int): Pair<String, LuxDialog>? =
    shown.entries.firstNotNullOfOrNull { (windowId, window) ->
      window.host?.surface?.takeIf { it.id == luxId }?.let { windowId to it }
    }

  /**
   * The `dataId` of the `BeneluxView` showing Lux panel [luxId], e.g. the Git window's branches
   * tree and log; null when no shown window has that panel or the control has no id.
   */
  fun panelContextId(luxId: Int): Int? =
    shown.values.firstOrNull { it.host?.surface?.id == luxId }?.hostControl?.dataId?.valueOrNull

  fun panelEvent(windowId: String, event: LxEvent) = shown[windowId]?.host?.event(event)

  /**
   * Asks for [windowId]'s header actions again while it shows, e.g. after one ran (a toggle's
   * check). The context is the project, the window and the shown view's data.
   */
  fun refreshHeader(windowId: String) {
    if (windowId !in shown) return
    val project = projectId ?: return
    // The shown tab's content gives the view's data, e.g. Bookmarks' tree for Show Preview:
    // without it the backend hides those items and only the two "Ask Before…" toggles show.
    // A Lux panel's data comes from the BeneluxView that holds it (as [panelContextId]).
    val contentId = shown[windowId]?.let { it.hostControl?.dataId?.valueOrNull ?: it.contentDataId }
    val timestamps =
      ActionTimestampSetModel(
        listOfNotNull(
          ProjectTimestampModel(project),
          BeToolWindowIdTimestampModel(windowId),
          contentId?.let { BeContextIdTimestampModel(it, null) },
        ),
      )
    for ((kind, actions) in headerActions[windowId].orEmpty()) {
      if (actions.isEmpty()) headerLoaded(windowId, kind, emptyList())
      else loadHeader(windowId, kind, actions, timestamps)
    }
  }

  /** The entries built for one of [windowId]'s header lists. */
  fun headerLoaded(windowId: String, kind: HeaderActions, entries: List<MenuEntry>) =
    update(windowId) { copy(header = header + (kind to entries)) }

  /** The toolbar's items the backend sent for [windowId]. */
  fun toolbarLoaded(windowId: String, entries: List<MenuEntry>) {
    if (windowId !in shown) return
    update(windowId) { copy(toolbar = entries) }
  }

  /**
   * Asks for the toolbar's items again, e.g. after one of them ran: JetBrains Client updates
   * toolbars all the time; Ideate does it when something may have changed them.
   */
  fun refreshToolbar(windowId: String) {
    val toolbar = shown[windowId]?.toolbar ?: return
    val groupId = (toolbar.group.presentation as? ActionModelWithId)?.actionId ?: return
    val project = projectId ?: return
    // E.g. "Gradle View Toolbar"; the backend's update reads it as ActionPlaces would.
    val place = toolbar.place.value ?: return
    // The toolbar's target is the panel whose data the actions read, e.g. Gradle's
    // ExternalProjectsViewImpl: its dataId as `BeContextIdTimestampModel`, as
    // BeContextIdTimestampModelProvider sends it. The backend knows the tree's selection itself.
    val target = toolbar.target.value.toIntOrNull() ?: toolbar.dataId.valueOrNull
    val timestamps =
      ActionTimestampSetModel(
        listOfNotNull(
          ProjectTimestampModel(project),
          BeToolWindowIdTimestampModel(windowId),
          target?.let { BeContextIdTimestampModel(it, null) },
        ),
      )
    loadToolbar(windowId, groupId, place, timestamps)
  }

  private fun hide(id: String) {
    hiding -= id
    emptied -= id
    val window = shown.remove(id) ?: return
    window.lifetime.terminate()
    // Hidden now would empty the backend's window, e.g. the new hierarchy never gets its rows.
    if (!returning.remove(id)) models[id]?.state?.set(BeToolWindowState.Hidden)
    views.remove(id)
    publish(views.toMap())
  }

  /** Shows the selected tab's toolbar and tree, e.g. Gradle's once its projects are loaded. */
  private fun showTab(id: String) {
    val window = shown[id] ?: return
    val content = models[id]?.content ?: return
    val tab =
      content.tabs.getOrNull(content.selectedIndex.valueOrNull ?: 0) ?: content.tabs.firstOrNull()
    // The tabs and the selection change together, e.g. Gradle replaces its "Initializing" tab; only
    // a different tab starts over, so a loaded toolbar isn't dropped.
    val names = tabNames(content.tabs.toList())
    log(
      "Tool window $id: tabs ${names.map { "\"$it\"" }}, selected ${content.selectedIndex.valueOrNull}",
    )
    val selected = content.tabs.indexOf(tab).coerceAtLeast(0)
    val canClose = models[id]?.canCloseContents == true
    val closeable = content.tabs.map { it.isCloseable && canClose }
    val pinned = pinnedTabs(content.tabs)
    if (tab != null && tab === window.tab) {
      update(id) {
        copy(tabs = names, selectedTab = selected, closeable = closeable, pinned = pinned)
      }
      return
    }
    window.tab = tab
    val tabLifetime = window.tabLifetimes.next()
    window.toolbar = null
    window.tree = null
    window.host = null
    window.contentDataId = null
    views[id] =
      BackendToolWindowView(
        tabs = names,
        selectedTab = selected,
        closeable = closeable,
        pinned = pinned,
      )
    publish(views.toMap())
    tab ?: return
    // A new run can take over a finished run's tab, and the backend renames it (Main → Slow).
    // ponytail: only the selected tab's name is followed; lift when a background tab's rename
    // shows.
    tab.tabName.text.advise(tabLifetime) {
      update(id) { copy(tabs = tabNames(content.tabs.toList())) }
    }
    find(id, window, tabLifetime, tab.content)
  }

  /**
   * Walks [control] for the toolbar, the tree and a lone label, e.g. Gradle's BeStyleControl →
   * BeGrid
   * [BeIdeToolbar, BeGrid → BeDynamicControlContainer → BeContextActionBehavior → BeBehaviorControl → BeTreeGrid].
   */
  private fun find(id: String, window: Shown, lifetime: Lifetime, control: BeControl) {
    // The outermost control with a dataId is the view that gives the window's data, e.g.
    // Bookmarks' tree under a BeGrid without one; the gear items read it.
    if (window.contentDataId == null)
      control.dataId.valueOrNull?.let {
        window.contentDataId = it
        refreshHeader(id)
      }
    when (control) {
      is BeIdeToolbar -> {
        window.toolbar = control
        registerActions(listOfNotNull(control.group.presentation))
        refreshToolbar(id)
      }
      is BeTreeGrid -> {
        val rows = BeTreeRows(iconPath) { tree -> update(id) { copy(tree = tree) } }
        window.tree = rows
        rows.show(lifetime, control)
      }
      is BeneluxView -> {
        val panel = luxComponent(control.luxId) as? LxPanel
        if (panel == null) log("Tool window $id: no Lux panel ${control.luxId}")
        else {
          val host = LuxPanelHost(panel, lifetime, control.luxId, log)
          window.area?.let { host.resize(it.x, it.y, it.width, it.height) }
          window.host = host
          window.hostControl = control
          update(id) { copy(panel = host.surface) }
          // The gear items read this panel's data (Bookmarks' view): ask again with it.
          refreshHeader(id)
        }
      }
      is BeLabel -> control.text.advise(lifetime) { text -> update(id) { copy(label = text) } }
      is BeGrid ->
        control.items.advise(lifetime) { items ->
          items.forEach { find(id, window, lifetime, it.content) }
        }
      is BeDynamicControlContainer ->
        control.content.advise(lifetime) { find(id, window, lifetime, it) }
      is BeControlContainer -> find(id, window, lifetime, control.content)
      else -> Unit
    }
  }

  private fun update(id: String, change: BackendToolWindowView.() -> BackendToolWindowView) {
    if (id !in shown) return
    views[id] = (views[id] ?: BackendToolWindowView()).change()
    publish(views.toMap())
  }
}

private const val RUN_WINDOW = "Run"
