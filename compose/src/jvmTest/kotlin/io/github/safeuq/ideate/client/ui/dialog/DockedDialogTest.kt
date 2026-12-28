package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.LxAffineTransform
import com.jetbrains.rd.ide.model.LxColorPaint
import com.jetbrains.rd.ide.model.LxDialog
import com.jetbrains.rd.ide.model.LxDrawOperation
import com.jetbrains.rd.ide.model.LxFillShapeCommand
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxPaintStateChange
import com.jetbrains.rd.ide.model.LxRectShape
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.LxTransformStateChange
import com.jetbrains.rd.ide.model.RgbaColor
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.ResizableWindow
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.boundsOfTag
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showLuxDialog
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.LocalDialog
import io.github.safeuq.ideate.client.ui.component.DialogPlace
import io.github.safeuq.ideate.client.ui.lux.LuxDialogs
import io.github.safeuq.ideate.client.ui.lux.luxScreenScale
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Dialogs at the lower edge of a small screen, in the middle of any other ([DialogPlace]). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DockedDialogTest {
  private val fakeBackend = FakeBackend()
  private var size by mutableStateOf(PHONE)
  private var keyboard by mutableIntStateOf(0)

  @AfterTest fun closeBackend() = fakeBackend.close()

  /** [content] in a screen with a status bar, a navigation bar and dialogs as Android's. */
  private fun showOnPhone(content: @Composable () -> Unit, check: ComposeUiTest.() -> Unit) =
    showUi(
      1000,
      1000,
      {
        val insets =
          object : PlatformWindowInsets {
            override val ime = PlatformInsets(bottom = keyboard)
            override val navigationBars = PlatformInsets(bottom = NAVIGATION_BAR)
            override val displayCutout = PlatformInsets(top = STATUS_BAR)
          }
        CompositionLocalProvider(
          LocalPlatformWindowInsets provides insets,
          LocalClientFonts provides testFonts,
          LocalDialog provides
            { _, _, docks, dialog ->
              DialogPlace(docks, WindowInsets.safeDrawing, content = dialog)
            },
        ) {
          ResizableWindow(size, content = content)
        }
      },
      check,
    )

  private val question: @Composable () -> Unit = {
    MessageDialog(
      "Delete",
      "Delete the file?",
      MessageKind.QUESTION,
      listOf(DialogAction("OK") {}),
      onCancel = {},
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A question is as wide as the phone, its button 20 over the navigation bar, or over the soft
   * keyboard.
   */
  @Test
  fun aQuestionIsAtTheLowerEdge() =
    showOnPhone(question) {
      val button = boundsOfText("OK")
      assertTrue(button.bottom in 860.dp..871.dp, "the button at $button")
      assertTrue(button.right > 350.dp, "the button at $button")
      keyboard = 336
      waitForIdle()
      val moved = boundsOfText("OK")
      assertTrue(moved.bottom in 548.dp..559.dp, "over the keyboard at $moved")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * On a wide window and on a phone held sideways it stays in the middle.
   */
  @Test
  fun elsewhereAQuestionIsInTheMiddle() =
    showOnPhone(question) {
      for (other in listOf(DpSize(700.dp, 915.dp), DpSize(915.dp, 412.dp))) {
        size = other
        waitForIdle()
        val title = boundsOfText("Delete")
        // 370 wide: the text starts after the inset, the icon and the gap, 60 from the edge.
        val left = (other.width - 370.dp) / 2 + 60.dp
        assertTrue(title.left in left - 1.dp..left + 1.dp, "$title in $other")
        val middle = (title.top + boundsOfText("OK").bottom) / 2
        // The navigation bar isn't part of `safeDrawing` here.
        val expected = (other.height + STATUS_BAR.dp) / 2
        assertTrue(middle in expected - 1.dp..expected + 1.dp, "$middle in $other")
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A form fills the width. A long one ends below the main toolbar and scrolls, and turning the
   * phone keeps what is in it.
   */
  @Test
  fun aFormFillsTheWidthAndLeavesTheToolbar() {
    var composed = 0
    showOnPhone(
      {
        DialogWrapper(
          "Title",
          listOf(DialogAction("OK") {}),
          onCancel = {},
          maxHeight = 2000.dp,
        ) {
          remember { composed++ }
          Box(Modifier.testTag("row").fillMaxWidth().height(20.dp))
          Spacer(Modifier.height(1500.dp))
        }
      },
    ) {
      val row = boundsOfTag("row")
      assertEquals(14.dp to 398.dp, row.left to row.right)
      val toolbar = STATUS_BAR.dp + Islands.toolbarHeight
      assertTrue(boundsOfText("Title").top in toolbar..toolbar + 10.dp, "${boundsOfText("Title")}")
      assertTrue(boundsOfText("OK").bottom < (915 - NAVIGATION_BAR).dp)
      size = DpSize(915.dp, 412.dp)
      waitForIdle()
      assertEquals(1, composed)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A dialog that fills the screen anyway, e.g. Settings, stays as it is.
   */
  @Test
  fun aDialogThatDoesNotDockIsInTheMiddle() =
    showOnPhone(
      {
        DialogWindow(emptyList(), {}, focusFrame = false, docks = false) {
          Box(Modifier.testTag("frame").size(300.dp, 200.dp))
        }
      },
    ) {
      val frame = boundsOfTag("frame")
      assertEquals(56.dp, frame.left)
      assertTrue(frame.bottom < 600.dp, "$frame")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * The backend's dialog: the whole width counts, so one of 400 isn't scaled on a phone 412 wide,
   * and it stands in the middle of the frame, over the navigation bar.
   */
  @Test
  fun aBackendDialogIsAtTheLowerEdge() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val clicks = CopyOnWriteArrayList<Pair<Int, Int>>()
    fakeBackend.backend { protocol ->
      protocol.showLuxDialog(1, LxSize(400, 300)).events.advise(Lifetime.Eternal) { event ->
        if (event is LxMouseEvent) clicks += event.x to event.y
      }
    }
    fakeBackend.settle()
    showOnPhone({ LuxDialogs(session.state.collectAsState().value, session) {} }) {
      waitForIdle()
      val top = 915 - NAVIGATION_BAR - 300
      onAllNodes(isRoot()).onFirst().performMouseInput {
        click(Offset(106.dp.toPx(), (top + 60).dp.toPx()))
      }
      waitForIdle()
      fakeBackend.settle()
      assertEquals(100 to 60, clicks.last())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A backend's alert has a background of its own: the frame beside it has the same, so no stripes
   * stand left and right of it. A panel in it with another colour changes nothing.
   */
  @Test
  fun theFrameHasTheColourOfABackendDialog() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fun fill(width: Double, height: Double, grey: Int) =
      LxDrawOperation(
        LxFillShapeCommand(LxRectShape(0.0, 0.0, width, height)),
        listOf(
          LxTransformStateChange(
            luxScreenScale.toDouble().let {
              LxAffineTransform(doubleArrayOf(it, 0.0, 0.0, it, 0.0, 0.0))
            },
          ),
          LxPaintStateChange(LxColorPaint(RgbaColor(grey, grey, grey, 255))),
        ),
      )
    lateinit var dialog: LxDialog
    fakeBackend.backend { protocol -> dialog = protocol.showLuxDialog(1, LxSize(300, 200)) }
    fakeBackend.settle()
    showOnPhone({ LuxDialogs(session.state.collectAsState().value, session) {} }) {
      waitForIdle()
      fakeBackend.backend {
        dialog.graphics.drawOperations.fire(
          listOf(
            fill(300.0, 200.0, 30),
            fill(300.0, 200.0, 90),
            fill(300.0, 50.0, 150),
          ),
        )
      }
      fakeBackend.settle()
      waitForIdle()
      val pixels = onAllNodes(isRoot()).onFirst().captureToImage().toPixelMap()
      val y = 915 - NAVIGATION_BAR - 20
      assertEquals(Color(90, 90, 90), pixels[206, y], "the dialog")
      assertEquals(Color(90, 90, 90), pixels[10, y], "left of it")
      assertEquals(Color(90, 90, 90), pixels[402, y], "right of it")
    }
  }

  private companion object {
    val PHONE = DpSize(412.dp, 915.dp)
    const val NAVIGATION_BAR = 24
    const val STATUS_BAR = 30
  }
}
