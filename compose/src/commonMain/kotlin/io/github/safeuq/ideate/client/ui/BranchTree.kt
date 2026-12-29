package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.intellij.psi.codeStyle.MinusculeMatcher
import com.intellij.psi.codeStyle.NameUtil
import io.github.safeuq.ideate.client.session.BranchOption
import io.github.safeuq.ideate.client.session.GitRef
import io.github.safeuq.ideate.client.session.GitRefKind
import io.github.safeuq.ideate.client.session.GitRepository
import io.github.safeuq.ideate.client.session.naturalCompare

/** A row of the branches popup. [key] stays the same while the branches change. */
internal sealed interface BranchRow {
  val key: Any

  /** 0: an action or a section, 1: in a section, and so on. */
  val depth: Int

  /** Update Project…, New Branch…: a [MenuItem] or a [SubMenu]. */
  data class Action(val entry: MenuEntry, override val key: Any) : BranchRow {
    override val depth = 0
    val text = if (entry is SubMenu) entry.label else (entry as MenuItem).label
  }

  data class Separator(override val key: Any) : BranchRow {
    override val depth = 0
  }

  /** A section, whose [path] is empty, or `feature` of `feature/one`. */
  data class Group(val kind: GitRefKind, val path: List<String>, val isOpen: Boolean) : BranchRow {
    override val key = kind to path
    override val depth = path.size
  }

  /** [text]: without the names of its folders. */
  data class Ref(val ref: GitRef, val section: GitRefKind, val text: String, val folders: Int) :
    BranchRow {
    override val key = section to ref
    override val depth = folders + 1
  }
}

/**
 * The rows of the branches popup: IntelliJ's `GitBranchesTreeSingleRepoModel` with the search and
 * the open folders of `GitBranchesPopupBase`. On the UI thread.
 */
internal class BranchTree(
  repository: GitRepository,
  /** [openGroups] of the tree before this one. */
  openAtStart: Set<Any> = emptySet(),
  switchedOff: Set<BranchOption> = emptySet(),
) {
  var repository by mutableStateOf(repository)
    private set

  private var switchedOff by mutableStateOf(switchedOff)

  var search by mutableStateOf("")
    private set

  /** [BranchRow.key] of the selected row. */
  var selected by mutableStateOf<Any?>(null)
    private set

  /** The groups the backend's action rows come in, separators included. */
  private var actions by mutableStateOf(emptyList<BranchRow>())

  /** [BranchRow.Group.key] of every open group; a search opens more, and they stay open. */
  private var opened by mutableStateOf(openAtStart)

  private val matcher by derivedStateOf { matcher(search) }

  val rows: List<BranchRow> by derivedStateOf { rows(isAllOpen = false) }

  /** `GitBranchesPopupTreeStateHolder`: the sections and their folders, for the next popup. */
  val openGroups: Set<Any>
    get() = opened.filterTo(mutableSetOf()) { ((it as Pair<*, *>).second as List<*>).size < 2 }

  val isFiltered: Boolean
    get() = matcher != null

  fun onRepository(changed: GitRepository) {
    repository = changed
    if (rows.none { it.key == selected }) selectPreferred()
  }

  /** `GitBranchesPopupBase.refresh`: the selected row stays selected while it is there. */
  fun onOptions(changed: Set<BranchOption>) {
    if (changed == switchedOff) return
    switchedOff = changed
    val before = selected
    selectPreferred()
    if (rows.any { it.key == before }) selected = before
  }

  private fun isOn(option: BranchOption) = option !in switchedOff

  private val recent: List<String>
    get() = if (isOn(BranchOption.RECENT)) repository.recent else emptyList()

  /** `feature`, `one` of `feature/one`. */
  private fun pathOf(ref: GitRef): List<String> =
    if (isOn(BranchOption.BY_DIRECTORY)) ref.name.split('/') else listOf(ref.name)

  /** `topLevelItems`: each group's rows with a line after them. */
  fun onActions(groups: List<List<MenuEntry>>) {
    actions =
      groups
        .filter { it.isNotEmpty() }
        .flatMapIndexed { group, entries ->
          entries.mapIndexedNotNull { index, entry ->
            when (entry) {
              is MenuItem,
              is SubMenu -> BranchRow.Action(entry, group to index)
              else -> BranchRow.Separator(group to index)
            }
          } + BranchRow.Separator(group to entries.size)
        }
    selectPreferred()
  }

  fun search(text: String) {
    // Whitespace doesn't search (`onSpeedSearchPatternChanged`).
    search = text.trim()
    selectPreferred()
  }

  fun select(row: BranchRow) {
    if (row !is BranchRow.Separator) selected = row.key
  }

  fun toggle(group: BranchRow.Group, open: Boolean = !group.isOpen) {
    if (!open) opened = opened - group.key
    else {
      opened = opened + group.key
      // `SmartExpander`: a single folder inside opens too.
      val inside = nodes(group.kind, group.path, refsIn(group)).map { it.first }
      (inside.singleOrNull() as? BranchRow.Group)?.let { toggle(it, open = true) }
    }
  }

  /** Up and Down, round at both ends. In a search only what can be chosen, in closed groups too. */
  fun move(step: Int) {
    if (isFiltered) {
      val leaves = rows(isAllOpen = true).filter { it is BranchRow.Ref || it is BranchRow.Action }
      if (leaves.isEmpty()) return
      val row = leaves[next(leaves, step)]
      if (row is BranchRow.Ref) open(row.section, row.ref)
      selected = row.key
    } else {
      val shown = rows.filterNot { it is BranchRow.Separator }
      if (shown.isNotEmpty()) selected = shown[next(shown, step)].key
    }
  }

  private fun next(among: List<BranchRow>, step: Int): Int {
    val index = among.indexOfFirst { it.key == selected }
    return if (index < 0) (if (step > 0) 0 else among.lastIndex) else (index + step).mod(among.size)
  }

  /** Page Up and Page Down, Home and End: as far as there are rows. */
  fun moveBy(rowCount: Int) {
    val shown = rows.filterNot { it is BranchRow.Separator }
    if (shown.isEmpty()) return
    val index = shown.indexOfFirst { it.key == selected }.coerceAtLeast(0)
    selected = shown[(index.toLong() + rowCount).coerceIn(0L, shown.lastIndex.toLong()).toInt()].key
  }

  /** Right on a group: opens it. False: the row isn't one, or is open already. */
  fun openSelected(): Boolean {
    val group = rows.firstOrNull { it.key == selected } as? BranchRow.Group ?: return false
    if (group.isOpen) moveBy(1) else toggle(group)
    return true
  }

  /** Left: closes the selected group, else selects the one around the row. */
  fun closeSelected() {
    val index = rows.indexOfFirst { it.key == selected }
    val row = rows.getOrNull(index) ?: return
    if (row is BranchRow.Group && row.isOpen) return toggle(row)
    rows
      .take(index)
      .lastOrNull { it is BranchRow.Group && it.depth < row.depth }
      ?.let { selected = it.key }
  }

  /** What was typed, in [text]. */
  fun matchedRanges(text: String): List<IntRange> =
    matcher?.match(text).orEmpty().map { it.startOffset until it.endOffset }

  /** `calculateTopLevelVisibleRows`: the rows the popup is high enough for when it opens. */
  val rowsAtStart: Int
    get() {
      val first = if (isOn(BranchOption.RECENT)) GitRefKind.RECENT else GitRefKind.LOCAL
      val inside = nodes(first, emptyList(), refs(first)).size
      return minOf(rows.count { it.depth == 0 } + inside + 1, 20)
    }

  /** `selectPreferred` with the paths `applySearchPattern` opens. */
  private fun selectPreferred() {
    currentBranch?.let { open(sectionOf(it), it) }
    recent.forEach { open(GitRefKind.RECENT, GitRef(GitRefKind.LOCAL, it)) }
    val preferred = preferred()
    if (preferred is BranchRow.Ref) open(preferred.section, preferred.ref)
    selected =
      preferred?.key
        ?: rows.firstOrNull { it is BranchRow.Ref || it is BranchRow.Action }?.key
        ?: rows.firstOrNull { it !is BranchRow.Separator }?.key
  }

  private fun preferred(): BranchRow? {
    val matcher = matcher
    if (matcher == null) {
      val current = currentBranch ?: return null
      return refRow(sectionOf(current), current)
    }
    searchedActions
      .filterIsInstance<BranchRow.Action>()
      .best(matcher) { it.text }
      ?.let {
        return it
      }
    return GitRefKind.entries.firstNotNullOfOrNull { section ->
      refs(section).best(matcher, GitRef::name)?.let { refRow(section, it) }
    }
  }

  /** `MatchResult.topMatch`: of two that match as well, the first. */
  private fun <T> List<T>.best(matcher: MinusculeMatcher, name: (T) -> String): T? =
    mapNotNull { item ->
      matcher.match(name(item))?.let { item to matcher.matchingDegree(name(item), false, it) }
    }
    .maxByOrNull { it.second }
    ?.first

  /** A tag that is checked out is neither opened nor selected (`getPreferredBranch`). */
  private val currentBranch: GitRef?
    get() = repository.current?.takeIf { it.kind == GitRefKind.LOCAL }

  /** `createTreePathFor`: a local branch is in Recent when that is there. */
  private fun sectionOf(ref: GitRef): GitRefKind =
    if (ref.kind == GitRefKind.LOCAL && ref.name in recent) GitRefKind.RECENT else ref.kind

  private fun open(section: GitRefKind, ref: GitRef) {
    val folders = pathOf(ref).dropLast(1)
    opened = opened + (0..folders.size).map { section to folders.take(it) }
  }

  private fun rows(isAllOpen: Boolean): List<BranchRow> {
    val sections =
      GitRefKind.entries
        .filter { refs(it).isNotEmpty() }
        .flatMap { kind ->
          val section = group(kind, emptyList(), isAllOpen)
          if (section.isOpen) listOf(section) + subtree(kind, emptyList(), refs(kind), isAllOpen)
          else listOf(section)
        }
    val matcher = matcher
    val matched =
      if (matcher == null) actions
      else searchedActions.filter { it is BranchRow.Action && matcher.match(it.text) != null }
    return when {
      sections.isEmpty() -> matched.dropLastWhile { it is BranchRow.Separator }
      matched.isEmpty() || matched.last() is BranchRow.Separator -> matched + sections
      else -> matched + BranchRow.Separator("sections") + sections
    }
  }

  private fun subtree(
    kind: GitRefKind,
    path: List<String>,
    refs: List<GitRef>,
    isAllOpen: Boolean,
  ): List<BranchRow> =
    nodes(kind, path, refs, isAllOpen).flatMap { (row, inside) ->
      if (row is BranchRow.Group && row.isOpen)
        listOf(row) + subtree(kind, row.path, inside, isAllOpen)
      else listOf(row)
    }

  private fun group(kind: GitRefKind, path: List<String>, isOpen: Boolean = false) =
    BranchRow.Group(kind, path, isOpen || (kind to path) in opened)

  private fun refRow(section: GitRefKind, ref: GitRef): BranchRow.Ref {
    val parts = pathOf(ref)
    return BranchRow.Ref(ref, section, parts.last(), parts.size - 1)
  }

  /**
   * `buildSubTree`: what is directly in the folder [path], from [refs], which are all in it; a
   * folder stands where its first branch would, and comes with its own.
   */
  private fun nodes(
    kind: GitRefKind,
    path: List<String>,
    refs: List<GitRef>,
    isAllOpen: Boolean = false,
  ): List<Pair<BranchRow, List<GitRef>>> {
    val nodes =
      refs
        .groupBy { ref -> pathOf(ref).let { it[path.size] to (it.size == path.size + 1) } }
        .map { (part, inside) ->
          val (name, isRef) = part
          (if (isRef) refRow(kind, inside.first()) else group(kind, path + name, isAllOpen)) to
            inside
        }
    // `getSubTreeComparator`: in a folder the folders come before the plain branches.
    return if (path.isEmpty()) nodes
    else
      nodes.sortedBy { (row) ->
        when {
          row is BranchRow.Group -> 1
          row is BranchRow.Ref &&
            (row.ref == repository.current || row.ref in repository.favorites) -> 0
          else -> 2
        }
      }
  }

  private fun refsIn(group: BranchRow.Group): List<GitRef> {
    val prefix = group.path.joinToString("") { "$it/" }
    return refs(group.kind).filter { it.name.startsWith(prefix) }
  }

  private fun refs(kind: GitRefKind): List<GitRef> = shown[kind].orEmpty()

  /** `LazyActionsHolder`: the actions a search looks through. */
  private val searchedActions: List<BranchRow>
    get() = if (isOn(BranchOption.ACTIONS_IN_SEARCH)) actions else emptyList()

  /** The names in each section that the search leaves. */
  private val shown: Map<GitRefKind, List<GitRef>> by derivedStateOf {
    val matcher = matcher ?: return@derivedStateOf sorted
    val recentNames = recent.toSet()
    sorted.mapValues { (kind, refs) ->
      // A search finds a recent branch only once.
      refs.filter {
        matcher.match(it.name) != null && !(kind == GitRefKind.LOCAL && it.name in recentNames)
      }
    }
  }

  /** The names in each section, before a search. */
  private val sorted: Map<GitRefKind, List<GitRef>> by derivedStateOf {
    val repository = this.repository
    // `localBranchesOrCurrent`: a new repository has only the branch it is on.
    val local =
      repository.local.ifEmpty {
        listOfNotNull(repository.current?.takeIf { it.kind == GitRefKind.LOCAL }?.name)
      }
    fun refs(kind: GitRefKind, names: List<String>) =
      names.map { GitRef(kind, it) }.sortedWith(refOrder(repository))
    mapOf(
      GitRefKind.RECENT to recent.map { GitRef(GitRefKind.LOCAL, it) },
      GitRefKind.LOCAL to refs(GitRefKind.LOCAL, local),
      GitRefKind.REMOTE to refs(GitRefKind.REMOTE, repository.remote),
      GitRefKind.TAG to
        refs(GitRefKind.TAG, repository.tags.takeIf { isOn(BranchOption.TAGS) }.orEmpty()),
    )
  }

  /** `getRefComparator`: the current one, the favourites, those in folders, then by name. */
  private fun refOrder(repository: GitRepository): Comparator<GitRef> =
    compareBy<GitRef>(
        { it != repository.current },
        { it !in repository.favorites },
        { !isOn(BranchOption.BY_DIRECTORY) || '/' !in it.name },
      )
      .thenComparator { first, second -> naturalCompare(first.name, second.name) }

  /** `GitBranchesPopupStepBase.setSearchPattern`; null: everything shows. */
  private fun matcher(pattern: String): MinusculeMatcher? =
    if (pattern.isEmpty() || pattern == "/") null
    else
      try {
        NameUtil.buildMatcher("*$pattern").build()
      } catch (_: IllegalArgumentException) {
        null
      }

  // Last: it reads all of the above.
  init {
    selectPreferred()
  }
}
