package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.ResizableWindow
import io.github.safeuq.ideate.client.ui.LocalBackHandler
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class BackInPopupTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/955
   *
   * Escape clears the popup's search. That the next one closes the popup is the platform's part,
   * which a Compose test doesn't have.
   */
  @Test fun escapeClearsTheSearchBeforeItClosesThePopup() = escapeIn(docks = false)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/955 */
  @Test fun escapeClearsTheSearchOfADockedPopupFirst() = escapeIn(docks = true)

  private fun escapeIn(docks: Boolean) = runComposeUiTest {
    var isDocked = false
    var search by mutableStateOf("fac")
    var dismissed = 0
    setContent {
      CompositionLocalProvider(LocalPopupHost provides WindowLayerPopupHost) {
        ResizableWindow(DpSize(412.dp, 915.dp)) {
          AppPopup(PopupPlacement(IntOffset.Zero, 0), { dismissed++ }, docks = docks) {
            isDocked = LocalDock.current != null
            LocalBackHandler.current(search.isNotEmpty()) { search = "" }
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            Box(Modifier.size(100.dp).testTag("popup").focusRequester(focus).focusable())
          }
        }
      }
    }
    onNodeWithTag("popup").performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    assertEquals("" to 0, search to dismissed)
    assertEquals(docks, isDocked)
  }
}
