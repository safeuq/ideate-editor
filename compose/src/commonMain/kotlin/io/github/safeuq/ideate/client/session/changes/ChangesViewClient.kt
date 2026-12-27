package io.github.safeuq.ideate.client.session.changes

import androidx.compose.ui.state.ToggleableState
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.session.compareFileNames
import kotlin.io.encoding.Base64
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

private const val RPC_PACKAGE = "com.intellij.platform.vcs.impl.shared.rpc"

/**
 * One file in the Commit window's list, e.g. `/Users/me/vcs-demo/src/demo/Main.java` with status
 * `MODIFIED`. [inclusion] is the `InclusionDto` JSON that `add` / `remove` take for it; [treePath]
 * its `ChangesTreePath` JSON, `{"filePath": <FilePathDto as the backend sent it>, "changeId": …}`
 * (`null` for an unversioned file), which a selection is made of.
 */
data class ChangedFile(
  val path: String,
  val fileStatus: String,
  val inclusion: JsonObject,
  val treePath: JsonObject,
) {
  /** Names this row among all lists, see [fileKey]. */
  val key: String = fileKey(treePath["changeId"], path)
}

/**
 * A file's row in the list. Its path alone is not enough: a file whose changes are in two change
 * lists has a row in each, e.g. `list-1:/p/Main.java` and `list-2:/p/Main.java`. An unversioned
 * file, or a change outside change lists, is its path.
 */
private fun fileKey(changeId: JsonElement?, path: String): String =
  ((changeId as? JsonObject)?.get("changeListId") as? JsonPrimitive)?.let { "${it.content}:$path" }
    ?: path

/** [fileKey] of a `ChangesTreePath`. */
private fun fileKey(treePath: JsonObject): String =
  fileKey(treePath["changeId"], treePath.getValue("filePath").jsonObject.text("path"))

/**
 * How many changes of a file in the change list [listId] are ticked for the commit, e.g. 1
 * [included] of 2 ([all]). Without ranges from the backend a file is ticked as a whole.
 */
data class TickedChanges(val listId: String, val included: Int, val all: Int)

/** A change list (`ChangeListDto`), e.g. `Changes` (the default list) with one file. */
data class ChangeListGroup(
  val id: String,
  val name: String,
  val isDefault: Boolean,
  val changes: List<ChangedFile>,
)

/**
 * The Commit window's changes, as JetBrains Client's `FrontendCommitChangesViewWithToolbarPanel`
 * gets them: the change lists, the unversioned files, the files checked for the commit, and the
 * groups the user opened ([GROUP_UNVERSIONED] or a list id).
 */
data class ChangesView(
  val lists: List<ChangeListGroup> = emptyList(),
  val unversioned: List<ChangedFile> = emptyList(),
  /** The [ChangedFile.key]s checked for the commit. */
  val included: Set<String> = emptySet(),
  /**
   * By path, the ticks of single changes; a file whose changes the backend doesn't follow: none.
   */
  val ticked: Map<String, List<TickedChanges>> = emptyMap(),
  val collapsed: Set<String> = emptySet(),
  val expandedUnversioned: Boolean = false,
  /** [included] as the backend last confirmed it (`InclusionChanged`). */
  val confirmed: Set<String> = emptySet(),
  /** Why the last commit was held back, for the line under the list; null: it wasn't. */
  val commitHold: CommitHold? = null,
  /** The selected row: a file's [ChangedFile.key], or a group's key; null: none. */
  val selected: String? = null,
  /** The other selected rows, as [ProjectTree.alsoSelected]. */
  val alsoSelected: Set<String> = emptySet(),
  /** [ProjectTree.anchor]'s row. */
  val anchor: String? = null,
) {
  val files: List<ChangedFile>
    get() = lists.flatMap { it.changes } + unversioned

  /**
   * The files of the selected rows from top to bottom, a group's too (`VcsTreeModelData.selected`).
   */
  val selectedFiles: List<ChangedFile>
    get() =
      (lists.map { it.id to it.changes } + (GROUP_UNVERSIONED to unversioned)).flatMap { (id, files)
        ->
        if (isSelected(id)) files else files.filter { isSelected(it.key) }
      }

  fun isSelected(key: String) = key == selected || key in alsoSelected

  /** [tree], this view's [changesTree], has the selection. */
  fun selecting(tree: ProjectTree): ChangesView {
    fun key(id: Int) = tree.nodes[id]?.let { keyOf(tree, it) }
    return copy(
      selected = tree.selected?.let(::key),
      alsoSelected = tree.alsoSelected.mapNotNull(::key).toSet(),
      anchor = tree.anchor?.let(::key),
    )
  }

  /** The groups [closing] close: each takes the place of its selected files, as in `JTree`. */
  fun selectionClosing(closing: Collection<String>): ChangesView {
    val groups = closing.flatMap { id -> filesOf(id).orEmpty().map { it.key to id } }.toMap()
    val lead = selected?.let { groups[it] ?: it }
    return copy(
      selected = lead,
      alsoSelected = alsoSelected.map { groups[it] ?: it }.toSet() - setOfNotNull(lead),
      anchor = anchor?.let { groups[it] ?: it },
    )
  }

  /**
   * Of several selected rows those that went leave the selection, so they don't come back in it.
   */
  fun withoutGoneRows(): ChangesView {
    if (alsoSelected.isEmpty()) return this
    // A list without files has no row.
    val groups = (lists.map { it.id } + GROUP_UNVERSIONED).filter { !filesOf(it).isNullOrEmpty() }
    val rows = files.map { it.key } + groups
    val left = alsoSelected.intersect(rows.toSet())
    val lead = selected?.takeIf { it in rows } ?: left.firstOrNull()
    return copy(
      selected = lead,
      alsoSelected = left - setOfNotNull(lead),
      anchor = anchor?.takeIf { it in rows },
    )
  }

  /** The files of the group [key] (a list id or [GROUP_UNVERSIONED]); null: no such group. */
  fun filesOf(key: String?): List<ChangedFile>? =
    if (key == GROUP_UNVERSIONED) unversioned else lists.firstOrNull { it.id == key }?.changes

  /** The key of the row [node] of [tree], this view's [changesTree]. */
  fun keyOf(tree: ProjectTree, node: TreeNode): String? =
    if (node.parentId == null) node.path
    else filesOf(tree.nodes[node.parentId]?.path)?.firstOrNull { it.path == node.path }?.key
}

const val GROUP_UNVERSIONED = "unversioned"

/** What happened to a click on Commit that came before the backend had confirmed every tick. */
enum class CommitHold {
  WAITING,
  /** Dropped: the backend didn't confirm the ticks within [ChangesViewClient.TICK_WAIT_MS]. */
  NOT_CONFIRMED,
  /** Dropped: the panel changed meanwhile, so the click could land on another button. */
  PANEL_CHANGED,
}

/**
 * The backend's actions that take the ticks: the commit actions and executors, and those of the
 * changes list that read `VcsDataKeys.COMMIT_WORKFLOW_HANDLER` or the inclusion model
 * (`RollbackAction.getSelectedChanges`). An executor of a plugin has a button in the painted panel,
 * where every press waits.
 */
val TICK_ACTIONS =
  setOf(
    "ActivityView.CreatePatch",
    "ChangesView.CreatePatch",
    "ChangesView.Revert",
    "ChangesView.Shelve",
    "CheckinFiles",
    "CheckinProject",
    "Git.Commit.And.Push.Executor",
    "Hg.Commit.And.Push.Executor",
    "Vcs.RunCommitChecks",
  )

/**
 * The files' order in a list without folders, IntelliJ's `ChangesComparator` (flattened): by name,
 * then by path, where folders come before files. Example: `A2.java`, `a10.java`, `B.java src/a`,
 * `B.java`.
 *
 * shortcut: an unversioned folder counts as a file; it matters only beside a file of its name.
 */
private val FILE_ORDER =
  Comparator<ChangedFile> { first, second -> compareFileNames(first.name, second.name) }
    .then { first, second -> comparePaths(first.path, second.path) }

private val ChangedFile.name
  get() = path.substringAfterLast('/')

/** `HierarchicalFilePathComparator.NATURAL`: compares the first part in which the paths differ. */
private fun comparePaths(first: String, second: String): Int {
  val start = first.lastIndexOf('/', first.commonPrefixWith(second, true).length - 1) + 1
  val firstEnd = first.indexOf('/', start)
  val secondEnd = second.indexOf('/', start)
  if ((firstEnd < 0) != (secondEnd < 0)) return if (firstEnd < 0) 1 else -1
  return compareFileNames(
    first.substring(start, if (firstEnd < 0) first.length else firstEnd),
    second.substring(start, if (secondEnd < 0) second.length else secondEnd),
  )
}

/**
 * `getChangeLists` JSON: `[{"name": "Changes", "id": "…", "isDefault": true, "changes": […]}]`. The
 * default list comes first, the others by name (`ChangesBrowserChangeListNode`), and the files in
 * [FILE_ORDER]: the backend sends them in no order.
 */
fun parseChangeLists(json: JsonElement): List<ChangeListGroup> =
  json.jsonArray
    .map { element ->
      val list = element.jsonObject
      val id = list.text("id")
      ChangeListGroup(
        id = id,
        name = list.text("name"),
        isDefault = (list["isDefault"] as? JsonPrimitive)?.content == "true",
        changes =
          list
            .getValue("changes")
            .jsonArray
            .map { changeOf(it.jsonObject, id) }
            .sortedWith(FILE_ORDER),
      )
    }
    .sortedWith(
      compareByDescending(ChangeListGroup::isDefault).then { first, second ->
        compareFileNames(first.name, second.name)
      },
    )

/**
 * One `ChangeDto`: `{"type": "…ChangelistChangeDto", "beforeRevision": {"revisionString": "a1b2",
 * "filePath": {"path": "/p/Main.java", …}}, "afterRevision": {…}, "fileStatusId": "MODIFIED"}`. Its
 * id for the commit, as IntelliJ's `ChangeId.getId`: Git's `ChangelistChangeDto` gives
 * `ChangeListChangeId(changeListId, filePath)`, a `PlainChangeDto` gives
 * `NonChangeListChangeId(filePath, beforeRevision, afterRevision)`.
 */
private fun changeOf(change: JsonObject, listId: String): ChangedFile {
  val before = change["beforeRevision"] as? JsonObject
  val after = change["afterRevision"] as? JsonObject
  val filePath =
    requireNotNull((after ?: before)?.get("filePath")?.jsonObject) {
      "Change without a revision: $change"
    }
  val path = filePath.text("path")
  val changeId =
    if (change.text("type").endsWith("ChangelistChangeDto"))
      buildJsonObject {
        put("type", "$RPC_PACKAGE.ChangeListChangeId")
        put("changeListId", listId)
        put("filePath", path)
      }
    else
      buildJsonObject {
        put("type", "$RPC_PACKAGE.NonChangeListChangeId")
        put("filePath", path)
        put("beforeRevision", before?.text("revisionString"))
        put("afterRevision", after?.text("revisionString"))
      }
  return ChangedFile(
    path,
    change.text("fileStatusId"),
    buildJsonObject {
      put("type", "$RPC_PACKAGE.InclusionDto.Change")
      put("changeId", changeId)
    },
    buildJsonObject {
      put("filePath", filePath)
      put("changeId", changeId)
    },
  )
}

/**
 * `getUnversionedFiles` JSON: `[{"virtualFileId": …, "path": "/p/a.txt", "isDirectory": false}]`,
 * in [FILE_ORDER].
 */
fun parseUnversioned(json: JsonElement): List<ChangedFile> =
  json.jsonArray
    .map { element ->
      val file = element.jsonObject
      ChangedFile(
        file.text("path"),
        "UNKNOWN",
        buildJsonObject {
          put("type", "$RPC_PACKAGE.InclusionDto.File")
          put("path", file)
        },
        buildJsonObject {
          put("filePath", file)
          put("changeId", JsonNull)
        },
      )
    }
    .sortedWith(FILE_ORDER)

/**
 * The [ChangedFile.key]s of an `InclusionChanged` event's `inclusionState`: of a `Change` item's
 * `changeId`, and a `File` item's `path.path`.
 */
fun includedKeys(event: JsonObject): Set<String> =
  event.getValue("inclusionState").jsonArray.mapTo(mutableSetOf()) { element ->
    val item = element.jsonObject
    (item["changeId"] as? JsonObject)?.let { fileKey(it, it.text("filePath")) }
      ?: item.getValue("path").jsonObject.text("path")
  }

/**
 * One `LocalRange`, `{"line1": 46, …, "changelistId": "list-1", "exclusion": {"type":
 * "com.intellij.openapi.vcs.ex.RangeExclusionState.Included"}}`, counted as
 * `RangeExclusionState.countAffectedVisibleChanges` does: a range is one change, and one that is
 * ticked by the line (`Partial`) counts its lines; `includedDeletions` and `includedAdditions` are
 * bit sets in Base64.
 */
private fun tickedChangesOf(range: JsonObject): TickedChanges {
  val exclusion = range.getValue("exclusion").jsonObject
  val type = exclusion.text("type")
  fun bits(key: String) = Base64.decode(exclusion.text(key)).sumOf { it.toUByte().countOneBits() }
  val (included, all) =
    when (type.substringAfterLast('.')) {
      "Included" -> 1 to 1
      "Excluded" -> 0 to 1
      "Partial" ->
        bits("includedDeletions") + bits("includedAdditions") to
          exclusion.text("deletionsCount").toInt() + exclusion.text("additionsCount").toInt()
      else -> throw IllegalArgumentException("Unknown exclusion $type")
    }
  return TickedChanges(range.text("changelistId"), included, all)
}

/**
 * [ticked] after a `PartialChangesEvent`, as JetBrains Client's `PartialChangesHolder` keeps it.
 */
fun tickedAfter(
  ticked: Map<String, List<TickedChanges>>,
  event: JsonObject,
): Map<String, List<TickedChanges>> {
  val path = event.getValue("file").jsonObject.text("path")
  val type = event.text("type")
  return when {
    type.endsWith("TrackerRemoved") -> ticked - path
    type.endsWith("RangesUpdated") ->
      ticked + (path to event.getValue("ranges").jsonArray.map { tickedChangesOf(it.jsonObject) })
    else -> throw IllegalArgumentException("Unknown event $type")
  }
}

/**
 * How [file] in the change list [listId] is ticked, as
 * `ChangesViewDelegatingInclusionModel.getInclusionState`: by its changes when the backend follows
 * them, e.g. half ticked with 1 of 2, else by [ChangesView.included].
 */
private fun ChangesView.tickOf(file: ChangedFile, listId: String): ToggleableState {
  val changes = ticked[file.path]?.filter { it.listId == listId }
  val included = changes?.sumOf { it.included }
  return when {
    // An unversioned file has no changes to tick one by one.
    changes == null || listId == GROUP_UNVERSIONED ->
      if (file.key in this.included) ToggleableState.On else ToggleableState.Off
    included == 0 -> ToggleableState.Off
    included == changes.sumOf { it.all } -> ToggleableState.On
    else -> ToggleableState.Indeterminate
  }
}

/**
 * `1 of 2 changes` for a half ticked file, else null (`PartialCommitChangeNodeDecorator`, which
 * counts the file's changes of every list in the second number).
 */
private fun ChangesView.tickedText(file: ChangedFile, listId: String): String? {
  val changes = ticked[file.path] ?: return null
  val included = changes.filter { it.listId == listId }.sumOf { it.included }
  val all = changes.sumOf { it.all }
  return if (included == 0 || included == all) null
  else IdeateBundle.message("changes.ticked.of", included, all)
}

private fun JsonObject.text(key: String): String =
  requireNotNull((get(key) as? JsonPrimitive)?.contentOrNull) { "No $key in $this" }

private fun filesText(count: Int) = if (count == 1) "  1 file" else "  $count files"

/**
 * The rows of [view], as JetBrains Client draws them with no grouping: one group per change list
 * that has changes, e.g. `Changes 1 file`, then `Unversioned Files 6 files` (closed until opened);
 * a file row is its name in its status colour and its folder relative to [projectRoot] in grey,
 * e.g. `Main.java src/demo`. [iconOf] gives a file's icon path. Group ids are 1, 2, …; a file's id
 * is its group's times 10 000 plus its place.
 */
fun changesTree(view: ChangesView, projectRoot: String?, iconOf: (String) -> String): ProjectTree {
  val nodes = linkedMapOf<Int, TreeNode>()
  val expanded = mutableSetOf<Int>()
  val ids = mutableMapOf<String, Int>()
  val groups =
    view.lists.filter { it.changes.isNotEmpty() } +
      listOfNotNull(
        view.unversioned
          .takeIf { it.isNotEmpty() }
          ?.let {
            ChangeListGroup(
              GROUP_UNVERSIONED,
              IdeateBundle.message("changes.unversioned.files"),
              false,
              it,
            )
          },
      )
  groups.forEachIndexed { index, group ->
    val key = group.id
    val files = group.changes
    val groupId = index + 1
    val ticks = files.map { view.tickOf(it, key) }
    nodes[groupId] =
      TreeNode(
        id = groupId,
        parentId = null,
        fragments =
          listOf(
            // The default change list's name is bold (ChangesBrowserChangeListNode.render).
            TextFragment(group.name, if (group.isDefault) 1 else 0, null),
            TextFragment(filesText(files.size), 0, null, secondary = true),
          ),
        iconPaths = emptyList(),
        hasChildren = true,
        isDirectory = true,
        path = key,
        sortKey = groupId,
        checked = ticks.all { it == ToggleableState.On },
        partlyChecked =
          ticks.any { it != ToggleableState.Off } && ticks.any { it != ToggleableState.On },
      )
    ids[key] = groupId
    val open = if (key == GROUP_UNVERSIONED) view.expandedUnversioned else key !in view.collapsed
    if (open) expanded += groupId
    files.forEachIndexed { place, file ->
      val id = groupId * 10_000 + place
      nodes[id] =
        TreeNode(
          id = id,
          parentId = groupId,
          fragments =
            listOfNotNull(
              TextFragment(file.path.substringAfterLast('/'), 0, null),
              folderOf(file.path, projectRoot)?.let {
                TextFragment("  $it", 0, null, secondary = true)
              },
              // Grey italic (SimpleTextAttributes.GRAY_ITALIC_ATTRIBUTES).
              view.tickedText(file, key)?.let { TextFragment("  $it", 2, null, secondary = true) },
            ),
          iconPaths = listOf(iconOf(file.path)),
          hasChildren = false,
          isDirectory = false,
          path = file.path,
          sortKey = place,
          fileStatus = file.fileStatus,
          checked = ticks[place] == ToggleableState.On,
          partlyChecked = ticks[place] == ToggleableState.Indeterminate,
        )
      if (open) ids[file.key] = id
    }
  }
  return ProjectTree(
    nodes,
    expanded,
    view.selected?.let(ids::get),
    view.alsoSelected.mapNotNull(ids::get).toSet(),
    view.anchor?.let(ids::get),
  )
}

/**
 * The selected rows as JetBrains Client's `ChangesViewSelection`, which it sends with every action
 * as the custom data `VcsTransferableDataKeys.CHANGES_VIEW_SELECTION`; the backend's
 * `VcsBackendTransferableKeysRule` turns it into `CHANGES`, `CHANGE_LISTS`, `FILE_PATHS`, ….
 *
 * |Selected row       |selectedChangeListsIds|selectedPaths (exactlySelected)|leadSelection          |
 * |-------------------|----------------------|-------------------------------|-----------------------|
 * |`Main.java`        |`[]`                  |Main.java (true)               |Main.java's FilePathDto|
 * |the `Changes` list |`["<list id>"]`       |its files (false)              |null                   |
 * |`Unversioned Files`|`[]`                  |its files (false)              |null                   |
 * |none               |`[]`                  |`[]`                           |null                   |
 *
 * Several rows: all their lists and files, a file once; the lead is the row the arrow keys go on
 * from.
 */
fun changesViewSelection(view: ChangesView): JsonObject {
  val lead = view.files.firstOrNull { it.key == view.selected }
  return buildJsonObject {
    put(
      "selectedChangeListsIds",
      buildJsonArray {
        view.lists.filter { view.isSelected(it.id) }.forEach { add(JsonPrimitive(it.id)) }
      },
    )
    put(
      "selectedPaths",
      buildJsonArray {
        for (file in view.selectedFiles) add(
          buildJsonObject {
            put("selectionPath", file.treePath)
            put("exactlySelected", view.isSelected(file.key))
          },
        )
      },
    )
    put("leadSelection", lead?.treePath?.get("filePath") ?: JsonNull)
  }
}

/**
 * What the backend's diff preview shows for the selected row of [view], as JetBrains Client's
 * `ChangesViewDiffableSelectionHelper` sends it (`ChangesViewDiffableSelection`), or null when no
 * file is selected. With `A.java`, `B.java` in `Changes` and `c.txt` unversioned:
 *
 * | Selected row | selectedChange         | previousChange | nextChange | counter |
 * |--------------|------------------------|----------------|------------|---------|
 * | `B.java`     | B.java                 | A.java         | c.txt      | 2 of 2  |
 * | `Changes`    | [current], else A.java | null           | B.java     | 1 of 2  |
 *
 * [current] is the [ChangedFile.key] the preview shows now: a selection that holds it keeps it.
 * Several selected files are walked and counted among themselves, as a group's.
 */
fun diffableSelection(view: ChangesView, current: String?): JsonObject? {
  val groups = view.lists.map { it.changes } + listOf(view.unversioned)
  val selected = view.selectedFiles
  val shown = selected.firstOrNull { it.key == current } ?: selected.firstOrNull() ?: return null
  val walked = if (selected.size > 1) selected else groups.flatten()
  val place = walked.indexOf(shown)
  val group = if (selected.size > 1) selected else groups.first { shown in it }
  return buildJsonObject {
    put("selectedChange", shown.treePath)
    put("previousChange", walked.getOrNull(place - 1)?.treePath ?: JsonNull)
    put("nextChange", walked.getOrNull(place + 1)?.treePath ?: JsonNull)
    put("selectedIndex", group.indexOf(shown))
    put("changesCount", group.size)
  }
}

/** `src/demo` for `/p/src/demo/Main.java` under `/p`; null for a file at the root. */
internal fun folderOf(path: String, projectRoot: String?): String? {
  val parent = path.substringBeforeLast('/', "")
  val root = projectRoot?.trimEnd('/')
  return when {
    root == null -> parent
    parent == root -> null
    parent.startsWith("$root/") -> parent.removePrefix("$root/")
    else -> parent
  }
}

/**
 * The tick boxes over the diff's sides that were clicked and have no answer yet. Such a click has
 * none of its own; the box changes its icon. A second click before that does nothing: after two the
 * icon would be the one it was, and nothing would tell when the backend had both.
 */
internal class TickLocks {
  private val waiting = mutableMapOf<String, () -> Unit>()

  /** Runs [send] and calls [answered] at [unlock]; at once, without [send], while [key] waits. */
  fun click(key: String, answered: () -> Unit, send: () -> Unit) {
    if (key in waiting) return answered()
    waiting[key] = answered
    send()
  }

  /** The box [key] changed or is gone; with [click], only if it still waits for that one. */
  fun unlock(key: String, click: (() -> Unit)? = waiting[key]) {
    if (click != null && waiting[key] === click) waiting.remove(key)?.invoke()
  }
}

/** The backend's side of the Commit window's list; `SearchKernel` in the app. */
interface ChangesBackend {
  fun changeLists(onLists: (JsonElement) -> Unit): Job

  fun unversionedFiles(onFiles: (JsonElement) -> Unit): Job

  fun changesViewEvents(onEvent: (JsonElement) -> Unit): Job

  fun partialChanges(onEvent: (JsonElement) -> Unit): Job

  fun notifyRefreshPerformed(refreshCounter: Int): Job

  fun synchronizeInclusion(): Job

  fun changesDiffSelections(selections: Flow<JsonElement>): Job

  fun performChangesDiff(selection: JsonElement): Job

  fun setIncluded(items: JsonElement, included: Boolean): Job

  fun notifyInclusionUpdateApplied(): Job
}

/**
 * The Commit window's changes list, fed by `ChangeListsApi` and `ChangesViewApi` over [kernel]
 * while it shows ([open] / [close]); [publish] gets the view after every change.
 *
 * ponytail: `canExcludeFromCommit` is not handled; every row has its check box.
 */
class ChangesViewClient(
  private val kernel: ChangesBackend,
  private val publish: (ChangesView) -> Unit,
  private val log: (String) -> Unit,
  /** The selected row changed: the toolbar's actions are asked again for the new selection. */
  private val selectionChanged: () -> Unit = {},
  /** Runs an action after so many milliseconds. */
  private val later: (delayMillis: Long, action: () -> Unit) -> Unit = { _, _ -> },
) {
  @Volatile private var view = ChangesView()

  /** The ticks without an answer: the list's calls ([Job]), and any object for one in a diff. */
  private val openTicks = mutableSetOf<Any>()

  /** The input that waits for the ticks, in order; see [hold]. */
  private val held = mutableListOf<() -> Unit>()
  private var heldPlace: () -> Any? = { null }
  private var placeAtHold: Any? = null
  private var holdCount = 0
  private var ignoresInput = false
  private var jobs: List<Job> = emptyList()
  private val loggedFlows = mutableSetOf<String>()

  /** The [ChangedFile.key] the diff preview shows, see [diffableSelection]. */
  private var previewed: String? = null
  private val diffSelection = MutableStateFlow<JsonElement>(JsonNull)

  @Synchronized
  fun open() {
    if (jobs.isNotEmpty()) return
    view = view.copy(ticked = emptyMap())
    jobs =
      listOf(
        kernel.changeLists(
          guarded("getChangeLists") { json ->
            update { it.copy(lists = parseChangeLists(json)).withoutGoneRows() }
            kernel.synchronizeInclusion()
          },
        ),
        kernel.unversionedFiles(
          guarded("getUnversionedFiles") { json ->
            update { it.copy(unversioned = parseUnversioned(json)).withoutGoneRows() }
            kernel.synchronizeInclusion()
          },
        ),
        kernel.partialChanges(
          guarded("partialChanges") { json ->
            update { it.copy(ticked = tickedAfter(it.ticked, json.jsonObject)) }
          },
        ),
        kernel.changesViewEvents(
          guarded("getBackendChangesViewEvents") { json -> onEvent(json.jsonObject) },
        ),
        kernel.changesDiffSelections(diffSelection),
      )
  }

  @Synchronized
  fun close() {
    jobs.forEach(Job::cancel)
    jobs = emptyList()
    // Nothing tells the confirmed ticks any more; the next [open] gets them all again.
    drop(null)
    view = view.copy(included = view.confirmed)
  }

  /**
   * Keeps [step], a part of a click or an action that may commit, until the backend has confirmed
   * every tick; false when there is nothing to wait for and the caller runs it. JetBrains Client
   * has no such wait: its ticks and its clicks also take different connections, and on a slow one a
   * file unticked just before Commit was committed (issue 709).
   *
   * Only a step that [starts] a click or an action begins the wait. While it lasts, the rest of
   * that click is kept too, a second click is ignored and one that [cancels] drops the first.
   * [place] tells where the click lands; if that changes, the click is dropped.
   */
  @Synchronized
  fun hold(
    step: () -> Unit,
    starts: Boolean = true,
    cancels: Boolean = false,
    place: () -> Any? = { null },
  ): Boolean {
    when {
      held.isEmpty() -> {
        if (!starts || isSettled()) return false
        log("Changes view: a commit waits for ${openTicks.size} ticks")
        held += step
        heldPlace = place
        placeAtHold = place()
        ignoresInput = false
        val hold = ++holdCount
        update { it.copy(commitHold = CommitHold.WAITING) }
        later(TICK_WAIT_MS) { giveUp(hold) }
      }
      cancels -> cancelHold()
      starts -> ignoresInput = true
      !ignoresInput -> held += step
    }
    return true
  }

  /** The user no longer wants the commit that waits. */
  @Synchronized fun cancelHold() = drop(null)

  /** A tick made in a diff: call the result once it is answered. Null: the ticks are locked. */
  @Synchronized
  fun openTick(): (() -> Unit)? {
    if (held.isNotEmpty()) return null
    val tick = Any()
    openTicks += tick
    update { it.copy(commitHold = null) }
    return { answered(tick) }
  }

  @Synchronized
  private fun answered(tick: Any) {
    openTicks -= tick
    releaseIfSettled()
  }

  private fun isSettled() = openTicks.isEmpty() && view.included == view.confirmed

  private fun releaseIfSettled() {
    if (held.isEmpty() || !isSettled()) return
    if (heldPlace() != placeAtHold) return drop(CommitHold.PANEL_CHANGED)
    val steps = held.toList()
    drop(null)
    steps.forEach { it() }
  }

  @Synchronized
  private fun giveUp(hold: Int) {
    if (held.isEmpty() || hold != holdCount) return
    log("Changes view: the ticks are not confirmed; nothing committed")
    // A tick in a diff goes the same way as the next click, so it can't be overtaken; the list's
    // calls stay open until they end.
    openTicks.removeAll { it !is Job }
    drop(CommitHold.NOT_CONFIRMED)
    update { it.copy(included = it.confirmed) }
  }

  private fun drop(reason: CommitHold?) {
    held.clear()
    if (view.commitHold != reason) update { it.copy(commitHold = reason) }
  }

  private fun onEvent(event: JsonObject) {
    val type = (event["type"] as? JsonPrimitive)?.content.orEmpty()
    when {
      type.endsWith("InclusionChanged") -> {
        val confirmed = includedKeys(event)
        update { it.copy(included = confirmed, confirmed = confirmed) }
        kernel.notifyInclusionUpdateApplied()
        settle()
      }
      type.endsWith("RefreshRequested") -> {
        val counter =
          requireNotNull((event["refreshCounter"] as? JsonPrimitive)?.intOrNull) {
            "RefreshRequested without a counter: $event"
          }
        // As CommitChangesViewWithToolbarPanel.refreshView: every refresh ends with it.
        kernel.synchronizeInclusion()
        kernel.notifyRefreshPerformed(counter)
      }
      // `{"path": {"filePath": {"path": "/p/src/Main.java", …}, "changeId": …}}`: the backend asks
      // for that row to be selected (e.g. Commit File… from the editor, or the preview's Compare
      // Next File); its group opens. Among several selected files only the preview moves
      // (`ChangesViewDiffableSelectionHelper.moveWithinExplicitSelection`).
      type.endsWith("SelectPath") -> {
        val treePath =
          requireNotNull(event["path"] as? JsonObject) { "SelectPath without a path: $event" }
        val key = fileKey(treePath)
        val group = view.selectedFiles.map { it.key }
        if (group.size > 1 && key in group) preview(key) else select(key)
      }
      else -> log("Changes view: event not handled: ${event.toString().take(300)}")
    }
  }

  @Synchronized private fun settle() = releaseIfSettled()

  /**
   * Checks or unchecks the files of [keys] for the commit: one file, or a group's files. Does
   * nothing while a commit waits for the ticks.
   */
  @Synchronized
  fun setIncluded(keys: Collection<String>, included: Boolean) {
    if (held.isNotEmpty()) return log("Changes view: a commit waits; the ticks are locked")
    val files = view.files.filter { it.key in keys }
    log(
      "Changes view: ${if (included) "include" else "exclude"} ${files.size} of ${keys.size} files",
    )
    if (files.isEmpty()) return
    update {
      it.copy(
        included = if (included) it.included + keys else it.included - keys.toSet(),
        commitHold = null,
      )
    }
    val call = kernel.setIncluded(buildJsonArray { files.forEach { add(it.inclusion) } }, included)
    openTicks += call
    call.invokeOnCompletion { answered(call) }
  }

  /** The [ChangedFile.key]s of the group [key] (a list id or [GROUP_UNVERSIONED]). */
  fun groupKeys(key: String): List<String> = view.filesOf(key).orEmpty().map { it.key }

  /**
   * Selects the row of [key], a file's [ChangedFile.key] or a group's key, opening the group a file
   * is in so the row shows.
   */
  fun select(key: String) {
    update { current ->
      val unversioned = current.unversioned.any { it.key == key }
      val list = current.lists.firstOrNull { list -> list.changes.any { it.key == key } }
      current.copy(
        selected = key,
        alsoSelected = emptySet(),
        anchor = null,
        expandedUnversioned = current.expandedUnversioned || unversioned,
        collapsed = list?.let { current.collapsed - it.id } ?: current.collapsed,
      )
    }
    selectionChanged()
  }

  /** Selects the rows that [tree], this view's [changesTree], has selected. */
  fun selectRows(tree: ProjectTree) {
    update { it.selecting(tree) }
    selectionChanged()
  }

  /**
   * Space (`ChangesTree.MyToggleSelectionAction`): the files of the selected rows, or all without
   * one, are ticked; when all are already, they are unticked.
   */
  @Synchronized
  fun toggleIncluded() {
    val files =
      if (view.selected == null && view.alsoSelected.isEmpty()) view.files else view.selectedFiles
    if (files.isEmpty()) return
    val isTicked = files.all { file ->
      val list = view.lists.firstOrNull { file in it.changes }?.id ?: GROUP_UNVERSIONED
      view.tickOf(file, list) == ToggleableState.On
    }
    setIncluded(files.map { it.key }, !isTicked)
  }

  @Synchronized
  private fun preview(key: String) {
    previewed = key
    updateDiffSelection()
  }

  private fun updateDiffSelection() {
    val selection = diffableSelection(view, previewed)
    previewed = selection?.getValue("selectedChange")?.jsonObject?.let(::fileKey)
    diffSelection.value = selection ?: JsonNull
  }

  /** Shows the diff preview of the selected file, as a double click or Enter on it. */
  fun showDiff() {
    val selection = diffSelection.value
    if (selection == JsonNull) return log("Changes view: no file selected; no diff")
    kernel.performChangesDiff(selection)
  }

  /** The selection as `ChangesViewSelection` JSON text, see [changesViewSelection]. */
  fun selectionJson(): String = changesViewSelection(view).toString()

  /** The toolbar's Expand All: every group open, as IntelliJ's `TreeExpander` on this tree. */
  fun expandAll() = update { it.copy(collapsed = emptySet(), expandedUnversioned = true) }

  /** The toolbar's Collapse All: every group closed. */
  fun collapseAll() = fold { current ->
    val lists = current.lists.map { it.id }
    current
      .selectionClosing(lists + GROUP_UNVERSIONED)
      .copy(collapsed = lists.toSet(), expandedUnversioned = false)
  }

  fun toggleGroup(key: String) = fold {
    val isOpen = if (key == GROUP_UNVERSIONED) it.expandedUnversioned else key !in it.collapsed
    val view = if (isOpen) it.selectionClosing(listOf(key)) else it
    if (key == GROUP_UNVERSIONED) view.copy(expandedUnversioned = !isOpen)
    else view.copy(collapsed = if (isOpen) view.collapsed + key else view.collapsed - key)
  }

  @Synchronized
  private fun fold(change: (ChangesView) -> ChangesView) {
    val before = view
    update(change)
    if (view.selected != before.selected || view.alsoSelected != before.alsoSelected)
      selectionChanged()
  }

  @Synchronized
  private fun update(change: (ChangesView) -> ChangesView) {
    view = change(view)
    updateDiffSelection()
    publish(view)
  }

  /**
   * [handle] for the kernel flow [flow], logging the first value. A value it can't read (a
   * `requireNotNull` in [parseChangeLists] or [onEvent], a non-object event) is logged as
   * `ChangesView getChangeLists: No id in {…}` and skipped, so the flow keeps collecting; left to
   * throw, it would end the collection ([SearchKernel]'s `inKernel` only logs `Changes: …`).
   */
  private fun guarded(flow: String, handle: (JsonElement) -> Unit): (JsonElement) -> Unit =
    { json ->
      logFirst(flow, json)
      try {
        handle(json)
      } catch (failure: IllegalArgumentException) {
        log("ChangesView $flow: ${failure.message}")
      }
    }

  private fun logFirst(flow: String, json: JsonElement) {
    if (synchronized(loggedFlows) { loggedFlows.add(flow) })
      log("Changes view: first $flow: ${json.toString().take(2000)}")
  }

  companion object {
    /** How long a commit waits for the ticks before it is dropped. */
    const val TICK_WAIT_MS = 5_000L
  }
}
