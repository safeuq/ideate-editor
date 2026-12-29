package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jetbrains.codeWithMe.model.BeControlConfigurableComponentContent
import com.jetbrains.codeWithMe.model.ConfigurableComponent
import com.jetbrains.codeWithMe.model.ConfigurableComponentContent
import com.jetbrains.codeWithMe.model.ConfigurableGroupInfo
import com.jetbrains.codeWithMe.model.ConfigurableInfo
import com.jetbrains.codeWithMe.model.ConfigurableModel
import com.jetbrains.codeWithMe.model.RemoteSettingsSession
import com.jetbrains.codeWithMe.model.RemoteSettingsSessionKey
import com.jetbrains.codeWithMe.model.remoteSettingsModel
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.luxModel
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.SequentialLifetimes
import com.jetbrains.rd.util.reactive.adviseOnce
import io.github.safeuq.ideate.client.IdeateBundle

/**
 * One row of the Settings tree: a backend page, a group, or a client page kept only as a parent.
 */
data class SettingsNode(
  val id: String,
  val displayName: String,
  val weight: Int,
  val isGroup: Boolean,
  /** False for a group and for an [EmptyParent]: nothing to show on the right. */
  val hasPage: Boolean,
  val children: List<SettingsNode> = emptyList(),
  /** A group's `ConfigurableGroupInfo.description`, shown above its page links; else null. */
  val description: String? = null,
  /** Ideate's own page ([SettingsTree.CLIENT_PAGES]); the backend is never asked for it. */
  val isClientPage: Boolean = false,
  /** The group a client page goes in; at the root when the backend doesn't have that group. */
  val clientGroupId: String? = null,
)

/**
 * What the Settings window opens with: ⌘, opens it plain; a `ShowSettingsRequest` from the backend
 * (`ide.show.settings.dialog`) gives the page to select, the search text and the groups to show
 * ([SettingsTree.forGroups]; empty: the whole tree).
 */
data class SettingsOpen(
  val configurableId: String? = null,
  val filter: String? = null,
  val groupNames: List<String> = emptyList(),
  /** The default project's settings ("Settings for New Projects…"). */
  val defaultProject: Boolean = false,
  /**
   * What to select on a page of Ideate's own (`Configurable.enableSearch`), e.g. the notification
   * group `Compiler`.
   */
  val option: String? = null,
)

/** [roots] in display order; [leftOut] the backend page ids not in the tree. */
data class SettingsTreeResult(val roots: List<SettingsNode>, val leftOut: List<String>)

/**
 * A client-only page kept in the tree as a node with no page body, so the backend pages under it
 * stay in place. E.g. `EmptyParent("preferences.editor", "General", 190, "editor")`
 * (ApplicationBundle `title.editor`, intellij.platform.lang.impl.xml `groupWeight="190"`).
 */
data class EmptyParent(
  val id: String,
  val displayName: String,
  val weight: Int,
  val parentId: String,
)

/**
 * The page tree of the Settings window, from JetBrains Client 263.7307.200's
 * ThinClientConfigurablesPatcher.
 */
object SettingsTree {
  /** The client's own page is shown; the backend's is dropped. */
  val ONLY_CLIENT_CONFIGURABLES_IDS =
    setOf(
      "preferences.lookFeel",
      "preferences.customizations",
      "reference.idesettings.quicklists",
      "application.passwordSafe",
      "preferences.keymap",
      "preferences.editor",
      "editor.preferences.tabs",
      "editor.preferences.fonts.default",
      "reference.settingsdialog.IDE.editor.colors",
      "reference.settings.ide.settings.web.browsers",
      "reference.settings.ide.settings.new.ui",
      "consents",
      "com.intellij.platform.ide.impl.presentationAssistant.PresentationAssistantConfigurable",
      "reference.settings.ide.settings.notifications",
      "Settings.Markdown",
      "Settings.Mermaid",
      "reference.settingsdialog.IDE.editor.colors.ConsoleFont",
      "reference.settingsdialog.IDE.editor.colors.ColorSchemeFont",
      "reference.settingsdialog.IDE.editor.colors.DiffAndMerge",
      "preferences.language.and.region",
      "preferences.accessibility",
      "editor.preferences.yamlOptions",
      "editor.preferences.jsonOptions",
      "jupyter.general.settings",
      "preferences.toDoOptions",
    )

  /** The backend's page is shown; the client's is dropped. */
  val ONLY_HOST_CONFIGURABLES_IDS =
    setOf(
      "actions.on.save",
      "Console",
      "com.intellij.minimap",
      "preferences.externalTools",
      "ssh.settings",
      "rsyncConfigurable",
      "editor.preferences.gutterIcons",
      "editor.preferences.folding",
      "preferences.general",
      "reference.settingsdialog.IDE.editor.postfix.templates",
      "Errors",
      "fileTemplates",
      "preferences.fileTypes",
      "preferences.intentionPowerPack",
      "project.propDebugger",
      "editor.breadcrumbs",
      "preferences.editor.code.editing",
      "editor.reader.mode",
      "editor.preferences.appearance",
      "editor.preferences.completion",
      "editor.preferences.inline.completion",
      "Settings.Markdown.SmartKeys",
      "editor.stickyLines",
      "Template Data Languages",
      "database.data.views.appearance",
      "database.data.csv.formats",
      "DSTables",
      "jupyter.settings.vcs",
      "preferences.pathVariables",
      "reference.idesettings.debugger.python",
      "pyconsole",
      "com.intellij.python.django.customization.DjangoModulesConfigurable",
      "com.intellij.python.pro.flask.configuration.FlaskConfigurable",
      "com.intellij.aiagentextensions.skills.settings",
    )

  /** Shown by neither. */
  val DROP_CONFIGURABLES_IDS = setOf("CodeWithMe")

  /** The client page's children move under the backend page. */
  val CLIENT_TO_HOST_CHILDREN_IDS = setOf("editor.preferences.smartKeys")

  const val KEYMAP = "preferences.keymap"
  const val TRUSTED_DOMAINS = "trusted.domains.settings"
  const val NOTIFICATIONS = "reference.settings.ide.settings.notifications"
  const val EDITOR_TABS = "editor.preferences.tabs"
  const val GUTTER_ICONS = "editor.preferences.gutterIcons"

  /**
   * The client's own pages that Ideate has: Keymap at the root with its name and weight from
   * intellij.platform.ide.impl.xml:1004, Trusted Domains under Tools (the client's
   * `TrustedDomainsSettingsConfigurable`, `groupWeight` 110), Notifications under Appearance &
   * Behavior (`NotificationsConfigurableProvider`, 110), and Editor Tabs under Editor | General
   * (`EditorTabsConfigurable`).
   */
  val CLIENT_PAGES: List<SettingsNode>
    get() =
      listOf(
        SettingsNode(
          KEYMAP,
          IdeateBundle.message("keymap.display.name"),
          65,
          isGroup = false,
          hasPage = true,
          isClientPage = true,
        ),
        SettingsNode(
          TRUSTED_DOMAINS,
          IdeateBundle.message("settings.trusted.domains"),
          110,
          isGroup = false,
          hasPage = true,
          isClientPage = true,
          clientGroupId = "tools",
        ),
        SettingsNode(
          NOTIFICATIONS,
          IdeateBundle.message("configurable.notifications.name"),
          110,
          isGroup = false,
          hasPage = true,
          isClientPage = true,
          clientGroupId = "appearance",
        ),
        SettingsNode(
          EDITOR_TABS,
          IdeateBundle.message("configurable.editor.tabs.display.name"),
          0,
          isGroup = false,
          hasPage = true,
          isClientPage = true,
          clientGroupId = "preferences.editor",
        ),
      )

  private const val ROOT = "root"

  /**
   * Client-only pages kept as the client's nodes without a page body until Ideate has those pages
   * (row 157, the user's choice (c)). Names and weights: ApplicationBundle `title.editor` and
   * `title.colors.and.fonts`; `groupWeight` in intellij.platform.lang.impl.xml (190) and
   * intellij.platform.ide.impl.xml (180).
   */
  val CLIENT_PARENTS_WITHOUT_BODY =
    listOf(
      EmptyParent("preferences.editor", "General", 190, "editor"),
      EmptyParent("reference.settingsdialog.IDE.editor.colors", "Color Scheme", 180, "editor"),
    )

  /**
   * Rules: a backend page is kept unless client-only or dropped (`shouldKeepHostConfigurable`); a
   * page whose parent is not in the tree is left out with its children, unless the parent is in
   * [emptyParents]; the tree is built from `parentId` only; every level is sorted by
   * `Weighted.COMPARATOR`; a group with one entry is replaced by it, which takes the group's weight
   * (`ConfigurableExtensionPointUtil.replaceGroupWithSingleConfigurable`), and an empty group is
   * dropped.
   *
   * [clientIds] (the client's own page ids) removes nothing yet: phase 2 has no client pages, so no
   * label gets the "(from host)" suffix.
   */
  fun build(
    infos: List<ConfigurableInfo>,
    groups: List<ConfigurableGroupInfo>,
    clientIds: Set<String>,
    emptyParents: List<EmptyParent>,
    clientPages: List<SettingsNode> = emptyList(),
  ): SettingsTreeResult {

    // parent key (null = top level) to the nodes under it, children not yet attached.
    val byParent = HashMap<String?, MutableList<SettingsNode>>()
    fun add(parentId: String?, node: SettingsNode) {
      byParent.getOrPut(parentId) { mutableListOf() } += node
    }
    val pageIds = infos.mapTo(HashSet()) { it.id }
    for (group in groups) {
      // A group with a page of the same id (`proofread`, Natural Languages) is one node: the page,
      // with the group's children under it once.
      if (group.id in pageIds) continue
      val parent = group.parentId.takeUnless { it == null || it == "null" }
      add(
        parent,
        SettingsNode(
          group.id,
          group.displayName,
          group.weight,
          isGroup = true,
          hasPage = false,
          description = group.description.takeUnless { it.isNullOrBlank() },
        ),
      )
    }
    for (info in infos) {
      if (info.id in ONLY_CLIENT_CONFIGURABLES_IDS || info.id in DROP_CONFIGURABLES_IDS) continue
      add(
        info.parentId.takeUnless { it == ROOT },
        SettingsNode(info.id, info.displayName, info.weight, isGroup = false, hasPage = true),
      )
    }
    for (parent in emptyParents) add(
      parent.parentId.takeUnless { it == ROOT },
      SettingsNode(parent.id, parent.displayName, parent.weight, isGroup = false, hasPage = false),
    )

    val groupIds = (groups.map { it.id } + emptyParents.map { it.id }).toSet()
    for (page in clientPages) add(page.clientGroupId?.takeIf { it in groupIds }, page)

    val placed = HashSet<String>()
    fun level(parentId: String?): List<SettingsNode> =
      byParent[parentId]
        .orEmpty()
        .mapNotNull { node ->
          val children = level(node.id)
          if (node.hasPage && !node.isClientPage) placed += node.id
          when {
            !node.isGroup -> node.copy(children = children)
            children.isEmpty() -> null
            children.size == 1 -> children.single().copy(weight = node.weight)
            else -> node.copy(children = children)
          }
        }
        .sortedWith(ORDER)

    val roots = level(null)
    return SettingsTreeResult(roots, infos.map { it.id }.filter { it !in placed })
  }

  /**
   * The tree for the search field's [query] (`SettingsFilter.shouldBeShowing`): a node stays when
   * its name holds the query (ignoring case), with all its children, when an option on it does
   * ([pagesWithOptions], the ids), or when one of its children stays. A blank query keeps
   * everything. Example: "fold" keeps Editor ▸ Code Folding.
   */
  fun filter(
    roots: List<SettingsNode>,
    query: String,
    pagesWithOptions: Set<String> = emptySet(),
  ): List<SettingsNode> {
    val text = query.trim()
    if (text.isEmpty()) return roots
    return roots.mapNotNull { node ->
      if (node.isNamed(text)) return@mapNotNull node
      val children = filter(node.children, text, pagesWithOptions)
      if (children.isNotEmpty() || node.id in pagesWithOptions) node.copy(children = children)
      else null
    }
  }

  /**
   * The page [step] rows below (1) or above (-1) [current] in the tree as shown; the first one when
   * [current] isn't shown, null at the end. [expanded]: the open nodes; null: all are.
   */
  fun neighbor(
    roots: List<SettingsNode>,
    expanded: Set<String>?,
    current: String?,
    step: Int,
  ): String? {
    fun rows(nodes: List<SettingsNode>): List<String> = nodes.flatMap {
      listOf(it.id) + if (expanded == null || it.id in expanded) rows(it.children) else emptyList()
    }
    val shown = rows(roots)
    val index = shown.indexOf(current)
    return if (index < 0) shown.firstOrNull() else shown.getOrNull(index + step)
  }

  private fun SettingsNode.isNamed(text: String) = displayName.contains(text, ignoreCase = true)

  /**
   * The page to select for [query] (`SettingsFilter.update`): [current] when it has it, else the
   * first page with it in its name, else the first with it in an option; null when there is none.
   */
  fun pageFor(
    roots: List<SettingsNode>,
    query: String,
    pagesWithOptions: Set<String>,
    current: String?,
  ): String? {
    val text = query.trim()
    if (text.isEmpty()) return current
    fun all(nodes: List<SettingsNode>): List<SettingsNode> = nodes.flatMap {
      listOf(it) + all(it.children)
    }
    val (named, others) = all(roots).partition { it.isNamed(text) }
    val hits = named + others.filter { it.id in pagesWithOptions && it.hasPage }
    return (hits.firstOrNull { it.id == current } ?: hits.firstOrNull())?.id
  }

  /** IntelliJ's `preferences.lookFeel`, the page SettingsEditor selects when none was stored. */
  const val DEFAULT_SELECTED = "preferences.lookFeel"

  /**
   * SettingsEditor's first page (SettingsEditor.java lines 402-407): the [storedId] (the property
   * `settings.editor.selected.configurable`); with none stored [DEFAULT_SELECTED]; if that id is
   * not in the tree, the tree's first entry. Null for an empty tree.
   */
  fun firstPage(roots: List<SettingsNode>, storedId: String?): SettingsNode? =
    find(roots, storedId ?: DEFAULT_SELECTED) ?: roots.firstOrNull()

  /** The root group's display name (ConfigurableExtensionPointUtil.java:250). */
  const val ROOT_GROUP = "ROOT GROUP"

  /**
   * The tree of a Settings dialog limited to the groups named [names], as JetBrains Client builds
   * it for a `ShowSettingsRequest` with `groupDisplayNames`: ShowSettingsRemoteTopicListener
   * .findGroups takes every group at every depth, root first (collectGroupsRecursively, pre-order),
   * and keeps those whose display name is in [names], without stopping at a match; then
   * SettingsTreeView.MyRoot (SettingsTreeView.java:584-601) lists each kept group's pages one after
   * another. The root group, "ROOT GROUP", is the whole tree. Example: `["ROOT GROUP"]` → [roots];
   * `["Editor"]` → General, Code Editing, Font, …; `["Editor", "Code Editing"]` → Editor's
   * children, then Code Editing's children again.
   */
  fun forGroups(roots: List<SettingsNode>, names: List<String>): List<SettingsNode> {
    val found = mutableListOf<SettingsNode>()
    if (ROOT_GROUP in names) found += roots
    fun visit(level: List<SettingsNode>) {
      for (node in level) {
        if (!node.isGroup) continue
        if (node.displayName in names) found += node.children
        visit(node.children)
      }
    }
    visit(roots)
    return found
  }

  /** The node with [id], depth-first. */
  fun find(roots: List<SettingsNode>, id: String): SettingsNode? {
    for (node in roots) {
      if (node.id == id) return node
      find(node.children, id)?.let {
        return it
      }
    }
    return null
  }

  /** The nodes from a root down to [id], e.g. [Appearance & Behavior, System Settings]. */
  fun path(roots: List<SettingsNode>, id: String): List<SettingsNode> {
    for (node in roots) {
      if (node.id == id) return listOf(node)
      val below = path(node.children, id)
      if (below.isNotEmpty()) return listOf(node) + below
    }
    return emptyList()
  }

  /** IntelliJ's Weighted.COMPARATOR: weight descending, then StringUtil.naturalCompare. */
  private val ORDER =
    compareByDescending<SettingsNode> { it.weight }
      .thenComparator { first, second ->
        naturalCompare(first.displayName, second.displayName)
      }
}

/**
 * The pages last shown, newest first; past [maxSize] the oldest is released
 * (ThinClientRemoteSettingsManager.FixedSizeFifoDeque, size 6 from PerProjectCache).
 */
class PageCache(private val maxSize: Int = 6, private val release: (String) -> Unit) {
  private val pages = ArrayDeque<String>()

  operator fun contains(id: String) = id in pages

  fun shown(id: String) {
    pages.remove(id)
    pages.addFirst(id)
    if (pages.size > maxSize) release(pages.removeLast())
  }
}

/**
 * A page opened by [RemoteSettings.open]: [content] is null while loading, and again after the page
 * was let go until [RemoteSettings.shown] brings it back. [surface] is the page's Lux panel when
 * its content is a `BeneluxView`. Compose-observable.
 */
class OpenPage(val id: String) {
  var content: ConfigurableComponentContent? by mutableStateOf(null)
    internal set

  var surface: LuxDialog? by mutableStateOf(null)
    internal set

  var modified: Boolean by mutableStateOf(false)
    internal set

  /** The page's Lux panel, on the protocol thread only. */
  internal var host: LuxPanelHost? = null
}

/** The Settings window's Apply button and "Revert changes" link: enabled or not. */
class SettingsStatus {
  var applyEnabled: Boolean by mutableStateOf(false)
    internal set

  var revertEnabled: Boolean by mutableStateOf(false)
    internal set
}

/**
 * The backend's Settings pages for one project, over `RemoteSettingsModel` (JetBrains Client's
 * ThinClientRemoteSettingsManager, ThinClientSettingsDialog and ThinClientRemoteConfigurable). Call
 * on the protocol thread.
 */
class RemoteSettings(
  private val protocol: IProtocol,
  /** Null: the default project's session. */
  private val projectId: RdProjectId?,
  private val log: (String) -> Unit,
) {
  /** An open page: its model and the lifetime of its current content. */
  private class Opened(
    val page: OpenPage,
    val model: ConfigurableModel,
    val contentLifetimes: SequentialLifetimes,
  )

  private val opened = HashMap<String, Opened>()
  private var shownId: String? = null
  // The cache's onRemove: disposeContentComponentIfPossible only, which keeps the visible page.
  private val cache = PageCache { id -> disposeIfPossible(id) }

  /** ThinClientRemoteSettingsManager.getSessionForProject. */
  fun session(): RemoteSettingsSession? =
    protocol.remoteSettingsModel.remoteSettingsSessions[RemoteSettingsSessionKey(projectId)]

  /** ThinClientRemoteSettingsManager.isRemoteSessionReadyForUse. */
  fun isReady(): Boolean {
    val session = session() ?: return false
    return !session.plannedToDispose.value && !session.canBeDisposed.value
  }

  /**
   * ThinClientConfigurablesPatcher.modifyOriginalConfigurablesList; forceCloseCurrentRemoteSession
   * when not ready.
   */
  fun pages(): SettingsTreeResult {
    if (!isReady()) {
      session()?.configurablesModels?.clear()
      return SettingsTreeResult(SettingsTree.CLIENT_PAGES, emptyList())
    }
    val session = requireSession()
    return SettingsTree.build(
      session.allHostSettings,
      session.groupInfos,
      emptySet(),
      SettingsTree.CLIENT_PARENTS_WITHOUT_BODY,
      SettingsTree.CLIENT_PAGES,
    )
  }

  /** ThinClientSettingsDialog.initialize: once when the window opens. */
  fun show() = requireSession().show.fire(Unit)

  /**
   * ThinClientRemoteConfigurable.createComponent: the page's model lives in `configurablesModels`
   * until [lifetime] ends. Once per page per window; [shown] then asks for the content.
   * [modifiedChanged] runs when the backend's `isModified` changes afterwards (the client publishes
   * `ExternalUpdateRequest` from its advise; the advise's first call, made before the model is set,
   * sends nothing, so it is skipped here).
   */
  fun open(id: String, lifetime: Lifetime, modifiedChanged: (String) -> Unit = {}): OpenPage {
    val session = requireSession()
    val page = OpenPage(id)
    val model = ConfigurableModel(id)
    val entry = Opened(page, model, SequentialLifetimes(lifetime))
    opened[id] = entry
    lifetime.onTermination { if (opened[id] === entry) opened.remove(id) }
    model.isModified.change.advise(lifetime) { modified ->
      page.modified = modified
      modifiedChanged(id)
    }
    // rd's CollectionExKt.put(map, lifetime, key, value): the key goes when the lifetime ends,
    // unless
    // the same id was opened again meanwhile.
    session.configurablesModels[id] = model
    lifetime.onTermination {
      if (session.configurablesModels[id] === model) session.configurablesModels.remove(id)
    }
    return page
  }

  /**
   * ThinClientRemoteConfigurable's ancestorAdded → requestContent, every time page [id] is
   * selected: when its content was let go (or never asked for), a new `ConfigurableComponent` asks
   * for it again. The page is put first in [PageCache] (`FixedSizeFifoDeque.putAsFirst`) only in
   * requestContent's callback, when the content arrives, and in ancestorAdded when it is already
   * loaded; never while it is still loading.
   */
  fun shown(id: String) {
    val entry = requireOpened(id)
    shownId = id
    if (entry.model.contentComponent.value != null) {
      // ancestorAdded with the content already loaded: the page goes first in the cache.
      if (entry.page.content != null) cache.shown(id)
      return
    }
    val contentLifetime = entry.contentLifetimes.next()
    entry.page.content = null
    val component = ConfigurableComponent()
    component.content.adviseOnce(contentLifetime) { content ->
      entry.page.content = content
      entry.page.surface = panelOf(content, contentLifetime, entry.page)
      // requestContent's callback: the page joins the cache once its content is there.
      cache.shown(id)
    }
    entry.model.contentComponent.set(component)
  }

  /** The page's Lux panel when [content] is a `BeneluxView`; drawn as tool windows draw theirs. */
  private fun panelOf(
    content: ConfigurableComponentContent,
    contentLifetime: Lifetime,
    page: OpenPage,
  ): LuxDialog? {
    val view =
      (content as? BeControlConfigurableComponentContent)?.beControl as? BeneluxView ?: return null
    val panel = protocol.luxModel.components[view.luxId] as? LxPanel
    if (panel == null) {
      log("Settings page ${page.id}: no Lux panel ${view.luxId}")
      return null
    }
    val host = LuxPanelHost(panel, contentLifetime, view.luxId, log)
    page.host = host
    contentLifetime.onTermination { if (page.host === host) page.host = null }
    return host.surface
  }

  /**
   * `FrontendSpotlightPainter.update`: the search field's [text] for the backend, which shows it on
   * the open page (`BackendSpotlightsManager`): the option's tab chosen, the option scrolled to and
   * the rest dimmed, or the page filtered when it can do that itself (Advanced Settings). An empty
   * text takes that away.
   */
  fun showFoundOption(text: String) = requireSession().updateSpotlights.fire(text)

  /** ThinClientRemoteConfigurable.isModified. */
  fun isModified(id: String): Boolean {
    val model = requireModel(id)
    model.checkIsModified.fire(Unit)
    return model.isModified.value
  }

  /** ThinClientRemoteConfigurable.apply: for each page in the window's modified set. */
  fun applyPage(id: String) = requireModel(id).apply.fire(Unit)

  /**
   * ThinClientSettingsDialog.applyAndClose (OK): `session.apply`, after the pages applied and the
   * window closed.
   */
  fun applySession() = requireSession().apply.fire(Unit)

  /** ThinClientRemoteConfigurable.reset: only once the page's content has arrived. */
  fun reset(id: String) {
    val model = requireModel(id)
    if (model.contentComponent.value?.content?.valueOrNull != null) model.reset.fire(Unit)
  }

  /** ThinClientSettingsDialog.doCancelAction: after the window's own close. */
  fun cancel() = requireSession().cancel.fire(Unit)

  /**
   * ThinClientRemoteConfigurable's ancestorRemoved, for the page being left: it is no longer the
   * visible page (`isLoadingPanelVisible = false`), then [disposeIfPossible].
   */
  fun leave(id: String) {
    if (id == shownId) shownId = null
    disposeIfPossible(id)
  }

  /**
   * disposeContentComponentIfPossible: the content goes unless it is still loading, among the last
   * pages shown ([PageCache], which calls this alone when the page falls out), or the visible page.
   */
  private fun disposeIfPossible(id: String) {
    val entry = opened[id] ?: return
    // disposeContentComponentIfPossible returns early with no content loaded yet
    // (myLoadingPanelContent == null), for a page in the cache, and for the visible page.
    if (entry.page.content == null || id in cache || id == shownId) return
    entry.contentLifetimes.terminateCurrent()
    entry.model.contentComponent.set(null)
    entry.page.content = null
    entry.page.surface = null
  }

  private fun requireSession() =
    checkNotNull(session()) { "No remote settings session for project ${projectId?.value}" }

  private fun requireOpened(id: String) =
    checkNotNull(opened[id]) { "Settings page $id is not open" }

  private fun requireModel(id: String) = requireOpened(id).model

  companion object {
    /** The project ids of the backend's settings sessions, null for one without a project. */
    fun sessionProjectIds(protocol: IProtocol): List<String?> =
      protocol.remoteSettingsModel.remoteSettingsSessions.keys.map { it.projectId?.value }

    /**
     * ThinClientRemoteSettingsManager.update, for every session as it appears: when
     * `plannedToDispose` is true and `configurablesModels` is empty, sets `canBeDisposed`. Logs the
     * counts of [projectId]'s session.
     *
     * [navigate] gets the page id of each `navigate` of [projectId]'s session: the backend fires it
     * when one of its pages links to another (`Settings.select`). JetBrains Client
     * (ThinClientRemoteSettingsManager.bindModel) selects `find("$id.fromHost") ?: find(id)` in the
     * focused Settings dialog; Ideate's tree has no `.fromHost` ids, so it is `find(id)`.
     */
    fun bind(
      lifetime: Lifetime,
      protocol: IProtocol,
      projectId: () -> RdProjectId?,
      log: (String) -> Unit,
      navigate: (id: String) -> Unit,
    ) {
      protocol.remoteSettingsModel.remoteSettingsSessions.view(lifetime) {
        sessionLifetime,
        key,
        session ->
        if (key.projectId != null && key.projectId == projectId())
          log(
            "Settings session: ${session.allHostSettings.size} pages, ${session.groupInfos.size} groups",
          )
        fun update() {
          if (session.plannedToDispose.value && session.configurablesModels.isEmpty())
            session.canBeDisposed.set(true)
        }
        session.plannedToDispose.advise(sessionLifetime) { update() }
        session.configurablesModels.adviseAddRemove(sessionLifetime) { _, _, _ -> update() }
        session.navigate.advise(sessionLifetime) { id ->
          if (key.projectId == projectId()) navigate(id)
        }
      }
    }
  }
}
