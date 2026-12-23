package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Where a popup's window finds the layout it belongs to.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/515
 */
@OptIn(ExperimentalTestApi::class)
class PopupAnchorTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/515
   *
   * The list of a header's hidden tabs belongs to an empty layout after the last tab; it opened at
   * the window's top left.
   */
  @Test
  fun `a layout without a size is still an anchor`() =
    runDesktopComposeUiTest(200, 100) {
      val anchors = arrayOfNulls<IntRect>(2)
      setContent {
        Box(Modifier.offset(40.dp, 30.dp).onGloballyPositioned { anchors[0] = popupAnchor(it) })
        Box(
          Modifier.offset(40.dp, 30.dp).size(10.dp, 5.dp).onGloballyPositioned {
            anchors[1] = popupAnchor(it)
          },
        )
      }
      waitForIdle()
      assertEquals(IntRect(40, 30, 40, 30), anchors[0])
      assertEquals(IntRect(40, 30, 50, 35), anchors[1])
    }
}
