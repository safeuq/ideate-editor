package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.OpenProject
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test

class ProjectTabScreenshotTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/130
   *
   * The selected project tab's corners are the theme's Island.arc (10 dp), not 5 dp.
   */
  @Test
  fun theSelectedTabHasTheIslandsCorners() =
    showUi(
      400,
      40,
      {
        ProjectTabs(
          listOf(OpenProject("alpha", "/work/alpha"), OpenProject("beta", "/work/beta")),
          shown = "/work/alpha",
          onShow = {},
          onClose = {},
        )
      },
    ) {
      assertScreenshot("project-tab-selected", maxDifferent = 0.0)
    }
}
