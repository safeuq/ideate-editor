package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_DARK
import io.github.safeuq.ideate.client.ui.theme.ISLANDS_LIGHT
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Quick Switch Scheme (⌃`) on a desktop screen, macOS keymap.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/678
 */
@OptIn(ExperimentalTestApi::class)
class QuickSwitchSchemeTest {
  private val fakeBackend = FakeBackend()

  @AfterTest
  fun reset() {
    fakeBackend.close()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
    LafManager.loadState(null)
  }

  private fun screen(followsSystem: Boolean = false, check: ComposeUiTest.() -> Unit) {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    LafManager.loadState(null)
    LafManager.autodetect = followsSystem
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    showUi(
      1200,
      900,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value, session, windows = ToolWindowState())
        }
      },
    ) {
      press(Key.Grave, listOf(Key.CtrlLeft))
      onNodeWithText("Switch").assertExists()
      check()
    }
  }

  /** In the popup when one is open: it is the last root. */
  private fun ComposeUiTest.press(key: Key, modifiers: List<Key> = emptyList()) {
    onAllNodes(isRoot()).onLast().performKeyInput { withKeysDown(modifiers) { pressKey(key) } }
    waitForIdle()
  }

  @Test
  fun theSelectedThemeShowsAtOnceAndEscapeTakesItBack() = screen {
    press(Key.One)
    onNodeWithText("Islands Light").assertExists()
    press(Key.DirectionDown)
    mainClock.advanceTimeBy(600)
    assertEquals(ISLANDS_LIGHT, LafManager.currentTheme)
    press(Key.Escape)
    assertEquals(ISLANDS_DARK, LafManager.currentTheme)
    onAllNodesWithText("Islands Light").fetchSemanticsNodes().let { assertEquals(0, it.size) }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1119
   *
   * The list opens under a resting mouse: Theme stays selected until the mouse moves.
   */
  @Test
  fun aRestingMouseSelectsNothing() {
    for (moves in listOf(false, true)) screen {
      onNodeWithText("Keymap").performMouseInput {
        moveTo(center)
        if (moves) moveBy(Offset(3f, 0f))
      }
      press(Key.Enter)
      onNodeWithText(if (moves) "Configure Keymap…" else "Islands Light").assertExists()
    }
  }

  @Test
  fun aNumberChoosesATheme() = screen {
    press(Key.One)
    press(Key.Two)
    assertEquals(ISLANDS_LIGHT, LafManager.currentTheme)
  }

  @Test
  fun aNumberChoosesAKeymap() = screen {
    val second = KeymapManager.popupKeymaps()[1]
    press(Key.Two)
    onNodeWithText("Configure Keymap…").assertExists()
    press(Key.Two)
    assertEquals(second, KeymapManager.activeKeymap)
  }

  /** The places in JetBrains Client 263.7307.200, from the popup's edge. */
  @Test
  fun theTextStartsAt40AndAt60AfterTheIcons() = screen {
    // Unmerged: a row is one node with its texts otherwise.
    fun bounds(text: String) = onNodeWithText(text, useUnmergedTree = true).getBoundsInRoot()
    // A row starts 8 inside the popup.
    fun edge(row: String) = onNodeWithText(row).getBoundsInRoot().left - 8.dp
    assertEquals(40.dp, bounds("Theme").left - edge("Theme"))
    assertEquals(32.dp, bounds("2").right - edge("Theme"))
    press(Key.Two)
    assertEquals(60.dp, bounds("Configure Keymap…").left - edge("Configure Keymap…"))
    assertEquals(52.dp, bounds("2").right - edge("Configure Keymap…"))
  }

  /** `QuickChangeLookAndFeel.isEnabled`: Theme is grey, its number does nothing. */
  @Test
  fun noThemeWhileItFollowsTheSystem() =
    screen(followsSystem = true) {
      press(Key.One)
      onNodeWithText("Switch").assertExists()
      press(Key.Enter)
      onNodeWithText("Configure Keymap…").assertExists()
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1097
   *
   * The gear's rows, in `SettingsEntryPointGroup`'s order; Theme and Keymap open their list.
   */
  @Test
  fun theGearOpensSettingsThemeAndKeymap() = screen {
    press(Key.Escape)
    fun rows() =
      listOf("Run Anything…", "Settings…", "Theme…", "Keymap…").map {
        onNodeWithText(it).getBoundsInRoot().top
      }
    onNodeWithContentDescription("IDE and Project Settings").performClick()
    waitForIdle()
    assertEquals(rows().sorted(), rows())
    onNodeWithText("⌘,", useUnmergedTree = true).assertExists()
    onNodeWithText("Theme…").performClick()
    waitForIdle()
    onNodeWithText("Islands Light").assertExists()
    press(Key.Escape)
    onNodeWithContentDescription("IDE and Project Settings").performClick()
    waitForIdle()
    onNodeWithText("Keymap…").performClick()
    waitForIdle()
    onNodeWithText("Configure Keymap…").assertExists()
  }
}
