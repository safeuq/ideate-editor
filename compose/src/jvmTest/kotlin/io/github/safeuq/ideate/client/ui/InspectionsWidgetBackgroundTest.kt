package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class InspectionsWidgetBackgroundTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1089
   *
   * A long first line went on under "Paused…", and both were hard to read.
   */
  @Test
  fun theCodeStopsInFrontOfTheWidget() {
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val project = protocol.addSolution(1, "/home/demo").projectId
      protocol.openDocument(project, "/home/demo/A.java", "M".repeat(300), withCaret = true)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    showUi(
      1000,
      700,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      waitForIdle()
      val pixels =
        onNodeWithContentDescription(IdeateBundle.message("inspections.widget"))
          .captureToImage()
          .toPixelMap()
      // The room left of its text (7 dp), where only the code could be.
      val colours =
        (0 until pixels.height).flatMap { y -> (0 until 6).map { x -> pixels[x, y] } }.toSet()
      assertEquals(1, colours.size, "$colours")
    }
  }
}
