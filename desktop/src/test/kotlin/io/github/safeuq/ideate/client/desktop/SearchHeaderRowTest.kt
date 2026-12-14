package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.SearchHeaderRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Row 145: at phone width Search Everywhere's tabs (All, Classes, Files, Symbols, Actions, Text:
 * wider than the phone) left the scope chooser 4 px wide and the funnel off screen. The header
 * actions keep their size at the row's end; the tabs scroll sideways in what is left, with the
 * selected one in view.
 */
@OptIn(ExperimentalTestApi::class)
class SearchHeaderRowTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/305
   *
   * Header actions keep their size at phone width.
   */
  @Test
  fun headerActionsKeepTheirSizeAtPhoneWidth() =
    runDesktopComposeUiTest(width = 393, height = 100) {
      setContent {
        SearchHeaderRow(
          Modifier.fillMaxWidth().height(40.dp),
          tabCount = 6,
          selected = 5,
          tab = { index -> Box(Modifier.width(90.dp).height(40.dp).testTag("tab$index")) },
        ) {
          Box(Modifier.width(110.dp).height(24.dp).testTag("scope"))
          Box(Modifier.width(24.dp).height(24.dp).testTag("funnel"))
        }
      }
      waitForIdle()
      val scope = onNodeWithTag("scope").getBoundsInRoot()
      val funnel = onNodeWithTag("funnel").getBoundsInRoot()
      assertEquals(110.dp, scope.right - scope.left)
      assertEquals(24.dp, funnel.right - funnel.left)
      assertEquals(393.dp, funnel.right)
      // The selected tab, sixth of 90 dp each, is scrolled into the 259 dp the actions leave.
      // Its unclipped place: a node scrolled out of view has empty clipped bounds.
      val text = onNodeWithTag("tab5").fetchSemanticsNode()
      val left = with(density) { text.positionInRoot.x.toDp() }
      val right = left + with(density) { text.size.width.toDp() }
      assertTrue(left >= 0.dp && right <= scope.left, "Text tab at $left..$right")
    }
}
