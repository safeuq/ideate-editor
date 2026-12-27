package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showBackendListPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.ToolWindowState
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class FocusAfterPopupTest {
  private val fakeBackend = FakeBackend()
  private val windows = ToolWindowState()
  private lateinit var session: ClientSession

  /** How often the soft keyboard was told to close. */
  private var keyboardHides = 0
  private val softwareKeyboard =
    object : SoftwareKeyboardController {
      override fun show() = Unit

      override fun hide() {
        keyboardHides++
      }
    }

  @AfterTest
  fun reset() {
    fakeBackend.close()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  private fun ComposeUiTest.settle() {
    waitForIdle()
    fakeBackend.settle()
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/892
   *
   * The focus goes back to the tool window it was in, as AWT gives it back when a popup closes.
   */
  @Test
  fun theToolWindowHasTheKeysAgainAfterAPopup() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    lateinit var project: RdProjectId
    fakeBackend.backend { project = it.addSolution(1, "/home/demo").projectId }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    showUi(
      1200,
      900,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalSoftwareKeyboardController provides softwareKeyboard,
        ) {
          ClientScreen(session.state.collectAsState().value, session, windows = windows)
        }
      },
    ) {
      onRoot().performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.One) } }
      settle()
      assertEquals("Project", session.activeToolWindow, "before the popup")
      lateinit var popup: BeAbstractPopup
      fakeBackend.backend {
        popup = it.showBackendListPopup(7, project, "New", "File", "Directory")
      }
      settle()
      fakeBackend.backend { popup.loaded.fire(Unit) }
      settle()
      waitUntil { session.state.value.backendPopups.size == 1 }
      settle()
      onRoot().performKeyInput { pressKey(Key.Escape) }
      settle()
      waitUntil { session.state.value.backendPopups.isEmpty() }
      settle()
      assertEquals("Project", session.activeToolWindow, "after the popup")
      assertEquals(1, keyboardHides, "the soft keyboard was closed and stays so")
    }
  }
}
