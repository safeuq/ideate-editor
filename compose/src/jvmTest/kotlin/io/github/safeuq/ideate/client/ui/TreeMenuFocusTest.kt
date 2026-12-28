package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.StructureNode
import io.github.safeuq.ideate.client.session.StructureTree
import io.github.safeuq.ideate.client.session.StructureViews
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addProjectPane
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.projectRow
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test

/** Who has the keys after a right click in a tree. */
@OptIn(ExperimentalTestApi::class)
class TreeMenuFocusTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun close() = fakeBackend.close()

  private fun besideAnEditor(tree: @Composable () -> Unit, check: ComposeUiTest.() -> Unit) =
    showUi(
      300,
      300,
      {
        Column {
          Box(Modifier.testTag("editor").size(20.dp).focusable())
          tree()
        }
      },
    ) {
      onNodeWithTag("editor").requestFocus()
      onNodeWithTag("editor").assertIsFocused()
      check()
    }

  private fun ComposeUiTest.rightClick(row: String) {
    onAllNodesWithText(row).onFirst().performMouseInput { rightClick() }
    waitForIdle()
  }

  private fun ComposeUiTest.rightClickBelowTheRows() {
    onRoot().performMouseInput { rightClick(Offset(100f, 250f)) }
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1039
   *
   * A right click in Project only selected the row, and the arrow keys stayed with the editor.
   */
  @Test
  fun projectTakesTheFocus() {
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val solution = protocol.addSolution(1, "/home/demo")
      addProjectPane(
        solution,
        mapOf(1 to projectRow(null, "demo", true), 2 to projectRow(1, "docs", true)),
      )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    showUi(
      1200,
      900,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      // Before the click the whole screen has the focus, and it holds the row too.
      val tree =
        isFocused() and
          hasAnyDescendant(hasText("docs")) and
          SemanticsMatcher("narrower than the screen") { it.size.width < 1200 }
      onNode(tree).assertDoesNotExist()
      rightClick("docs")
      onNode(tree).assertExists()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1039
   *
   * The same in Structure.
   */
  @Test fun structureTakesTheFocus() = structureTakesTheFocusBy { rightClick("Main") }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1126
   *
   * Below the rows only a left click gave the tree the focus.
   */
  @Test
  fun structureTakesTheFocusBelowItsRows() = structureTakesTheFocusBy { rightClickBelowTheRows() }

  private fun structureTakesTheFocusBy(click: ComposeUiTest.() -> Unit) {
    val session = fakeBackend.session("/home/demo")
    val nodes =
      listOf(
        StructureNode(10, "Main.java", emptyList(), -1, listOf(1)),
        StructureNode(11, "Main", emptyList(), -1, emptyList()),
      )
    val state =
      SessionState(
        selectedEditor = "/p/Main.java",
        structure = StructureTree("/p/Main.java", nodes),
      )
    besideAnEditor(
      {
        StructureView(
          state,
          session,
          StructureViews.LOGICAL,
          onNavigated = {},
          Modifier.fillMaxSize(),
        )
      },
    ) {
      click()
      onNode(isFocused() and hasAnyDescendant(hasText("Main"))).assertExists()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1039
   *
   * The other trees, e.g. the debugger's variables, leave the focus where it was, as in IntelliJ.
   */
  @Test
  fun theOtherTreesLeaveTheFocus() {
    val row =
      TreeNode(0, null, listOf(TextFragment("total", 0, null)), emptyList(), false, false, null, 0)
    besideAnEditor(
      {
        ProjectTreeView(
          ProjectTree(mapOf(0 to row)),
          {},
          {},
          {},
          Modifier.fillMaxSize(),
          onMenu = {},
        )
      },
    ) {
      rightClick("total")
      onNodeWithTag("editor").assertIsFocused()
      rightClickBelowTheRows()
      onNodeWithTag("editor").assertIsFocused()
    }
  }
}
