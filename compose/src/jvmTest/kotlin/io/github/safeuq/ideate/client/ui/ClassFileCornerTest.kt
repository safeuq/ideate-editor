package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.DaemonStatus
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class ClassFileCornerTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/999
   *
   * The backend sends no analysis state for a compiled file: the corner said "Paused…" for good.
   */
  @Test
  fun aClassFileShowsNoAnalysisState() {
    var path by mutableStateOf("/p/Main.java")
    showUi(300, 60, { InspectionsWidget(path, emptyList(), DaemonStatus(), {}, {}, {}) }) {
      onNodeWithText(IdeateBundle.message("problems.counter.paused")).assertExists()
      path = "/p/Main.class"
      waitForIdle()
      onNodeWithContentDescription(IdeateBundle.message("inspections.widget")).assertDoesNotExist()
    }
  }
}
