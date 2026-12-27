package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class TreeSpeedSearchTest {
  private val search = TreeSpeedSearch()
  private val searches = mutableStateListOf<TreeSpeedSearch>()
  private var tree by
    mutableStateOf(treeOf("src", "Alphabet.java", "Greeter.java", "alpha.iml", selected = 1))
  private val opened = mutableListOf<Int>()
  private val toggled = mutableListOf<Int>()

  private var titleClicks = 0

  /** Keys the search let through to the window, and those that got to the caller's own keys. */
  private val left = mutableListOf<Key>()
  private val otherView = FocusRequester()
  private val callers = mutableListOf<Key>()

  /** Rows from 1 on; `src` can be opened. A name's part after `|` is grey. */
  private fun treeOf(vararg names: String, selected: Int?) =
    ProjectTree(
      names
        .mapIndexed { index, name ->
          TreeNode(
            index + 1,
            null,
            name.split('|').mapIndexed { place, text ->
              TextFragment(text, 0, null, secondary = place > 0)
            },
            emptyList(),
            name == "src",
            name == "src",
            "/$name",
            index,
          )
        }
        .associateBy { it.id },
      emptySet(),
      selected,
    )

  private fun showTree(check: ComposeUiTest.() -> Unit) =
    showUi(
      300,
      300,
      {
        CompositionLocalProvider(LocalTreeSpeedSearches provides searches) {
          Box(
            Modifier.fillMaxSize().padding(top = 40.dp).onKeyEvent {
              if (it.type == KeyEventType.KeyDown) left += it.key
              false
            },
          ) {
            Box(
              Modifier.offset(y = (-40).dp).size(300.dp, 40.dp).clickable(
                remember { MutableInteractionSource() },
                indication = null,
              ) {
                titleClicks++
              },
            )
            Box(Modifier.testTag(OTHER_VIEW).focusRequester(otherView).focusable())
            ProjectTreeView(
              tree,
              onToggle = { toggled += it.id },
              onSelect = { tree = tree.copy(selected = it.id) },
              onOpen = { opened += it.id },
              modifier =
                Modifier.fillMaxSize().onPreviewKeyEvent {
                  if (it.type == KeyEventType.KeyDown) callers += it.key
                  false
                },
              speedSearch = search,
            )
          }
        }
      },
      check,
    )

  private fun ComposeUiTest.focusTree() {
    onNodeWithText("src").performMouseInput { click() }
    waitForIdle()
  }

  private fun ComposeUiTest.press(
    key: Key,
    character: Int = 0xFFFF,
    type: KeyEventType = KeyEventType.KeyDown,
    ctrl: Boolean = false,
    alt: Boolean = false,
  ) {
    onNode(isFocused())
      .performKeyPress(
        KeyEvent(key, type, character, isCtrlPressed = ctrl, isAltPressed = alt),
      )
    waitForIdle()
  }

  private fun ComposeUiTest.typeText(text: String) = text.forEach {
    press(Key(it.uppercaseChar().code), it.code)
  }

  private fun marks(node: TreeNode, text: String): List<String> {
    search.search(text)
    return search.marked(node, search.matcher()!!).filter { it.searchMatch }.map { it.text }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/837
   *
   * Typing in a tree did nothing. The first match is selected, itself included, and ↑ and ↓ go
   * through the matches and round the ends.
   */
  @Test
  fun typingSelectsTheMatchesInTurn() = showTree {
    focusTree()
    typeText("al")
    assertEquals("al", search.text)
    assertEquals(2, tree.selected, "the first match")
    typeText("p")
    assertEquals(2, tree.selected, "it still matches")
    press(Key.DirectionDown)
    assertEquals(4, tree.selected, "Greeter.java is no match")
    press(Key.DirectionDown)
    assertEquals(2, tree.selected, "round the end")
    press(Key.DirectionUp)
    assertEquals(4, tree.selected, "round the start")
    press(Key.MoveHome)
    assertEquals(2, tree.selected, "first match")
    press(Key.MoveEnd)
    assertEquals(4, tree.selected, "last match")
    typeText("x")
    assertEquals(4, tree.selected, "nothing matches: the selection stays")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/837
   *
   * Backspace is a shortcut of Delete on macOS: from an open field it must never get there, not
   * even with nothing left to take away.
   */
  @Test
  fun backspaceStaysInTheOpenField() = showTree {
    focusTree()
    press(Key.Backspace, 8)
    assertEquals(listOf(Key.Backspace), left, "closed: the key goes on")
    typeText("ab")
    left.clear()
    callers.clear()
    repeat(3) { press(Key.Backspace, 8) }
    assertEquals("", search.text)
    press(Key.Spacebar, ' '.code)
    assertEquals(" ", search.text)
    assertEquals(emptyList(), left + callers)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/837
   *
   * Escape closes the field only; the next one leaves the tool window as before.
   */
  @Test
  fun theFirstEscapeClosesTheFieldOnly() = showTree {
    focusTree()
    typeText("gr")
    press(Key.Escape, 27)
    assertNull(search.text)
    assertEquals(3, tree.selected)
    assertEquals(emptyList(), left)
    press(Key.Escape, 27)
    assertEquals(listOf(Key.Escape), left)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/837
   *
   * Enter and → close the field and do their usual work.
   */
  @Test
  fun enterClosesTheFieldAndOpensTheRow() = showTree {
    focusTree()
    typeText("gr")
    press(Key.Enter, 10)
    assertNull(search.text)
    assertEquals(listOf(3), opened)
    typeText("src")
    press(Key.DirectionRight)
    assertNull(search.text)
    assertEquals(listOf(1), toggled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/837
   *
   * Rows that come while the field is open neither move the selection nor change the text, and are
   * matches from then on.
   */
  @Test
  fun newRowsKeepTheTextAndTheSelection() = showTree {
    focusTree()
    typeText("gr")
    tree = treeOf("Great.java", "src", "Alphabet.java", "Greeter.java", selected = 4)
    waitForIdle()
    assertEquals("gr", search.text)
    assertEquals(4, tree.selected)
    press(Key.DirectionDown)
    assertEquals(1, tree.selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/837
   *
   * A space, a shortcut and the number pad's + and - start no search; the last two fold.
   */
  @Test
  fun shortcutsAndFoldingKeysStartNoSearch() = showTree {
    focusTree()
    press(Key.Spacebar, ' '.code)
    press(Key.G, 'g'.code, alt = true)
    press(Key.G, 'g'.code, ctrl = true)
    press(Key.NumPadAdd, '+'.code)
    press(Key.NumPadAdd, '+'.code, type = KeyEventType.Unknown)
    assertNull(search.text)
    assertEquals(listOf(1), toggled)
    press(Key.Equals, '+'.code)
    assertEquals("+", search.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/837
   *
   * The character event after a press has the letter a dead key makes; the press may have another
   * one or none. It counts once.
   */
  @Test
  fun aDeadKeysLetterCounts() = showTree {
    focusTree()
    press(Key.E, 'e'.code)
    press(Key.Unknown, 'é'.code, type = KeyEventType.Unknown)
    assertEquals("é", search.text)
    press(Key.Q)
    press(Key.Unknown, '@'.code, type = KeyEventType.Unknown)
    assertEquals("é@", search.text)
    press(Key.A, 'a'.code)
    press(Key.Unknown, 'a'.code, type = KeyEventType.Unknown)
    assertEquals("é@a", search.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/837
   *
   * From the menu the field takes the keyboard, for a tablet's soft keyboard; a press on a row
   * gives it back to the tree and closes the field.
   */
  @Test
  fun theMenuOpensAFieldWithTheKeyboard() = showTree {
    val row = speedSearchRow(searches).first() as MenuItem
    assertTrue(row.enabled)
    row.onClick()
    waitForIdle()
    assertFalse((speedSearchRow(searches).first() as MenuItem).enabled, "open already")
    onNode(isFocused() and hasSetTextAction()).performTextInput("gr")
    waitForIdle()
    assertEquals(3, tree.selected)
    press(Key.Enter, 10)
    assertNull(search.text)
    assertEquals(listOf(3), opened)
    press(Key.DirectionUp)
    assertEquals(2, tree.selected, "the tree has the keyboard again")

    row.onClick()
    waitForIdle()
    onNodeWithText("alpha.iml").performMouseInput { click() }
    waitForIdle()
    assertNull(search.text)
    assertEquals(4, tree.selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/857
   *
   * The menu's field stays open when the tree had the focus before, as after a tap on a row.
   * Another view that takes the focus keeps it, and the search ends.
   */
  @Test
  fun theMenusFieldStaysOpenAfterATapOnARow() = showTree {
    focusTree()
    (speedSearchRow(searches).first() as MenuItem).onClick()
    waitForIdle()
    assertEquals("", search.text)
    onNode(isFocused() and hasSetTextAction()).performTextInput("gr")
    waitForIdle()
    assertEquals(3, tree.selected)

    runOnIdle { otherView.requestFocus() }
    waitForIdle()
    assertNull(search.text)
    onNodeWithTag(OTHER_VIEW).assertIsFocused()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/837
   *
   * The found parts are marked, over several fragments too, and the grey text is left out.
   */
  @Test
  fun theFoundPartsAreMarked() {
    val nodes = treeOf("AlphaBet.java|alpha", selected = null).nodes.values.single()
    assertEquals(listOf("Alpha"), marks(nodes, "alpha"))
    assertEquals(listOf("Al", "Be"), marks(nodes, "al be"))
    val split =
      nodes.copy(fragments = listOf(TextFragment("Alp", 1, null), TextFragment("ha.iml", 0, null)))
    assertEquals(listOf("lp", "ha"), marks(split, "lpha"))
    assertEquals("Alpha.iml", search.marked(split, search.matcher()!!).joinToString("") { it.text })
  }

  /**
   * A click on the search text went through to the window's title under it and opened its menu.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/978
   */
  @Test
  fun aClickOnTheSearchTextStaysThere() = showTree {
    focusTree()
    typeText("alp")
    onNodeWithText("alp").performMouseInput { click() }
    waitForIdle()
    assertEquals(0, titleClicks)
    typeText("h")
    assertEquals("alph", search.text)
  }
}

private const val OTHER_VIEW = "other view"
