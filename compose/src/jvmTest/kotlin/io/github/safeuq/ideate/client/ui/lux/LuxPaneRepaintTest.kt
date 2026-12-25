package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.LxClipStateChange
import com.jetbrains.rd.ide.model.LxColorPaint
import com.jetbrains.rd.ide.model.LxDrawOperation
import com.jetbrains.rd.ide.model.LxFillShapeCommand
import com.jetbrains.rd.ide.model.LxPaintStateChange
import com.jetbrains.rd.ide.model.LxRectShape
import com.jetbrains.rd.ide.model.LxStateChange
import com.jetbrains.rd.ide.model.RgbaColor
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LuxPaneRepaintTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/70
   *
   * A pane panel at a new size starts on a new bitmap and asks the backend for a whole frame; the
   * backend sends only what changed, so after a reconnect the welcome panel stayed blank.
   */
  @Test
  fun aNewPanelSizeAsksForAWholeFrame() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val panel = LuxDialog(1, false, false, true, "", 300, 200)
    val repaints = AtomicInteger()
    showUi(
      400,
      300,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          LuxPaneView(
            panel,
            session.state.value,
            onResize = { _, _, _, _ -> },
            onRepaint = { repaints.incrementAndGet() },
            send = {},
            session = session,
            modifier = Modifier.size(300.dp, 200.dp),
          )
        }
      },
    ) {
      assertEquals(1, repaints.get())
      panel.width = 360
      waitForIdle()
      assertEquals(2, repaints.get())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/646
   *
   * Going from one diff tab to the next puts another toolbar panel in the same place: the backend
   * has to hear that one's size as well, or it paints nothing.
   */
  @Test
  fun anotherPanelInTheSamePlaceIsSized() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    var panel by mutableStateOf(LuxDialog(1, false, false, true, "", 300, 42))
    val sized = mutableListOf<Int>()
    showUi(
      400,
      300,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val shown = panel
          LuxPaneView(
            shown,
            session.state.value,
            onResize = { _, _, _, _ -> sized += shown.id },
            onRepaint = {},
            send = {},
            session = session,
            modifier = Modifier.size(300.dp, 42.dp),
          )
        }
      },
    ) {
      panel = LuxDialog(2, false, false, true, "", 300, 42)
      waitForIdle()
      assertEquals(listOf(1, 2), sized.distinct())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/839
   *
   * A panel that was away, e.g. a Settings page, comes back with its paint. The backend sends only
   * what differs from its last drawing, so a frame can start without a paint; it was yellow then.
   * The clip of that last drawing goes when the backend says so.
   */
  @Test
  fun aPanelThatComesBackKeepsItsPaint() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val panel = LuxDialog(1, false, false, true, "", 300, 200)
    fun frame(vararg changes: LxStateChange) {
      val whole = LxFillShapeCommand(LxRectShape(0.0, 0.0, 300.0, 200.0))
      panel.batches += listOf(LxDrawOperation(whole, changes.toList()))
      panel.version++
    }
    var shown by mutableStateOf(true)
    showUi(
      400,
      300,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          if (shown)
            LuxPaneView(
              panel,
              session.state.value,
              onResize = { _, _, _, _ -> },
              onRepaint = {},
              send = {},
              session = session,
              modifier = Modifier.size(300.dp, 200.dp),
            )
        }
      },
    ) {
      fun colour(x: Int, y: Int): Color {
        waitForIdle()
        val pixels = onRoot().captureToImage().toPixelMap()
        return pixels[(x * density.density).toInt(), (y * density.density).toInt()]
      }
      frame(
        LxPaintStateChange(LxColorPaint(RgbaColor(255, 0, 0, 255))),
        LxClipStateChange(LxRectShape(0.0, 0.0, 100.0, 100.0)),
      )
      assertEquals(Color.Red, colour(20, 20))
      shown = false
      waitForIdle()
      shown = true
      waitForIdle()
      frame(LxClipStateChange(null))
      assertEquals(Color.Red, colour(20, 20), "the paint")
      assertEquals(Color.Red, colour(250, 150), "outside the old clip")
    }
  }
}
