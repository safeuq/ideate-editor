package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeysDown
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeTab
import com.jetbrains.ide.model.uiautomation.BeToolWindow
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.Solution
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.addToolWindow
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
 * The keys of IntelliJ's Window | Active Tool Window on a desktop screen, macOS keymap.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/678
 */
@OptIn(ExperimentalTestApi::class)
class ToolWindowActionsTest {
  private val fakeBackend = FakeBackend()
  private val windows = ToolWindowState()
  private lateinit var session: ClientSession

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
    showUi(
      width,
      height,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value, session, windows = windows)
        }
      },
      check,
    )
  }

  private fun ComposeUiTest.press(key: Key, modifiers: List<Key> = emptyList()) {
    onRoot().performKeyInput { withKeysDown(modifiers) { pressKey(key) } }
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
      assertEquals(1, session.state.value.backendViews["Version Control"]?.closeable?.size)
      assertEquals("Version Control", session.activeToolWindow)
      press(Key.W, listOf(Key.MetaLeft))
      assertEquals(setOf("Structure"), open())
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
      assertNull(session.activeToolWindow)
      fakeBackend.backend { protocol -> protocol.addGitTabs("Log") }
      repeat(3) {
        fakeBackend.settle()
        mainClock.advanceTimeBy(100)
        waitForIdle()
      }
      assertEquals("Version Control", session.activeToolWindow)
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
