package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.session.FindInFilesOpen
import io.github.safeuq.ideate.client.session.SearchSettings
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.PopupFrame
import io.github.safeuq.ideate.client.ui.component.PopupHost
import io.github.safeuq.ideate.client.ui.component.WindowLayerPopupHost
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Find in Files as a window of its own, as the desktop shows it. */
class FindInFilesWindowTest {
  private val fakeBackend = FakeBackend()

  @AfterTest
  fun reset() {
    fakeBackend.close()
    SearchSettings.loadState(null)
  }

  /** A desktop's host without real windows; [frame] is the last one asked for. */
  private class FramingHost : PopupHost {
    var frame: PopupFrame? = null
    override val framesPopups = true

    @Composable
    override fun Show(
      position: PopupPositionProvider,
      onDismissRequest: (() -> Unit)?,
      focusable: Boolean,
      frame: PopupFrame?,
      docks: Boolean,
      content: @Composable () -> Unit,
    ) {
      if (frame != null) this.frame = frame
      WindowLayerPopupHost.Show(position, onDismissRequest, focusable, frame, docks) {
        Box(Modifier.size(frame?.size ?: DpSize(200.dp, 200.dp))) { content() }
      }
    }
  }

  /** ⇧⌘ and [key], or Ctrl+Shift. */
  @OptIn(InternalComposeUiApi::class)
  private fun shortcut(key: Key) =
    KeyEvent(
      key,
      KeyEventType.KeyDown,
      isCtrlPressed = !IS_MAC,
      isMetaPressed = IS_MAC,
      isShiftPressed = true,
    )

  private fun session() =
    fakeBackend
      .also {
        it.backend { backend -> backend.addSolution(1, "/home/demo") }
        it.settle()
      }
      .session("/home/demo")
      .also { fakeBackend.settle() }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * The popup had no pin. It is kept for the app, and opened again while pinned the window comes to
   * the front with the selection as the new query, else with what is in its field (D134).
   */
  @Test
  fun thePinnedWindowGetsTheNextQuery() {
    val session = session()
    val host = FramingHost()
    var opened by mutableStateOf(FindInFilesOpen("first", false))
    showUi(
      900,
      1000,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalPopupHost provides host,
        ) {
          FindInFilesPopup(opened, session, null, 0.dp, 1000.dp) {}
        }
      },
    ) {
      onNodeWithText("first").assertExists()
      assertFalse(requireNotNull(host.frame).pinned)
      assertTrue(requireNotNull(host.frame).movable)
      onNodeWithContentDescription("Pin Window").performClick()
      waitForIdle()
      assertTrue(requireNotNull(host.frame).pinned)
      val kept = SearchSettings.getState()
      SearchSettings.loadState(null)
      assertFalse(SearchSettings.pinFindInPath)
      SearchSettings.loadState(kept)
      assertTrue(SearchSettings.pinFindInPath)

      // ⇧⌘R also with the focus on no field, e.g. after a click on "In Project"; the main window's
      // shortcuts don't work.
      val keys = requireNotNull(requireNotNull(host.frame).dialog?.keys)
      assertTrue(keys.unhandled(shortcut(Key.R)))
      assertFalse(keys.unhandled(shortcut(Key.N)))

      opened = FindInFilesOpen("", false, asked = 1)
      waitForIdle()
      onNodeWithText("first").assertExists()
      assertEquals(1, requireNotNull(host.frame).dialog?.toFront)
      opened = FindInFilesOpen("second", false, asked = 2)
      waitForIdle()
      onNodeWithText("second").assertExists()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/898
   *
   * Ctrl+Shift+R and Ctrl+Shift+F did nothing with the caret in the preview. There they also take
   * its selection as the text to search for.
   */
  @Test
  fun thePreviewHasTheKeysThatSwitchToReplace() {
    val switched = mutableListOf<Boolean>()
    fun press(key: Key) =
      panelKeyInPreview(shortcut(key), replace = false, false, { switched += it }) { false }
    assertTrue(press(Key.R))
    assertTrue(press(Key.F))
    assertFalse(press(Key.N), "the editor's")
    assertEquals(listOf(true, false), switched)

    assertEquals("a.b(c)", searchTextFrom("a.b(c)", isRegex = false))
    assertEquals("a\\.b\\(c\\)\\nd", searchTextFrom("a.b(c)\nd", isRegex = true))
    assertEquals(null, searchTextFrom("", isRegex = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * With a file mask and no text IntelliJ lists the files of the mask; Ideate did nothing. Replace
   * needs a text.
   */
  @Test
  fun aMaskAloneIsSearched() {
    val session = session()
    SearchSettings.addRecentFileMask("*.kt", emptyList())
    var opened by mutableStateOf(FindInFilesOpen("", false))
    showUi(
      900,
      1000,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          FindInFilesPopup(opened, session, null, 0.dp, 1000.dp) {}
        }
      },
    ) {
      onNodeWithText("Open in Find Window").assertIsNotEnabled()
      onNodeWithText("File mask", substring = true).performClick()
      waitForIdle()
      onNodeWithText("Open in Find Window").assertIsEnabled()
      opened = opened.copy(replace = true)
      waitForIdle()
      onNodeWithText("Open in Find Window").assertIsNotEnabled()
      // The check mark stays for the next Find in Files of this run, also another test's.
      onNodeWithText("File mask", substring = true).performClick()
      waitForIdle()
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/609 */
  @Test
  fun theWindowOpensBelowTheToolbarAndOnTheScreen() {
    fun place(anchor: IntRect) =
      BelowToolbar(115)
        .calculatePosition(anchor, IntSize(1600, 1000), LayoutDirection.Ltr, IntSize(700, 600))
    assertEquals(IntOffset(450, 165), place(IntRect(100, 50, 1500, 950)))
    assertEquals(400, place(IntRect(100, 400, 1500, 1300)).y)
  }
}
