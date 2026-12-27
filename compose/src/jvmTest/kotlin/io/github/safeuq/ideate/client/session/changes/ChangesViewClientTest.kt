package io.github.safeuq.ideate.client.session.changes

import io.github.safeuq.ideate.client.session.TreeNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val RPC = "com.intellij.platform.vcs.impl.shared.rpc"

class ChangesViewClientTest {
  private val lists =
    Json.parseToJsonElement(
      """[{"name": "Changes", "comment": null, "id": "list-1", "isDefault": true, "changes": [
        {"type": "$RPC.ChangelistChangeDto",
         "beforeRevision": {"revisionString": "a1b2", "filePath":
           {"virtualFileId": null, "path": "/p/src/demo/Main.java", "isDirectory": false}},
         "afterRevision": {"revisionString": "a1b2", "filePath":
           {"virtualFileId": null, "path": "/p/src/demo/Main.java", "isDirectory": false}},
         "fileStatusId": "MODIFIED"}]},
       {"name": "Empty", "comment": null, "id": "list-2", "isDefault": false, "changes": []}]""",
    )

  private val unversioned =
    Json.parseToJsonElement(
      """[{"virtualFileId": null, "path": "/p/a.txt", "isDirectory": false},
          {"virtualFileId": null, "path": "/p/notes/b.txt", "isDirectory": false}]""",
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/173
   *
   * Parses achange list with one git change.
   */
  @Test
  fun parsesAChangeListWithOneGitChange() {
    val parsed = parseChangeLists(lists)
    assertEquals(listOf("Changes", "Empty"), parsed.map { it.name })
    val change = parsed.first().changes.single()
    assertEquals("/p/src/demo/Main.java", change.path)
    assertEquals("MODIFIED", change.fileStatus)
    assertEquals(
      Json.parseToJsonElement(
        """{"type": "$RPC.InclusionDto.Change", "changeId":
          {"type": "$RPC.ChangeListChangeId", "changeListId": "list-1",
           "filePath": "/p/src/demo/Main.java"}}""",
      ),
      change.inclusion,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/173
   *
   * Parses unversioned files.
   */
  @Test
  fun parsesUnversionedFiles() {
    val parsed = parseUnversioned(unversioned)
    assertEquals(listOf("/p/a.txt", "/p/notes/b.txt"), parsed.map { it.path })
    assertEquals("$RPC.InclusionDto.File", parsed.first().inclusion["type"]!!.toString().trim('"'))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/173
   *
   * Reads inclusion changed.
   */
  @Test
  fun readsInclusionChanged() {
    val event =
      Json.parseToJsonElement(
          """{"type": "$RPC.BackendChangesViewEvent.InclusionChanged", "inclusionState": [
            {"type": "$RPC.InclusionDto.Change", "changeId":
              {"type": "$RPC.ChangeListChangeId", "changeListId": "list-1", "filePath": "/p/M.java"}},
            {"type": "$RPC.InclusionDto.File", "path":
              {"virtualFileId": null, "path": "/p/a.txt", "isDirectory": false}}]}""",
        )
        .jsonObject
    assertEquals(setOf("list-1:/p/M.java", "/p/a.txt"), includedKeys(event))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/173
   *
   * Builds groups with counts and relative folders.
   */
  @Test
  fun buildsGroupsWithCountsAndRelativeFolders() {
    val view =
      ChangesView(
        lists = parseChangeLists(lists),
        unversioned = parseUnversioned(unversioned),
        included = setOf("list-1:/p/src/demo/Main.java"),
      )
    val tree = changesTree(view, "/p") { "icon.svg" }
    val groups = tree.children(null)
    assertEquals(
      listOf("Changes  1 file", "Unversioned Files  2 files"),
      groups.map { group -> group.fragments.joinToString("") { it.text } },
    )
    // Changes is open, Unversioned Files closed, as JetBrains Client shows them.
    assertEquals(setOf(groups[0].id), tree.expanded)
    assertEquals(listOf(true, false), groups.map { it.checked })
    val main = tree.children(groups[0].id).single()
    assertEquals(listOf("Main.java", "  src/demo"), main.fragments.map { it.text })
    assertEquals("MODIFIED", main.fileStatus)
    assertEquals(
      listOf(listOf("a.txt"), listOf("b.txt", "  notes")),
      tree.children(groups[1].id).map { row -> row.fragments.map { it.text } },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/198
   *
   * A group with some files ticked is partly checked and the selected path is the selected row.
   */
  @Test
  fun aGroupWithSomeFilesTickedIsPartlyCheckedAndTheSelectedPathIsTheSelectedRow() {
    val view =
      ChangesView(
        lists = parseChangeLists(lists),
        unversioned = parseUnversioned(unversioned),
        included = setOf("/p/notes/b.txt"),
        expandedUnversioned = true,
        selected = "/p/notes/b.txt",
      )
    val tree = changesTree(view, "/p") { "icon.svg" }
    val unversionedGroup = tree.children(null)[1]
    assertEquals(false, unversionedGroup.checked)
    assertEquals(true, unversionedGroup.partlyChecked)
    assertEquals(false, tree.children(null)[0].partlyChecked)
    assertEquals("/p/notes/b.txt", tree.nodes[tree.selected]?.path)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/199
   *
   * The selection is sent as jet brains clients changes view selection.
   */
  @Test
  fun theSelectionIsSentAsJetBrainsClientsChangesViewSelection() {
    val base =
      ChangesView(lists = parseChangeLists(lists), unversioned = parseUnversioned(unversioned))
    val mainPath =
      """{"virtualFileId": null, "path": "/p/src/demo/Main.java", "isDirectory": false}"""
    assertEquals(
      Json.parseToJsonElement(
        """{"selectedChangeListsIds": [], "selectedPaths": [{"selectionPath": {"filePath": $mainPath,
          "changeId": {"type": "$RPC.ChangeListChangeId", "changeListId": "list-1",
          "filePath": "/p/src/demo/Main.java"}}, "exactlySelected": true}],
          "leadSelection": $mainPath}""",
      ),
      changesViewSelection(base.copy(selected = "list-1:/p/src/demo/Main.java")),
    )
    val list = changesViewSelection(base.copy(selected = "list-1"))
    assertEquals("[\"list-1\"]", list["selectedChangeListsIds"].toString())
    assertEquals(
      "false",
      list["selectedPaths"]!!.jsonArray.single().jsonObject["exactlySelected"].toString(),
    )
    assertEquals("null", list["leadSelection"].toString())
    val group = changesViewSelection(base.copy(selected = GROUP_UNVERSIONED))
    assertEquals(
      """{"virtualFileId":null,"path":"/p/a.txt","isDirectory":false}""",
      group["selectedPaths"]!!
        .jsonArray
        .first()
        .jsonObject["selectionPath"]!!
        .jsonObject["filePath"]
        .toString(),
    )
    assertEquals("[]", changesViewSelection(base)["selectedPaths"].toString())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/636
   *
   * The diff preview's file, its neighbours and its counter, as JetBrains Client sends them: a file
   * is walked through the whole list and counted in its group; a selected group is walked within
   * itself and keeps the file the preview shows.
   */
  @Test
  fun theDiffPreviewGetsTheSelectedFileAndItsNeighbours() {
    val view =
      ChangesView(lists = parseChangeLists(lists), unversioned = parseUnversioned(unversioned))
    fun shown(selected: String?, current: String? = null) =
      diffableSelection(view.copy(selected = selected), current)?.let { selection ->
        fun path(key: String) =
          (selection[key] as? JsonObject)
            ?.getValue("filePath")
            ?.jsonObject
            ?.getValue("path")
            ?.jsonPrimitive
            ?.content
        listOf(
          path("selectedChange"),
          path("previousChange"),
          path("nextChange"),
          "${selection["selectedIndex"]} of ${selection["changesCount"]}",
        )
      }
    val main = "/p/src/demo/Main.java"
    assertEquals(listOf(main, null, "/p/a.txt", "0 of 1"), shown("list-1:$main"))
    assertEquals(listOf("/p/a.txt", main, "/p/notes/b.txt", "0 of 2"), shown("/p/a.txt"))
    assertEquals(listOf("/p/a.txt", null, "/p/notes/b.txt", "0 of 2"), shown(GROUP_UNVERSIONED))
    assertEquals(
      listOf("/p/notes/b.txt", "/p/a.txt", null, "1 of 2"),
      shown(GROUP_UNVERSIONED, current = "/p/notes/b.txt"),
    )
    assertEquals(null, shown(null), "nothing selected")
    assertEquals(null, shown("list-2"), "an empty change list")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/639
   *
   * Files are sorted by name, numbers by value, then by path with folders before files; the default
   * list comes first and the others by name. The backend sends them in any order.
   */
  @Test
  fun filesAndListsAreSortedAsIntelliJsChangesTreeSortsThem() {
    fun path(path: String) = """{"virtualFileId": null, "path": "$path", "isDirectory": false}"""
    fun list(name: String, isDefault: Boolean, vararg paths: String) =
      """{"name": "$name", "id": "$name", "isDefault": $isDefault, "changes": [${paths.joinToString {
        """{"type": "$RPC.ChangelistChangeDto", "beforeRevision": null, "afterRevision":
          {"revisionString": "", "filePath": ${path(it)}}, "fileStatusId": "MODIFIED"}"""
      }}]}"""
    val sorted = listOf("/p/a2.java", "/p/A10.java", "/p/a/x/B.java", "/p/b/B.java", "/p/B.java")
    val parsed =
      parseChangeLists(
        Json.parseToJsonElement(
          "[${list("later", false)}, ${list("Early", false)}, " +
            "${list("Work", true, *sorted.reversed().toTypedArray())}]",
        ),
      )
    assertEquals(listOf("Work", "Early", "later"), parsed.map { it.name })
    assertEquals(sorted, parsed.first().changes.map { it.path })
    val files = sorted.reversed().joinToString(prefix = "[", postfix = "]") { path(it) }
    assertEquals(sorted, parseUnversioned(Json.parseToJsonElement(files)).map { it.path })
  }

  private fun ranges(vararg exclusions: String) =
    Json.parseToJsonElement(
        """{"type": "$RPC.PartialChangesEvent.RangesUpdated",
          "file": {"virtualFileId": null, "path": "/p/src/demo/Main.java", "isDirectory": false},
          "ranges": [${exclusions.joinToString { """{"line1": 1, "line2": 2, "vcsLine1": 1,
            "vcsLine2": 1, "changelistId": "list-1", "exclusion": $it}""" }}]}""",
      )
      .jsonObject

  private fun exclusion(name: String) =
    """{"type": "com.intellij.openapi.vcs.ex.RangeExclusionState.$name"}"""

  private fun mainRow(event: JsonObject, included: Set<String>): Pair<TreeNode, TreeNode> {
    val view =
      ChangesView(
        lists = parseChangeLists(lists),
        included = included,
        ticked = tickedAfter(emptyMap(), event),
      )
    val tree = changesTree(view, "/p") { "icon.svg" }
    val group = tree.children(null).first()
    return group to tree.children(group.id).single()
  }

  private fun textOf(selection: JsonObject, key: String) =
    (selection[key] as? JsonObject)
      ?.getValue("filePath")
      ?.jsonObject
      ?.getValue("path")
      ?.jsonPrimitive
      ?.content

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/935
   *
   * Several selected rows are sent with an action, a selected list's files once and in the list's
   * order; the lead is the row the arrow keys go on from.
   */
  @Test
  fun severalSelectedRowsAreAllSentWithAnAction() {
    val main = "list-1:$MAIN_PATH"
    val base =
      ChangesView(lists = parseChangeLists(lists), unversioned = parseUnversioned(unversioned))
    fun sent(view: ChangesView) =
      changesViewSelection(view).let { selection ->
        val rows =
          selection["selectedPaths"]!!.jsonArray.map { row ->
            val path = textOf(row.jsonObject, "selectionPath")
            "$path ${row.jsonObject["exactlySelected"]}"
          }
        val lead = (selection["leadSelection"] as? JsonObject)?.get("path")?.jsonPrimitive?.content
        Triple(selection["selectedChangeListsIds"].toString(), rows, lead)
      }
    assertEquals(
      Triple("[]", listOf("$MAIN_PATH true", "/p/notes/b.txt true"), MAIN_PATH),
      sent(base.copy(selected = main, alsoSelected = setOf("/p/notes/b.txt"))),
    )
    assertEquals(
      Triple("[\"list-1\"]", listOf("$MAIN_PATH true", "/p/a.txt true"), "/p/a.txt"),
      sent(base.copy(selected = "/p/a.txt", alsoSelected = setOf("list-1", main))),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/935
   *
   * Of several selected files the diff preview walks and counts only these, and keeps the one it
   * shows (`ChangesViewDiffableSelectionHelper`).
   */
  @Test
  fun theDiffPreviewStaysAmongSeveralSelectedFiles() {
    val view =
      ChangesView(
        lists = parseChangeLists(lists),
        unversioned = parseUnversioned(unversioned),
        selected = "/p/notes/b.txt",
        alsoSelected = setOf("list-1:$MAIN_PATH"),
      )
    fun shown(current: String?) =
      diffableSelection(view, current)!!.let { selection ->
        listOf("selectedChange", "previousChange", "nextChange").map { textOf(selection, it) } +
          "${selection["selectedIndex"]} of ${selection["changesCount"]}"
      }
    assertEquals(listOf(MAIN_PATH, null, "/p/notes/b.txt", "0 of 2"), shown(null))
    assertEquals(listOf("/p/notes/b.txt", MAIN_PATH, null, "1 of 2"), shown("/p/notes/b.txt"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/935
   *
   * Rows selected in the list are the view's, through a refresh too; a file that went leaves the
   * selection, a group that closes takes its files' place, and a plain click selects one row.
   */
  @Test
  fun severalRowsStaySelectedUntilTheyGo() {
    val window = CommitWindow()
    val main = "list-1:$MAIN_PATH"
    val first = lists.jsonArray[0]
    val second = Json.parseToJsonElement(first.toString().replace("list-1", "list-2"))
    val twoLists = JsonArray(listOf(first, second))
    window.backend.sendLists(twoLists)
    fun tree() = changesTree(window.view, "/p") { "icon.svg" }
    fun rowOf(key: String) =
      tree().let { tree -> tree.nodes.values.single { window.view.keyOf(tree, it) == key }.id }
    window.client.select(main)
    window.client.selectRows(tree().clicked(rowOf("list-2"), extend = true, toggle = false))
    assertEquals("list-2" to setOf(main), window.view.selected to window.view.alsoSelected)
    window.backend.sendLists(twoLists)
    assertEquals(setOf(rowOf(main), rowOf("list-2")), tree().selectedRows.toSet())
    assertEquals(rowOf(main), tree().anchor)

    window.client.toggleGroup("list-1")
    assertEquals("list-2" to setOf("list-1"), window.view.selected to window.view.alsoSelected)

    window.client.select(main)
    window.client.selectRows(tree().clicked(rowOf("list-2"), extend = false, toggle = true))
    // The first list is empty now: its row went too.
    window.client.selectRows(tree().clicked(rowOf("list-1"), extend = false, toggle = true))
    val emptied = JsonObject(first.jsonObject + ("changes" to JsonArray(emptyList())))
    window.backend.sendLists(JsonArray(listOf(emptied, second)))
    assertEquals("list-2" to emptySet(), window.view.selected to window.view.alsoSelected)

    window.backend.sendLists(twoLists)
    window.client.selectRows(tree().clicked(rowOf("list-1"), extend = false, toggle = true))
    window.client.select(main)
    assertEquals(main to emptySet(), window.view.selected to window.view.alsoSelected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/935
   *
   * Space ticks the files of all selected rows, and unticks them when all are ticked
   * (`ChangesTree.toggleChanges`).
   */
  @Test
  fun spaceTicksTheFilesOfAllSelectedRows() {
    val window = CommitWindow()
    val main = "list-1:$MAIN_PATH"
    val other = "list-1:/p/Other.java"
    window.backend.sendLists(
      Json.parseToJsonElement(
        lists.toString().let { json ->
          val change = lists.jsonArray[0].jsonObject["changes"]!!.jsonArray[0].toString()
          json.replace(change, "$change,${change.replace(MAIN_PATH, "/p/Other.java")}")
        },
      ),
    )
    window.client.select("list-1")
    // One of the two is ticked: both are then.
    window.client.toggleIncluded()
    assertEquals(setOf(main, other), window.view.included)
    window.client.toggleIncluded()
    assertEquals(emptySet(), window.view.included)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/704
   *
   * One of two changes ticked in the diff: the file and its list are half ticked and say so.
   */
  @Test
  fun aFileWithOneOfTwoChangesTickedIsHalfTicked() {
    val main = setOf("list-1:/p/src/demo/Main.java")
    val (group, half) = mainRow(ranges(exclusion("Included"), exclusion("Excluded")), main)
    assertEquals(false to true, half.checked to half.partlyChecked)
    assertEquals(false to true, group.checked to group.partlyChecked)
    assertEquals("Main.java  src/demo  1 of 2 changes", half.fragments.joinToString("") { it.text })
    val (_, none) = mainRow(ranges(exclusion("Excluded")), main)
    assertEquals(false to false, none.checked to none.partlyChecked)
    val (_, all) = mainRow(ranges(exclusion("Included")), emptySet())
    assertEquals(true to false, all.checked to all.partlyChecked)
    assertEquals("Main.java  src/demo", all.fragments.joinToString("") { it.text })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/704
   *
   * A change ticked by the line counts its lines: bits 0 and 2 of 3 added lines, none of 1 deleted.
   */
  @Test
  fun aChangeTickedByTheLineCountsItsLines() {
    val byLine =
      """{"type": "com.intellij.openapi.vcs.ex.RangeExclusionState.Partial", "deletionsCount": 1,
        "additionsCount": 3, "includedDeletions": "", "includedAdditions": "BQ=="}"""
    val ticked = tickedAfter(emptyMap(), ranges(byLine))
    assertEquals(listOf(TickedChanges("list-1", 2, 4)), ticked["/p/src/demo/Main.java"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/704
   *
   * A file with changes in two lists has two rows, each with its own tick and selection.
   */
  @Test
  fun aFileInTwoChangeListsIsTickedAndSelectedInOneOfThem() {
    val twoLists =
      Json.parseToJsonElement(
        lists.toString().let { json ->
          val first = Json.parseToJsonElement(json).jsonArray.first().toString()
          "[$first, ${first.replace("list-1", "list-2").replace("\"Changes\"", "\"Later\"")}]"
        },
      )
    val view = ChangesView(lists = parseChangeLists(twoLists))
    val untickedTree = changesTree(view, "/p") { "icon.svg" }
    val later = untickedTree.children(untickedTree.children(null)[1].id).single()
    val key = view.keyOf(untickedTree, later)!!
    val marked = view.copy(included = setOf(key), selected = key)
    val tree = changesTree(marked, "/p") { "icon.svg" }
    assertEquals(listOf(false, true), tree.children(null).map { it.checked })
    assertEquals(later.id, tree.selected)
    // Show Diff: Later's part, after the first list's.
    val shown = diffableSelection(marked, null)!!
    fun listOf(change: String) =
      shown[change]!!.jsonObject["changeId"]!!.jsonObject["changeListId"]!!.jsonPrimitive.content
    assertEquals("list-1" to "list-2", listOf("previousChange") to listOf("selectedChange"))
    // Rollback, Shelve and Move to Another Changelist: the selection sent with the action.
    assertEquals(
      "list-2",
      changesViewSelection(marked)["selectedPaths"]!!
        .jsonArray
        .single()
        .jsonObject["selectionPath"]!!
        .jsonObject["changeId"]!!
        .jsonObject["changeListId"]!!
        .jsonPrimitive
        .content,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/704
   *
   * The backend gets its change lists after each load and refresh, before the refresh is answered;
   * without them Commit ignores the ticks made in a diff.
   */
  @Test
  fun theBackendIsToldToSynchronizeTheTicksAfterEveryRefresh() {
    val backend = FakeBackend()
    ChangesViewClient(backend, publish = {}, log = {}).open()
    backend.sendLists(lists)
    assertEquals(listOf("synchronize"), backend.calls)
    backend.sendEvent(
      Json.parseToJsonElement(
        """{"type": "$RPC.BackendChangesViewEvent.RefreshRequested", "withDelay": false,
          "refreshCounter": 7}""",
      ),
    )
    assertEquals(listOf("synchronize", "synchronize", "refreshed 7"), backend.calls)
  }

  private class FakeBackend : ChangesBackend {
    val calls = mutableListOf<String>()
    val ticks = mutableListOf<CompletableJob>()
    lateinit var sendLists: (JsonElement) -> Unit
    lateinit var sendEvent: (JsonElement) -> Unit

    fun confirm(vararg keys: String) =
      sendEvent(
        Json.parseToJsonElement(
          """{"type": "$RPC.BackendChangesViewEvent.InclusionChanged", "inclusionState": [${keys.joinToString {
            """{"changeId": {"changeListId": "list-1", "filePath": "$it"}}"""
          }}]}""",
        ),
      )

    private fun call(name: String): Job = Job().also { calls += name }

    override fun changeLists(onLists: (JsonElement) -> Unit) = Job().also { sendLists = onLists }

    override fun unversionedFiles(onFiles: (JsonElement) -> Unit): Job = Job()

    override fun changesViewEvents(onEvent: (JsonElement) -> Unit) =
      Job().also { sendEvent = onEvent }

    override fun partialChanges(onEvent: (JsonElement) -> Unit): Job = Job()

    override fun notifyRefreshPerformed(refreshCounter: Int) = call("refreshed $refreshCounter")

    override fun synchronizeInclusion() = call("synchronize")

    override fun changesDiffSelections(selections: Flow<JsonElement>): Job = Job()

    override fun performChangesDiff(selection: JsonElement): Job = Job()

    override fun setIncluded(items: JsonElement, included: Boolean): Job =
      Job().also { ticks += it }

    override fun notifyInclusionUpdateApplied(): Job = Job()
  }

  /** The Commit window with Main.java ticked, and what a test sent to the backend's panel. */
  private inner class CommitWindow {
    val backend = FakeBackend()
    val sent = mutableListOf<String>()
    val timers = mutableListOf<() -> Unit>()
    var place = "480,300"
    lateinit var view: ChangesView
    val client =
      ChangesViewClient(
        backend,
        publish = { view = it },
        log = {},
        later = { _, action -> timers += action },
      )

    init {
      client.open()
      backend.sendLists(lists)
      backend.confirm(MAIN_PATH)
    }

    fun input(name: String, starts: Boolean = false, cancels: Boolean = false) {
      val send = { sent.add(name).let {} }
      if (!client.hold(send, starts, cancels) { place }) send()
    }

    fun click(name: String) {
      input("press $name", starts = true)
      input("release $name")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/709
   *
   * The file unticked just before Commit: the click goes only when the call has its answer and the
   * backend's own state is the one shown.
   */
  @Test
  fun commitWaitsForTheTicksTheBackendHasNotConfirmed() {
    val window = CommitWindow()
    window.click("Commit")
    assertEquals(listOf("press Commit", "release Commit"), window.sent, "all ticks confirmed")
    window.sent.clear()
    window.client.setIncluded(listOf(MAIN), false)
    window.input("move")
    window.click("Commit")
    assertEquals(listOf("move"), window.sent)
    assertEquals(CommitHold.WAITING, window.view.commitHold)
    window.backend.ticks.single().complete()
    assertEquals(listOf("move"), window.sent, "answered, but the state is not here")
    window.backend.confirm()
    assertEquals(listOf("move", "press Commit", "release Commit"), window.sent)
    assertEquals(null, window.view.commitHold)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/709
   *
   * Two clicks while Commit waits are one commit; ticks are locked; Escape drops the click.
   */
  @Test
  fun whileCommitWaitsASecondClickAndTicksDoNothing() {
    val window = CommitWindow()
    window.client.setIncluded(listOf(MAIN), false)
    window.click("Commit")
    window.click("Commit")
    window.client.setIncluded(listOf(MAIN), true)
    assertEquals(1, window.backend.ticks.size)
    assertEquals(null, window.client.openTick(), "a tick in a diff")
    window.backend.ticks.single().complete()
    window.backend.confirm()
    assertEquals(listOf("press Commit", "release Commit"), window.sent)

    window.sent.clear()
    window.client.setIncluded(listOf(MAIN), true)
    window.click("Commit")
    window.input("Escape", starts = true, cancels = true)
    window.backend.ticks.last().complete()
    window.backend.confirm(MAIN_PATH)
    assertEquals(emptyList<String>(), window.sent)
    assertEquals(null, window.view.commitHold)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/709
   *
   * A click is a point in the painted panel: when that changed, it could land on another button.
   */
  @Test
  fun aClickThatWaitedIsDroppedWhenThePanelChanged() {
    val window = CommitWindow()
    window.client.setIncluded(listOf(MAIN), false)
    window.click("Commit")
    window.place = "480,260"
    window.backend.ticks.single().complete()
    window.backend.confirm()
    assertEquals(emptyList<String>(), window.sent)
    assertEquals(CommitHold.PANEL_CHANGED, window.view.commitHold)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/709
   *
   * No answer in time: nothing is sent, also not later, and the list shows the backend's ticks. A
   * timer of an earlier wait ends nothing.
   */
  @Test
  fun withoutAnAnswerNothingIsCommittedAndTheBackendsTicksShow() {
    val window = CommitWindow()
    window.client.setIncluded(listOf(MAIN), false)
    window.click("Commit")
    window.client.cancelHold()
    window.click("Commit")
    window.timers.first()()
    assertEquals(CommitHold.WAITING, window.view.commitHold)
    window.timers.last()()
    assertEquals(CommitHold.NOT_CONFIRMED, window.view.commitHold)
    assertEquals(setOf(MAIN), window.view.included)
    window.backend.ticks.single().complete()
    window.backend.confirm()
    assertEquals(emptyList<String>(), window.sent)
    window.click("Commit")
    assertEquals(listOf("press Commit", "release Commit"), window.sent, "the next click goes")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/709
   *
   * A tick made in a diff is open until its answer; the box over a side is locked until then.
   */
  @Test
  fun commitWaitsForTicksMadeInADiffAndTheirBoxIsLocked() {
    val window = CommitWindow()
    val locks = TickLocks()
    var clicks = 0
    repeat(2) { locks.click("side", window.client.openTick()!!) { clicks++ } }
    assertEquals(1, clicks)
    window.click("Commit")
    locks.unlock("other side")
    assertEquals(emptyList<String>(), window.sent)
    locks.unlock("side")
    assertEquals(listOf("press Commit", "release Commit"), window.sent)
    locks.click("side", {}) { clicks++ }
    assertEquals(2, clicks)
  }

  private companion object {
    const val MAIN_PATH = "/p/src/demo/Main.java"
    const val MAIN = "list-1:$MAIN_PATH"
  }
}
