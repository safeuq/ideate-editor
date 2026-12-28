package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Several rows selected with a finger, on the files `a`, `b`, `c` and the folder `d` with `e` in
 * it.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/1023
 */
class TreePickingTest {
  private val names = listOf("a", "b", "c", "d", "e")
  private var tree by
    mutableStateOf(
      ProjectTree(
        names.withIndex().associate { (id, name) ->
          val isFolder = name == "d"
          val parent = 3.takeIf { name == "e" }
          val text = listOf(TextFragment(if (isFolder) FOLDER else name, 0, null))
          id to TreeNode(id, parent, text, emptyList(), isFolder, isFolder, "/$name", id)
        },
      ),
    )
  private val clicked = mutableListOf<String>()
  private val menus = mutableListOf<String>()
  private val chosen = mutableListOf<String>()
  private val backs = mutableListOf<() -> Unit>()
  private var picksRows = true
  private var isOffScreen by mutableStateOf(false)

  private val selected
    get() = tree.selectedRows.joinToString("") { names[it] }

  private fun ui(test: ComposeUiTest.() -> Unit) =
    showUi(
      300,
      400,
      {
        CompositionLocalProvider(
          LocalBackHandler provides
            { enabled, onBack ->
              if (enabled)
                DisposableEffect(Unit) {
                  backs += onBack
                  onDispose { backs -= onBack }
                }
            },
        ) {
          Box(Modifier.offset(x = if (isOffScreen) 600.dp else 0.dp)) {
            ProjectTreeView(
              tree,
              onToggle = {
                val open = tree.expanded
                tree = tree.withExpanded(if (it.id in open) open - it.id else open + it.id)
              },
              onSelect = { tree = tree.select(it.id) },
              onOpen = {},
              onClick = { clicked += names[it.id] },
              toggleOnClick = true,
              onMenu = { menus += selected },
              menuEntries = {
                listOf(
                  MenuItem("Delete") { chosen += "Delete $selected" },
                  SubMenu("Git", listOf(MenuItem("Add") { chosen += "Add $selected" })),
                )
              },
              onSelectRows = { tree = it },
              picksRows = picksRows,
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
      },
    ) {
      test()
    }

  private fun ComposeUiTest.tap(text: String) {
    onNodeWithText(text).performTouchInput { click() }
    // Or the next tap is a double tap.
    mainClock.advanceTimeBy(1_000)
    waitForIdle()
  }

  private fun ComposeUiTest.longPress(row: String) {
    onNodeWithText(row).performTouchInput { longClick() }
    waitForIdle()
  }

  private fun ComposeUiTest.isInMenu(text: String) =
    onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

  private fun ComposeUiTest.closeMenu() {
    onAllNodes(isRoot()).onFirst().performTouchInput { click(bottomRight - Offset(5f, 5f)) }
    waitForIdle()
    assertEquals(false, isInMenu("Delete"))
  }

  private fun ComposeUiTest.pickFrom(row: String) {
    longPress(row)
    tap(ENTRY)
    assertEquals(1, backs.size, "the mode is on")
  }

  @Test
  fun tapsAddAndRemoveRowsUntilBack() = ui {
    pickFrom("a")
    assertEquals("a", selected)
    tap("c")
    tap(FOLDER)
    assertEquals("acd", selected)
    assertEquals(emptySet(), tree.expanded, "a tap on a folder only selects it")
    tap("c")
    assertEquals("ad", selected)
    assertEquals(emptyList(), clicked, "no file opens")
    backs.single()()
    waitForIdle()
    assertEquals("ad", selected)
    assertEquals(0, backs.size)
    tap("b")
    assertEquals("b", selected)
  }

  @Test
  fun aLongPressOpensTheMenuForAllSelectedRows() = ui {
    pickFrom("a")
    tap("b")
    longPress("a")
    assertEquals("ab", menus.last())
    assertEquals(false, isInMenu(ENTRY), "it would do nothing")
    closeMenu()
    longPress("c")
    assertEquals("abc", menus.last(), "it adds the row")
    closeMenu()
    assertEquals(1, backs.size, "closing the menu keeps the mode")
    longPress("c")
    tap("Git")
    assertEquals(1, backs.size, "nor does opening a submenu end it")
    tap("Add")
    assertEquals(listOf("Add abc"), chosen)
    assertEquals(0, backs.size, "an action ends it")
  }

  @Test
  fun onlyTheMenuOfALongPressHasIt() = ui {
    onNodeWithText("a").performMouseInput { rightClick() }
    waitForIdle()
    assertEquals(true, isInMenu("Delete"))
    assertEquals(false, isInMenu(ENTRY))
    closeMenu()
    longPress("a")
    assertEquals(true, isInMenu(ENTRY))
  }

  @Test
  fun otherTreesDoNotHaveIt() {
    picksRows = false
    ui {
      longPress("a")
      assertEquals(true, isInMenu("Delete"))
      assertEquals(false, isInMenu(ENTRY))
    }
  }

  @Test
  fun theArrowOpensAFolderAndTheModeStays() = ui {
    pickFrom("a")
    onNodeWithContentDescription("Expand").performTouchInput { click() }
    mainClock.advanceTimeBy(1_000)
    tap("e")
    assertEquals("ae", selected)
    onNodeWithContentDescription("Collapse").performTouchInput { click() }
    mainClock.advanceTimeBy(1_000)
    waitForIdle()
    assertEquals("ad", selected, "the folder takes the place of what is in it")
    tap("b")
    assertEquals("abd", selected)
  }

  @Test
  fun whatElseEndsTheMode() = ui {
    fun ends(how: String, act: () -> Unit) {
      pickFrom("a")
      tap("b")
      act()
      waitForIdle()
      assertEquals(0, backs.size, how)
    }
    ends("the last selected row taken out") {
      tap("a")
      assertEquals(1, backs.size)
      tap("b")
    }
    ends("a click") {
      onNodeWithText("c").performMouseInput { click() }
      waitForIdle()
      assertEquals("c", selected)
    }
    ends("a right click") {
      onNodeWithText("c").performMouseInput { rightClick() }
      waitForIdle()
      assertEquals("c", menus.last())
      closeMenu()
    }
    ends("a key") { onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) } }
    ends("a row that somebody else selects") { tree = tree.select(2) }
    ends("the selected rows are gone") { tree = tree.copy(nodes = tree.nodes - 0 - 1) }
  }

  @Test
  fun aTreeOutOfSightTakesNoBack() = ui {
    pickFrom("a")
    isOffScreen = true
    waitForIdle()
    assertEquals(0, backs.size)
  }

  private companion object {
    const val ENTRY = "Select Multiple"
    // Longer than a finger's reach of the arrow.
    const val FOLDER = "d, a folder"
  }
}
