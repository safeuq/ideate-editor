package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.withKeysDown
import com.jetbrains.codeWithMe.model.RdFileSnapshot
import com.jetbrains.codeWithMe.model.RdProjectViewBePane
import com.jetbrains.codeWithMe.model.projectViewModel
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.SessionState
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
      1200,
      900,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value, session, windows = windows)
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
      assertNull(session.state.value.tree.selected)
    }

  @Test
  fun escapeClosesTheList() =
    screen("/home/demo/A.java") {
      press(Key.Escape)
      assertEquals(false, isOpen())
      assertNull(session.activeToolWindow)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/758
   *
   * The row in a tab's menu was always greyed.
   */
  @Test
  fun theTabsMenuOpensTheList() =
    // Not the project tree's A.java: the tab is found by its text.
    screen("/home/demo/B.java") {
      press(Key.Escape)
      val tab = checkNotNull(session.state.value.selectedEditor).substringAfterLast('/')
      onAllNodesWithText(tab, useUnmergedTree = true).onFirst().performMouseInput { rightClick() }
      waitForIdle()
      onAllNodesWithText("Select In…", useUnmergedTree = true).onFirst().performClick()
      waitForIdle()
      assertEquals(true, isOpen())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/758
   *
   * For another tab than the selected one: Project View shows that tab's file, and File Structure,
   * which follows the editor, selects the tab first.
   */
  @Test
  fun theFileOfAnotherTabIsSelected() {
    val calls = mutableListOf<String>()
    val selectIn =
      SelectIn(
        { SessionState(selectedEditor = "/a.txt") },
        { calls += it.id },
        { calls += "project $it" },
        { calls += "editor $it" },
      )
    for (row in 0..1) {
      selectIn.open("/b.txt")
      selectIn.choose(checkNotNull(selectIn.list).rows[row])
    }
    assertEquals(listOf("Project", "project /b.txt", "editor /b.txt", "Structure"), calls)
  }

  /** `SelectInContextImpl.createContext` has no file: no list. */
  @Test fun noListWithoutAFile() = screen(null) { assertEquals(false, isOpen()) }
}
