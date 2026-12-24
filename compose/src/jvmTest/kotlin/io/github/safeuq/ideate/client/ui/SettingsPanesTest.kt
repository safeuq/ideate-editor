package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.SettingsNode
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Settings window's tree and page, side by side or one at a time. */
@OptIn(ExperimentalTestApi::class)
class SettingsPanesTest {
  private val nodes = List(60) { SettingsNode("id$it", "Page $it", 0, false, true) }
  private var selected by mutableStateOf<String?>(null)
  private var pageOpen by mutableStateOf(false)
  private var staysOnTree = false
  private var opened = 0

  /** Null: by the width. */
  private var narrow by mutableStateOf<Boolean?>(null)
  private var pagesMade = 0

  /** What Android's Back does now; null: it isn't handled here, so it closes the dialog. */
  private var back: (() -> Unit)? = null

  private fun show(width: Int, check: ComposeUiTest.() -> Unit) =
    showUi(
      width,
      400,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalBackHandler provides { enabled, onBack -> back = onBack.takeIf { enabled } },
        ) {
          SettingsPanes(
            narrow = narrow ?: (width < 600),
            pageOpen = pageOpen,
            onPageOpen = { pageOpen = it },
            proportion = 0.3f,
            onProportion = {},
            treeLeast = 0.dp,
            modifier = Modifier.fillMaxSize(),
            tree = {
              SettingsTreeView(
                nodes,
                query = "",
                pagesWithOptions = emptySet(),
                selectedId = selected,
                expanded = emptySet(),
                onToggle = {},
                onSelect = { selected = it },
                onOpen = {
                  opened++
                  pageOpen = !staysOnTree
                },
                onLeastWidth = {},
              )
            },
            page = {
              val number = remember { ++pagesMade }
              BasicText("Body of $selected")
              BasicText("made $number")
            },
          )
        }
      },
      check,
    )

  private fun ComposeUiTest.shown(text: String) =
    onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/537
   *
   * On a phone the tree has the whole width; a tap on a row shows its page instead, and Back shows
   * the tree again where it was scrolled to.
   */
  @Test
  fun aNarrowWindowShowsTheTreeOrThePage() =
    show(420) {
      assertFalse(shown("Body of null"))
      assertEquals(null, back)
      onRoot().performMouseInput {
        moveTo(center)
        scroll(8f)
      }
      waitForIdle()
      assertFalse(shown("Page 0"), "the tree has scrolled")
      val row = (0 until 60).first { shown("Page $it") } + 5
      val top = onNodeWithText("Page $row").getUnclippedBoundsInRoot().top

      onNodeWithText("Page $row").performClick()
      waitUntil { shown("Body of id$row") }
      assertFalse(shown("Page $row"), "the page covers the tree")

      checkNotNull(back) { "Back returns to the tree" }()
      waitUntil { shown("Page $row") }
      waitForIdle()
      assertEquals(top, onNodeWithText("Page $row").getUnclippedBoundsInRoot().top)
      assertEquals(null, back, "the next Back closes the window")

      // The same row again: it is selected already, and opens.
      onNodeWithText("Page $row").performClick()
      waitUntil { shown("Body of id$row") }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/537
   *
   * The arrow keys move the selection and leave the tree on screen; Enter opens the page.
   */
  @Test
  fun arrowKeysOnlySelectOnANarrowWindow() =
    show(420) {
      // Counted only, so the tree keeps the focus.
      staysOnTree = true
      onNodeWithText("Page 1").performClick()
      waitUntil { opened == 1 }
      val tree = onNode(isFocused())
      tree.performKeyInput { pressKey(Key.DirectionDown) }
      waitForIdle()
      assertEquals("id2" to 1, selected to opened)
      tree.performKeyInput { pressKey(Key.Enter) }
      waitForIdle()
      assertEquals("id2" to 2, selected to opened)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/537
   *
   * From 600 dp the tree and the page are side by side, and Back is left to the dialog.
   */
  @Test
  fun aWideWindowShowsBoth() =
    show(700) {
      onNodeWithText("Page 1").performClick()
      waitUntil { shown("Body of id1") }
      assertTrue(shown("Page 1"))
      assertEquals(null, back)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/550
   *
   * A window that gets narrow, e.g. a tablet that is turned, shows the page that was there, with
   * what it remembers (its search); Back shows the tree. It showed the tree.
   */
  @Test
  fun aWindowThatGetsNarrowKeepsThePage() =
    show(700) {
      // The page the window opens with: no click on its row.
      selected = "id1"
      for (now in listOf(true, false, true)) {
        narrow = now
        waitForIdle()
        assertTrue(shown("Body of id1") && shown("made 1"), "narrow: $now")
      }
      checkNotNull(back) { "Back returns to the tree" }()
      waitUntil { shown("Page 1") }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/671
   *
   * Escape clears the search field's text; only an empty field leaves it to the window, which
   * closes. Up and Down move the tree's selection.
   */
  @Test
  fun escapeClearsTheSearchFieldFirst() {
    var query by mutableStateOf("wrap")
    var closed = 0
    val moves = mutableListOf<Int>()
    showUi(
      300,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(
            Modifier.onKeyEvent {
              (it.key == Key.Escape && it.type == KeyEventType.KeyDown).also { if (it) closed++ }
            },
          ) {
            SettingsSearchField(query, { query = it }, false, nothingFound = false, moves::add)
          }
        }
      },
    ) {
      onNodeWithText("wrap").performClick()
      onRoot().performKeyInput {
        pressKey(Key.DirectionDown)
        pressKey(Key.DirectionUp)
        pressKey(Key.Escape)
      }
      waitForIdle()
      assertEquals("", query)
      assertEquals(0, closed)
      onRoot().performKeyInput { pressKey(Key.Escape) }
      assertEquals(1, closed)
      assertEquals(listOf(1, -1), moves)
    }
  }
}
