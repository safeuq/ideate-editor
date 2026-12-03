package io.github.safeuq.ideate.client.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jetbrains.codeWithMe.model.ConfigurableComponent
import com.jetbrains.codeWithMe.model.ConfigurableComponentContent
import com.jetbrains.codeWithMe.model.ConfigurableGroupInfo
import com.jetbrains.codeWithMe.model.ConfigurableInfo
import com.jetbrains.codeWithMe.model.ConfigurableModel
import com.jetbrains.codeWithMe.model.RemoteSettingsSession
import com.jetbrains.codeWithMe.model.RemoteSettingsSessionKey
import com.jetbrains.codeWithMe.model.remoteSettingsModel
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.reactive.adviseOnce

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
        SettingsNode(group.id, group.displayName, group.weight, isGroup = true, hasPage = false),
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

    val placed = HashSet<String>()
    fun level(parentId: String?): List<SettingsNode> =
      byParent[parentId]
        .orEmpty()
        .mapNotNull { node ->
          val children = level(node.id)
          if (node.hasPage) placed += node.id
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

  /** IntelliJ's Weighted.COMPARATOR: weight descending, then StringUtil.naturalCompare. */
  private val ORDER =
    compareByDescending<SettingsNode> { it.weight }
      .thenComparator { first, second ->
        naturalCompare(first.displayName, second.displayName)
      }

  /** Case-insensitive; runs of digits compare as numbers ("Item 2" before "Item 10"). */
  fun naturalCompare(first: String, second: String): Int {
    var firstIndex = 0
    var secondIndex = 0
    while (firstIndex < first.length && secondIndex < second.length) {
      val firstChar = first[firstIndex]
      val secondChar = second[secondIndex]
      if (firstChar.isDigit() && secondChar.isDigit()) {
        val firstEnd = digitsEnd(first, firstIndex)
        val secondEnd = digitsEnd(second, secondIndex)
        val firstNumber = first.substring(firstIndex, firstEnd).trimStart('0')
        val secondNumber = second.substring(secondIndex, secondEnd).trimStart('0')
        val byNumber =
          if (firstNumber.length != secondNumber.length) firstNumber.length - secondNumber.length
          else firstNumber.compareTo(secondNumber)
        if (byNumber != 0) return byNumber
        firstIndex = firstEnd
        secondIndex = secondEnd
      } else {
        val byChar = firstChar.lowercaseChar().compareTo(secondChar.lowercaseChar())
        if (byChar != 0) return byChar
        firstIndex++
        secondIndex++
      }
    }
    return (first.length - firstIndex) - (second.length - secondIndex)
  }

  private fun digitsEnd(text: String, start: Int): Int {
    var end = start
    while (end < text.length && text[end].isDigit()) end++
    return end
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

/** A page opened by [RemoteSettings.open]: [content] is null while loading. Compose-observable. */
class OpenPage(val id: String) {
  var content: ConfigurableComponentContent? by mutableStateOf(null)
    internal set

  var modified: Boolean by mutableStateOf(false)
    internal set
}

/**
 * The backend's Settings pages for one project, over `RemoteSettingsModel` (JetBrains Client's
 * ThinClientRemoteSettingsManager, ThinClientSettingsDialog and ThinClientRemoteConfigurable). Call
 * on the protocol thread.
 */
class RemoteSettings(
  private val protocol: IProtocol,
  private val projectId: RdProjectId,
  private val log: (String) -> Unit,
) {
  private val models = HashMap<String, ConfigurableModel>()
  private var shownId: String? = null
  private val cache = PageCache { id -> release(id) }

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
      return SettingsTreeResult(emptyList(), emptyList())
    }
    val session = requireSession()
    return SettingsTree.build(
      session.allHostSettings,
      session.groupInfos,
      emptySet(),
      SettingsTree.CLIENT_PARENTS_WITHOUT_BODY,
    )
  }

  /** ThinClientSettingsDialog.initialize: once when the window opens. */
  fun show() = requireSession().show.fire(Unit)

  /**
   * ThinClientRemoteConfigurable.createComponent and requestContent: the page's model lives in
   * `configurablesModels` until [lifetime] ends.
   */
  fun open(id: String, lifetime: Lifetime): OpenPage {
    val session = requireSession()
    val page = OpenPage(id)
    val model = ConfigurableModel(id)
    models[id] = model
    lifetime.onTermination { if (models[id] === model) models.remove(id) }
    model.isModified.advise(lifetime) { modified -> page.modified = modified }
    // rd's CollectionExKt.put(map, lifetime, key, value): the key goes when the lifetime ends.
    session.configurablesModels[id] = model
    lifetime.onTermination { session.configurablesModels.remove(id) }
    shownId = id
    cache.shown(id)
    if (model.contentComponent.value != null) return page
    val component = ConfigurableComponent()
    component.content.adviseOnce(lifetime) { content -> page.content = content }
    model.contentComponent.set(component)
    return page
  }

  /** ThinClientRemoteConfigurable.isModified. */
  fun isModified(id: String): Boolean {
    val model = requireModel(id)
    model.checkIsModified.fire(Unit)
    return model.isModified.value
  }

  /**
   * ThinClientRemoteConfigurable.apply: the Apply button, for each modified page
   * (SettingsEditor.apply).
   */
  fun applyPage(id: String) = requireModel(id).apply.fire(Unit)

  /** ThinClientSettingsDialog.applyAndClose (OK). The caller then closes the window. */
  fun applyAndClose(ids: List<String>) {
    for (id in ids) if (isModified(id)) applyPage(id)
    requireSession().apply.fire(Unit)
  }

  /** ThinClientRemoteConfigurable.reset: only once the page's content has arrived. */
  fun reset(id: String) {
    val model = requireModel(id)
    if (model.contentComponent.value?.content?.valueOrNull != null) model.reset.fire(Unit)
  }

  /** ThinClientSettingsDialog.doCancelAction: after the window's own close. */
  fun cancel() = requireSession().cancel.fire(Unit)

  /** ThinClientRemoteConfigurable.disposeContentComponentIfPossible. */
  fun release(id: String) {
    if (id == shownId || id in cache) return
    models[id]?.contentComponent?.set(null)
  }

  private fun requireSession() =
    checkNotNull(session()) { "No remote settings session for project ${projectId.value}" }

  private fun requireModel(id: String) =
    checkNotNull(models[id]) { "Settings page $id is not open" }

  companion object {
    /**
     * ThinClientRemoteSettingsManager.update, for every session as it appears: when
     * `plannedToDispose` is true and `configurablesModels` is empty, sets `canBeDisposed`. Logs the
     * counts of [projectId]'s session.
     */
    fun bind(
      lifetime: Lifetime,
      protocol: IProtocol,
      projectId: () -> RdProjectId?,
      log: (String) -> Unit,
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
      }
    }
  }
}
