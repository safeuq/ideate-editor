package io.github.safeuq.ideate.client.connect

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import com.jetbrains.ide.model.uiautomation.BeToolWindow
import com.jetbrains.ide.model.uiautomation.BeToolWindowState
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.SavedLayout
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addToolWindow
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showLuxDialog
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.EditorTextTarget
import io.github.safeuq.ideate.client.ui.LocalEditorTextInput
import io.github.safeuq.ideate.client.ui.LocalHardwareKeyboard
import io.github.safeuq.ideate.client.ui.LocalSoftKeyboardOpen
import io.github.safeuq.ideate.client.ui.PhoneScreenTest
import io.github.safeuq.ideate.client.ui.Place
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/**
 * Two projects on one connection, each with a file open; the project that comes to the front has
 * the focus where it was. A phone has a screen for each project, the wide layout one for both.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/963
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class ProjectFocusTest {
  private val main = StandardTestDispatcher()
  private val fakeBackend = FakeBackend()
  private val controller by lazy { testConnectController() }

  /** The backend's Hierarchy window of /work/beta. */
  private lateinit var hierarchy: BeToolWindow

  @BeforeTest fun setMain() = Dispatchers.setMain(main)

  @AfterTest
  fun closeAll() {
    controller.close()
    fakeBackend.close()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
    Dispatchers.resetMain()
  }

  private fun settle() {
    // A session connects on a thread of its own; settle() only sees work that is queued.
    Thread.getAllStackTraces()
      .keys
      .filter { it.name == "client-session-connect" }
      .forEach { it.join(5_000) }
    fakeBackend.settle()
    main.scheduler.runCurrent()
  }

  private fun ComposeUiTest.settleAll() {
    repeat(3) {
      settle()
      waitForIdle()
    }
  }

  private fun path(project: String) = "/work/$project/File.java"

  /**
   * Connects to /work/alpha with its file open, as after a reconnect: no view asked for it. The
   * file of /work/beta is opened by hand.
   */
  private fun connect() {
    val projects = mutableMapOf<String, RdProjectId>()
    val composites = mutableMapOf<String, RdFileEditorCompositeId>()
    val known = mutableMapOf<String, Int>()
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      listOf("alpha", "beta").forEachIndexed { index, name ->
        val solution = protocol.addSolution(index + 1, "/work/$name")
        solution.isLoaded.set(true)
        projects[name] = solution.projectId
        if (name == "beta") hierarchy = addToolWindow(solution, "Hierarchy")
        composites[name] =
          protocol.answerFileOpen(
            solution.projectId,
            path(name),
            index + 1,
            index + 1,
            known = known,
          )
      }
    }
    fakeBackend.settle()
    controller.newSession =
      { link, _, identity, savedEditors, project, inForeground, onProjectSwitch, onAccepted ->
        onAccepted(ClientCertificate.create(link, "test"))
        ClientSession(
          link,
          path("alpha").takeIf { project != "/work/beta" },
          identity,
          savedEditors,
          project,
          inForeground = inForeground,
          onProjectSwitch = onProjectSwitch,
          sharedConnection = fakeBackend.connection,
        )
      }
    controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null)
    settle()
    val deadline = System.nanoTime() + 5_000_000_000
    while (shown.state.value.project.openProjects.size < 2 && System.nanoTime() < deadline) {
      Thread.sleep(10)
      settle()
    }
    fakeBackend.backend { it.sendEditorSchemes() }
    val beta = assertNotNull(controller.projectSession("/work/beta"))
    settle()
    beta.open(path("beta"))
    settle()
    listOf("alpha", "beta").forEachIndexed { index, name ->
      fakeBackend.backend {
        val fileId = RdFileIdNew(index + 1, index + 1, 0)
        it.openDocument(
          projects.getValue(name),
          path(name),
          "text",
          fileId = fileId,
          withCaret = true,
        )
        it.setCompositeEditor(composites.getValue(name), index + 1)
      }
      settle()
    }
  }

  private val shown
    get() = assertNotNull(controller.session)

  private fun ComposeUiTest.show(project: String) {
    controller.showProject("/work/$project")
    settleAll()
    assertEquals(path(project), shown.state.value.selectedEditor)
  }

  /** A letter typed arrives in the editor of the project on screen. */
  private fun ComposeUiTest.assertTypes(where: String) {
    val before = shown.state.value.text()
    onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.X) }
    settleAll()
    assertEquals("x$before", shown.state.value.text(), where)
  }

  private fun io.github.safeuq.ideate.client.session.SessionState.text() =
    editors.first { it.path == selectedEditor }.text

  private fun inEachLayout(check: ComposeUiTest.(layout: String) -> Unit) {
    connect()
    for ((layout, size) in listOf("phone" to (411 to 800), "wide" to (1200 to 900))) {
      showUi(
        size.first,
        size.second,
        { EditorApp(controller, shown, testFonts) },
        StandardTestDispatcher(),
      ) {
        settleAll()
        check(layout)
      }
      showUi(size.first, size.second, { DesktopApp() }, StandardTestDispatcher()) {
        settleAll()
        check("$layout, on a desktop")
      }
    }
  }

  @Composable
  private fun DesktopApp() =
    CompositionLocalProvider(LocalPopupHost provides PhoneScreenTest.DesktopPopups) {
      EditorApp(controller, shown, testFonts)
    }

  /**
   * On a desktop the restored editor has the focus after the first connect, as from
   * `EditorsSplitters.openFilesAsync(requestFocus = true)`; the restored Terminal beside it hasn't.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/983
   */
  @Test
  fun aDesktopsEditorHasTheFocusAfterTheConnect() {
    connect()
    shown.saveLayout(
      SavedLayout(
        setOf("Terminal"),
        emptyMap(),
        emptyMap(),
        places = mapOf("Terminal" to Place.BOTTOM_LEFT),
      ),
    )
    showUi(1200, 900, { DesktopApp() }, StandardTestDispatcher()) {
      settleAll()
      assertTypes("right after the connect")
      restoreLayout()
      assertEquals(1, shown.state.value.terminals.size)
      assertTypes("beside the restored Terminal")
    }
  }

  /** A dialog that is open by then keeps the keys. */
  @Test
  fun aDialogOpenAtTheConnectKeepsTheKeys() {
    connect()
    fakeBackend.backend { it.showLuxDialog(1, LxSize(400, 200)) }
    settle()
    showUi(1200, 900, { DesktopApp() }, StandardTestDispatcher()) {
      settleAll()
      assertEquals(1, shown.state.value.luxDialogs.size)
      onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.X) }
      settleAll()
      assertEquals("text", shown.state.value.text())
    }
  }

  /** Android's editor doesn't take it: the soft keyboard would open. */
  @Test
  fun aPhonesEditorWaitsForATapAfterTheConnect() {
    connect()
    showUi(411, 800, { EditorApp(controller, shown, testFonts) }, StandardTestDispatcher()) {
      settleAll()
      onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.X) }
      settleAll()
      assertEquals("text", shown.state.value.text())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/984
   *
   * With a hardware keyboard on Android the letters went nowhere until a tap in the editor. The
   * soft keyboard stays closed.
   */
  @Test
  fun withAHardwareKeyboardTheEditorHasTheFocusAfterTheConnect() {
    connect()
    var softKeyboardIsOpen = false
    var opened = 0
    val softKeyboard =
      object : SoftwareKeyboardController {
        override fun show() {
          softKeyboardIsOpen = true
          opened++
        }

        override fun hide() {
          softKeyboardIsOpen = false
        }
      }
    // As Android does: a view that takes text opens it with the focus.
    val opensKeyboard: (EditorTextTarget) -> Modifier = {
      Modifier.onFocusChanged { if (it.hasFocus) softKeyboard.show() }
    }
    val screen: @Composable () -> Unit = {
      CompositionLocalProvider(
        LocalHardwareKeyboard provides true,
        LocalSoftwareKeyboardController provides softKeyboard,
        LocalSoftKeyboardOpen provides { softKeyboardIsOpen },
        LocalEditorTextInput provides opensKeyboard,
      ) {
        EditorApp(controller, shown, testFonts)
      }
    }
    for (width in listOf(411, 1200)) showUi(width, 900, screen, StandardTestDispatcher()) {
      settleAll()
      assertTypes("$width wide")
      assertTrue(opened > 0, "the focus opens it, $width wide")
      assertFalse(softKeyboardIsOpen, "$width wide")
      opened = 0
    }
  }

  /** The first project's file was open at the connect, so nothing had asked for the focus. */
  @Test
  fun theEditorOfTheProjectInFrontTakesTheLetters() = inEachLayout { layout ->
    for (project in listOf("beta", "alpha", "beta", "alpha")) {
      show(project)
      assertTypes("$layout, $project")
    }
  }

  /** A tool window that had the focus has it again, and only in its project. */
  @Test
  fun aToolWindowGetsItsFocusBack() = inEachLayout { layout ->
    show("beta")
    shown.showToolWindow("Project", focus = true)
    settleAll()
    assertEquals("Project", shown.activeToolWindow, layout)
    show("alpha")
    assertTypes("$layout, alpha")
    show("beta")
    assertEquals("Project", shown.activeToolWindow, layout)
    // The editor had the focus last: the window's request from before is not carried out again.
    shown.selectEditor(path("beta"), requestFocus = true)
    settleAll()
    assertTypes("$layout, beta")
    show("alpha")
    show("beta")
    assertTypes("$layout, beta again")
    show("alpha")
  }

  /**
   * An open Terminal doesn't take the focus when its project comes back, and the other project,
   * whose Terminal is closed, neither gets a shell from it nor loses its focus to it.
   */
  @Test
  fun anOpenTerminalLeavesTheFocusToTheEditor() {
    connect()
    showUi(1200, 900, { EditorApp(controller, shown, testFonts) }, StandardTestDispatcher()) {
      restoreLayout()
      shown.showToolWindow("Terminal", focus = true)
      restoreLayout()
      assertEquals("Terminal", shown.activeToolWindow)
      assertEquals(1, shown.state.value.terminals.size)
      shown.selectEditor(path("alpha"), requestFocus = true)
      settleAll()
      assertTypes("alpha, beside the Terminal")
      repeat(2) {
        show("beta")
        restoreLayout()
        assertTypes("beta")
        // Never shown before: the standard layout, not the first project's windows.
        assertEquals(emptyList(), shown.state.value.terminals)
        show("alpha")
        restoreLayout()
        onNodeWithText("Terminal").assertExists()
        assertTypes("alpha again")
      }
    }
  }

  /**
   * The Terminal was open when the project was last left: it is shown again without the focus, as
   * `ToolWindowManagerImpl.registerToolWindow` does for a window docked in the frame. Its shell
   * starts some time after the window shows.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/970
   */
  @Test
  fun aTerminalRestoredAtTheFirstOpeningLeavesTheFocusToTheEditor() {
    connect()
    val sessions = listOf(shown, assertNotNull(controller.projectSession("/work/beta")))
    for (session in sessions) session.saveLayout(
      SavedLayout(
        setOf("Terminal"),
        emptyMap(),
        emptyMap(),
        places = mapOf("Terminal" to Place.BOTTOM_LEFT),
      ),
    )
    showUi(1200, 900, { EditorApp(controller, shown, testFonts) }, StandardTestDispatcher()) {
      restoreLayout()
      assertEquals(1, shown.state.value.terminals.size)
      assertEquals(null, shown.activeToolWindow, "at the connect")
      show("beta")
      restoreLayout()
      assertEquals(1, shown.state.value.terminals.size)
      assertEquals(null, shown.activeToolWindow, "at the second project's opening")
      assertTypes("beta, beside the restored Terminal")
      // Asked for by hand, it takes the focus.
      shown.showToolWindow("Terminal", focus = true)
      settleAll()
      assertEquals("Terminal", shown.activeToolWindow)
    }
  }

  /** A saved window the backend doesn't list (Debug without a run) keeps no one waiting. */
  @Test
  fun theOtherProjectsWindowsDontStayWhileASavedOneIsMissing() {
    connect()
    showUi(1200, 900, { EditorApp(controller, shown, testFonts) }, StandardTestDispatcher()) {
      restoreLayout()
      show("beta")
      restoreLayout()
      shown.saveLayout(
        SavedLayout(
          setOf("Project", "Debug"),
          emptyMap(),
          emptyMap(),
          places = mapOf("Project" to Place.LEFT_TOP, "Debug" to Place.BOTTOM_LEFT),
        ),
      )
      show("alpha")
      restoreLayout()
      shown.showToolWindow("Terminal", focus = true)
      restoreLayout()
      onNodeWithText("Terminal").assertExists()
      show("beta")
      restoreLayout()
      onNodeWithText("Terminal").assertDoesNotExist()
    }
  }

  /**
   * The backend empties a window it is told is hidden (issue 880), so it isn't told that while the
   * screen still shows the windows of the project before.
   */
  @Test
  fun aBackendWindowIsNotHiddenByASwitch() {
    connect()
    showUi(1200, 900, { EditorApp(controller, shown, testFonts) }, StandardTestDispatcher()) {
      restoreLayout()
      show("beta")
      restoreLayout()
      fakeBackend.backend { hierarchy.state.set(BeToolWindowState.ActiveAndFocused) }
      restoreLayout()
      // The screen's answer: the window is open, and has the focus although it is empty.
      val states = mutableListOf<BeToolWindowState>()
      fakeBackend.backend { hierarchy.state.advise(Lifetime.Eternal) { states += it } }
      settle()
      assertEquals(listOf(BeToolWindowState.ActiveAndFocused), states.toList())
      show("alpha")
      restoreLayout()
      show("beta")
      restoreLayout()
      assertFalse(BeToolWindowState.Hidden in states.toList(), "states: $states")
    }
  }

  /** The project's window layout is read and saved on other threads. */
  private fun ComposeUiTest.restoreLayout() =
    repeat(20) {
      Thread.sleep(30)
      settleAll()
    }

  /** Recent Files opened over the first project gives the keys back in the one on screen. */
  @Test
  fun aPopupClosedAfterTheSwitchGivesTheKeysToTheProjectInFront() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    connect()
    showUi(1200, 900, { EditorApp(controller, shown, testFonts) }, StandardTestDispatcher()) {
      settleAll()
      show("beta")
      shown.showToolWindow("Project", focus = true)
      settleAll()
      show("alpha")
      assertTypes("alpha")
      onAllNodes(isRoot()).onLast().performKeyInput {
        withKeyDown(Key.MetaLeft) { pressKey(Key.E) }
      }
      settleAll()
      onNodeWithText("Recent Files").assertExists()
      show("beta")
      onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.Escape) }
      settleAll()
      onNodeWithText("Recent Files").assertDoesNotExist()
      assertEquals("Project", shown.activeToolWindow)
    }
  }
}
