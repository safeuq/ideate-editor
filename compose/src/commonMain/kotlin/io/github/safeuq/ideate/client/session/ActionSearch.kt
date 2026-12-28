package io.github.safeuq.ideate.client.session

import com.intellij.psi.codeStyle.MinusculeMatcher
import com.intellij.psi.codeStyle.NameUtil
import com.intellij.psi.codeStyle.PlatformKeyboardLayoutConverter
import com.intellij.psi.codeStyle.WordPrefixMatcher
import com.intellij.util.text.Matcher
import com.intellij.util.text.matching.MatchingMode
import com.jetbrains.rd.ide.model.ActionBaseModel
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.ActionModelWithId
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.GroupBaseModel
import com.jetbrains.rd.ide.model.IconModel
import com.jetbrains.rd.ide.model.NameBooleanValue
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.ToggleActionModel
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.keymap.AbbreviationManager
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts

/**
 * One row of Search Everywhere's Actions tab, as JetBrains Client's `SeActionPresentationProvider`
 * builds it: [text] without the mnemonic mark, [location] the grey group name (`Refactor`),
 * [toggle] the switch of a `ToggleAction` (null for other actions), and [enabled] false for a
 * dimmed row. [weight] is `calcElementWeight`'s degree, the row's `SeComposedWeight` match weight
 * on the All tab.
 */
data class ActionRow(
  val actionId: String,
  val text: String,
  val location: String?,
  val iconPath: String?,
  val shortcut: String?,
  val toggle: Boolean?,
  val enabled: Boolean,
  val weight: Int = 0,
  val description: String? = null,
)

/**
 * How an action matched the pattern. IntelliJ's `MatchMode` (platform/lang-impl), in the same
 * order: the order is the first tie-break of `ActionWrapper.compareWeights`. Ideate can produce
 * NAME, DESCRIPTION and GROUP; the backend sends no synonyms and Ideate has no intentions here.
 */
internal enum class MatchMode {
  NONE,
  INTENTION,
  NAME,
  DESCRIPTION,
  GROUP,
  NON_MENU,
  SYNONYM,
}

/**
 * The Actions tab's search, done on the client as JetBrains Client does it
 * (`SeActionsAdaptedProvider` → `ActionSearchEverywhereContributor` → `ActionAsyncProvider`), over
 * the actions the backend registered (`AsyncActionsModel.registerActions`). See
 * docs/plans/search-everywhere-actions.md.
 */
internal class ActionSearch {
  /** `actionId → action`, the latest registration per id. */
  @Volatile private var actions: Map<String, ActionBaseModel> = emptyMap()

  fun backendRegistered(registered: List<ActionRegistrationModel>) {
    val added = registered.filterIsInstance<ActionBaseModel>()
    if (added.isEmpty()) return
    actions = actions + added.associateBy { it.actionId }
  }

  /**
   * Actions Ideate runs itself that the backend doesn't register: in JetBrains Client the
   * `Activate…ToolWindow` actions are frontend actions (`ActivateToolWindowAction`), so the backend
   * never sends them. By id; never sent to the backend's `update`.
   */
  @Volatile private var clientActions: Map<String, ActionBaseModel> = emptyMap()

  @Volatile private var clientIcons: Map<String, String> = emptyMap()

  /** Ideate's own actions: the tool windows it shows, Go to File and the like. */
  fun clientActionsShown(windows: List<ClientAction>) {
    clientActions = windows.associate { window ->
      val model = if (window.isToggle) ::ToggleActionModel else ::ActionModel
      window.actionId to
        model(
          PresentationModel(
            if (window.enabled) ENABLED_AND_VISIBLE else VISIBLE_ONLY,
            window.text,
            null,
            null,
            null,
            false,
          ),
          emptyList(),
          OwnerAccessRequirementsModel(),
          ActionBehaviourSpecificationModel.FrontendOnly,
          false,
          false,
          false,
          window.actionId,
        )
    }
    clientIcons = windows.mapNotNull { w -> w.iconPath?.let { w.actionId to it } }.toMap()
    clientGroups = windows.mapNotNull { w -> w.group?.let { w.actionId to listOf(it) } }.toMap()
  }

  @Volatile private var clientGroups: Map<String, List<String>> = emptyMap()

  /**
   * While true only Ideate's own actions are found: the backend can't say which of its actions are
   * enabled, nor run one.
   */
  @Volatile var disconnected = false

  fun isClientAction(actionId: String) = actionId in clientActions

  /**
   * The client actions' presentations, for [results]: disabled for the ones Ideate can't run and
   * for those [isOn] says are off now. [texts]: the ones with another text now, by id. [selected]:
   * the toggles' states.
   */
  fun clientPresentations(
    texts: Map<String, String?> = emptyMap(),
    selected: Map<String, Boolean> = emptyMap(),
    isOn: (actionId: String) -> Boolean = { true },
  ) = clientActions.mapValues { (id, action) ->
    val shown = action.presentation
    val text = texts[id] ?: shown.text
    val flags = if (isOn(id)) ENABLED_AND_VISIBLE else VISIBLE_ONLY
    val properties = selected[id]?.let { listOf(NameBooleanValue(it, "selected")) }
    if (isOn(id) && text == shown.text && properties == null) shown
    else PresentationModel(flags, text, null, null, properties, false)
  }

  /**
   * The backend's actions and Ideate's, without a disabled frontend-only row whose text the backend
   * already has: one row per action, as in JetBrains Client. An action Ideate runs itself is its
   * own row, also when the backend registers the id (`CloseProject`), as the client's action wins.
   */
  private val allActions: List<ActionBaseModel>
    get() {
      if (disconnected) return clientActions.values.toList()
      val backend = actions.values.filterNot { isClientAction(it.actionId) }
      val backendTexts = backend.mapTo(HashSet()) { sameText(it.presentation) }
      return backend +
        clientActions.values.filterNot {
          it.actionId.startsWith(FRONTEND_ONLY_ID_PREFIX) &&
            sameText(it.presentation) in backendTexts
        }
    }

  /**
   * The text as shown, without the mnemonic, with "…" as "...": "_Plugins..." and "Plugins…" meet.
   */
  private fun sameText(presentation: PresentationModel) =
    ActionMenus.label(presentation).replace("\u2026", "...")

  /** [groupNames], plus the client actions' groups. */
  private fun groups(): Map<String, List<String>> = groupNames.orEmpty() + clientGroups

  /**
   * Each action's group names, closest path first (`GroupMapping.getAllGroupNames`), e.g.
   * `RenameElement → [Refactor]`; null until [groupsRead] has had the walk's answer.
   */
  @Volatile
  var groupNames: Map<String, List<String>>? = null
    private set

  /** Whether an action registration is a group, to walk into it. */
  fun isGroup(child: ActionRegistrationModel): Boolean {
    val id = (child as? ActionModelWithId)?.actionId ?: return false
    return (child as? ActionBaseModel ?: actions[id]) is GroupBaseModel
  }

  /** Each action's paths from [GROUP_ROOTS], first path first; null until [groupsRead]. */
  @Volatile private var groupPaths: Map<String, List<GroupPath>>? = null

  /** What [groupsRead] got, for [keymapTree]. */
  @Volatile private var groupChildren: Map<String, List<ActionRegistrationModel>>? = null

  /** The children of [GROUP_ROOTS] and every group under them, as `childrenOf` read them. */
  fun groupsRead(children: Map<String, List<ActionRegistrationModel>>) {
    groupChildren = children
    val paths = groupPaths(children, actions)
    groupPaths = paths
    groupNames = paths.mapValues { (_, actionPaths) -> actionPaths.mapNotNull(GroupPath::name) }
  }

  /** [actionId]'s icon as its row in the Actions tab has it; [iconPath] gives the icon's file. */
  fun iconOf(actionId: String, iconPath: (IconModel) -> String?): String? =
    clientIcons[actionId] ?: actions[actionId]?.presentation?.icon?.icon?.let(iconPath)

  /** Whether [groupsRead] has run; before it [keymapTree] has every action under Other. */
  val groupsKnown: Boolean
    get() = groupChildren != null

  private class CachedTree(val inputs: List<Any?>, val tree: List<KeymapTreeRow.Group>)

  @Volatile private var cachedTree: CachedTree? = null

  /**
   * The Keymap page's tree for [keymap], groups only at the top. Without the actions that borrow
   * another's shortcuts and the one whose shortcut can't be changed (`wrapFilter`), and without
   * Ideate's rows for actions it can't run, which have no real id.
   */
  fun keymapTree(keymap: Keymap): List<KeymapTreeRow.Group> {
    val children = groupChildren
    val registered = actions
    val own = clientActions
    val inputs = listOf(children, registered, own, keymap)
    cachedTree
      ?.takeIf { it.inputs.zip(inputs).all { (before, now) -> before === now } }
      ?.let {
        return it.tree
      }
    val runnable = own.filterKeys { !it.startsWith(FRONTEND_ONLY_ID_PREFIX) }
    val menuGroups = clientGroups.filterKeys(runnable::containsKey).mapValues { it.value.first() }
    val inheritedFrom = { id: String ->
      KeymapShortcuts.boundTo(id).takeIf { KeymapShortcuts.isBorrowed(id, keymap) }
    }
    return keymapTree(
        children.orEmpty(),
        runnable + registered,
        menuGroups,
        inheritedFrom,
      ) { id ->
        !KeymapShortcuts.isBorrowed(id, keymap) && id != "ExpandLiveTemplateByTab"
      }
      .also { cachedTree = CachedTree(inputs, it) }
  }

  /** An action's registered description, which the Keymap page's search looks at too. */
  fun descriptionOf(actionId: String): String? =
    (clientActions[actionId] ?: actions[actionId])?.presentation?.description

  /**
   * Where the keymap's action tree has [actionId] (`Group.getActionQualifiedPath`): the first place
   * in [keymapTree]. Null for an action the tree leaves out, or one nobody registered.
   */
  fun placeOf(actionId: String, keymap: Keymap = KeymapManager.activeKeymap): ActionPlace? {
    fun find(group: KeymapTreeRow.Group, path: List<String>): ActionPlace? {
      val here = path + group.name
      for (row in group.children) {
        if (row is KeymapTreeRow.Action && row.id == actionId)
          return ActionPlace(row.name, here.joinToString(" | "))
        if (row is KeymapTreeRow.Group) {
          if (row.id == actionId) return ActionPlace(row.name, here.joinToString(" | "))
          find(row, here)?.let {
            return it
          }
        }
      }
      return null
    }
    return keymapTree(keymap).firstNotNullOfOrNull { find(it, emptyList()) }
  }

  /**
   * The groups on [actionIds]' paths: what `GroupMapping.updateBeforeShowSuspend` updates before a
   * row shows its location.
   */
  fun pathGroupIds(actionIds: Collection<String>): Set<String> =
    actionIds.flatMapTo(linkedSetOf()) { id ->
      groupPaths?.get(id).orEmpty().flatMap { path -> path.groups.map { it.actionId } }
    }

  /**
   * The row's grey location, as `GroupMapping.updateBeforeShowSuspend` and
   * `ActionWrapper.getGroupName`: the first path whose groups are all visible in
   * [groupPresentations] (the backend's state at `GoToAction`; the registered one where missing),
   * named with that state's texts. None when no path is visible, e.g. Push… under a hidden `Git`
   * group. A group action named like its location has none.
   *
   * Deviation D17 (docs/deviations.md): the paths come from the backend's tree, which also has
   * groups from modules JetBrains Client leaves out in frontend mode (`Git.MainMenu`), so Push…
   * shows `Git`.
   */
  fun location(
    action: ActionBaseModel,
    groupPresentations: Map<String, PresentationModel>,
  ): String? {
    val paths = groupPaths?.get(action.actionId) ?: return clientGroups[action.actionId]?.first()
    val name = paths.firstNotNullOfOrNull { it.visibleName(groupPresentations) } ?: return null
    if (action is GroupBaseModel && ActionMenus.label(action.presentation) == name) return null
    return name
  }

  /**
   * The ids of the first [limit] actions matching [pattern] by their registered presentation: the
   * ones to ask the backend's `update` for (`ActionAsyncProvider` updates only what it shows).
   */
  fun candidates(
    pattern: String,
    groupNames: Map<String, List<String>> = groups(),
    limit: Int = UPDATED_MATCHES,
  ): List<String> =
    matchActions(allActions, pattern, emptyMap(), groupNames).take(limit).map {
      it.action.actionId
    }

  /**
   * [search] as JetBrains Client's Actions tab: disabled actions are left out unless
   * [includeDisabled]; with nothing enabled left, it turns [includeDisabled] on by itself
   * (`SeActionsFilter.isAutoTogglePossible`), as [ActionResults.includeDisabled] tells. The pages
   * of [settings] that match are among the rows, and the [options] on them ([settingsRows]).
   * [isLoading]: these come later.
   */
  fun results(
    pattern: String,
    includeDisabled: Boolean,
    presentations: Map<String, PresentationModel>,
    groupPresentations: Map<String, PresentationModel> = emptyMap(),
    groupNames: Map<String, List<String>> = groups(),
    shortcutOf: (String) -> String? = { null },
    iconPath: (IconModel) -> String? = { null },
    settings: List<SettingsNode> = emptyList(),
    options: SearchableOptions? = null,
    isLoading: Boolean = false,
  ): ActionResults {
    val only = presentations.keys
    val pages = settingsRows(settings, options, pattern)
    fun rows(withDisabled: Boolean) =
      (search(
          pattern,
          withDisabled,
          presentations,
          groupNames,
          shortcutOf,
          iconPath,
          only,
          groupPresentations,
        ) + pages)
        // By weight alone, as the popup's list; the client's options come after its actions.
        .sortedByDescending(ActionRow::weight)
    val rows = rows(includeDisabled)
    if (includeDisabled || rows.isNotEmpty())
      return ActionResults(rows, includeDisabled, autoIncluded = false, isLoading)
    val withDisabled = rows(true)
    return ActionResults(
      withDisabled,
      withDisabled.isNotEmpty(),
      autoIncluded = withDisabled.isNotEmpty(),
      isLoading,
    )
  }

  /**
   * The rows for [pattern], best first. [presentations] holds the state the backend computed for
   * the place `GoToAction` (the registered presentation is used where one is missing); an action
   * the backend made invisible there is left out. [only], when given, keeps just those ids (the
   * ones the backend was asked about). [groupNames] holds each action's group names, first path
   * first ([ActionSearch.groupNames], empty until the walk has answered). [shortcutOf] gives the
   * active keymap's shortcut text, [iconPath] the icon's file, as for the menus.
   * [groupPresentations] holds the backend's state of the groups on the rows' paths, for
   * [location].
   */
  fun search(
    pattern: String,
    includeDisabled: Boolean,
    presentations: Map<String, PresentationModel> = emptyMap(),
    groupNames: Map<String, List<String>> = groups(),
    shortcutOf: (String) -> String? = { null },
    iconPath: (IconModel) -> String? = { null },
    only: Set<String>? = null,
    groupPresentations: Map<String, PresentationModel> = emptyMap(),
  ): List<ActionRow> =
    matchActions(
        if (only == null) allActions else allActions.filter { it.actionId in only },
        pattern,
        presentations,
        groupNames,
      )
      .filter { it.presentation.isVisible && (includeDisabled || it.available) }
      .map { matched ->
        val presentation = matched.presentation
        ActionRow(
          actionId = matched.action.actionId,
          text = matched.text,
          location = location(matched.action, groupPresentations),
          iconPath = clientIcons[matched.action.actionId] ?: presentation.icon?.icon?.let(iconPath),
          shortcut = shortcutOf(matched.action.actionId),
          toggle = if (matched.action is ToggleActionModel) presentation.isSelected else null,
          enabled = presentation.isEnabled,
          weight = matched.weight,
          description = presentation.description?.ifBlank { null },
        )
      }
}

/**
 * The groups `GotoActionModel.buildGroupMappings` walks: the main menu, then the keymap's "Other"
 * group, whose groups are named even when they aren't popups. An action in both keeps the main
 * menu's names only.
 */
internal val GROUP_ROOTS = listOf("MainMenu" to false, "Other.KeymapGroup" to true)

/** `IdeActions.GROUP_EDITOR`: read with [GROUP_ROOTS], only for [ActionSearch.placeOf]. */
internal const val EDITOR_ACTIONS = "EditorActions"

/** An action's [name] and its [group] in the keymap's tree: "Reformat Code", "Main Menu | Code". */
internal data class ActionPlace(val name: String, val group: String)

/**
 * One path from a [GROUP_ROOTS] root down to an action (`GroupMapping`'s `myPaths` entry): the
 * groups on it, root first, and whether non-popup groups are named too (under `Other.KeymapGroup`).
 */
internal class GroupPath(val groups: List<ActionBaseModel>, val showNonPopupGroups: Boolean) {
  /** `GroupMapping.getPathName`: named by the registered texts, e.g. `Code | Folding`. */
  val name: String?
    get() = name { it.presentation }

  /**
   * `GroupMapping.getActualPathNameSuspend`: null when a group is invisible in [presentations],
   * else named by their texts.
   */
  fun visibleName(presentations: Map<String, PresentationModel>): String? {
    fun presentationOf(group: ActionBaseModel) = presentations[group.actionId] ?: group.presentation
    if (groups.any { !presentationOf(it).isVisible }) return null
    return name(::presentationOf)
  }

  /** `appendGroupName`: the popup groups (all, [showNonPopupGroups]) joined with " | ". */
  private fun name(presentationOf: (ActionBaseModel) -> PresentationModel): String? =
    groups
      .filter { it.presentation.isPopup || showNonPopupGroups }
      .mapNotNull { group ->
        ActionMenus.label(presentationOf(group))
          .ifBlank { null }
          ?.let { text -> INNER_GROUP_WITH_IDS.matchEntire(text)?.groupValues?.get(1) ?: text }
      }
      .joinToString(" | ")
      .ifEmpty { null }
}

/**
 * `GotoActionModel.collectActions`: every path from a [GROUP_ROOTS] root to each action, e.g.
 * `ReformatCode → [MainMenu, CodeMenu, CodeFormatGroup]`. A group with no registered child is
 * mapped too, as in IntelliJ. An action under both roots keeps the main menu's paths only.
 */
internal fun groupPaths(
  children: Map<String, List<ActionRegistrationModel>>,
  registered: Map<String, ActionBaseModel>,
): Map<String, List<GroupPath>> {
  fun modelOf(child: ActionRegistrationModel): ActionBaseModel? =
    child as? ActionBaseModel ?: (child as? ActionModelWithId)?.actionId?.let(registered::get)

  val all = linkedMapOf<String, List<GroupPath>>()
  for ((rootId, showNonPopupGroups) in GROUP_ROOTS) {
    val root = registered[rootId] ?: continue
    val paths = linkedMapOf<String, MutableList<List<ActionBaseModel>>>()
    fun collect(group: ActionBaseModel, path: List<ActionBaseModel>) {
      if (path.any { it.actionId == group.actionId }) return
      val items = children[group.actionId].orEmpty()
      if (items.none { it is ActionModelWithId })
        paths.getOrPut(group.actionId) { mutableListOf() } += path
      val newPath = path + group
      for (item in items) {
        val model = modelOf(item) ?: continue
        if (model is GroupBaseModel) collect(model, newPath)
        else paths.getOrPut(model.actionId) { mutableListOf() } += newPath
      }
    }
    collect(root, emptyList())
    for ((actionId, actionPaths) in paths) {
      if (actionId in all) continue
      all[actionId] = actionPaths.map { GroupPath(it, showNonPopupGroups) }
    }
  }
  return all
}

/** Each action's group names by the registered texts (`GroupMapping.getAllGroupNames`). */
internal fun groupNames(
  children: Map<String, List<ActionRegistrationModel>>,
  registered: Map<String, ActionBaseModel>,
): Map<String, List<String>> =
  groupPaths(children, registered).mapValues { (_, paths) -> paths.mapNotNull(GroupPath::name) }

/** `GroupMapping.INNER_GROUP_WITH_IDS`: "Recent Projects (3)" is named "Recent Projects". */
private val INNER_GROUP_WITH_IDS = Regex("(.*) \\(\\d+\\)")

/**
 * The Actions tab's rows and whether disabled ones are included: [autoIncluded] when that was
 * turned on because nothing enabled matched (the client ticks "Include disabled actions" then).
 */
data class ActionResults(
  val rows: List<ActionRow>,
  val includeDisabled: Boolean,
  val autoIncluded: Boolean,
  /** More rows come in a second answer, once the options of the Settings pages are here. */
  val isLoading: Boolean = false,
)

/**
 * How many of the best matches get the backend's live state: the first 50, as fable chose
 * (docs/plans/search-everywhere-actions.md section 4, choice 2).
 */
internal const val UPDATED_MATCHES = 50

/** `ActionPlaces.ACTION_SEARCH`: the place JetBrains Client updates and runs found actions in. */
internal const val ACTION_SEARCH_PLACE = "GoToAction"

/**
 * An action Ideate runs itself, e.g. `GotoFile`, "Go to File…", in [group] `Navigate`. A tool
 * window's `Activate…ToolWindow` has no group: JetBrains Client shows "Terminal ⌥F12" with none.
 */
data class ClientAction(
  val actionId: String,
  val text: String,
  val iconPath: String?,
  val group: String? = null,
  /**
   * False for a JetBrains Client frontend action Ideate has no handler for
   * ([FRONTEND_ONLY_CLIENT_ACTIONS]).
   */
  val enabled: Boolean = true,
  /** A `ToggleAction`: its row has a switch. */
  val isToggle: Boolean = false,
)

/** The id prefix of [FRONTEND_ONLY_CLIENT_ACTIONS]: rows Ideate shows but cannot run. */
internal const val FRONTEND_ONLY_ID_PREFIX = "ideate.frontendOnly:"

/**
 * The Go to actions Ideate runs itself (`rootKeys`), most in Search Everywhere, with IntelliJ's
 * texts (ActionsBundle) in their menu. They are frontend actions in JetBrains Client, so the
 * backend doesn't register them.
 */
val NAVIGATION_CLIENT_ACTIONS =
  listOf(
    ClientAction(
      "SearchEverywhere",
      IdeateBundle.message("action.search.everywhere"),
      null,
      IdeateBundle.message("action.group.navigate"),
    ),
    ClientAction(
      "GotoClass",
      IdeateBundle.message("action.goto.class"),
      null,
      IdeateBundle.message("action.group.navigate"),
    ),
    ClientAction(
      "GotoFile",
      IdeateBundle.message("action.goto.file"),
      null,
      IdeateBundle.message("action.group.navigate"),
    ),
    ClientAction(
      "GotoSymbol",
      IdeateBundle.message("action.goto.symbol"),
      null,
      IdeateBundle.message("action.group.navigate"),
    ),
    ClientAction(
      "GotoAction",
      IdeateBundle.message("action.find.action"),
      null,
      IdeateBundle.message("action.group.help"),
    ),
    ClientAction(
      "TextSearchAction",
      IdeateBundle.message("action.text.search"),
      null,
      IdeateBundle.message("action.group.navigate"),
    ),
    ClientAction(
      ClientSession.GOTO_LINE,
      IdeateBundle.message("action.goto.line"),
      null,
      IdeateBundle.message("action.group.navigate"),
    ),
    ClientAction(
      ClientSession.FILE_STRUCTURE,
      ClientSession.FILE_STRUCTURE_LABEL,
      null,
      IdeateBundle.message("action.group.navigate"),
    ),
    ClientAction(
      ClientSession.QUICK_DOCUMENTATION,
      ClientSession.QUICK_DOCUMENTATION_LABEL,
      null,
      IdeateBundle.message("action.group.view"),
    ),
    ClientAction(
      ClientSession.RECENT_FILES,
      ClientSession.RECENT_FILES_LABEL,
      null,
      IdeateBundle.message("action.group.view"),
    ),
    ClientAction(
      ClientSession.RECENT_CHANGED_FILES,
      ClientSession.RECENT_CHANGED_FILES_LABEL,
      null,
      IdeateBundle.message("action.group.view"),
    ),
    ClientAction(
      ClientSession.RECENT_LOCATIONS,
      IdeateBundle.message("recent.locations.title"),
      null,
      IdeateBundle.message("action.group.view"),
    ),
    ClientAction(
      ClientSession.SWITCHER,
      IdeateBundle.message("switcher.title"),
      null,
      IdeateBundle.message("action.group.view"),
    ),
    ClientAction(
      "HideActiveWindow",
      IdeateBundle.message("action.hide.active.window"),
      null,
      IdeateBundle.message("action.group.active.tool.window"),
    ),
    ClientAction(
      "HideAllWindows",
      IdeateBundle.message("action.hide.all.windows"),
      null,
      IdeateBundle.message("action.group.active.tool.window"),
    ),
    ClientAction(
      "JumpToLastWindow",
      IdeateBundle.message("action.jump.to.last.window"),
      null,
      IdeateBundle.message("action.group.active.tool.window"),
    ),
    ClientAction(
      "MaximizeToolWindow",
      IdeateBundle.message("toolwindow.resize.maximize"),
      null,
      IdeateBundle.message("action.group.active.tool.window"),
    ),
    ClientAction(
      "ResizeToolWindowLeft",
      IdeateBundle.message("toolwindow.resize.stretch.left"),
      null,
      IdeateBundle.message("toolwindow.resize"),
    ),
    ClientAction(
      "ResizeToolWindowRight",
      IdeateBundle.message("toolwindow.resize.stretch.right"),
      null,
      IdeateBundle.message("toolwindow.resize"),
    ),
    ClientAction(
      "ResizeToolWindowUp",
      IdeateBundle.message("toolwindow.resize.stretch.top"),
      null,
      IdeateBundle.message("toolwindow.resize"),
    ),
    ClientAction(
      "ResizeToolWindowDown",
      IdeateBundle.message("toolwindow.resize.stretch.bottom"),
      null,
      IdeateBundle.message("toolwindow.resize"),
    ),
    ClientAction("ZoomInIdeAction", IdeateBundle.message("action.zoom.in.ide"), null),
    ClientAction("ZoomOutIdeAction", IdeateBundle.message("action.zoom.out.ide"), null),
    ClientAction("ResetIdeScaleAction", IdeateBundle.message("action.reset.ide.scale"), null),
  )

/**
 * The editor's own actions that are in no menu and that the backend only names in its
 * `EditorActions` group (`ActionRemoteBehaviorSpecification.Frontend`). `EditorView` runs them.
 * `GroupMapping` doesn't look at that group, so their rows have no location.
 */
internal val EDITOR_CLIENT_ACTIONS =
  setOf(
    "EditorMoveToPageBottom",
    "EditorMoveToPageBottomWithSelection",
    "EditorMoveToPageTop",
    "EditorMoveToPageTopWithSelection",
    "EditorNextWordInDifferentHumpsModeWithSelection",
    "EditorPageDown",
    "EditorPageDownWithSelection",
    "EditorPageUp",
    "EditorPageUpWithSelection",
    "EditorPreviousWordInDifferentHumpsModeWithSelection",
    "EditorScrollDown",
    "EditorScrollUp",
  )

/**
 * JetBrains Client's frontend actions that the backend never registers: [EDITOR_CLIENT_ACTIONS] and
 * the main menu items of [MainMenuClientItems], without those of [NAVIGATION_CLIENT_ACTIONS].
 * Grouped under their submenu, else their top-level menu. One Ideate has no handler for is disabled
 * and has an id of its own, so it shows with "Include disabled actions" (or when nothing enabled
 * matches).
 */
internal val FRONTEND_ONLY_CLIENT_ACTIONS =
  MainMenuClientItems.ROWS.filter { row ->
      row.kind == MainMenuClientItems.Kind.ITEM &&
        NAVIGATION_CLIENT_ACTIONS.none { it.actionId == row.actionId }
    }
    // "Search In Selection" sits in two submenus; one row, as one action.
    .distinctBy { it.actionId ?: it.label }
    .map { row ->
      ClientAction(
        row.actionId?.takeIf { row.on != null }
          ?: "$FRONTEND_ONLY_ID_PREFIX${row.menu}/${row.parent}/${row.label}",
        row.label,
        null,
        row.parent.ifEmpty { row.menu },
        enabled = row.on != null,
        isToggle = EditorSwitch.of(row.actionId) != null,
      )
    } +
    EDITOR_CLIENT_ACTIONS.map { id ->
      ClientAction(id, checkNotNull(IdeateBundle.messageOrNull("action.$id.text")) { id }, null)
    }

/** `Presentation`'s IS_ENABLED and IS_VISIBLE flags. */
private const val ENABLED_AND_VISIBLE = 0x3

/** `Presentation`'s IS_VISIBLE flag alone: shown, not enabled. */
private const val VISIBLE_ONLY = 0x2

/** An action that matched: `ActionAsyncProvider.MatchedAction` plus what the sort reads. */
internal class MatchedAction(
  val action: ActionBaseModel,
  val presentation: PresentationModel,
  val text: String,
  val mode: MatchMode,
  /** `calcElementWeight`'s degree; the first sort key, higher first. */
  val weight: Int,
  val groupNames: List<String>,
) {
  /** `ActionWrapper.isAvailable`: `Presentation.isEnabledAndVisible`. */
  val available: Boolean
    get() = presentation.isEnabled && presentation.isVisible
}

/**
 * Every action that matches [pattern], best first: `ActionAsyncProvider.collectMatchedActions` with
 * the order of `GotoActionModel.MatchedValue.compareWeights`.
 */
internal fun matchActions(
  actions: Collection<ActionBaseModel>,
  pattern: String,
  presentations: Map<String, PresentationModel>,
  groupNames: Map<String, List<String>>,
  recent: List<String> = ActionHistory.ids(),
): List<MatchedAction> {
  if (pattern.isBlank()) return recentActions(actions, presentations, groupNames, recent)
  val matcher = buildMatcher(pattern)
  val weightMatcher = buildWeightMatcher(pattern)
  val abbreviated = AbbreviationManager.findActions(pattern)
  return actions
    .mapNotNull { action ->
      val presentation = presentationOf(action, presentations)
      val text = ActionMenus.label(presentation).ifEmpty { null } ?: return@mapNotNull null
      val groups = groupNames[action.actionId].orEmpty()
      // `processAbbreviations`: weighed like an action with exactly this name.
      if (action.actionId in abbreviated)
        return@mapNotNull MatchedAction(
          action,
          presentation,
          text,
          MatchMode.NAME,
          weightMatcher.matchingDegree(pattern),
          groups,
        )
      // GotoActionModel.actionMatches looks at the fixed name: "maximize" finds "Restore Tool
      // Window
      // Size", which the row shows while a window is maximized.
      val fixedText = ActionMenus.label(action.presentation)
      val mode =
        listOf(text, fixedText).distinct().firstNotNullOfOrNull { name ->
          actionMatches(pattern, matcher, action, name, presentation.description, groups).takeIf {
            it != MatchMode.NONE
          }
        } ?: MatchMode.NONE
      if (mode == MatchMode.NONE) return@mapNotNull null
      MatchedAction(
        action,
        presentation,
        text,
        mode,
        calcElementWeight(text, pattern, weightMatcher),
        groups,
      )
    }
    .sortedWith(::compareWeights)
}

/**
 * `processRecentActions` for an empty pattern: the [recent] ids that are actions with a text, each
 * weighted by its place in [recent] (`actionIDs.indexOf(id)`), so the last one run comes first.
 */
private fun recentActions(
  actions: Collection<ActionBaseModel>,
  presentations: Map<String, PresentationModel>,
  groupNames: Map<String, List<String>>,
  recent: List<String>,
): List<MatchedAction> =
  actions
    .filter { it.actionId in recent }
    .mapNotNull { action ->
      val presentation = presentationOf(action, presentations)
      val text = ActionMenus.label(presentation).ifEmpty { null } ?: return@mapNotNull null
      val groups = groupNames[action.actionId].orEmpty()
      MatchedAction(
        action,
        presentation,
        text,
        MatchMode.NAME,
        recent.indexOf(action.actionId),
        groups,
      )
    }
    .sortedWith(::compareWeights)

/**
 * IntelliJ's `ActionSearchUtil.buildMatcher`: word prefixes for a pattern with a space ("code
 * ref"), else a match anywhere in the name ("format" in "Reformat Code").
 */
internal fun buildMatcher(pattern: String): Matcher =
  if (pattern.contains(" ")) WordPrefixMatcher(pattern, PlatformKeyboardLayoutConverter)
  else NameUtil.buildMatcher("*$pattern", MatchingMode.IGNORE_CASE)

/** `ActionAsyncProvider.buildWeightMatcher`. */
internal fun buildWeightMatcher(pattern: String): MinusculeMatcher =
  NameUtil.buildMatcher("*$pattern")
    .withMatchingMode(MatchingMode.IGNORE_CASE)
    .preferringStartMatches()
    .build()

/**
 * `GotoActionModel.actionMatches`: the name, then the description (word prefixes, only when it
 * differs from the name), then "<group> <name>" and "<name> <group>" for each group. A toggle that
 * matches with its group counts as NAME, as in IntelliJ. Synonyms and `GotoActionAliasMatcher`s
 * aren't sent by the backend, so they are left out.
 */
internal fun actionMatches(
  pattern: String,
  matcher: Matcher,
  action: ActionBaseModel,
  text: String,
  description: String?,
  groupNames: List<String>,
): MatchMode {
  if (matcher.matches(text)) return MatchMode.NAME
  if (
    !description.isNullOrEmpty() &&
      description != text &&
      WordPrefixMatcher(pattern, PlatformKeyboardLayoutConverter).matches(description)
  )
    return MatchMode.DESCRIPTION
  for (groupName in groupNames) {
    if (matcher.matches("$groupName $text"))
      return if (action is ToggleActionModel) MatchMode.NAME else MatchMode.GROUP
    if (matcher.matches("$text $groupName")) return MatchMode.GROUP
  }
  return MatchMode.NONE
}

/**
 * `ActionSearchUtil.calcElementWeight` for an action: the weight matcher's degree on the text with
 * non-letters trimmed from both ends, plus `BONUS_FOR_SPACE_IN_PATTERN` (100) for a pattern with a
 * space. IntelliJ retries a 0 on the action's English text; the backend sends only the shown text.
 */
internal fun calcElementWeight(text: String, pattern: String, matcher: MinusculeMatcher): Int {
  var degree = matcher.matchingDegree(text.trim { !it.isLetterOrDigit() })
  if (pattern.trim().contains(" ")) degree += BONUS_FOR_SPACE_IN_PATTERN
  return maxOf(degree, 0)
}

/**
 * `MatchedValue.compareWeights` for two actions, best first: higher weight; available before
 * unavailable (`getTypeWeight`, 0 and 2); then `ActionWrapper.compareWeights`: match mode, text
 * (case ignored, a trailing "..." dropped), text length, group names.
 */
internal fun compareWeights(first: MatchedAction, second: MatchedAction): Int {
  second.weight.compareTo(first.weight).let { if (it != 0) return it }
  typeWeight(first).compareTo(typeWeight(second)).let { if (it != 0) return it }
  first.mode.compareTo(second.mode).let { if (it != 0) return it }
  first.text.removeSuffix("...").compareTo(second.text.removeSuffix("..."), ignoreCase = true).let {
    if (it != 0) return it
  }
  first.text.length.compareTo(second.text.length).let { if (it != 0) return it }
  return first.groupNames.joinToString(" | ").compareTo(second.groupNames.joinToString(" | "))
}

/**
 * The Settings pages whose name matches [pattern] and the [options] with its words
 * (`ActionAsyncProvider.processOptions`), best first, e.g. "Live Templates" … "Settings" and "Show
 * inlay Run to Cursor popup" … "Settings > Advanced Settings". Each text once; no groups, which
 * have no page.
 */
internal fun settingsRows(
  pages: List<SettingsNode>,
  options: SearchableOptions?,
  pattern: String,
): List<ActionRow> {
  if (pattern.isBlank()) return emptyList()
  val matcher = buildMatcher(pattern)
  val weightMatcher = buildWeightMatcher(pattern)
  fun all(nodes: List<SettingsNode>): List<SettingsNode> = nodes.flatMap {
    listOf(it) + all(it.children)
  }
  val named =
    all(pages)
      .filter { it.hasPage && matcher.matches(it.displayName) }
      .map { it.id to SettingsOption(it.id, it.displayName, it.displayName, null) }
  // One page can have many rows, and a row's id is used once in the list.
  val found =
    options?.optionsWith(pattern).orEmpty().map { "${it.pageId}$SETTINGS_ID_END${it.hit}" to it }
  return (named + found)
    .distinctBy { (_, option) -> option.hit?.trim() }
    .map { (id, option) ->
      // GotoActionListCellRenderer.calcHit: no mnemonic sign (BundleBase.MNEMONIC_STRING).
      val text = xmlUnescaped(option.hit.orEmpty()).replace(MNEMONIC, "").replace("  ", " ")
      val weight = calcElementWeight(option.hit.orEmpty(), pattern, weightMatcher)
      ActionRow(
        actionId = SETTINGS_ID_PREFIX + id,
        text = text,
        location = settingsLocation(option),
        iconPath = null,
        shortcut = null,
        toggle = null,
        enabled = true,
        weight = maxOf(weight - SETTINGS_PENALTY, 0),
      )
    }
    .sortedWith(compareByDescending(ActionRow::weight).thenBy { it.text.length })
    .take(MAX_SETTINGS_ROWS)
}

/** `GotoActionModel.getGroupName`: "Settings", or "Settings > Inlay Hints" for one on that page. */
private fun settingsLocation(option: SettingsOption): String {
  val settings = IdeateBundle.message("settings.title")
  val page = option.pageName?.takeIf { it != option.hit } ?: return settings
  return "$settings > $page"
}

private fun xmlUnescaped(text: String) =
  text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")

private const val MNEMONIC = "\u001B"

/**
 * shortcut: "a" alone fits thousands of options, and the All tab puts each row in its place one by
 * one; more only when someone needs row 201.
 */
private const val MAX_SETTINGS_ROWS = 200

/** The id prefix of [settingsRows]; the page's own id follows, up to [SETTINGS_ID_END]. */
internal const val SETTINGS_ID_PREFIX = "ideate.settings:"
private const val SETTINGS_ID_END = '\n'

internal fun settingsPageOf(actionId: String) =
  actionId.removePrefix(SETTINGS_ID_PREFIX).substringBefore(SETTINGS_ID_END)

/** `ActionSearchUtil.SETTINGS_PENALTY`: a page goes below an action that matches as well. */
private const val SETTINGS_PENALTY = 100

/** `MatchedValue.getTypeWeight` for an action. */
private fun typeWeight(matched: MatchedAction): Int = if (matched.available) 0 else 2

/** `ActionSearchUtil.BONUS_FOR_SPACE_IN_PATTERN`. */
private const val BONUS_FOR_SPACE_IN_PATTERN = 100

/** A `ToggleAction`'s state: the backend sends it as the `selected` client property. */
private val PresentationModel.isSelected: Boolean
  get() =
    clientProperties
      .orEmpty()
      .filterIsInstance<NameBooleanValue>()
      .firstOrNull { it.name == "selected" }
      ?.value ?: false
