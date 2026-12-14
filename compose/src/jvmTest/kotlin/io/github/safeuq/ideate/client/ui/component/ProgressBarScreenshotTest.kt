package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test

class ProgressBarScreenshotTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/20
   *
   * The indeterminate bar is IntelliJ's mirrored gradient (it was one rounded segment sliding over
   * a track). Its first frame only: the infinite transition does not advance under the test clock.
   */
  @Test
  fun theIndeterminateBarIsIntellijs() =
    showUi(300, 4, { IndeterminateHorizontalProgressBar(Modifier.width(300.dp)) }) {
      assertScreenshot("progress-indeterminate")
    }
}
