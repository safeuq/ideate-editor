package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.session.SettingsOpen
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.SettingsBackend
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSettingsSession
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerSettings
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.concurrent.Volatile
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Escape and Enter while the focus is in a Settings page the backend paints. */
@OptIn(ExperimentalTestApi::class)
class SettingsKeysTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/846
   *
   * An Escape the page uses (it ends the editing of a cell) leaves the window open; one it sends
   * back cancels the window.
   */
  @Test
  fun escapeClosesTheWindowOnlyWhenThePageHasNoUseForIt() =
    closesOnlyWithAnUnusedKey(Key.Escape, "session cancel")

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/846
   *
   * The same for Enter and the default button, OK.
   */
  @Test
  fun enterIsOkOnlyWhenThePageHasNoUseForIt() =
    closesOnlyWithAnUnusedKey(Key.Enter, "session apply")

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/846
   *
   * With a text in the search field, the first Escape the page has no use for only empties it.
   */
  @Test
  fun escapeEmptiesTheSearchFieldFirst() =
    closesOnlyWithAnUnusedKey(Key.Escape, "session cancel", filter = "proxy")

  private fun closesOnlyWithAnUnusedKey(key: Key, closing: String, filter: String? = null) {
    val pageUsesKeys = KeyUse()
    var closed = 0
    lateinit var settings: SettingsBackend
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      val panel: LxPanel = protocol.addLuxPanel(5)
      // As `LuxComponentAdapter.receiveEvent`: a key that nothing in the page used goes back.
      panel.events.advise(Lifetime.Eternal) { event ->
        if (event is LxKeyEvent && !pageUsesKeys.value) panel.unprocessedKeyEvents.fire(event)
      }
      settings =
        protocol.addSettingsSession(RdProjectId("p-alpha")).answerSettings(protocol.lifetime) {
          BeneluxView(5)
        }
    }
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    showUi(
      1000,
      800,
      {
        val state by session.state.collectAsState()
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          SettingsWindow(state, session, SettingsOpen("http.proxy", filter)) { closed++ }
        }
      },
    ) {
      waitUntil { onAllNodesWithTag("LuxPane").fetchSemanticsNodes().isNotEmpty() }
      waitForIdle()
      onNodeWithTag("LuxPane").performMouseInput { click(center) }
      waitForIdle()
      val window = onAllNodes(isRoot()).onLast()

      window.performKeyInput { pressKey(key) }
      waitForIdle()
      fakeBackend.settle()
      waitForIdle()
      assertEquals(0, closed, "the page used the key")

      pageUsesKeys.value = false
      if (filter != null) {
        onNodeWithText(filter).assertExists()
        window.performKeyInput { pressKey(key) }
        waitForIdle()
        fakeBackend.settle()
        waitForIdle()
        assertEquals(0, closed, "the search field is emptied")
        onNodeWithText(filter).assertDoesNotExist()
      }
      window.performKeyInput { pressKey(key) }
      waitForIdle()
      fakeBackend.settle()
      waitForIdle()
      fakeBackend.settle()
      assertEquals(1, closed, "the page sent the key back")
      assertEquals(closing, settings.seen.last { it.startsWith("session") })
    }
  }

  /** Read on the backend's thread. */
  private class KeyUse {
    @Volatile var value = true
  }
}
