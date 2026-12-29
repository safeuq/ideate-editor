package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeysDown
import com.jetbrains.codeWithMe.model.RdFileSnapshot
import com.jetbrains.codeWithMe.model.RdProjectViewBePane
import com.jetbrains.codeWithMe.model.projectViewModel
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.javaFile
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.projectRow
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showLuxPane
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Select In (⌥F1) on a desktop screen, macOS keymap.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/678
 */
@OptIn(ExperimentalTestApi::class)
class SelectInTest {
  private val fakeBackend = FakeBackend()
  private lateinit var session: ClientSession
  private val windows = ToolWindowState()
  private var askedPath: String? = null

  @AfterTest
  fun reset() {
    fakeBackend.close()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  /** [packagesAnswer]: a backend-drawn view shows instead of Project, and answers this. */
  private fun screen(
    file: String?,
    packagesAnswer: Boolean? = null,
    width: Int = 1200,
    showMainMenu: Boolean = false,
    check: ComposeUiTest.() -> Unit,
  ) {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val solution = protocol.addSolution(1, "/home/demo")
      val pane =
        addProjectPane(
          solution,
          mapOf(1 to projectRow(null, "demo", true), 2 to projectRow(1, "A.java", false)),
        )
      pane.expandByPath.set { path ->
        askedPath = path
        2
      }
      if (packagesAnswer != null) {
        protocol.showLuxPane(solution, 5)
        val packages = solution.projectViewModel.panes.last() as RdProjectViewBePane
        packages.expandByPath.set { _ -> packagesAnswer }
      }
      if (file != null) {
        val fileId = RdFileIdNew(1, 1, 0)
        protocol.openDocument(solution.projectId, file, "class A {}\n", fileId = fileId)
        // With a tab's editor there the client asks for the file's name, which its tab shows.
        protocol.vfsModel.findFile.set { asked ->
          asked.id?.let { RdFileSnapshot(it, javaFile(file)) }
        }
        val compositeId = RdFileEditorCompositeId(fileId, "c", 1, solution.projectId)
        protocol.addComposite(fileId, compositeId)
        protocol.setCompositeEditor(compositeId, 1)
      }
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    showUi(
      width,
      900,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state = session.state.collectAsState().value
          val menus =
            if (showMainMenu)
              session.withClientRows(listOf("Navigate", "View").map { SubMenu(it, emptyList()) })
            else state.mainMenu
          ClientScreen(state.copy(mainMenu = menus), session, windows = windows)
        }
      },
    ) {
      press(Key.F1, listOf(Key.AltLeft))
      check()
    }
  }

  /** In the popup when one is open: it is the last root. */
  private fun ComposeUiTest.press(key: Key, modifiers: List<Key> = emptyList()) {
    onAllNodes(isRoot()).onLast().performKeyInput { withKeysDown(modifiers) { pressKey(key) } }
    waitForIdle()
  }

  /** The window takes the focus, and the backend answers, a moment after the choice. */
  private fun ComposeUiTest.choose(number: Key) {
    press(number)
    fakeBackend.settle()
    waitForIdle()
  }

  private fun ComposeUiTest.isOpen() =
    onAllNodesWithText("Select In").fetchSemanticsNodes().isNotEmpty()

  @Test
  fun projectViewSelectsTheOpenFile() =
    screen("/home/demo/A.java") {
      assertEquals(true, isOpen())
      choose(Key.One)
      assertEquals(false, isOpen())
      assertEquals(session.state.value.selectedEditor, askedPath)
      assertEquals(2, session.state.value.tree.selected)
      assertEquals("Project", session.activeToolWindow)
    }

  /** `ProjectViewSelectInGroupTarget`: the view that shows first, Project when it has no row. */
  @Test
  fun aViewWithoutTheFileGivesWayToProject() =
    screen("/home/demo/A.java", packagesAnswer = false) {
      assertEquals("WelcomePane", session.state.value.projectViews.current?.paneId)
      choose(Key.One)
      assertEquals("ProjectPane", session.state.value.projectViews.current?.paneId)
      assertEquals(2, session.state.value.tree.selected)
    }

  @Test
  fun aViewWithTheFileStays() =
    screen("/home/demo/A.java", packagesAnswer = true) {
      choose(Key.One)
      assertEquals("WelcomePane", session.state.value.projectViews.current?.paneId)
      assertNull(askedPath)
    }

  @Test
  fun fileStructureOpensItsWindow() =
    screen("/home/demo/A.java") {
      choose(Key.Two)
      assertEquals(false, isOpen())
      assertTrue(windows.isOpen(ToolWindow.STRUCTURE))
      assertNotEquals(2, session.state.value.tree.selected, "the file isn't selected in Project")
    }

  @Test
  fun escapeClosesTheList() =
    screen("/home/demo/A.java") {
      press(Key.Escape)
      assertEquals(false, isOpen())
      assertNull(session.activeToolWindow)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1094
   *
   * With a finger in a narrow window Select In is in the main menu. It selects the open file.
   */
  @Test
  fun aFingerFindsItInTheMainMenu() =
    screen("/home/demo/B.java", width = 412, showMainMenu = true) {
      press(Key.Escape)
      onNodeWithContentDescription("Main Menu").performTouchInput { click() }
      for (row in listOf("Navigate", "Select In…", "Project View")) {
        waitForIdle()
        onAllNodesWithText(row, useUnmergedTree = true).onLast().performTouchInput { click() }
      }
      fakeBackend.settle()
      waitForIdle()
      assertEquals("Project", session.activeToolWindow)
      assertTrue(checkNotNull(askedPath).endsWith("/home/demo/B.java"), askedPath)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1096
   *
   * View | Tool Windows was grey. A row opens its window, which takes the focus.
   */
  @Test
  fun viewToolWindowsOpensAWindow() =
    screen("/home/demo/B.java", showMainMenu = true) {
      press(Key.Escape)
      onNodeWithContentDescription("Main Menu").performClick()
      for (row in listOf("View", "Tool Windows", "Notifications")) {
        waitForIdle()
        onAllNodesWithText(row, useUnmergedTree = true).onLast().performClick()
      }
      fakeBackend.settle()
      waitForIdle()
      assertEquals("Notifications", session.activeToolWindow)
    }

  /** `SelectInContextImpl.createContext` has no file: no list. */
  @Test fun noListWithoutAFile() = screen(null) { assertEquals(false, isOpen()) }
}
