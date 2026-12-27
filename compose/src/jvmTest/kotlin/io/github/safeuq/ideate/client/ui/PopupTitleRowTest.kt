package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** The title row of Recent Files, Recent Locations and File Structure on a narrow screen. */
@OptIn(ExperimentalTestApi::class)
class PopupTitleRowTest {
  private var text by mutableStateOf("")

  private fun ComposeUiTest.show(width: Dp, isCentred: Boolean = false) {
    text = ""
    setContent {
      CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
        val search = remember { PopupSpeedSearch {} }
        Box(
          Modifier.width(width).onPreviewKeyEvent { search.onKey(it, text, clear = { text = "" }) },
        ) {
          PopupTitleRow(
            search,
            PaddingValues(horizontal = 8.dp),
            Modifier.height(30.dp),
            isCentred,
            options = { if (!isCentred) Box(Modifier.size(120.dp, 20.dp).testTag("box")) },
            shortcut = { if (!isCentred) Box(Modifier.size(60.dp, 20.dp).testTag("shortcut")) },
          ) {
            Box(Modifier.size(100.dp, 20.dp).testTag("title"))
          }
          Box(Modifier.testTag("field")) {
            PopupSpeedSearchField(search, text, true, { text = it }, {})
          }
        }
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.shown() =
    listOf("title", "box", "shortcut").filter { tag ->
      runCatching { onNodeWithTag(tag).assertIsDisplayed() }.isSuccess
    }

  private fun ComposeUiTest.typed(typed: String) {
    onNodeWithContentDescription("Search").performClick()
    waitForIdle()
    onNode(hasSetTextAction()).performTextInput(typed)
    waitForIdle()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/949 */
  @Test
  fun theShortcutGoesFirstWithoutTheRoom() = runComposeUiTest {
    show(300.dp)
    assertEquals(listOf("title", "box"), shown())
    assertEquals(100.dp, onNodeWithTag("title").getBoundsInRoot().let { it.right - it.left })
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/949 */
  @Test
  fun withRoomTheFieldLeavesTheBox() = runComposeUiTest {
    show(700.dp)
    assertEquals(listOf("title", "box", "shortcut"), shown())
    typed("abc")
    assertEquals(listOf("title", "box", "shortcut"), shown())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/949 */
  @Test
  fun aFieldThatReachesTheBoxTakesTheRow() = runComposeUiTest {
    show(300.dp)
    typed("a long name to search")
    assertEquals(emptyList(), shown())
    onNodeWithContentDescription("Search").assertIsDisplayed()
    val field = onNodeWithTag("field").getBoundsInRoot()
    val button = onNodeWithContentDescription("Search").getBoundsInRoot()
    assertEquals(0.dp to button.left, field.left to field.right)
    onNode(isRoot()).performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    assertEquals(listOf("title", "box"), shown())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/949 */
  @Test
  fun aFieldThatReachesACentredTitleTakesTheRow() = runComposeUiTest {
    show(300.dp, isCentred = true)
    assertEquals(listOf("title"), shown())
    typed("a long name to search")
    assertEquals(emptyList(), shown())
  }
}
