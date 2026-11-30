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

/**
 * One row of Search Everywhere's Actions tab, as JetBrains Client's `SeActionPresentationProvider`
 * builds it: [text] without the mnemonic mark, [location] the grey group name (`Refactor`),
 * [toggle] the switch of a `ToggleAction` (null for other actions), and [enabled] false for a
 * dimmed row.
 */
data class ActionRow(
  val actionId: String,
  val text: String,
  val location: String?,
  val iconPath: String?,
  val shortcut: String?,
  val toggle: Boolean?,
  val enabled: Boolean,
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
      window.actionId to
        ActionModel(
          PresentationModel(ENABLED_AND_VISIBLE, window.text, null, null, null, false),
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
    clientGroups = windows.associate { it.actionId to listOf(it.group) }
  }

  @Volatile private var clientGroups: Map<String, List<String>> = emptyMap()

  fun isClientAction(actionId: String) = actionId in clientActions

  /** The client actions' presentations, always enabled, for [results]. */
  fun clientPresentations(): Map<String, PresentationModel> = clientActions.mapValues {
    it.value.presentation
  }

  private val allActions
    get() = actions.values + clientActions.values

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

  /** The children of [GROUP_ROOTS] and every group under them, as `childrenOf` read them. */
  fun groupsRead(children: Map<String, List<ActionRegistrationModel>>) {
    groupNames = groupNames(children, actions)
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
   * (`SeActionsFilter.isAutoTogglePossible`), as [ActionResults.includeDisabled] tells.
   */
  fun results(
    pattern: String,
    includeDisabled: Boolean,
    presentations: Map<String, PresentationModel>,
    groupNames: Map<String, List<String>> = groups(),
    shortcutOf: (String) -> String? = { null },
    iconPath: (IconModel) -> String? = { null },
  ): ActionResults {
    val only = presentations.keys
    val rows =
      search(pattern, includeDisabled, presentations, groupNames, shortcutOf, iconPath, only)
    if (includeDisabled || rows.isNotEmpty())
      return ActionResults(rows, includeDisabled, autoIncluded = false)
    val withDisabled = search(pattern, true, presentations, groupNames, shortcutOf, iconPath, only)
    return ActionResults(
      withDisabled,
      withDisabled.isNotEmpty(),
      autoIncluded = withDisabled.isNotEmpty(),
    )
  }

  /**
   * The rows for [pattern], best first. [presentations] holds the state the backend computed for
   * the place `GoToAction` (the registered presentation is used where one is missing); an action
   * the backend made invisible there is left out. [only], when given, keeps just those ids (the
   * ones the backend was asked about). [groupNames] holds each action's group names, first path
   * first ([ActionSearch.groupNames], empty until the walk has answered). [shortcutOf] gives the
   * active keymap's shortcut text, [iconPath] the icon's file, as for the menus.
   */
  fun search(
    pattern: String,
    includeDisabled: Boolean,
    presentations: Map<String, PresentationModel> = emptyMap(),
    groupNames: Map<String, List<String>> = groups(),
    shortcutOf: (String) -> String? = { null },
    iconPath: (IconModel) -> String? = { null },
    only: Set<String>? = null,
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
          location = matched.groupNames.firstOrNull(),
          iconPath = clientIcons[matched.action.actionId] ?: presentation.icon?.icon?.let(iconPath),
          shortcut = shortcutOf(matched.action.actionId),
          toggle = if (matched.action is ToggleActionModel) presentation.isSelected else null,
          enabled = presentation.isEnabled,
        )
      }
}

/**
 * The groups `GotoActionModel.buildGroupMappings` walks: the main menu, then the keymap's "Other"
 * group, whose groups are named even when they aren't popups. An action in both keeps the main
 * menu's names only.
 */
internal val GROUP_ROOTS = listOf("MainMenu" to false, "Other.KeymapGroup" to true)

/**
 * `GotoActionModel.collectActions` and `GroupMapping`: every path from a [GROUP_ROOTS] root to each
 * action, named by the popup groups on it (all groups under `Other.KeymapGroup`) joined with " | ",
 * e.g. `Code | Folding`. A group with no registered child is mapped too, as in IntelliJ. Empty
 * names are dropped. IntelliJ shows the first path whose groups are all visible in the context
 * (`updateBeforeShow`); Ideate shows the first path.
 */
internal fun groupNames(
  children: Map<String, List<ActionRegistrationModel>>,
  registered: Map<String, ActionBaseModel>,
): Map<String, List<String>> {
  fun modelOf(child: ActionRegistrationModel): ActionBaseModel? =
    child as? ActionBaseModel ?: (child as? ActionModelWithId)?.actionId?.let(registered::get)

  val names = linkedMapOf<String, List<String>>()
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
      if (actionId in names) continue
      names[actionId] = actionPaths.mapNotNull { pathName(it, showNonPopupGroups) }
    }
  }
  return names
}

/** `GroupMapping.getPathName`: the path's popup groups (or all, [showNonPopupGroups]) by text. */
private fun pathName(path: List<ActionBaseModel>, showNonPopupGroups: Boolean): String? =
  path
    .filter { it.presentation.isPopup || showNonPopupGroups }
    .mapNotNull { group ->
      ActionMenus.label(group.presentation)
        .ifBlank { null }
        ?.let { text ->
          INNER_GROUP_WITH_IDS.matchEntire(text)?.groupValues?.get(1) ?: text
        }
    }
    .joinToString(" | ")
    .ifEmpty { null }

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
)

/**
 * How many of the best matches get the backend's live state: the first 50, as fable chose
 * (docs/plans/search-everywhere-actions.md section 4, choice 2).
 */
internal const val UPDATED_MATCHES = 50

/** `ActionPlaces.ACTION_SEARCH`: the place JetBrains Client updates and runs found actions in. */
internal const val ACTION_SEARCH_PLACE = "GoToAction"

/**
 * An action Ideate runs itself, e.g. `ActivateTerminalToolWindow`, "Terminal", in [group] `View |
 * Tool Windows`.
 */
data class ClientAction(
  val actionId: String,
  val text: String,
  val iconPath: String?,
  val group: String,
)

/** `View | Tool Windows`: where IntelliJ's `ActivateToolWindowActions` group sits. */
const val TOOL_WINDOWS_GROUP = "View | Tool Windows"

/**
 * The Go to actions Ideate opens Search Everywhere for (`rootKeys`), with IntelliJ's texts
 * (ActionsBundle) in Navigate. They are frontend actions in JetBrains Client, so the backend
 * doesn't register them.
 */
val NAVIGATION_CLIENT_ACTIONS =
  listOf(
    ClientAction("SearchEverywhere", "Search Everywhere", null, "Navigate"),
    ClientAction("GotoClass", "Go to Class\u2026", null, "Navigate"),
    ClientAction("GotoFile", "Go to File\u2026", null, "Navigate"),
    ClientAction("GotoSymbol", "Go to Symbol\u2026", null, "Navigate"),
  )

/** `Presentation`'s IS_ENABLED and IS_VISIBLE flags. */
private const val ENABLED_AND_VISIBLE = 0x3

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
): List<MatchedAction> {
  if (pattern.isBlank()) return emptyList()
  val matcher = buildMatcher(pattern)
  val weightMatcher = buildWeightMatcher(pattern)
  return actions
    .mapNotNull { action ->
      val presentation = presentationOf(action, presentations)
      val text = ActionMenus.label(presentation).ifEmpty { null } ?: return@mapNotNull null
      val groups = groupNames[action.actionId].orEmpty()
      val mode = actionMatches(pattern, matcher, action, text, presentation.description, groups)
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
