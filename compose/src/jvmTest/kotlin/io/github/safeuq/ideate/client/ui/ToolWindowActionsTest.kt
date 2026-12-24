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
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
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
  private fun screen(width: Int = 1200, height: Int = 900, check: ComposeUiTest.() -> Unit) {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/home/demo") }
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
