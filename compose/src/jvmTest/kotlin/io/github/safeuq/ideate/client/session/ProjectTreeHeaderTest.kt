package io.github.safeuq.ideate.client.session

import androidx.compose.ui.unit.IntRect
import com.jetbrains.codeWithMe.model.RdProjectViewAsyncPane
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionIdAndPresentationModel
import com.jetbrains.rd.ide.model.AsyncActionGroupExpandResponse
import com.jetbrains.rd.ide.model.GroupIdAndChildrenModel
import com.jetbrains.rd.ide.model.GroupModel
import com.jetbrains.rd.ide.model.NameBooleanValue
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.ProjectViewTimestampModel
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdResponses
import com.jetbrains.rd.ide.model.RdSuccessResponse
import com.jetbrains.rd.ide.model.SeparatorModel
import com.jetbrains.rd.ide.model.SettingChangeModel
import com.jetbrains.rd.ide.model.ToggleActionModel
import com.jetbrains.rd.ide.model.asyncActionsModel
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.requestResponseModel
import com.jetbrains.rd.ide.model.settingsModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.projectRow
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.ui.MenuHeading
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.SubMenu
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

/** The Project header's buttons and options, as IntelliJ's. */
class ProjectTreeHeaderTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/67
   *
   * Expand Selected opens the selected row and every folder under it, also the folders that arrive
   * only after their parent's `expand`; Collapse All closes them all.
   */
  @Test
  fun expandSelectedOpensFoldersAsTheyArrive() {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      addProjectPane(
        solution,
        rows = mapOf(1 to projectRow(null, "demo", true)),
        children =
          mapOf(
            1 to mapOf(2 to projectRow(1, "src", true)),
            2 to mapOf(3 to projectRow(2, "main", true)),
            3 to mapOf(4 to projectRow(3, "A.java", false)),
          ),
      )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.select(2)
    session.expandSelected()
    fakeBackend.settle()
    assertEquals(setOf(1, 2, 3), session.state.value.tree.expanded)
    session.collapseProjectTree()
    fakeBackend.settle()
    assertEquals(emptySet(), session.state.value.tree.expanded)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/829
   *
   * `ProjectViewImpl.MyAutoScrollFromSourceHandler`: with Always Select Opened File on, the tree
   * selects the chosen editor's file, but not while the tree itself has the focus.
   */
  @Test
  fun projectFollowsTheChosenEditorWhenTheOptionIsOn() {
    val asked = CopyOnWriteArrayList<String>()
    val a = "/home/demo/A.java"
    val b = "/home/demo/B.java"
    lateinit var projectId: RdProjectId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      val rows =
        mapOf(
          1 to projectRow(null, "demo", true),
          2 to projectRow(1, "A.java", false),
          3 to projectRow(1, "B.java", false),
        )
      addProjectPane(solution, rows).expandByPath.set { path ->
        asked += path
        if (path.endsWith("A.java")) 2 else 3
      }
      projectId = solution.projectId
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    listOf(a, b).forEachIndexed { index, path ->
      fakeBackend.backend { protocol ->
        val composite = protocol.answerFileOpen(projectId, path, index + 1, index + 1)
        protocol.addComposite(composite.fileId, composite)
        protocol.openDocument(projectId, path, "class A {}", fileId = composite.fileId)
        protocol.setCompositeEditor(composite, index + 1)
      }
      fakeBackend.settle()
    }
    assertEquals(setOf(a, b), session.state.value.editors.map { it.path }.toSet())
    fun selected(): Int? {
      // The request goes out after `FOLLOW_DELAY_MS`.
      fakeBackend.settleAfter(session, ClientSession.FOLLOW_DELAY_MS)
      return session.state.value.tree.selected
    }
    session.selectEditor(a)
    assertNotEquals(2, selected())
    assertEquals(emptyList(), asked, "nothing is asked while the option is off")
    session.setProjectBehavior(ProjectBehavior.ALWAYS_SELECT_OPENED_FILE, true)
    assertEquals(2, selected())
    session.selectEditor(b)
    session.selectEditor(a)
    session.selectEditor(b)
    assertEquals(3, selected())
    assertEquals(2, asked.size, "quick changes ask once: $asked")
    session.paneFocused(FocusedPane.PROJECT)
    session.selectEditor(a)
    assertEquals(3, selected(), "the tree has the focus")
    session.paneFocused(FocusedPane.EDITOR)
    assertEquals(2, selected(), "the editor has it again")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/829
   *
   * The project's IntelliJ keeps the option: it sends the value once the project is ready on this
   * side, and gets every change. No value means off, IntelliJ's default.
   */
  @Test
  fun alwaysSelectOpenedFileIsKeptByTheBackend() {
    val received = CopyOnWriteArrayList<String?>()
    val key = "ProjectViewState.autoscrollFromSource"
    fakeBackend.backend { protocol ->
      val projectId = protocol.addSolution(1, "/home/demo").projectId
      val settings = protocol.settingsModel
      settings.projectIsReady.advise(protocol.lifetime) { event ->
        if (event.newValueOpt == true && event.key == projectId)
          settings.settingsChanges.fire(
            SettingChangeModel(projectId, key, "com.intellij", "ProjectViewState", cborOf("true")),
          )
      }
      settings.settingsChanges.advise(protocol.lifetime) { change ->
        if (change.projectId == projectId && change.key == key)
          received += change.value?.let(::cborText)
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    assertEquals(
      setOf(ProjectBehavior.ALWAYS_SELECT_OPENED_FILE),
      session.state.value.projectViews.projectBehavior,
      "the backend's value",
    )
    received.clear()
    session.setProjectBehavior(ProjectBehavior.ALWAYS_SELECT_OPENED_FILE, false)
    session.setProjectBehavior(ProjectBehavior.ALWAYS_SELECT_OPENED_FILE, true)
    fakeBackend.settle()
    assertEquals(listOf(null, "true"), received.toList())
    assertEquals(
      setOf(ProjectBehavior.ALWAYS_SELECT_OPENED_FILE),
      session.state.value.projectViews.projectBehavior,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1104
   *
   * The options of the branches popup are the backend's too, and only a choice of the user's is
   * sent.
   */
  @Test
  fun theBranchesPopupsOptionsAreKeptByTheBackend() {
    val heard = CopyOnWriteArrayList<Triple<String, String?, String?>>()
    fun set(option: String, json: String?) = Triple("Git-Settings.$option", json, "Git4Idea")
    val atStart =
      listOf(set("SHOW_TAGS", "false"), set("branchSettings", """{"branch-grouping":[]}"""))
    var change: (Triple<String, String?, String?>) -> Unit = {}
    fakeBackend.backend { protocol ->
      val projectId = protocol.addSolution(1, "/home/demo").projectId
      val settings = protocol.settingsModel
      change = { (key, json, plugin) ->
        settings.settingsChanges.fire(
          SettingChangeModel(projectId, key, plugin!!, "Git-Settings", json?.let(::cborOf)),
        )
      }
      settings.settingsChanges.advise(protocol.lifetime) {
        if (it.projectId == projectId && it.componentName == "Git-Settings")
          heard += Triple(it.key, it.value?.let(::cborText), it.pluginId)
      }
      settings.projectIsReady.advise(protocol.lifetime) { event ->
        if (event.newValueOpt == true && event.key == projectId) atStart.forEach(change)
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fun switchedOff() = session.state.value.project.git.switchedOff
    assertEquals(setOf(BranchOption.TAGS, BranchOption.BY_DIRECTORY), switchedOff())
    fakeBackend.backend { change(set("SHOW_TAGS", null)) }
    fakeBackend.settle()
    assertEquals(setOf(BranchOption.BY_DIRECTORY), switchedOff())
    // Its own three; nothing came from this side.
    assertEquals(atStart + set("SHOW_TAGS", null), heard.toList())

    heard.clear()
    session.gitMenus.setOption(BranchOption.RECENT, false)
    session.gitMenus.setOption(BranchOption.RECENT, true)
    session.gitMenus.setOption(BranchOption.ACTIONS_IN_SEARCH, false)
    // Not as settings: one has the favourite branches in it, for the other the backend loads tags.
    session.gitMenus.setOption(BranchOption.BY_DIRECTORY, true)
    session.gitMenus.setOption(BranchOption.TAGS, false)
    fakeBackend.settle()
    assertEquals(
      listOf(
        // The backend looks for them under the client's plugin (`GitRemoteSettingsInfoProvider`).
        Triple("Git-Settings.SHOW_RECENT_BRANCHES", "false", CLIENT_GIT),
        Triple("Git-Settings.SHOW_RECENT_BRANCHES", null, CLIENT_GIT),
        Triple("Git-Settings.FILTER_BY_ACTION_IN_POPUP", "false", CLIENT_GIT),
      ),
      heard.toList(),
    )
    assertEquals(setOf(BranchOption.BY_DIRECTORY, BranchOption.ACTIONS_IN_SEARCH), switchedOff())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1104
   *
   * A join brings no values: what the backend said the last time shows, and isn't sent.
   */
  @Test
  fun theBranchesPopupsOptionsAreShownFromTheCopyAtFirst() {
    val choices = MemoryText()
    val folder = Files.createTempDirectory("ideate").toFile()
    val slot =
      OpenEditors(MemoryText(), JetBrainsWorkspace(emptyList(), folder), uiChoices = choices)
        .slot("link")
    slot.saveBranchOptionsOff("p-demo", setOf(BranchOption.BY_DIRECTORY, BranchOption.TAGS))
    slot.saveBranchOptionsOff("p-other", setOf(BranchOption.RECENT))
    val heard = CopyOnWriteArrayList<String>()
    var change: (String, String?) -> Unit = { _, _ -> }
    fakeBackend.backend { protocol ->
      val projectId = protocol.addSolution(1, "/home/demo").projectId
      val settings = protocol.settingsModel
      change = { option, json ->
        settings.settingsChanges.fire(
          SettingChangeModel(
            projectId,
            "Git-Settings.$option",
            "Git4Idea",
            "Git-Settings",
            json?.let(::cborOf),
          ),
        )
      }
      settings.settingsChanges.advise(protocol.lifetime) {
        if (it.componentName == "Git-Settings" && it.pluginId == CLIENT_GIT) heard += it.key
      }
    }
    val session = fakeBackend.session("/home/demo", savedEditors = slot)
    fakeBackend.settle()
    fun switchedOff() = session.state.value.project.git.switchedOff
    assertEquals(setOf(BranchOption.BY_DIRECTORY, BranchOption.TAGS), switchedOff())

    fakeBackend.backend { change("branchSettings", null) }
    fakeBackend.settle()
    assertEquals(setOf(BranchOption.TAGS), switchedOff())
    assertEquals(setOf(BranchOption.TAGS), slot.branchOptionsOff("p-demo"))
    assertEquals(setOf(BranchOption.RECENT), slot.branchOptionsOff("p-other"))
    fakeBackend.backend { change("SHOW_TAGS", null) }
    fakeBackend.settle()
    assertEquals(emptySet(), switchedOff())
    assertFalse("p-demo" in choices.text.orEmpty(), "nothing off, nothing kept")
    assertEquals(emptyList(), heard.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/829
   *
   * `true` as measured on the wire.
   */
  @Test
  fun aSettingsValueIsACborText() {
    assertEquals("6474727565", cborOf("true").toHexString())
    assertEquals("true", cborText(cborOf("true")))
    assertEquals(null, cborText(byteArrayOf(0x64, 0x74)), "cut off")
    assertEquals(null, cborText(byteArrayOf()))
    // A longer one, as Git's setting with a few favourite branches.
    val long = "x".repeat(300)
    val bytes = long.encodeToByteArray()
    assertEquals(long, cborText(byteArrayOf(0x79, 1, 44) + bytes))
    assertEquals(null, cborText(byteArrayOf(0x79, 1, 45) + bytes), "cut off")
    assertEquals("x".repeat(200), cborText(byteArrayOf(0x78, 200.toByte()) + bytes.copyOf(200)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/829
   *
   * `AutoScrollToSourceHandler`: with Open Files with Single Click on, the chosen file opens a
   * moment later, a folder does not, and passing several rows opens only the last.
   */
  @Test
  fun aChosenFileOpensWhenTheOptionIsOn() {
    lateinit var projectId: RdProjectId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      val rows =
        mapOf(
          1 to projectRow(null, "demo", true),
          2 to projectRow(1, "A.java", false),
          3 to projectRow(1, "B.java", false),
        )
      addProjectPane(solution, rows)
      projectId = solution.projectId
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val paths = session.state.value.tree.nodes.mapValues { it.value.path }
    fakeBackend.backend { protocol ->
      for (id in listOf(2, 3)) {
        val path = checkNotNull(paths[id])
        val composite = protocol.answerFileOpen(projectId, path, id, id)
        protocol.addComposite(composite.fileId, composite)
        protocol.openDocument(projectId, path, "class A {}", fileId = composite.fileId)
        protocol.setCompositeEditor(composite, id)
      }
    }
    fakeBackend.settle()
    fun chosen(vararg rows: Int): String? {
      rows.forEach(session::select)
      // It opens after `FOLLOW_DELAY_MS`.
      fakeBackend.settleAfter(session, ClientSession.FOLLOW_DELAY_MS)
      return session.state.value.selectedEditor
    }
    session.selectEditor(checkNotNull(paths[2]))
    fakeBackend.settle()
    assertEquals(paths[2], chosen(3), "off")
    session.setProjectBehavior(ProjectBehavior.OPEN_FILES_WITH_SINGLE_CLICK, true)
    assertEquals(paths[3], chosen(3))
    assertEquals(paths[3], chosen(1), "a folder")
    assertEquals(paths[3], chosen(2, 1), "only the last row counts")
    assertEquals(paths[2], chosen(2))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/829
   *
   * Project's Appearance and Sort By are the backend's: its rows with their titles and check marks;
   * a chosen row runs in the backend, and the rows are asked for again.
   */
  @Test
  fun appearanceAndSortByComeFromTheBackend() {
    val calls = CopyOnWriteArrayList<RdCallActionRequest>()
    val asked = CopyOnWriteArrayList<String>()
    val sent = CopyOnWriteArrayList<Pair<String, String?>>()
    val runs = CopyOnWriteArrayList<Long>()
    val sorted = AtomicBoolean()
    val appearance = "ProjectView.ToolWindow.Appearance.Actions"
    val sort = "ProjectView.ToolWindow.Sort.Actions"
    fun shown(text: String, selected: Boolean? = null, flags: Int = 0x3) =
      PresentationModel(
        flags,
        text,
        null,
        null,
        listOfNotNull(selected?.let { NameBooleanValue(it, "selected") }),
        false,
      )
    fun group(id: String, text: String) =
      GroupModel(
        false,
        shown(text, flags = 0x13),
        emptyList(),
        OwnerAccessRequirementsModel(),
        ActionBehaviourSpecificationModel.BackendOnly,
        false,
        false,
        false,
        id,
      )
    fun toggle(id: String, text: String) =
      ToggleActionModel(
        shown(text),
        emptyList(),
        OwnerAccessRequirementsModel(),
        ActionBehaviourSpecificationModel.BackendOnly,
        false,
        false,
        false,
        id,
      )
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.recordActionCalls(calls)
      protocol.documentsOperationModel.requestResponseModel.requestsWithTime.advise(
        protocol.lifetime,
      ) { requests ->
        runs += requests.requests.filter { it.request is RdCallActionRequest }.map { it.requestId }
      }
      protocol.settingsModel.settingsChanges.advise(protocol.lifetime) { change ->
        sent += change.key to change.value?.let(::cborText)
      }
      protocol.asyncActionsModel.expandGroup.set { request ->
        asked += request.actionId
        AsyncActionGroupExpandResponse(
          listOf(
            ActionIdAndPresentationModel("Members", shown("Members", false)),
            ActionIdAndPresentationModel("ProjectView.SortByType", shown("Type", sorted.get())),
          ),
          listOf(
            GroupIdAndChildrenModel(
              "ProjectView.ToolWindow.SecondaryActions",
              listOf(
                group("ProjectView.ToolWindow.Behavior.Actions", "Behavior"),
                group(appearance, "Appearance"),
                group(sort, "Sort By"),
              ),
            ),
            GroupIdAndChildrenModel(
              appearance,
              listOf(SeparatorModel("Show"), toggle("Members", "Members")),
            ),
            GroupIdAndChildrenModel(sort, listOf(toggle("ProjectView.SortByType", "Type"))),
          ),
          emptyList(),
        )
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fun groups(): List<SubMenu> {
      // Asked for after `TOOLBAR_REFRESH_MILLIS`.
      fakeBackend.settleAfter(session, ClientSession.TOOLBAR_REFRESH_MILLIS)
      return session.state.value.projectViews.projectViewGroups.map { it as SubMenu }
    }
    val before = groups()
    assertEquals(listOf("Appearance", "Sort By"), before.map { it.label })
    assertEquals(MenuHeading("Show"), before.first().entries.first())
    val type = before.last().entries.single() as MenuItem
    assertEquals("Type" to false, type.label to type.checked)
    type.onClick()
    fakeBackend.settle()
    assertEquals(emptyList(), sent.toList(), "not before the backend has done it")
    sorted.set(true)
    fakeBackend.backend { protocol ->
      val model = protocol.documentsOperationModel.requestResponseModel
      model.responsesWithTime.fire(
        RdResponses(listOf(RdSuccessResponse(null, runs.single())), 0),
      )
    }
    val after = groups().last().entries.single() as MenuItem
    assertEquals(true, after.checked)
    assertEquals(listOf("ProjectView.SortByType"), calls.map { it.actionId })
    assertEquals(
      listOf<Pair<String, String?>>("ProjectViewState.sortKey" to "\"BY_TYPE\""),
      sent.toList(),
      "in the backend's store too, else its next reload of the options takes the choice back",
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/829
   *
   * The option in `ProjectViewState` behind a row of Appearance or Sort By.
   */
  @Test
  fun aRowOfTheBackendsGroupsNamesItsOption() {
    fun option(id: String, checked: Boolean?) =
      projectViewOption(MenuItem("", id = id, checked = checked))
    assertEquals(
      "foldersAlwaysOnTop" to "false",
      option("ProjectView.FoldersAlwaysOnTop", checked = false),
    )
    assertEquals(
      "sortKey" to "\"BY_TIME_DESCENDING\"",
      option("ProjectView.SortByTimeDescending", checked = true),
    )
    assertEquals(null, option("ProjectView.SortByName", checked = false), "another key is on")
    assertEquals(null, option("ProjectView.FileNesting", checked = null), "opens a dialog")
    assertEquals(null, option("ViewInplaceComments", checked = true), "not Project's")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/829
   *
   * Another sort order: the backend takes the rows that move away and sends them with new ids. They
   * stay open and selected.
   */
  @Test
  fun aRowThatMovesStaysOpenAndSelected() {
    lateinit var pane: RdProjectViewAsyncPane
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      pane =
        addProjectPane(
          solution,
          rows = mapOf(1 to projectRow(null, "demo", true), 2 to projectRow(1, "src", true)),
          children =
            mapOf(
              2 to mapOf(3 to projectRow(2, "A.java", false)),
              12 to mapOf(13 to projectRow(12, "A.java", false)),
            ),
        )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.toggle(2)
    session.select(2)
    fakeBackend.settle()
    fakeBackend.backend {
      pane.items.remove(3)
      pane.items.remove(2)
      pane.items[12] = projectRow(1, "src", true)
    }
    fakeBackend.settle()
    val tree = session.state.value.tree
    assertEquals(12, tree.selected)
    assertEquals(setOf(1, 12, 13), tree.nodes.keys, "its children are asked for")
    assertEquals(true, 12 in tree.expanded)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/838
   *
   * The + button runs `NewElement` for the selected row of the Project window.
   */
  @Test
  fun theNewButtonRunsNewElementForTheSelectedRow() {
    val calls = CopyOnWriteArrayList<RdCallActionRequest>()
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      addProjectPane(solution, mapOf(1 to projectRow(null, "demo", true)))
      protocol.recordActionCalls(calls)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.select(1)
    session.newProjectElement(IntRect(100, 10, 122, 32))
    fakeBackend.settle()
    val call = calls.single()
    assertEquals("NewElement", call.actionId)
    val rows = call.timestampSetModel.models.filterIsInstance<ProjectViewTimestampModel>().single()
    assertEquals(listOf(1), rows.selectedNodeIds)
  }
}

private const val CLIENT_GIT = "com.intellij.jetbrains.client.git"
