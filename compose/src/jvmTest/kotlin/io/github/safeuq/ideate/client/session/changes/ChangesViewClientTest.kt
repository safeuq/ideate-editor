package io.github.safeuq.ideate.client.session.changes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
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
    assertEquals(setOf("/p/M.java", "/p/a.txt"), includedPaths(event))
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
        included = setOf("/p/src/demo/Main.java"),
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
      changesViewSelection(base.copy(selected = "/p/src/demo/Main.java")),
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
    assertEquals(listOf(main, null, "/p/a.txt", "0 of 1"), shown(main))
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
}
