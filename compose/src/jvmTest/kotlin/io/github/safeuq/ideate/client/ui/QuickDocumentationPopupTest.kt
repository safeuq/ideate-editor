package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.DocumentationPage
import io.github.safeuq.ideate.client.session.QuickDocumentation
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The popup's texts, links and keys.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/677
 */
@OptIn(ExperimentalTestApi::class)
class QuickDocumentationPopupTest {
  private var shown by mutableStateOf(QuickDocumentation("/demo/Main.java"))
  private val links = mutableListOf<String>()

  private fun ComposeUiTest.show() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    setContent { QuickDocumentationPopup(shown, null, { shown = it(shown) }, links::add) }
    waitForIdle()
  }

  private fun ComposeUiTest.open(html: String) {
    shown = shown.opened(DocumentationPage(html, "alpha"))
    waitForIdle()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun itSaysThatItLoadsAndThatThereIsNothing() = runComposeUiTest {
    show()
    onNodeWithText(IdeateBundle.message("documentation.fetching")).assertExists()
    open("")
    onNodeWithText(IdeateBundle.message("documentation.not.found")).assertExists()
    onNodeWithText("alpha").assertExists()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun aClickOnALinkAndTheKeysForBackAndForward() = runComposeUiTest {
    show()
    open("""<p><a href="psi_element://demo.Two">Two</a></p>""")
    onNodeWithText("Two").performFirstLinkClick()
    assertEquals(listOf("psi_element://demo.Two"), links)
    open("<p>second</p>")
    onNode(isRoot()).performKeyInput {
      withKeyDown(Key.MetaLeft) { pressKey(Key.LeftBracket) }
    }
    waitForIdle()
    onNodeWithText("Two").assertExists()
    onNode(isRoot()).performKeyInput {
      withKeyDown(Key.MetaLeft) { pressKey(Key.RightBracket) }
    }
    waitForIdle()
    onNodeWithText("second").assertExists()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/677
   *
   * F1 once more is the Documentation tool window there; the popup says so and stays.
   */
  @Test
  fun theSameKeyAgainSaysWhatIsMissing() = runComposeUiTest {
    show()
    open("<p>first</p>")
    val before = KeymapDispatcher.givenUp?.number ?: 0
    onNode(isRoot()).performKeyInput { pressKey(Key.F1) }
    waitForIdle()
    val notice = checkNotNull(KeymapDispatcher.givenUp)
    assertEquals(before + 1, notice.number)
    assertTrue(IdeateBundle.message("documentation.tool.window") in notice.text)
    onNodeWithText("first").assertExists()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/677
   *
   * `getPreferredContentWidth`: 300 up to 200 characters, 500 from 1000, in between evenly.
   */
  @Test
  fun theWidthFollowsTheTextsLength() {
    assertEquals(
      listOf(300.dp, 300.dp, 400.dp, 500.dp, 500.dp),
      listOf(0, 200, 600, 1000, 9000).map(DocumentationLook::contentWidth),
    )
  }
}
