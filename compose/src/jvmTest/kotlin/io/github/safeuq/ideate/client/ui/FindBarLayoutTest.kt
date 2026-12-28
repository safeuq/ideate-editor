package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FindBarLayoutTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/562
   *
   * The terminal's bar is 482 wide, a phone's less: the arrows and Close keep their width and stay
   * in the bar; the field takes what is left.
   */
  @Test
  fun theButtonsKeepTheirWidth() {
    for (width in listOf(300, 482, 900)) {
      val find = FindBarState().apply { options = FindOptions("local") }
      showUi(
        1000,
        100,
        content = {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            Box(Modifier.width(width.dp)) { FindBar(find, 12, 2, {}, {}, withWords = false) }
          }
        },
      ) {
        val buttons = listOf("Previous Occurrence", "Next Occurrence", "Close")
        val bounds = buttons.map { onNodeWithContentDescription(it).getUnclippedBoundsInRoot() }
        assertEquals(1, bounds.map { it.width }.distinct().size, "bar $width: $bounds")
        assertTrue(bounds[0].width >= 16.dp, "bar $width: $bounds")
        assertEquals((width - 8).dp, bounds[2].right, "bar $width")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * The replace row's buttons are beside its field, and under it on a phone; Close stays at the end
   * of the first row. A bar that can't replace (the terminal's) has no chevron.
   */
  @Test
  fun theReplaceRowFitsTheBar() {
    val actions = ReplaceActions({}, {}, {})
    for (width in listOf(330, 858)) {
      val find =
        FindBarState().apply {
          options = FindOptions("local")
          replacement = "remote"
          replaceOpen = true
        }
      showUi(
        1000,
        200,
        content = {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            Box(Modifier.width(width.dp)) {
              FindBar(find, 5, 0, {}, {}, replace = actions, onToggleInSelection = {})
            }
          }
        },
      ) {
        fun bounds(text: String) =
          onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val field = bounds("remote")
        val buttons = listOf("Replace", "Replace All", "Exclude").map(::bounds)
        assertEquals(width < 440, buttons[0].top > field.bottom, "bar $width: $field $buttons")
        assertTrue(buttons.last().right <= width.dp, "bar $width: $buttons")
        val close = onNodeWithContentDescription("Close").getUnclippedBoundsInRoot()
        assertEquals((width - 8).dp, close.right, "bar $width")
        assertTrue(close.bottom <= field.top, "bar $width: $close $field")
        onNodeWithContentDescription("Hide Replace Field").assertExists()
        val more =
          onNodeWithContentDescription("Open in Window, Multiple Cursors")
            .getUnclippedBoundsInRoot()
        assertEquals(width < 440, more.top > field.bottom, "bar $width: $more $field")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * ⌘F or ⌘R on an open bar selects the query, so typing replaces it.
   */
  @Test
  fun askingAgainSelectsTheQuery() {
    val find = FindBarState().apply { options = FindOptions("local") }
    showUi(
      1000,
      100,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          FindBar(find, 5, 0, {}, {})
        }
      },
    ) {
      waitForIdle()
      val field = onNode(hasSetTextAction())
      field.performTextInput("one")
      waitForIdle()
      find.focusRequests++
      waitForIdle()
      onNode(hasSetTextAction()).performTextInput("two")
      waitForIdle()
      assertEquals("two", find.options.query)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Replace All leaves no match and its button is disabled: Escape still closes the bar.
   */
  @Test
  fun escapeClosesTheBarAfterReplaceAll() {
    val find =
      FindBarState().apply {
        options = FindOptions("local")
        replaceOpen = true
      }
    var matches by mutableIntStateOf(5)
    var closed = false
    showUi(
      1000,
      200,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          FindBar(
            find,
            matches,
            0,
            {},
            { closed = true },
            replace = ReplaceActions({}, { matches = 0 }, {}),
          )
        }
      },
    ) {
      onNodeWithText("Replace All").performClick()
      waitForIdle()
      onNode(isFocused()).performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      assertTrue(closed)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * Without tabs above it the search bar has 6 more at its top.
   */
  @Test
  fun hasMoreRoomAtTheTopWithoutTabsAboveIt() {
    val heights =
      listOf(true, false).map { areAbove ->
        var height = 0
        showUi(
          600,
          200,
          content = {
            CompositionLocalProvider(
              LocalTabsAreAbove provides areAbove,
              LocalClientFonts provides testFonts,
            ) {
              Box(Modifier.onSizeChanged { height = it.height }) {
                FindBar(
                  remember { FindBarState().apply { options = FindOptions("local") } },
                  5,
                  0,
                  {},
                  {},
                )
              }
            }
          },
        ) {
          waitForIdle()
        }
        height
      }
    assertEquals(6, heights[1] - heights[0])
  }
}
