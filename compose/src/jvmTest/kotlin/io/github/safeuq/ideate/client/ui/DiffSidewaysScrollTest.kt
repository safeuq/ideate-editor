package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import io.github.safeuq.ideate.client.session.DiffSide
import io.github.safeuq.ideate.client.session.DiffTab
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** A side-by-side diff on a phone held upright, whose lines are longer than a side is wide. */
@OptIn(ExperimentalTestApi::class)
class DiffSidewaysScrollTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/665
   *
   * A swipe to the left on one side shows its lines' ends, and the other side's with them
   * (`syncHorizontalScroll`). The page swiper took it, as if the lines had ended.
   */
  @Test
  fun aSwipeScrollsBothSidesSideways() {
    val text = "class A { ${"int value = 1; ".repeat(20)}}\n"
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      protocol.openDocument(protocol.addSolution(1, "/home/demo").projectId, PATH, text)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    showUi(
      390,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val state = session.state.collectAsState().value
          val file = state.editors.single()
          val sides = listOf("left", "right").map { DiffSide("The $it side", it) }
          ClientScreen(
            state.copy(
              diffs = mapOf(file.path to DiffTab(sides)),
              embeddedEditors = sides.associate { it.key to file },
            ),
            session,
          )
        }
      },
    ) {
      fun settle() {
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
      }
      settle()
      val title = boundsOfText("The left side")
      val top = (title.bottom.value * density.density).toInt() + 8
      // The first line of each side, away from the numbers between them.
      fun firstLines(): List<List<Int>> {
        val pixels = onRoot().captureToImage().toPixelMap()
        return listOf(10 until 120, pixels.width - 120 until pixels.width - 20).map { columns ->
          columns.flatMap { x -> (top until top + 24).map { y -> pixels[x, y].value.hashCode() } }
        }
      }
      val before = firstLines()
      onRoot().performTouchInput {
        swipe(Offset(width - 30f, top + 60f), Offset(width - 130f, top + 60f), 400)
      }
      settle()
      val after = firstLines()
      assertEquals(title, boundsOfText("The left side"), "the page stays")
      assertNotEquals(before[1], after[1], "the side under the finger")
      assertNotEquals(before[0], after[0], "the other side")
    }
  }

  private companion object {
    const val PATH = "/home/demo/Main.java"
  }
}
