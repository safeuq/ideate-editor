package io.github.safeuq.ideate.client.ui.component

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.IconProvider
import io.github.safeuq.ideate.client.ui.LocalIcons
import kotlin.test.Test
import kotlin.test.assertContains

class StrokeIconTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/117
   *
   * A tinted icon button (the run widget's) draws the icon's `_stroke.svg` variant, as IntelliJ's
   * `toStrokeIcon`.
   */
  @Test
  fun aTintedButtonAsksForTheStrokeVariant() {
    val asked = mutableListOf<String>()
    showUi(
      100,
      100,
      {
        CompositionLocalProvider(
          LocalIcons provides
            IconProvider { path ->
              asked += path
              ColorPainter(Color.Red)
            },
        ) {
          IconButton("expui/run/run.svg", "Run", onClick = {}, tint = Color.White)
        }
      },
    ) {
      assertContains(asked, "expui/run/run_stroke.svg")
    }
  }
}
