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
import com.jetbrains.rd.ide.model.asyncActionsModel
import com.jetbrains.rd.ide.model.hostInfoModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.projectRow
import io.github.safeuq.ideate.client.ui.MenuItem
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Open in Right Split and Open in Terminal, the client's own items for the Project tree's rows. */
class OpenInRightSplitMenuTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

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
        val request = session.state.value.showRequest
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

  /** A project with `A.java` open, and `src` and `B.java` in the Project tree. */
  private fun session(): ClientSession {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      addProjectPane(
        solution,
        rows =
          mapOf(
            FOLDER to projectRow(null, "src", true),
            FILE to projectRow(1, "B.java", false),
            ROOT to projectRow(null, "demo", true, path = "/home/demo"),
            NESTED_FILE to projectRow(1, "C.java", false, path = "/home/demo/src/C.java"),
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

  private val groups =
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

  private fun group(id: String, flags: Int = 0x3) =
    GroupModel(
      false,
      PresentationModel(flags, id, null, null, emptyList(), false),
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
    const val LIBRARIES = 5
  }
}
