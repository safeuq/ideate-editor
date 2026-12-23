package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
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
}
