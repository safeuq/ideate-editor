package io.github.safeuq.ideate.client.session

import com.intellij.psi.codeStyle.MinusculeMatcher
import com.intellij.psi.codeStyle.NameUtil
import com.intellij.util.text.NameUtilCore
import com.jetbrains.rd.ide.model.KeyStrokeModel
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * A `StructureViewTreeElementDto`; [filterResults] says for each filter whether it lets it show.
 */
class FileStructureElement(
  val id: Int,
  val parentId: Int,
  val index: Int,
  val speedSearchText: String?,
  val name: String,
  /** Drawn grey after the name with its brackets, e.g. ` (Object)`; empty without one. */
  val location: String,
  val iconPaths: List<String>,
  /** The `DeferredIconModel` whose computed icon replaces [iconPaths], e.g. 82; mostly null. */
  val deferredIconId: Long?,
  val autoExpand: Boolean,
  val filterResults: List<Boolean>,
)

/** A `StructureTreeActionDto`: a check box of the popup, or a sorter in its gear menu. */
class FileStructureAction(
  val name: String,
  val kind: Kind,
  /** A filter's place in [FileStructureElement.filterResults]. */
  val order: Int,
  val isReverted: Boolean,
  val isEnabledByDefault: Boolean,
  /** The check box's text, e.g. `Inherited members`; a sorter's name in the menu. */
  val text: String,
  /** The action whose shortcut toggles the check box, e.g. `FileStructurePopup`. */
  val actionIdForShortcut: String?,
  /** The check box's own shortcut without an action, e.g. ⌘L for Lambdas. */
  val shortcut: KeyStrokeModel? = null,
) {
  enum class Kind {
    SORTER,
    FILTER,
    NODE_PROVIDER,
    DELEGATING_PROVIDER,
  }

  val isCheckBox: Boolean
    get() = kind != Kind.SORTER
}

/** A visible row: [element] at [depth], 0 for the top rows. */
class FileStructureRow(
  val element: FileStructureElement,
  /** The element's icons, or the ones the backend has computed since. */
  val iconPaths: List<String>,
  val depth: Int,
  val hasChildren: Boolean,
  val isExpanded: Boolean,
  /** Where the typed text is in the name, for the highlight. */
  val matches: List<IntRange>,
)

/** A [FileStructureModel] as the popup draws it. */
class FileStructureState(
  val rows: List<FileStructureRow>,
  val selectedId: Int?,
  val searchPrefix: String,
  val isUpdatePending: Boolean,
  val isNarrowDown: Boolean,
  /** Check boxes and sorters, each with whether it's on. */
  val actions: List<Pair<FileStructureAction, Boolean>>,
)

/**
 * What IntelliJ's File Structure popup shows, without its looks: `StructureUiModelImpl` (the nodes
 * and which actions are on) and `FileStructurePopup`'s `rebuildVisibleTree`, `installUpdater` and
 * `MyTreeSpeedSearch.findElement` (docs/plans/structure-views.md). Not thread safe; [setTreeAction]
 * tells the backend `setTreeActionState(name, isEnabled, isAutoClicked)`.
 */
class FileStructureModel(
  /** "Narrow down on typing" of the gear menu. */
  isNarrowDown: Boolean = true,
  /** The icons of an `IconId`, e.g. `method.svg` and `accessPublic.svg` for a public method. */
  private val iconPaths: (JsonElement) -> List<String> = { listOfNotNull(iconPath(it)) },
  /** The key of a `ShortcutId`, e.g. ⌘L for Lambdas. */
  private val keyStroke: (JsonElement) -> KeyStrokeModel? = { null },
  private val setTreeAction: (name: String, isEnabled: Boolean, isAutoClicked: Boolean) -> Unit,
) {
  var actions: List<FileStructureAction> = emptyList()
    private set

  /** `updatePendingFlow`: the spinner shows. */
  var isUpdatePending = true
    private set

  var searchPrefix = ""
    private set

  var isNarrowDown = isNarrowDown
    private set

  var selectedId: Int? = null
    private set

  private var smartExpand = false
  private var minimumAutoExpandDepth = 2
  private var root: FileStructureElement? = null
  private var elements = emptyMap<Int, FileStructureElement>()
  private var sourceChildren = emptyMap<Int, List<FileStructureElement>>()
  private var providerChildren = mapOf<String, Map<Int, List<FileStructureElement>>>()
  private var visibleChildren = emptyMap<Int, List<FileStructureElement>>()
  private var editorSelectionId: Int? = null
  private var rebuildOnDeferredNodes = false
  private val enabledActions = mutableSetOf<String>()
  private val expanded = mutableSetOf<Int>()

  /** The check boxes that a search without a match turned on, newest first, with its prefix. */
  private val triggered = ArrayDeque<Pair<String, FileStructureAction>>()
  private val autoClicked = mutableSetOf<String>()

  /** `createStructureViewModel`'s answer. */
  fun setModel(model: JsonObject) {
    smartExpand = model.boolean("smartExpand")
    minimumAutoExpandDepth = model.int("minimumAutoExpandDepth") ?: 2
    actions = (model["actions"] as? JsonArray).orEmpty().mapNotNull { action(it as JsonObject) }
    enabledActions.clear()
    actions.filter { it.isReverted != it.isEnabledByDefault }.mapTo(enabledActions) { it.name }
    root = (model["rootNode"] as? JsonObject)?.let(::element)
  }

  private val computedIcons = mutableMapOf<Long, List<String>>()

  /** An element of the `nodes` flow, a `TreeNodesDto`; the first is `null`. */
  fun setNodes(treeNodes: JsonElement) {
    val update = treeNodes as? JsonObject ?: return
    (update["rootNode"] as? JsonObject)?.let { root = element(it) }
    editorSelectionId = update.int("editorSelectionId")
    applyNodes(update)
    // `updateActions` makes the check boxes anew and forgets which of them it clicked itself.
    autoClicked.clear()
    triggered.clear()
    isUpdatePending = false
    rebuild()
  }

  /** `deferredProviderNodes`, a `DeferredNodesDto`; null when there are none or they failed. */
  fun setDeferredNodes(deferred: JsonElement?) {
    (deferred as? JsonObject)?.let(::applyNodes)
    if (!rebuildOnDeferredNodes) return
    rebuildOnDeferredNodes = false
    isUpdatePending = false
    rebuild()
  }

  private fun applyNodes(update: JsonObject) {
    val nodes = update.elements("nodes")
    val byProvider =
      (update["nodeProviders"] as? JsonArray).orEmpty().associate { provider ->
        val dto = provider as JsonObject
        dto.text("providerName").orEmpty() to dto.elements("nodes")
      }
    elements = (listOfNotNull(root) + nodes + byProvider.values.flatten()).associateBy { it.id }
    sourceChildren = nodes.groupBy { it.parentId }
    providerChildren =
      providerChildren + byProvider.mapValues { (_, list) -> list.groupBy { it.parentId } }
  }

  fun isChecked(action: FileStructureAction): Boolean =
    (action.name in enabledActions) != action.isReverted

  /** A click on a check box or a sorter. */
  fun toggle(action: FileStructureAction) {
    val isChecked = !isChecked(action)
    val isEnabled = isChecked != action.isReverted
    if (isEnabled) enabledActions += action.name else enabledActions -= action.name
    when (action.kind) {
      FileStructureAction.Kind.FILTER -> Unit
      FileStructureAction.Kind.NODE_PROVIDER ->
        if (isEnabled && action.name !in providerChildren) {
          isUpdatePending = true
          rebuildOnDeferredNodes = true
        }
      else -> isUpdatePending = true
    }
    setTreeAction(action.name, isChecked, action.name in autoClicked)
    rebuild()
  }

  fun toggleNarrowDown() {
    isNarrowDown = !isNarrowDown
    rebuild()
  }

  /**
   * The text typed so far. Nothing found: turns on the first check box that is off, as IntelliJ
   * does, and the next one if that doesn't help; Backspace turns them off again.
   */
  fun search(prefix: String) {
    if (prefix == searchPrefix) return
    val isBackspace = prefix.length < searchPrefix.length
    searchPrefix = prefix
    rebuild()
    if (isBackspace && undoTriggered(prefix)) return
    clickUntilFound()
  }

  private fun undoTriggered(prefix: String): Boolean {
    var isClicked = false
    while (triggered.isNotEmpty() && triggered.first().first.length >= prefix.length) {
      toggle(triggered.removeFirst().second)
      isClicked = true
    }
    return isClicked
  }

  private fun clickUntilFound() {
    while (root != null && visibleChildren[root?.id].isNullOrEmpty()) {
      val box = actions.firstOrNull { it.isCheckBox && !isChecked(it) } ?: return
      autoClicked += box.name
      triggered.addFirst(searchPrefix to box)
      toggle(box)
    }
  }

  /** Up and Down while something is typed: the next match, round the ends (`findNextElement`). */
  fun selectNextMatch(step: Int) {
    val matches =
      matches().ifEmpty {
        return
      }
    val rows = root?.let { preOrder(it.id) }.orEmpty().map { it.id }
    val current = rows.indexOf(selectedId)
    val next =
      if (step > 0) matches.firstOrNull { rows.indexOf(it) > current } ?: matches.first()
      else matches.lastOrNull { rows.indexOf(it) < current } ?: matches.last()
    reveal(next)
  }

  /** Home and End while something is typed. */
  fun selectFirstMatch() = matches().firstOrNull()?.let(::reveal)

  fun selectLastMatch() = matches().lastOrNull()?.let(::reveal)

  private fun matches(): List<Int> {
    val matcher = matcher(searchPrefix.trim())
    return preOrder(root?.id ?: return emptyList()).filter { matches(matcher, it) }.map { it.id }
  }

  fun select(id: Int) {
    selectedId = id
  }

  fun toggleExpanded(id: Int) {
    if (!expanded.remove(id)) expanded += id
    // JTree selects a closed row when the selection was below it.
    else if (selectedId?.let { id in ancestors(it) } == true) selectedId = id
  }

  /** The icon the backend has computed for `DeferredIconModel` [id], over its base icon. */
  fun setComputedIcon(id: Long, iconPaths: List<String>) {
    computedIcons[id] = iconPaths
  }

  /** The rows below the hidden root, top to bottom. */
  fun rows(): List<FileStructureRow> = buildList {
    fun add(parentId: Int, depth: Int) {
      for (element in visibleChildren[parentId].orEmpty()) {
        val hasChildren = !visibleChildren[element.id].isNullOrEmpty()
        val isExpanded = hasChildren && element.id in expanded
        val icons = computedIcons[element.deferredIconId] ?: element.iconPaths
        add(
          FileStructureRow(element, icons, depth, hasChildren, isExpanded, matchedRanges(element)),
        )
        if (isExpanded) add(element.id, depth + 1)
      }
    }
    root?.let { add(it.id, 0) }
  }

  fun state() =
    FileStructureState(
      rows(),
      selectedId,
      searchPrefix,
      isUpdatePending,
      isNarrowDown,
      actions.map { it to isChecked(it) },
    )

  private fun matchedRanges(element: FileStructureElement): List<IntRange> {
    if (searchPrefix.isEmpty()) return emptyList()
    return matcher(searchPrefix)
      ?.match(element.name)
      ?.map { it.startOffset until it.endOffset }
      .orEmpty()
  }

  private fun rebuild() {
    val root = root ?: return
    val filters = actions.filter {
      it.kind == FileStructureAction.Kind.FILTER && it.name in enabledActions
    }
    val providers =
      actions
        .filter { it.kind == FileStructureAction.Kind.NODE_PROVIDER && it.name in enabledActions }
        .mapNotNull { providerChildren[it.name] }
    val matcher = searchPrefix.takeIf { isNarrowDown && it.isNotEmpty() }?.let(::matcher)
    val isNarrowed = isNarrowDown && searchPrefix.isNotEmpty()
    val visible = mutableMapOf<Int, List<FileStructureElement>>()
    fun visit(parentId: Int): Boolean {
      val children =
        (sourceChildren[parentId].orEmpty() + providers.flatMap { it[parentId].orEmpty() })
          .sortedBy { it.index }
          .filter { child -> filters.all { child.filterResults.getOrNull(it.order) ?: true } }
          .filter { child ->
            // Every child is visited, so its own children are known when it matches itself.
            val hasMatchBelow = visit(child.id)
            !isNarrowed || hasMatchBelow || matches(matcher, child)
          }
      visible[parentId] = children
      return isNarrowed && children.isNotEmpty()
    }
    visit(root.id)
    visibleChildren = visible
    if (isNarrowed) visible.filterValues { it.isNotEmpty() }.keys.let(expanded::addAll)
    else expandAutomatically(root, 0)
    selectedId =
      visibleElementOrAncestor(selectedId)
        ?: visibleElementOrAncestor(editorSelectionId)
        ?: visible[root.id]?.firstOrNull()?.id
    (bestMatch().takeIf { searchPrefix.isNotEmpty() } ?: selectedId)?.let(::reveal)
  }

  private fun expandAutomatically(element: FileStructureElement, depth: Int) {
    val children = visibleChildren[element.id].orEmpty()
    if (depth < minimumAutoExpandDepth || element.autoExpand || (smartExpand && children.size == 1))
      expanded += element.id
    if (element.id in expanded) children.forEach { expandAutomatically(it, depth + 1) }
  }

  /** [id], or its nearest visible ancestor below the root. */
  private fun visibleElementOrAncestor(id: Int?): Int? {
    val path = ancestors(id ?: return null).reversed()
    if (path.firstOrNull() != root?.id) return null
    return path
      .zipWithNext()
      .takeWhile { (parent, child) -> visibleChildren[parent].orEmpty().any { it.id == child } }
      .lastOrNull()
      ?.second
  }

  /** [id] and the elements above it, up to the root. */
  private fun ancestors(id: Int): List<Int> =
    generateSequence(elements[id]) { elements[it.parentId] }.map { it.id }.toList()

  private fun reveal(id: Int) {
    expanded += ancestors(id).drop(1)
    selectedId = id
  }

  /**
   * The best match; among equal ones a child of the element at the caret, then its siblings, then
   * anything below it, then the first.
   */
  private fun bestMatch(): Int? {
    val matcher = matcher(searchPrefix.trim()) ?: return null
    val matches =
      preOrder(root?.id ?: return null)
        .filter { matches(matcher, it) }
        .ifEmpty {
          return null
        }
    val degrees = matches.associateWith { matcher.matchingDegree(it.speedSearchText.orEmpty()) }
    val best = degrees.values.max()
    val candidates = matches.filter { degrees[it] == best }
    val atCaret = elements[editorSelectionId]
    val chosen = atCaret?.let { initial ->
      candidates.firstOrNull { it.parentId == initial.id }
        ?: candidates.firstOrNull { it.parentId == initial.parentId }
        ?: candidates.firstOrNull { initial.id in ancestors(it.id) }
    }
    return (chosen ?: candidates.first()).id
  }

  private fun preOrder(parentId: Int): List<FileStructureElement> =
    visibleChildren[parentId].orEmpty().flatMap { listOf(it) + preOrder(it.id) }

  private fun matches(matcher: MinusculeMatcher?, element: FileStructureElement): Boolean =
    element.speedSearchText?.let { matcher?.match(it) } != null

  private fun matcher(pattern: String): MinusculeMatcher? = treeSearchMatcher(pattern, " ()")

  private fun action(dto: JsonObject): FileStructureAction? {
    val kind =
      when (dto.text("type")?.substringAfterLast('.')) {
        "SorterTreeActionDto" -> FileStructureAction.Kind.SORTER
        "FilterTreeActionDto" -> FileStructureAction.Kind.FILTER
        "NodeProviderTreeActionDto" -> FileStructureAction.Kind.NODE_PROVIDER
        "DelegatingProviderTreeActionDto" -> FileStructureAction.Kind.DELEGATING_PROVIDER
        else -> return null
      }
    return FileStructureAction(
      name = dto.text("name") ?: return null,
      kind = kind,
      order = dto.int("order") ?: -1,
      isReverted = dto.boolean("isReverted"),
      isEnabledByDefault = dto.boolean("isEnabledByDefault"),
      text =
        dto.text("checkboxText") ?: (dto["presentationDto"] as? JsonObject)?.text("text").orEmpty(),
      actionIdForShortcut = dto.text("actionIdForShortcut"),
      shortcut = (dto["shortcutsIds"] as? JsonArray)?.firstNotNullOfOrNull(keyStroke),
    )
  }

  private fun JsonObject.elements(key: String): List<FileStructureElement> =
    (get(key) as? JsonArray).orEmpty().map { element(it as JsonObject) }

  private fun element(dto: JsonObject): FileStructureElement {
    val presentation = dto["presentation"] as? JsonObject
    return FileStructureElement(
      id = dto.int("id") ?: error("A structure element without an id"),
      parentId = dto.int("parentId") ?: -1,
      index = dto.int("index") ?: 0,
      speedSearchText = dto.text("speedSearchText"),
      name = presentation?.text("presentableText") ?: dto.text("speedSearchText").orEmpty(),
      location =
        presentation
          ?.text("locationString")
          ?.takeIf { it.isNotEmpty() }
          ?.let {
            (presentation.text("locationPrefix") ?: " (") +
              it +
              (presentation.text("locationSuffix") ?: ")")
          }
          .orEmpty(),
      iconPaths = presentation?.get("icon")?.takeIf { it != JsonNull }?.let(iconPaths).orEmpty(),
      deferredIconId = deferredIconId(presentation?.get("icon")),
      autoExpand = dto.boolean("autoExpand"),
      filterResults =
        (dto["filterResults"] as? JsonArray).orEmpty().map {
          (it as JsonPrimitive).booleanOrNull ?: true
        },
    )
  }

  private fun JsonObject.text(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

  private fun JsonObject.int(key: String): Int? = (get(key) as? JsonPrimitive)?.intOrNull

  private fun JsonObject.boolean(key: String): Boolean =
    (get(key) as? JsonPrimitive)?.booleanOrNull ?: false
}

/** `SpeedSearchComparator(false, true, separators)`'s matcher; null for a pattern it can't read. */
internal fun treeSearchMatcher(pattern: String, separators: String = ""): MinusculeMatcher? =
  try {
    NameUtil.buildMatcher("*" + NameUtilCore.nameToWordList(pattern).joinToString("*"))
      .withSeparators(separators)
      .build()
  } catch (_: IllegalArgumentException) {
    null
  }
