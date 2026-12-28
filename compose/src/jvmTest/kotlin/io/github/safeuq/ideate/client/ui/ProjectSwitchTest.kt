package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeysDown
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.StandardTestDispatcher

/** Two projects in the wide layout, which has one screen for both; macOS keymap. */
@OptIn(ExperimentalTestApi::class)
class ProjectSwitchTest {
  private val fakeBackend = FakeBackend()

  @AfterTest
  fun reset() {
    fakeBackend.close()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  private fun ComposeUiTest.press(key: Key, modifier: Key? = null) {
    onAllNodes(isRoot()).onLast().performKeyInput {
      withKeysDown(listOfNotNull(modifier)) { pressKey(key) }
    }
    waitForIdle()
    fakeBackend.settle()
    waitForIdle()
  }

  private fun ComposeUiTest.count(text: String) =
    onAllNodesWithText(text).fetchSemanticsNodes().size

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/962
   *
   * The first project has no file open, the second one has two: Select In did nothing there, and a
   * file chosen in Recent Files didn't open.
   */
  @Test
  fun thePopupsAreThoseOfTheProjectOnScreen() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    lateinit var project: RdProjectId
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      protocol.addSolution(1, "/work/alpha").isLoaded.set(true)
      val beta = protocol.addSolution(2, "/work/beta")
      beta.isLoaded.set(true)
      project = beta.projectId
    }
    fakeBackend.settle()
    val alpha = fakeBackend.session("/work/alpha")
    val beta = fakeBackend.session("/work/beta")
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    for (number in 1..2) {
      lateinit var composite: RdFileEditorCompositeId
      fakeBackend.backend { composite = it.answerFileOpen(project, path(number), number, number) }
      beta.open(path(number))
      fakeBackend.settle()
      fakeBackend.backend {
        val fileId = RdFileIdNew(number, number, 0)
        it.openDocument(project, path(number), "text", fileId = fileId, withCaret = true)
        it.setCompositeEditor(composite, number)
      }
      fakeBackend.settle()
    }
    var shown by mutableStateOf(alpha)
    showUi(
      1200,
      900,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val windows = remember { ToolWindowState() }
          ClientScreen(shown.state.collectAsState().value, shown, windows = windows)
        }
      },
      StandardTestDispatcher(),
    ) {
      shown = beta
      waitForIdle()
      press(Key.F1, Key.AltLeft)
      assertEquals(1, count("Select In"))
      press(Key.Escape)
      assertEquals(path(2), beta.state.value.selectedEditor)
      press(Key.E, Key.MetaLeft)
      assertEquals(1, count("Recent Files"))
      press(Key.Enter)
      assertEquals(path(1), beta.state.value.selectedEditor)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1010
   *
   * A notice shows once. It showed again when the screen was made anew, as after a reconnect (the
   * notice of a key), and when its project was chosen again (the notice of the session).
   */
  @Test
  fun aNoticeShowsOnlyOnce() {
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      protocol.addSolution(1, "/work/alpha").isLoaded.set(true)
      protocol.addSolution(2, "/work/beta").isLoaded.set(true)
    }
    fakeBackend.settle()
    val alpha = fakeBackend.session("/work/alpha")
    val beta = fakeBackend.session("/work/beta")
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    var shown by mutableStateOf(alpha)
    var screen by mutableStateOf(1)
    showUi(
      1200,
      900,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val windows = remember { ToolWindowState() }
          key(screen) {
            ClientScreen(shown.state.collectAsState().value, shown, windows = windows)
          }
        }
      },
      StandardTestDispatcher(),
    ) {
      val ofKey = "Recent Locations isn't in Ideate yet"
      KeymapDispatcher.sayMissing("Recent Locations")
      waitForIdle()
      assertEquals(1, count(ofKey))
      screen = 2
      waitForIdle()
      assertEquals(0, count(ofKey), "after the screen was made anew")

      alpha.showNotice("Cannot open it")
      waitForIdle()
      assertEquals(1, count("Cannot open it"))
      mainClock.advanceTimeBy(NOTICE_IS_GONE_MS)
      waitForIdle()
      assertEquals(0, count("Cannot open it"))
      shown = beta
      waitForIdle()
      shown = alpha
      waitForIdle()
      assertEquals(0, count("Cannot open it"), "after its project was chosen again")

      KeymapDispatcher.sayMissing("Recent Locations")
      waitForIdle()
      assertEquals(1, count(ofKey), "for the key pressed again")
    }
  }

  private fun path(number: Int) = "/work/beta/File$number.java"
}

/** Longer than a notice shows. */
private const val NOTICE_IS_GONE_MS = 6_000L
