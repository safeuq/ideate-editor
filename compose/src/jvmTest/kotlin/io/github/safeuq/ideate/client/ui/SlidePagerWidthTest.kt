package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import io.github.safeuq.ideate.client.testing.boundsOfTag
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

class SlidePagerWidthTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/135
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/136
   *
   * With the gap showing, a page is still the pager's full width: the gap stands outside the page
   * (it was taken out of the page, so the page got narrower while it slid).
   */
  @Test
  fun aPageKeepsItsWidthWhileTheGapShows() =
    showUi(
      400,
      300,
      {
        SlidePager(
          current = 0,
          neighbour = { step -> step.takeIf { it == 1 } },
          order = { it },
          onShow = {},
          canSlide = { _, _ -> true },
          modifier = Modifier.fillMaxSize(),
          alwaysRounded = true,
        ) { key, _ ->
          Box(Modifier.fillMaxSize().testTag("page$key"))
        }
      },
    ) {
      mainClock.advanceTimeBy(1_000)
      assertEquals(400.dp, boundsOfTag("page0").width)
    }
}
