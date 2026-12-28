package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import com.jetbrains.rd.ide.model.LxColorPaint
import com.jetbrains.rd.ide.model.LxDialog
import com.jetbrains.rd.ide.model.LxDrawOperation
import com.jetbrains.rd.ide.model.LxFillShapeCommand
import com.jetbrains.rd.ide.model.LxPaintStateChange
import com.jetbrains.rd.ide.model.LxRectShape
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.RgbaColor
import com.jetbrains.rd.ide.model.luxModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showLuxDialog
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.LocalDialog
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LuxDialogUnderAnotherTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/694
   *
   * The backend paints a dialog once and then sends only changes. The dialog keeps its picture
   * while another one is over it and after that one closes, e.g. the merge window over Conflicts.
   */
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun `a dialog keeps its picture under another one`() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    lateinit var first: LxDialog
    fakeBackend.backend { protocol -> first = protocol.showLuxDialog(1, LxSize(400, 300)) }
    fakeBackend.settle()
    fakeBackend.backend {
      first.graphics.drawOperations.fire(
        listOf(
          LxDrawOperation(
            LxFillShapeCommand(LxRectShape(0.0, 0.0, 400.0, 300.0)),
            listOf(LxPaintStateChange(LxColorPaint(RgbaColor(255, 0, 0, 255)))),
          ),
        ),
      )
    }
    fakeBackend.settle()
    showUi(
      600,
      400,
      content = {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalDialog provides { _, _, _, dialog -> Box { dialog() } },
        ) {
          LuxDialogs(session.state.collectAsState().value, session) {}
        }
      },
    ) {
      // Beside the second dialog, which is drawn at the same corner here.
      fun picture(): Color {
        waitForIdle()
        return onRoot()
          .captureToImage()
          .toPixelMap()[(350 * density.density).toInt(), (250 * density.density).toInt()]
      }
      assertEquals(Color.Red, picture())
      fakeBackend.backend { protocol -> protocol.showLuxDialog(2, LxSize(100, 60)) }
      fakeBackend.settle()
      assertEquals(2, session.state.value.luxDialogs.size)
      assertEquals(Color.Red, picture(), "under another dialog")
      fakeBackend.backend { protocol -> protocol.luxModel.components.remove(2) }
      fakeBackend.settle()
      assertEquals(1, session.state.value.luxDialogs.size)
      assertEquals(Color.Red, picture(), "after that one closed")
    }
  }
}
