package io.github.safeuq.ideate.client.ui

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
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.component.SearchHistory
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/14
 *
 * The search field's history popup: five recent searches, newest first, blanks dropped.
 */
@OptIn(ExperimentalTestApi::class)
class SearchHistoryTest {
  @Test
  fun `newest first, no blanks, a repeat moves to the top, at most five`() {
    val history = SearchHistory()
    listOf("a", "b", " ", "A", "c", "d", "e", "f").forEach(history::add)
    // "A" replaced "a" and moved up; "b", the oldest, fell off when "f" came.
    assertEquals(listOf("f", "e", "d", "c", "A"), history.items.toList())
  }

  @Test
  fun `the newest search stays as it is, even in another case`() {
    val history = SearchHistory()
    history.add("smoke")
    history.add("SMOKE")
    assertEquals(listOf("smoke"), history.items.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1059
   *
   * With short texts the list is 120 dp wide and has no icon column, as in JetBrains Client.
   */
  @Test
  fun `the list is 120 wide and has no icon column`() {
    val history = SearchHistory()
    history.add("third")
    showUi(
      400,
      300,
      {
        CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
          SearchTextField("", {}, Modifier.width(300.dp), history = history)
        }
      },
    ) {
      onNodeWithContentDescription(
          IdeateBundle.message("search.field.recent"),
          useUnmergedTree = true,
        )
        .performClick()
      waitForIdle()
      val row = onNodeWithText("third").getBoundsInRoot()
      // The list starts at 0 and ends as far behind the row (Menus.horizontalInset).
      assertEquals(120.dp, row.left + row.right)
      val text = onNodeWithText("third", useUnmergedTree = true).getBoundsInRoot()
      assertTrue(text.left - row.left < 20.dp, "$text in $row")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1151
   *
   * In Find in Files and the find bar the magnifier is a button beside the text: opening the list
   * and closing it leaves the caret where it was.
   */
  @Test
  fun `the magnifier leaves the caret where it is`() {
    var text by mutableStateOf("")
    showUi(
      400,
      300,
      {
        CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
          SearchTextField(
            text,
            { text = it },
            Modifier.width(300.dp),
            history = remember { SearchHistory() },
            newLines = true,
          )
        }
      },
    ) {
      val field = onNode(hasSetTextAction())
      field.performClick()
      field.performTextInput("price")
      onNodeWithContentDescription(
          IdeateBundle.message("search.field.recent"),
          useUnmergedTree = true,
        )
        .performTouchInput { click() }
      waitForIdle()
      onNode(isPopup()).performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      field.performTextInput("s")
      assertEquals("prices", text)
    }
  }
}
