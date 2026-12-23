package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TreeRowLinkTest {
  /**
   * The Debug window left out a long value's "View" link. It follows the value, and stays at the
   * right edge when the value goes on past it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/532
   */
  @Test
  fun theLinkFollowsTheNameAndStaysInSight() {
    val clicked = mutableListOf<Int>()
    fun row(id: Int, name: String, link: String) =
      id to
        TreeNode(
          id,
          null,
          listOf(TextFragment(name, 0, null)),
          emptyList(),
          hasChildren = false,
          isDirectory = false,
          path = null,
          sortKey = 0,
          trailingLink = link,
        )
    showUi(
      300,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ProjectTreeView(
            ProjectTree(mapOf(row(1, "short", "View 1"), row(2, "long ".repeat(50), "View 2"))),
            onToggle = {},
            onSelect = {},
            onOpen = {},
            onTrailingLink = { node, _ -> clicked += node.id },
          )
        }
      },
    ) {
      waitForIdle()
      assertEquals(boundsOfText("short").right.value + 2, boundsOfText("View 1").left.value, 1f)
      assertTrue(boundsOfText("View 2").right in 295.dp..296.dp, "${boundsOfText("View 2")}")
      onNodeWithText("View 2").performMouseInput { click() }
      waitForIdle()
      assertEquals(listOf(2), clicked)
    }
  }
}
