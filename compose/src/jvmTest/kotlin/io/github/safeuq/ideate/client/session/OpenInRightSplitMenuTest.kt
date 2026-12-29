package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.AsyncActionGroupExpandResponse
import com.jetbrains.rd.ide.model.GroupIdAndChildrenModel
import com.jetbrains.rd.ide.model.GroupModel
import com.jetbrains.rd.ide.model.HostIdeInfo
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.RdEelOsFamily
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.asyncActionsModel
import com.jetbrains.rd.ide.model.hostInfoModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.projectRow
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.SubMenu
import io.github.safeuq.ideate.client.ui.theme.editorShown
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Open in Right Split and Open in Terminal, the client's own items for the Project tree's rows. */
class OpenInRightSplitMenuTest {
  private val fakeBackend = FakeBackend()
  private lateinit var projectId: RdProjectId

  @AfterTest
  fun closeBackend() {
    fakeBackend.close()
    editorShown = EditorShown()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/828
   *
   * A file's context menu in Project had no Open in Right Split: it is the first of
   * `SplitRevealGroup`, and only for a file.
   */
  @Test
  fun theProjectMenuHasItForAFile() {
    val session = session()
    session.projectMenu(FOLDER)
    fakeBackend.settle()
    assertEquals(listOf("Copy Link", "Open in Terminal"), menu(session).map { it.label })
    session.projectMenu(FILE)
    fakeBackend.settle()
    assertEquals(
      listOf("Open in Right Split", "Copy Link", "Open in Terminal"),
      menu(session).map { it.label },
    )
    menu(session).first().onClick()
    fakeBackend.settle()
    assertIsInRightSplit(session)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/828
   *
   * View has it after Jump to Source while Project has the focus and a file is selected.
   */
  @Test
  fun theViewMenuHasItForTheSelectedFile() {
    val session = session()
    fun view() =
      session.state.value.mainMenu
        .single { it.label == "View" }
        .entries
        .filterIsInstance<MenuItem>()
        .map { it.label }
        .filter { it in setOf("Jump to Source", "Open in Right Split", "Recent Files") }
    session.select(FILE)
    session.refreshMainMenu()
    fakeBackend.settle()
    assertEquals(listOf("Jump to Source", "Recent Files"), view())
    session.paneFocused(FocusedPane.PROJECT)
    fakeBackend.settle()
    assertEquals(listOf("Jump to Source", "Open in Right Split", "Recent Files"), view())
    session.select(FOLDER)
    fakeBackend.settle()
    assertEquals(listOf("Jump to Source", "Recent Files"), view())
    session.select(FILE)
    fakeBackend.settle()
    session.runFoundAction("OpenInRightSplit")
    fakeBackend.settle()
    assertIsInRightSplit(session)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * Several selected rows: their files open in one split, the last in front. There is no Open in
   * Terminal then.
   */
  @Test
  fun severalFilesOpenInOneRightSplit() {
    val session = session()
    val opened = "/home/demo/A.java"
    val known = mutableMapOf<String, Int>()
    fakeBackend.backend { it.answerFileOpen(projectId, opened, 8, 25, known = known) }
    session.open(opened)
    fakeBackend.settle()
    fakeBackend.backend { it.answerFileOpen(projectId, "/B.java", 7, 24, known = known) }
    session.selectRows(ProjectTree(selected = FILE, alsoSelected = setOf(FOLDER, OPEN_FILE)))
    fakeBackend.settle()
    session.projectMenu(FOLDER)
    fakeBackend.settle()
    assertEquals(listOf("Open in Right Split", "Copy Link"), menu(session).map { it.label })
    menu(session).first().onClick()
    repeat(3) { fakeBackend.settle() }
    val splitters = session.state.value.splitters
    assertEquals(
      listOf("/B.java", opened),
      splitters.orderedWindows.drop(1).single().paths,
    )
    assertEquals(opened, splitters.currentWindow.selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/842
   *
   * Enter with several selected files: their tabs stand in the order of the rows, beside the one
   * that was selected, and the last is in front.
   */
  @Test
  fun severalFilesOpenInTheOrderOfTheirRows() {
    val session = session()
    val selected = checkNotNull(session.state.value.selectedEditor)
    val known = mutableMapOf("/C.java" to 9)
    fakeBackend.backend { it.answerFileOpen(projectId, "/B.java", 7, 24, known = known) }
    val row = session.state.value.tree.nodes.getValue(FILE)
    session.openNodes(listOf(row, row.copy(id = 90, path = "/C.java")), inRightSplit = false)
    repeat(3) { fakeBackend.settle() }
    val window = session.state.value.splitters.currentWindow
    assertEquals(listOf(selected, "/B.java", "/C.java"), window.paths)
    assertEquals("/C.java", window.selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/935
   *
   * F4 in the Commit window with several selected files: each has a tab and the last is in front.
   */
  @Test
  fun severalChangedFilesOpenInTheOrderOfTheirRows() {
    val session = session()
    val selected = checkNotNull(session.state.value.selectedEditor)
    val known = mutableMapOf("/C.java" to 9)
    fakeBackend.backend { it.answerFileOpen(projectId, "/B.java", 7, 24, known = known) }
    session.openFiles(listOf("/B.java", "/C.java"))
    repeat(3) { fakeBackend.settle() }
    val window = session.state.value.splitters.currentWindow
    assertEquals(listOf(selected, "/B.java", "/C.java"), window.paths)
    assertEquals("/C.java", window.selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/866
   *
   * Files dropped on an editor window open there, also when it isn't the current one.
   */
  @Test
  fun filesDroppedOnAnEditorWindowOpenThere() {
    val session = session()
    val left = session.state.value.splitters.currentId
    session.openNodes(
      listOf(session.state.value.tree.nodes.getValue(FILE)),
      inRightSplit = true,
    )
    fakeBackend.settle()
    val right = session.state.value.splitters.currentId
    assertNotEquals(left, right)
    val known = mutableMapOf("/C.java" to 9)
    fakeBackend.backend { it.answerFileOpen(projectId, "/B.java", 7, 24, known = known) }
    val row = session.state.value.tree.nodes.getValue(FILE)
    val files = listOf(row, row.copy(id = 90, path = "/C.java"))
    session.openNodes(files, inRightSplit = false, window = left)
    repeat(3) { fakeBackend.settle() }
    val splitters = session.state.value.splitters
    assertEquals(left, splitters.currentId)
    assertEquals(listOf(row.path, "/C.java"), splitters.window(left).paths.takeLast(2))
    assertEquals("/C.java", splitters.window(left).selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/868
   *
   * Open in Terminal was missing: the backend leaves it to the client. A file's opens in its
   * folder, a folder's in the folder itself, and the Terminal window shows.
   */
  @Test
  fun openInTerminalStartsInTheRowsFolder() {
    val session = session()
    val folders =
      listOf(ROOT, FOLDER, NESTED_FILE, FILE).map { row ->
        session.projectMenu(row)
        fakeBackend.settle()
        menu(session).last().onClick()
        fakeBackend.settle()
        val request = session.state.value.toolWindowsState.showRequest
        assertEquals("Terminal" to true, request?.windowId to request?.focus)
        val id = session.state.value.terminals.last().id
        session.moveTerminalToEditor(id)
        fakeBackend.settle()
        session.terminalSessions?.editorTabs()?.get(id)?.workingDirectory
      }
    val machine = "/\$tcp.ij/rd-machine-posix"
    assertEquals(
      listOf("$machine/home/demo", "$machine/src", "$machine/home/demo/src", "$machine/"),
      folders,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/868
   *
   * A row that is no file or folder has no Open in Terminal.
   */
  @Test
  fun externalLibrariesHasNoOpenInTerminal() {
    val session = session()
    session.projectMenu(LIBRARIES)
    fakeBackend.settle()
    assertEquals(listOf("Copy Link"), menu(session).map { it.label })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1095
   *
   * The editor's menu had no Open in Terminal. It opens in the file's folder, and isn't there while
   * text is selected.
   */
  @Test
  fun theEditorMenuHasOpenInTerminal() {
    val session = session()
    val path = "/home/demo/D.java"
    // With its caret and the editor's id: a selection waits for both.
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { composite = it.answerFileOpen(projectId, path, 10, 26) }
    session.open(path)
    fakeBackend.settle()
    fakeBackend.backend {
      it.openDocument(
        projectId,
        path,
        "class D {}",
        fileId = RdFileIdNew(10, 1, 0),
        withCaret = true,
      )
      it.setCompositeEditor(composite, 26)
    }
    fakeBackend.settle()
    groups =
      AsyncActionGroupExpandResponse(
        emptyList(),
        listOf(
          GroupIdAndChildrenModel("EditorPopupMenu", listOf(group("RevealGroup"))),
          GroupIdAndChildrenModel("RevealGroup", emptyList()),
        ),
        emptyList(),
      )
    fun rows(): List<MenuItem> {
      session.editorMenu()
      fakeBackend.settle()
      return menu(session)
    }
    session.moveCaret(5, anchor = 0)
    fakeBackend.settle()
    assertEquals(0, session.state.value.editors.single { it.path == path }.selectionStart)
    assertEquals(emptyList(), rows().map { it.label })
    session.moveCaret(5)
    fakeBackend.settle()
    assertEquals(listOf("Open in Terminal"), rows().map { it.label })
    rows().single().onClick()
    fakeBackend.settle()
    val id = session.state.value.terminals.last().id
    session.moveTerminalToEditor(id)
    fakeBackend.settle()
    assertEquals(
      "/\$tcp.ij/rd-machine-posix/home/demo",
      session.terminalSessions?.editorTabs()?.get(id)?.workingDirectory,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/876
   *
   * JetBrains Client 263.7307.200 beside each case: Open In becomes a submenu from three items on,
   * the client's own and an empty Open in Browser counted, and only three shown ones get the short
   * names.
   */
  @Test
  fun openInIsASubmenuFromThreeItemsOn() {
    val openInBrowser = group("OpenInBrowserGroup", flags = 0x53, text = "Open in Browser")
    val gitHub = group("GitHub", flags = 0x33, text = "View in Browser")
    val browsers = GroupIdAndChildrenModel("OpenInBrowserGroup", listOf(item("Safari", "Safari")))
    val noBrowsers = GroupIdAndChildrenModel("OpenInBrowserGroup", emptyList())

    // A web page, then a Java file, in a project without a remote.
    assertEquals(
      listOf("Open in Right Split", "Open in Browser", "Open in Terminal"),
      openIn(listOf(openInBrowser), browsers),
    )
    assertEquals(
      listOf("Open in Right Split", "Open in Terminal"),
      openIn(listOf(openInBrowser), noBrowsers),
    )
    // The same two in a project with a remote on GitHub.
    assertEquals(
      listOf("Open in Right Split", "Open In: Browser, View in Browser, Terminal"),
      openIn(listOf(openInBrowser, gitHub), browsers),
    )
    assertEquals(
      listOf("Open in Right Split", "Open In: View in Browser, Open in Terminal"),
      openIn(listOf(openInBrowser, gitHub), noBrowsers),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1148
   *
   * The gutter's menu had no Configure Gutter Icons…; it is the last row, below a separator, and
   * opens its page.
   */
  @Test
  fun theGutterMenuOpensTheGutterIconsPage() {
    val session = session()
    groups =
      AsyncActionGroupExpandResponse(
        emptyList(),
        listOf(
          GroupIdAndChildrenModel(
            "EditorGutterPopupMenu",
            listOf(item("EditorToggleUseSoftWraps", "Soft-Wrap")),
          ),
        ),
        emptyList(),
      )
    for (area in listOf(GutterArea.LINE_NUMBERS, GutterArea.ICONS)) {
      session.gutterAreaMenu(area, 0)
      repeat(3) { fakeBackend.settle() }
      assertEquals(
        listOf("Soft-Wrap", "Configure Gutter Icons…"),
        menu(session).map { it.label }.takeLast(2),
        "$area",
      )
      assertEquals(
        MenuSeparator,
        session.state.value.contextMenu!!.entries!!.dropLast(1).last(),
        "$area",
      )
    }
    menu(session).last().onClick()
    assertEquals("editor.preferences.gutterIcons", session.state.value.settings?.configurableId)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1154
   *
   * The gutter menu's Appearance had only the backend's rows. The client's three stand before them
   * and change all editors; breakpoints can't be over line numbers that aren't shown.
   */
  @Test
  fun theGuttersAppearanceChangesAllEditors() {
    val session = session()
    groups =
      AsyncActionGroupExpandResponse(
        emptyList(),
        listOf(
          GroupIdAndChildrenModel(
            "EditorGutterPopupMenu",
            listOf(group("EditorGutterPopupMenu.Appearance", flags = 0x13, text = "Appearance")),
          ),
          GroupIdAndChildrenModel(
            "EditorGutterPopupMenu.Appearance",
            listOf(item("EditorGutterToggleGlobalStickyLines", "Show Sticky Lines")),
          ),
        ),
        emptyList(),
      )
    fun rows(): List<MenuItem> {
      session.gutterAreaMenu(GutterArea.ICONS, 0)
      repeat(3) { fakeBackend.settle() }
      val menu = session.state.value.contextMenu!!.entries!!.filterIsInstance<SubMenu>().single()
      return menu.entries.filterIsInstance<MenuItem>()
    }
    assertEquals(
      listOf(
        "Show Line Numbers" to true,
        "Breakpoints Over Line Numbers" to true,
        "Show Indent Guides" to true,
        "Show Sticky Lines" to null,
      ),
      rows().map { it.label to it.checked },
    )
    fun switches() = session.state.value.shownTextFile!!.switches
    // An editor switched by itself follows; one that wasn't has still no choice of its own.
    session.toggleInEditor(EditorSwitch.LINE_NUMBERS.actionId)
    fakeBackend.settle()
    session.toggleInEditor(EditorSwitch.LINE_NUMBERS.actionId)
    fakeBackend.settle()
    assertEquals(mapOf(EditorSwitch.LINE_NUMBERS to true), switches())
    rows()[0].onClick()
    rows()[2].onClick()
    fakeBackend.settle()
    assertEquals(EditorShown(lineNumbers = false, indentGuides = false), editorShown)
    assertEquals(mapOf(EditorSwitch.LINE_NUMBERS to false), switches())
    assertEquals(false to false, rows()[1].let { it.checked to it.enabled })
    rows()[0].onClick()
    rows()[1].onClick()
    assertEquals(
      EditorShown(indentGuides = false, breakpointsOverLineNumbers = false),
      editorShown,
    )
    assertEquals(false to true, rows()[1].let { it.checked to it.enabled })
  }

  /** [FILE]'s menu when the backend sends [items] in `RevealGroup`. */
  private fun openIn(items: List<GroupModel>, browsers: GroupIdAndChildrenModel): List<String> {
    groups =
      AsyncActionGroupExpandResponse(
        emptyList(),
        listOf(
          GroupIdAndChildrenModel("ProjectViewPopupMenu", listOf(group("SplitRevealGroup"))),
          GroupIdAndChildrenModel(
            "SplitRevealGroup",
            listOf(group("RevealGroup", text = "Open In")),
          ),
          GroupIdAndChildrenModel("RevealGroup", items),
          browsers,
        ),
        emptyList(),
      )
    val session = openInSession ?: session().also { openInSession = it }
    session.projectMenu(FILE)
    fakeBackend.settle()
    return session.state.value.contextMenu?.entries.orEmpty().map { entry ->
      if (entry is SubMenu && entry.id == "RevealGroup")
        "${entry.label}: ${entry.entries.joinToString { label(it) }}"
      else label(entry)
    }
  }

  private fun label(entry: MenuEntry) = (entry as? SubMenu)?.label ?: (entry as MenuItem).label

  private var openInSession: ClientSession? = null

  /** A project with `A.java` open, and `src` and `B.java` in the Project tree. */
  private fun session(): ClientSession {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      projectId = solution.projectId
      addProjectPane(
        solution,
        rows =
          mapOf(
            FOLDER to projectRow(null, "src", true),
            FILE to projectRow(null, "B.java", false),
            ROOT to projectRow(null, "demo", true, path = "/home/demo"),
            NESTED_FILE to projectRow(1, "C.java", false, path = "/home/demo/src/C.java"),
            OPEN_FILE to projectRow(null, "A.java", false, path = "/home/demo/A.java"),
            LIBRARIES to projectRow(null, "External Libraries", true, path = null),
          ),
      )
      protocol.hostInfoModel.hostIdeInfo.set(
        HostIdeInfo("IU", null, "Linux", "6.1", "machine", RdEelOsFamily.Posix),
      )
      protocol.asyncActionsModel.expandGroup.set { _ -> groups }
      protocol.openDocument(solution.projectId, "/home/demo/A.java", "class A {}\n")
      protocol.answerFileOpen(solution.projectId, "/B.java", 7, 24)
    }
    fakeBackend.settle()
    return fakeBackend.session("/home/demo").also { fakeBackend.settle() }
  }

  private fun menu(session: ClientSession) =
    session.state.value.contextMenu?.entries.orEmpty().filterIsInstance<MenuItem>()

  private fun assertIsInRightSplit(session: ClientSession) {
    // The click passes the rd thread three times; one settle waits for two.
    fakeBackend.settle()
    val splitters = session.state.value.splitters
    assertEquals(2, splitters.orderedWindows.size)
    assertEquals(listOf("/B.java"), splitters.orderedWindows.last().paths)
    assertEquals("/B.java", splitters.currentWindow.selected)
  }

  private var groups =
    AsyncActionGroupExpandResponse(
      emptyList(),
      listOf(
        GroupIdAndChildrenModel("MainMenu", listOf(group("View", flags = 0x13))),
        GroupIdAndChildrenModel(
          "View",
          listOf(item("EditSource", "Jump to Source"), item("RecentFiles", "Recent Files")),
        ),
        GroupIdAndChildrenModel("ProjectViewPopupMenu", listOf(group("SplitRevealGroup"))),
        GroupIdAndChildrenModel(
          "SplitRevealGroup",
          listOf(group("RevealGroup")),
        ),
        GroupIdAndChildrenModel(
          "RevealGroup",
          listOf(
            // The backend's own hides itself while the new terminal is on.
            item("Terminal.OpenInTerminal", "Open in Terminal", flags = 0x0),
            item("CopyLink", "Copy Link"),
          ),
        ),
      ),
      emptyList(),
    )

  private fun item(id: String, text: String, flags: Int = 0x3) =
    ActionModel(
      PresentationModel(flags, text, null, null, emptyList(), false),
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      id,
    )

  private fun group(id: String, flags: Int = 0x3, text: String = id) =
    GroupModel(
      false,
      PresentationModel(flags, text, null, null, emptyList(), false),
      emptyList(),
      OwnerAccessRequirementsModel(),
      ActionBehaviourSpecificationModel.BackendOnly,
      false,
      false,
      false,
      id,
    )

  private companion object {
    const val FOLDER = 1
    const val FILE = 2
    const val ROOT = 3
    const val NESTED_FILE = 4
    const val OPEN_FILE = 9
    const val LIBRARIES = 5
  }
}
