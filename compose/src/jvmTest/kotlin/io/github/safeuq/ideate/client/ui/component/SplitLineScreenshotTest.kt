package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlin.test.Test

class SplitLineScreenshotTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/104
   *
   * A split with a 1 px gap in the tool window's border colour (the Build tab's console and tree,
   * phone upright) paints that line, with no black gap between the panes.
   */
  @Test
  fun aOnePixelSplitPaintsItsLine() =
    showUi(
      120,
      120,
      {
        SplitPane(
          stacked = true,
          proportion = 0.5f,
          onProportion = {},
          modifier = Modifier.fillMaxSize(),
          gap = with(LocalDensity.current) { 1.toDp() },
          gapColor = Islands.toolWindowBorder,
          first = { Box(Modifier.fillMaxSize().background(Color.DarkGray)) },
          second = { Box(Modifier.fillMaxSize().background(Color.DarkGray)) },
        )
      },
    ) {
      assertScreenshot("split-one-pixel-line")
    }
}
