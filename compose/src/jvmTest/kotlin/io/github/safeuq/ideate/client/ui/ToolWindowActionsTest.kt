package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.uiautomation.BeEditorImpl
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.ide.model.uiautomation.BeTab
import com.jetbrains.ide.model.uiautomation.BeToolWindow
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxKeyEventType
import com.jetbrains.rd.ide.model.LxLocalBeControl
import com.jetbrains.rd.ide.model.LxLocalComponentId
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.LxRect
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdFileIdInMem
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionItemRow
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.ResizableWindow
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addToolWindow
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.projectRow
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.lux.KEY_ESCAPE
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The keys of IntelliJ's Window | Active Tool Window on a desktop screen, macOS keymap.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/678
 */
@OptIn(ExperimentalTestApi::class)
class ToolWindowActionsTest {
  private val fakeBackend = FakeBackend()
  private val windows = ToolWindowState()
  private lateinit var session: ClientSession
  private var size by mutableStateOf(DpSize.Zero)
  private var softKeyboardIsOpen = false

  @AfterTest
  fun reset() {
    fakeBackend.close()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  /** The screen with Project open at the left and Structure under it. */
  private fun screen(
    width: Int = 1200,
    height: Int = 900,
    scene: IProtocol.(Solution) -> Unit = {},
    check: ComposeUiTest.() -> Unit,
  ) {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    fakeBackend.backend { protocol -> protocol.scene(protocol.addSolution(1, "/home/demo")) }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    windows.open(ToolWindow.STRUCTURE)
    size = DpSize(width.dp, height.dp)
    showUi(
      width,
      height,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalSoftKeyboardOpen provides { softKeyboardIsOpen },
        ) {
          ResizableWindow(size) {
            ClientScreen(session.state.collectAsState().value, session, windows = windows)
          }
        }
      },
      check,
    )
  }

  private fun ComposeUiTest.press(key: Key, modifiers: List<Key> = emptyList()) {
    // A hint over the screen is a root of its own.
    onAllNodes(isRoot()).onFirst().performKeyInput { withKeysDown(modifiers) { pressKey(key) } }
    waitForIdle()
  }

  private fun open() = windows.open.values.map { it.id }.toSet()

  @Test
  fun hideActiveAndJumpToLast() = screen {
    press(Key.One, listOf(Key.MetaLeft))
    assertEquals("Project", session.activeToolWindow)
    press(Key.Escape, listOf(Key.ShiftLeft))
    assertEquals(setOf("Structure"), open())
    assertNull(session.activeToolWindow)
    // Project was the last one used, and it is hidden: nothing to hide.
    press(Key.Escape, listOf(Key.ShiftLeft))
    assertEquals(setOf("Structure"), open())
    press(Key.F12)
    assertEquals(setOf("Project", "Structure"), open())
    assertEquals("Project", session.activeToolWindow)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1126
   *
   * A right click in Project gives it the focus, but the last window stayed the one before it, and
   * F12 went there.
   */
  @Test
  fun aRightClickMakesTheWindowTheLastOneUsed() =
    screen(
      scene = { solution ->
        addProjectPane(solution, mapOf(1 to projectRow(null, "demo", true)))
      },
    ) {
      press(Key.Seven, listOf(Key.MetaLeft))
      assertEquals("Structure", session.activeToolWindow)
      val row = onAllNodesWithText("demo").fetchSemanticsNodes().first { it.boundsInRoot.top > 40f }
      onRoot().performMouseInput { rightClick(row.boundsInRoot.center) }
      waitForIdle()
      assertEquals("Project", session.activeToolWindow)
      press(Key.Escape, listOf(Key.ShiftLeft))
      assertEquals(setOf("Structure"), open())
      press(Key.F12)
      assertEquals(setOf("Project", "Structure"), open())
      assertEquals("Project", session.activeToolWindow)
    }

  /** The window's own key: it opened a hidden window without giving it the focus. */
  @Test
  fun aWindowOpenedByItsKeyTakesTheFocus() = screen {
    press(Key.One, listOf(Key.MetaLeft))
    press(Key.One, listOf(Key.MetaLeft))
    assertEquals(setOf("Structure"), open())
    press(Key.One, listOf(Key.MetaLeft))
    assertEquals(setOf("Project", "Structure"), open())
    assertEquals("Project", session.activeToolWindow)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/786
   *
   * ⌘W in a window without a tab to close hides it (`ToolWindowContentUi.computeCloseTarget`).
   */
  @Test
  fun commandWHidesTheFocusedWindow() = screen {
    press(Key.One, listOf(Key.MetaLeft))
    press(Key.W, listOf(Key.MetaLeft))
    assertEquals(setOf("Structure"), open())
    assertNull(session.activeToolWindow)
    press(Key.W, listOf(Key.MetaLeft))
    assertEquals(setOf("Structure"), open())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/792
   *
   * Upright and on a phone held sideways one window shows at a time: it is the one with the focus.
   */
  @Test
  fun theFocusedWindowShowsAndKeepsTheFocusInAnotherLayout() = screen {
    press(Key.One, listOf(Key.MetaLeft))
    for (other in
      listOf(DpSize(500.dp, 900.dp), DpSize(1200.dp, 500.dp), DpSize(1200.dp, 900.dp))) {
      size = other
      settle()
      assertEquals("Project", session.activeToolWindow, "$other")
    }
    press(Key.One, listOf(Key.MetaLeft))
    assertEquals(setOf("Structure"), open(), "its key hides it: it has the focus")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/792
   *
   * The commit message box is one view among others in its window: the window got the focus back,
   * and the letters went to its first view.
   */
  @Test
  fun typingGoesOnInAWindowsFieldInAnotherLayout() =
    screen(
      scene = { solution ->
        expectEditorSchemes()
        val commit = addToolWindow(solution, "Commit")
        val panel = addLuxPanel(5)
        val document =
          openDocument(
            solution.projectId,
            "message",
            "",
            TextControlLocation.Unknown,
            RdFileIdInMem("message"),
            withCaret = true,
            controlName = "message",
          )
        val control =
          documentsOperationModel.documents.getValue(document).textControls.keys.single()
        val message = LxLocalBeControl(BeEditorImpl(control))
        message.bounds.set(LxRect(0, 100, 300, 100))
        message.visible.set(true)
        panel.localComponents[LxLocalComponentId(0)] = message
        commit.content.tabs.add(BeTab(BeLabel(false), BeneluxView(5), false))
      },
    ) {
      fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
      windows.open(ToolWindow("Commit", "Commit", null, Place.LEFT_TOP))
      settle()
      fun message() = session.state.value.embeddedEditors["kernel:message"]?.text
      onRoot().performMouseInput { click(Offset(120f, 215f)) }
      settle()
      var typed = ""
      for ((letter, other) in
        listOf(Key.A to DpSize(500.dp, 900.dp), Key.B to DpSize(1200.dp, 900.dp))) {
        press(letter)
        size = other
        settle()
        press(Key.C)
        settle()
        typed += if (letter == Key.A) "ac" else "bc"
        assertEquals(typed, message(), "$other")
      }
    }

  private lateinit var git: BeToolWindow

  /** Git with [names] as its tabs, each painted by the backend and closeable but the first. */
  private fun IProtocol.addGitTabs(vararg names: String) = names.forEachIndexed { index, name ->
    addLuxPanel(5 + index)
    val label = BeLabel(false).also { it.text.value = name }
    git.content.tabs.add(BeTab(label, BeneluxView(5 + index), index > 0))
  }

  /** Lets both sides answer each other, and the screen draw it. */
  private fun ComposeUiTest.settle() =
    repeat(3) {
      fakeBackend.settle()
      waitForIdle()
    }

  /** Opens the ⋮ of the focused window: the lowest one, or the highest of the left side. */
  private fun ComposeUiTest.openOptions(lowest: Boolean) {
    val buttons =
      onAllNodesWithContentDescription(IdeateBundle.message("toolwindow.options"))
        .fetchSemanticsNodes()
        .map { it.boundsInRoot.center }
    val button = if (lowest) buttons.maxBy { it.y } else buttons.minBy { it.y }
    onRoot().performMouseInput { click(button) }
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1153
   *
   * Close All in a window's ⋮ closes the tabs that can be closed, here all but the first.
   */
  @Test
  fun closeAllInTheOptionsClosesTheTabsThatCanBeClosed() =
    screen(
      scene = { solution ->
        git = addToolWindow(solution, "Version Control")
        addGitTabs("Log", "Console", "Blame")
      },
    ) {
      press(Key.Nine, listOf(Key.MetaLeft))
      settle()
      fun tabs() = session.state.value.toolWindowsState.backendViews["Version Control"]?.tabs
      assertEquals(listOf("Log", "Console", "Blame"), tabs())
      openOptions(lowest = false)
      onAllNodesWithText("Hide").assertCountEquals(0)
      onNodeWithText("Close All").performClick()
      settle()
      assertEquals(listOf("Log"), tabs())
      openOptions(lowest = false)
      onAllNodesWithText("Close All").assertCountEquals(0)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1153
   *
   * Terminal's ⋮ has Hide, which other windows have in a tab's menu
   * (`CLEANED_TOOL_WINDOW_CONTEXT_MENUS`), and Close All.
   */
  @Test
  fun terminalsOptionsHaveCloseAllAndHide() = screen {
    session.openTerminal()
    settle()
    windows.open(ToolWindow.TERMINAL)
    settle()
    openOptions(lowest = true)
    onNodeWithText("Hide").performClick()
    settle()
    assertTrue("Terminal" !in open())
    windows.open(ToolWindow.TERMINAL)
    settle()
    assertEquals(1, session.state.value.terminalWindowTabs.size)
    openOptions(lowest = true)
    onNodeWithText("Close All").performClick()
    waitUntil(timeoutMillis = 5_000) { session.state.value.terminalWindowTabs.isEmpty() }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1153
   *
   * A Terminal tab's menu has none of the window's rows, so its ⋮ must have them all, also on a
   * phone held upright with more tabs than fit, side by side or grouped in one drop-down.
   */
  @Test
  fun terminalsOptionsHaveTheWindowsRowsOnAPhone() =
    screen(360, 800) {
      repeat(5) { session.openTerminal() }
      settle()
      val button =
        onAllNodesWithContentDescription("Terminal").fetchSemanticsNodes().maxBy {
          it.boundsInRoot.top
        }
      onRoot().performTouchInput { click(button.boundsInRoot.center) }
      settle()
      assertEquals(5, session.state.value.terminalWindowTabs.size)
      repeat(2) {
        openOptions(lowest = true)
        for (row in
          listOf(
            "Close All",
            "Group Tabs",
            "View Mode",
            "Move To",
            "Resize",
            "Remove from Sidebar",
            "Hide",
          )) onNodeWithText(row).assertIsDisplayed()
        // The second round has the tabs in one drop-down.
        onNodeWithText("Group Tabs").performClick()
        waitForIdle()
        onAllNodesWithText("View Mode").assertCountEquals(0)
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1153
   *
   * Help is the last row of Project's ⋮ and asks before it opens the browser, as any link does.
   */
  @Test
  fun helpInProjectsOptionsOpensItsPage() = screen {
    press(Key.One, listOf(Key.MetaLeft))
    openOptions(lowest = false)
    onNodeWithText("Help").performClick()
    waitForIdle()
    assertEquals(
      listOf("https://www.jetbrains.com/help/idea/?viewingStructure.projectViews"),
      session.state.value.urlsToOpen,
    )
    val debug = windowHelpRows("Debug") {}
    assertEquals("Help", (debug.last() as MenuItem).label)
    assertEquals(emptyList(), windowHelpRows("Run") {})
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/786
   *
   * The focus went away with the closed tab, and the next ⌘W closed the editor's tab.
   */
  @Test
  fun commandWInATabKeepsTheFocusInTheWindow() =
    screen(
      scene = { solution ->
        git = addToolWindow(solution, "Version Control")
        addGitTabs("Log", "Console")
      },
    ) {
      press(Key.Nine, listOf(Key.MetaLeft))
      settle()
      session.selectBackendTab("Version Control", 1)
      settle()
      press(Key.Nine, listOf(Key.MetaLeft))
      if ("Version Control" !in open()) press(Key.Nine, listOf(Key.MetaLeft))
      settle()
      assertEquals("Version Control", session.activeToolWindow)
      press(Key.W, listOf(Key.MetaLeft))
      settle()
      assertEquals(
        1,
        session.state.value.toolWindowsState.backendViews["Version Control"]?.closeable?.size,
      )
      assertEquals("Version Control", session.activeToolWindow)
      press(Key.W, listOf(Key.MetaLeft))
      assertEquals(setOf("Structure"), open())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/785
   *
   * The focus went away with the old tab's content, and the second key went to the editor. A page
   * without rows takes the focus too.
   */
  @Test
  fun nextTabStaysInTheFocusedWindow() =
    screen(
      scene = { solution ->
        git = addToolWindow(solution, "Problems View")
        addGitTabs("File ", "Project Errors ")
      },
    ) {
      press(Key.Six, listOf(Key.MetaLeft))
      settle()
      assertEquals("Problems View", session.activeToolWindow)
      val project = onAllNodesWithText("No errors found by the IDE.")
      project.assertCountEquals(0)
      press(Key.RightBracket, listOf(Key.MetaLeft, Key.ShiftLeft))
      settle()
      project.assertCountEquals(1)
      assertEquals("Problems View", session.activeToolWindow)
      press(Key.LeftBracket, listOf(Key.MetaLeft, Key.ShiftLeft))
      settle()
      project.assertCountEquals(0)
      assertEquals("Problems View", session.activeToolWindow)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/786
   *
   * Git opened by ⌘9 for the first time had no content yet, and the focus stayed in the editor.
   */
  @Test
  fun aWindowWhoseContentComesLaterTakesTheFocus() =
    screen(scene = { solution -> git = addToolWindow(solution, "Version Control") }) {
      mainClock.autoAdvance = false
      press(Key.Nine, listOf(Key.MetaLeft))
      mainClock.advanceTimeBy(200)
      // The empty window itself has it until then (issue 1090).
      assertEquals("Version Control", session.activeToolWindow)
      onAllNodesWithTag("EmptyWindowFocus").assertCountEquals(1)
      fakeBackend.backend { protocol -> protocol.addGitTabs("Log") }
      repeat(3) {
        fakeBackend.settle()
        mainClock.advanceTimeBy(100)
        waitForIdle()
      }
      onAllNodesWithTag("EmptyWindowFocus").assertCountEquals(0)
      assertEquals("Version Control", session.activeToolWindow)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1090
   *
   * An empty window takes no text: Android closed the open soft keyboard until the content came.
   */
  @Test
  fun anOpenSoftKeyboardStaysWithTheEditorUntilTheContentComes() =
    screen(scene = { solution -> git = addToolWindow(solution, "Version Control") }) {
      softKeyboardIsOpen = true
      mainClock.autoAdvance = false
      press(Key.Nine, listOf(Key.MetaLeft))
      mainClock.advanceTimeBy(200)
      onAllNodesWithTag("EmptyWindowFocus").assertCountEquals(0)
      assertNull(session.activeToolWindow)
      fakeBackend.backend { protocol -> protocol.addGitTabs("Log") }
      repeat(3) {
        fakeBackend.settle()
        mainClock.advanceTimeBy(100)
        waitForIdle()
      }
      assertEquals("Version Control", session.activeToolWindow)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1067
   *
   * An empty Project Errors was only a sentence in the corner. It is in the middle, above two
   * links: Build Project and Inspect Code, as `setupEmptyStatusActions` adds them.
   */
  @Test
  fun emptyProjectErrorsOffersToBuildAndToInspect() = inspectionResults {
    val calls = CopyOnWriteArrayList<RdCallActionRequest>()
    fakeBackend.backend { protocol -> protocol.recordActionCalls(calls) }
    selectTab("Project Errors")
    val text = onAllNodesWithText("No errors found by the IDE.").onFirst()
    val links = onAllNodesWithText("Build Project", substring = true).onFirst()
    val above = text.getUnclippedBoundsInRoot()
    val below = links.getUnclippedBoundsInRoot()
    assertEquals(6f, (below.top - above.bottom).value, 1f)
    assertEquals((above.left + above.right).value, (below.left + below.right).value, 2f)
    links.performFirstLinkClick()
    links.performFirstLinkClick {
      it.item.let { link -> (link as LinkAnnotation.Clickable).tag } == "InspectCode"
    }
    settle()
    assertEquals(listOf("CompileDirty", "InspectCode"), calls.map { it.actionId })
  }

  /** Problems as the backend sends it after Inspect Code, the results selected. */
  private fun inspectionResults(check: ComposeUiTest.() -> Unit) =
    screen(
      scene = { solution ->
        expectEditorSchemes()
        // Along the bottom, where there is room for every tab.
        git = addToolWindow(solution, "Problems View", BePosition.BOTTOM)
        addGitTabs("File ", "Project Errors ", "Qodana", RESULTS)
        git.content.selectedIndex.set(3)
        openDocument(solution.projectId, "/home/demo/A.java", "class A {}")
      },
    ) {
      fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
      settle()
      press(Key.Six, listOf(Key.MetaLeft))
      settle()
      check()
    }

  private fun ComposeUiTest.selectTab(name: String) {
    onAllNodesWithText(name).onFirst().performMouseInput { click() }
    settle()
  }

  private fun problems() = session.state.value.toolWindowsState.backendViews["Problems View"]

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1044
   *
   * Problems always had its own two tabs, and the results of Inspect Code never showed.
   */
  @Test
  fun problemsShowsTheResultsOfAnInspection() = inspectionResults {
    onAllNodesWithText(RESULTS).assertCountEquals(1)
    onAllNodesWithTag("LuxPane").assertCountEquals(1)
    selectTab("Project Errors")
    assertEquals(1, problems()?.selectedTab)
    onAllNodesWithTag("LuxPane").assertCountEquals(0)
    onAllNodesWithText("No errors found by the IDE.").assertCountEquals(1)
    selectTab("File")
    assertEquals(0, problems()?.selectedTab)
    onAllNodesWithTag("LuxPane").assertCountEquals(0)
    onAllNodesWithText("No problems in", substring = true).assertCountEquals(1)
    selectTab(RESULTS)
    onAllNodesWithTag("LuxPane").assertCountEquals(1)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1044
   *
   * ⌘W closes the results only, and the window shows the tab from before again, not the neighbour.
   */
  @Test
  fun commandWClosesTheResultsOfAnInspection() = inspectionResults {
    selectTab("File")
    selectTab(RESULTS)
    onAllNodesWithTag("LuxPane").assertCountEquals(1)
    press(Key.W, listOf(Key.MetaLeft))
    settle()
    assertEquals(listOf("File ", "Project Errors ", "Qodana"), problems()?.tabs)
    assertEquals(0, problems()?.selectedTab)
    onAllNodesWithText(RESULTS).assertCountEquals(0)
    assertTrue("Problems View" in open())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1044
   *
   * The editor's problem counter shows the File tab, also over the results, and hides the window
   * only from there (`ProblemsView.toggleCurrentFileProblems`).
   */
  @Test
  fun theProblemCounterSelectsTheFileTab() = inspectionResults {
    fun clickCounter() {
      onAllNodesWithContentDescription("Inspections").onFirst().performMouseInput {
        click()
      }
      settle()
    }
    clickCounter()
    assertTrue("Problems View" in open())
    assertEquals(0, problems()?.selectedTab)
    selectTab(RESULTS)
    press(Key.Escape, listOf(Key.ShiftLeft))
    settle()
    assertTrue("Problems View" !in open())
    clickCounter()
    assertEquals(0, problems()?.selectedTab)
    clickCounter()
    assertTrue("Problems View" !in open())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1087
   *
   * The results once came with File still selected: the backend itself had said so. Whichever of
   * the new tab and its selection comes first, the results show.
   */
  @Test
  fun newResultsShowWhicheverOfTabAndSelectionComesFirst() {
    for (tabFirst in listOf(true, false)) inspectionResults {
      selectTab("File")
      fakeBackend.backend {
        val results =
          BeTab(BeLabel(false).apply { text.set("Inspection Results") }, BeneluxView(20), true)
        if (tabFirst) git.content.tabs.add(results)
        git.content.selectedIndex.set(4)
        if (!tabFirst) git.content.tabs.add(results)
      }
      settle()
      assertEquals(
        "Inspection Results",
        problems()?.run { tabs[selectedTab] },
        "tab first $tabFirst",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1056
   *
   * The counter opened Problems and the focus stayed in the editor: Down moved the caret, not the
   * selection in the list. Also with the window open on another tab.
   */
  @Test
  fun theProblemCounterGivesProblemsTheFocus() = inspectionResults {
    fun clickCounter() {
      onAllNodesWithContentDescription("Inspections").onFirst().performMouseInput { click() }
      settle()
    }
    press(Key.Escape, listOf(Key.ShiftLeft))
    settle()
    assertNull(session.activeToolWindow)
    clickCounter()
    assertEquals("Problems View", session.activeToolWindow)
    selectTab(RESULTS)
    // Into the editor.
    onRoot().performMouseInput { click(Offset(900f, 300f)) }
    settle()
    assertNull(session.activeToolWindow)
    clickCounter()
    assertEquals(0, problems()?.selectedTab)
    assertEquals("Problems View", session.activeToolWindow)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1090
   *
   * The first time Problems opens, its tabs come later. Until then keys went to the editor.
   */
  @Test
  fun problemsHasTheFocusBeforeItsTabsCome() =
    screen(
      scene = { solution ->
        expectEditorSchemes()
        git = addToolWindow(solution, "Problems View", BePosition.BOTTOM)
        openDocument(solution.projectId, "/home/demo/A.java", "class A {\n}\n")
      },
    ) {
      fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
      settle()
      onRoot().performMouseInput { click(Offset(900f, 300f)) }
      settle()
      press(Key.DirectionUp)
      press(Key.DirectionUp)
      fun caret() = session.state.value.editors.single().caret
      val before = caret()
      onAllNodesWithContentDescription("Inspections").onFirst().performMouseInput { click() }
      settle()
      assertEquals("Problems View", session.activeToolWindow)
      press(Key.DirectionDown)
      settle()
      assertEquals(before, caret())
      fakeBackend.backend { protocol -> protocol.addGitTabs("File ", "Project Errors ") }
      settle()
      onAllNodesWithTag("EmptyWindowFocus").assertCountEquals(0)
      assertEquals("Problems View", session.activeToolWindow)
      press(Key.DirectionDown)
      settle()
      assertEquals(before, caret())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1056
   *
   * A click on a window's button in the strip opened it and the focus stayed where it was.
   */
  @Test
  fun aWindowOpenedByItsButtonTakesTheFocus() = screen {
    fun clickButton() {
      val button =
        onAllNodesWithContentDescription("Project").fetchSemanticsNodes().minBy {
          it.boundsInRoot.left
        }
      onRoot().performMouseInput { click(button.boundsInRoot.center) }
      settle()
    }
    clickButton()
    assertEquals(setOf("Structure"), open())
    assertNull(session.activeToolWindow)
    clickButton()
    assertEquals(setOf("Project", "Structure"), open())
    assertEquals("Project", session.activeToolWindow)
    clickButton()
    assertEquals(setOf("Structure"), open())
    assertNull(session.activeToolWindow)
  }

  @Test
  fun hideAllAndTheSameKeyAgain() = screen {
    press(Key.One, listOf(Key.MetaLeft))
    press(Key.F12, listOf(Key.ShiftLeft, Key.MetaLeft))
    assertEquals(emptySet(), open())
    assertNull(session.activeToolWindow)
    press(Key.F12, listOf(Key.ShiftLeft, Key.MetaLeft))
    assertEquals(setOf("Project", "Structure"), open())
    // Shown again by hand in between: the key hides again.
    press(Key.F12, listOf(Key.ShiftLeft, Key.MetaLeft))
    press(Key.One, listOf(Key.MetaLeft))
    press(Key.F12, listOf(Key.ShiftLeft, Key.MetaLeft))
    assertEquals(emptySet(), open())
    press(Key.F12, listOf(Key.ShiftLeft, Key.MetaLeft))
    assertEquals(setOf("Project"), open())
  }

  @Test
  fun resizeAndMaximizeOnlyTheFocusedWindow() = screen {
    fun width() = windowWidth()
    val before = width()
    press(Key.DirectionRight, listOf(Key.CtrlLeft, Key.AltLeft))
    assertEquals(before, width())
    press(Key.One, listOf(Key.MetaLeft))
    press(Key.DirectionRight, listOf(Key.CtrlLeft, Key.AltLeft))
    val stretched = width()
    assertTrue(stretched > before, "$before, then $stretched")
    press(Key.DirectionUp, listOf(Key.CtrlLeft, Key.AltLeft))
    assertEquals(stretched, width())
    press(Key.DirectionLeft, listOf(Key.CtrlLeft, Key.AltLeft))
    assertEquals(before, width())
    press(Key.Apostrophe, listOf(Key.ShiftLeft, Key.MetaLeft))
    assertTrue(width() > 2 * before, "maximized: ${width()}")
    press(Key.Apostrophe, listOf(Key.ShiftLeft, Key.MetaLeft))
    assertEquals(before, width())
  }

  /** Runs the selected row, as Enter does. */
  private fun ComposeUiTest.chooseFound() {
    val popup = checkNotNull(session.state.value.search)
    session.searchEverywhere?.choose(popup.rows[popup.selected], popup)
    settle()
  }

  /** Find Action's rows for [query]: name and whether it works. The search stays open. */
  private fun ComposeUiTest.find(query: String): List<Pair<String, Boolean>> {
    if (session.state.value.search == null) press(Key.A, listOf(Key.ShiftLeft, Key.MetaLeft))
    settle()
    session.searchEverywhere?.query(query)
    settle()
    return session.state.value.search?.rows.orEmpty().filterIsInstance<ActionItemRow>().map {
      it.action.text to it.action.enabled
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/801
   *
   * Find Action has Stretch and Maximize for the window it was opened from, and runs them on it;
   * the window keeps its focus under the search.
   */
  @Test
  fun findActionResizesTheWindowItWasOpenedFrom() = screen {
    press(Key.One, listOf(Key.MetaLeft))
    val before = windowWidth()
    val rows = find("stretch to")
    assertEquals(setOf("Stretch to Left" to true, "Stretch to Right" to true), rows.toSet())
    find("stretch to right")
    chooseFound()
    assertTrue(windowWidth() > before, "$before, then ${windowWidth()}")
    assertEquals("Project", session.activeToolWindow, "the window keeps the focus")
    assertEquals(listOf("Maximize Tool Window" to true), find("maximize tool window"))
    chooseFound()
    assertTrue(windowWidth() > 2 * before, "maximized: ${windowWidth()}")
    assertEquals(listOf("Restore Tool Window Size" to true), find("maximize tool window"))
    session.searchEverywhere?.close()
    settle()
    // From the editor there is nothing to resize.
    press(Key.Escape)
    assertNull(session.activeToolWindow)
    assertEquals(emptyList(), find("stretch to").filter { it.second })
    assertEquals(emptyList(), find("maximize tool window").filter { it.second })
  }

  /** `ResizeToolWindowAction.update`: only the directions the window's side has. */
  @Test
  fun aBottomWindowStretchesUpAndDown() {
    assertEquals(
      setOf("ResizeToolWindowUp", "ResizeToolWindowDown", "MaximizeToolWindow"),
      resizeActions(Side.BOTTOM, maximized = false).keys,
    )
  }

  /** The left islands' width: the widest rounded shape that starts at the left bar. */
  private fun ComposeUiTest.windowWidth(): Float =
    onRoot()
      .fetchSemanticsNode()
      .let { root -> generateSequence(listOf(root)) { it.flatMap { node -> node.children } } }
      .takeWhile { it.isNotEmpty() }
      .flatten()
      .filter { node ->
        node.config.getOrNull(SemanticsProperties.Shape) is RoundedCornerShape &&
          node.boundsInRoot.left == 36f &&
          node.boundsInRoot.height > 90
      }
      .maxOf { it.boundsInRoot.width }

  @Test
  fun escapeGivesTheEditorTheFocus() = screen {
    press(Key.One, listOf(Key.MetaLeft))
    press(Key.Escape)
    assertNull(session.activeToolWindow)
    assertEquals(setOf("Project", "Structure"), open())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/852
   *
   * In a window the backend paints, Escape did nothing when the panel had no use for it. One the
   * panel uses, and one that comes back after the focus went to another window, move nothing.
   */
  @Test
  fun escapeLeavesAPaintedWindowOnlyWhenThePanelHasNoUseForIt() {
    val answer = AtomicReference("uses it")
    val kept = AtomicReference<LxKeyEvent>()
    lateinit var panel: LxPanel
    screen(
      scene = { solution ->
        panel = addLuxPanel(9)
        panel.events.advise(Lifetime.Eternal) { event ->
          if (event !is LxKeyEvent || event.type != LxKeyEventType.Pressed) return@advise
          if (answer.get() == "sends it back") panel.unprocessedKeyEvents.fire(event)
          else kept.compareAndSet(null, event)
        }
        git = addToolWindow(solution, "Problems View", BePosition.BOTTOM)
        addGitTabs("File ")
        addToolWindow(solution, "Version Control")
          .content
          .tabs
          .add(BeTab(BeLabel(false), BeneluxView(9), false))
      },
    ) {
      fun openAndPressEscape() {
        if (session.activeToolWindow != "Version Control") press(Key.Nine, listOf(Key.MetaLeft))
        settle()
        onNodeWithTag("LuxPane").performMouseInput { click(center) }
        settle()
        assertEquals("Version Control", session.activeToolWindow)
        press(Key.Escape)
        settle()
      }
      openAndPressEscape()
      assertEquals(KEY_ESCAPE, kept.get().keyCode)
      assertEquals("Version Control", session.activeToolWindow, "the panel used it")

      press(Key.Six, listOf(Key.MetaLeft))
      settle()
      assertEquals("Problems View", session.activeToolWindow)
      assertTrue("Version Control" in open(), "the panel is still there")
      fakeBackend.backend { panel.unprocessedKeyEvents.fire(kept.get()) }
      settle()
      assertEquals("Problems View", session.activeToolWindow, "it came back too late")

      answer.set("sends it back")
      openAndPressEscape()
      assertNull(session.activeToolWindow)
      assertTrue("Version Control" in open())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/552
   *
   * On a phone held upright a tool window covers the editor. The shortcuts work there too: the
   * covered editor gave the focus to nothing, and then no key reached the screen.
   */
  @Test
  fun shortcutsWorkWhileAWindowCoversTheEditorOnAPhone() =
    screen(411, 800) {
      val button =
        onAllNodesWithContentDescription("Project").fetchSemanticsNodes().maxBy {
          it.boundsInRoot.top
        }
      onRoot().performTouchInput { click(button.boundsInRoot.center) }
      mainClock.advanceTimeBy(2_000)
      waitForIdle()
      assertTrue("Project" in open())
      press(Key.F12, listOf(Key.ShiftLeft, Key.MetaLeft))
      assertTrue("Project" !in open(), "the key hides the windows: ${open()}")
    }

  /** `ResizeToolWindowAction`: "to Left" makes the left window smaller and the right one larger. */
  @Test
  fun stretchingGoesTheWayTheKeySays() {
    fun grows(action: ToolWindowAction) =
      listOf(Side.LEFT, Side.RIGHT, Side.BOTTOM).map(action::grows)
    assertEquals(listOf(false, true, null), grows(ToolWindowAction.RESIZE_LEFT))
    assertEquals(listOf(true, false, null), grows(ToolWindowAction.RESIZE_RIGHT))
    assertEquals(listOf(null, null, true), grows(ToolWindowAction.RESIZE_UP))
    assertEquals(listOf(null, null, false), grows(ToolWindowAction.RESIZE_DOWN))
  }
}

private const val RESULTS = "Inspections on File 'A.java'"
