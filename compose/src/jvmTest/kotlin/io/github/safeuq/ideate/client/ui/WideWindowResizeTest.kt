package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The whole screen of a desktop window with tool windows on the left, right and bottom. */
@OptIn(ExperimentalTestApi::class)
class WideWindowResizeTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun SemanticsNode.all(): List<SemanticsNode> =
    listOf(this) + children.flatMap { it.all() }

  /** The islands' bounds, left to right and top to bottom. */
  private fun ComposeUiTest.islands(): List<Rect> {
    waitForIdle()
    return onRoot()
      .fetchSemanticsNode()
      .all()
      .filter { node ->
        node.config.getOrNull(SemanticsProperties.Shape) is RoundedCornerShape &&
          node.boundsInRoot.width > 100 &&
          node.boundsInRoot.height > 90
      }
      .map { it.boundsInRoot }
      .distinct()
      .sortedWith(compareBy({ it.left }, { it.top }))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/630 — every area grew with the window. */
  @Test
  fun theToolWindowsKeepTheirSize() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val windows = ToolWindowState()
    windows.open(ToolWindow("Structure", "Structure", null, Place.LEFT_BOTTOM))
    windows.open(ToolWindow("Database", "Database", null, Place.RIGHT_TOP))
    windows.open(ToolWindow("Find", "Find", null, Place.BOTTOM_LEFT))
    var size by mutableStateOf(DpSize(1200.dp, 900.dp))
    showUi(
      1800,
      1200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.requiredSize(size)) {
            ClientScreen(session.state.collectAsState().value, session, windows = windows)
          }
        }
      },
    ) {
      // Left top and bottom, bottom, editor, right. 0.33 of 1200 is 396, less the gap of 6 between
      // two islands: 390. 0.33 of 900 is 297: 291.
      val before =
        listOf(
          Rect(36f, 35f, 426f, 303f),
          Rect(36f, 309f, 426f, 577f),
          Rect(36f, 583f, 1164f, 874f),
          Rect(432f, 35f, 768f, 577f),
          Rect(774f, 35f, 1164f, 577f),
        )
      assertEquals(before, islands())
      size = DpSize(1600.dp, 1100.dp)
      assertEquals(
        listOf(
          Rect(36f, 35f, 426f, 403f),
          Rect(36f, 409f, 426f, 777f),
          Rect(36f, 783f, 1564f, 1074f),
          Rect(432f, 35f, 1168f, 777f),
          Rect(1174f, 35f, 1564f, 777f),
        ),
        islands(),
      )
      // Too narrow for both sides, then a phone upright and sideways.
      for (other in
        listOf(DpSize(700.dp, 900.dp), DpSize(400.dp, 900.dp), DpSize(850.dp, 400.dp))) {
        size = other
        waitForIdle()
      }
      size = DpSize(1200.dp, 900.dp)
      assertEquals(before, islands())
    }
  }
}
