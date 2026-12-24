package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BePopupPositionDirectTransferContext
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.LxPoint
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showBackendPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.BackendOverlays
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The hidden buttons of a toolbar the backend paints, in a popup it paints, too. */
@OptIn(ExperimentalTestApi::class)
class PaintedPopupTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/666
   *
   * A finger's tap in the popup reaches the backend. It ends with a move, which opens such a popup
   * from the toolbar's arrow. A button's tooltip goes under the button, counted from the popup.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/675
   *
   * The panel has a frame of its own size: no margin of Ideate's round it.
   */
  @Test
  fun aTapReachesTheButtonsInThePopup() {
    lateinit var toolbar: LxPanel
    lateinit var buttons: LxPanel
    lateinit var popups: List<BeAbstractPopup>
    val events = CopyOnWriteArrayList<LxMouseEvent>()
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/work/alpha").projectId
      toolbar = protocol.addLuxPanel(3)
      buttons = protocol.addLuxPanel(9)
      buttons.events.advise(Lifetime.Eternal) { event ->
        if (event is LxMouseEvent) events += event
      }
      fun show(id: Int, content: BeControl, luxId: Int, x: Int, y: Int) =
        protocol.showBackendPopup(
          id,
          project,
          content,
          BePopupPositionDirectTransferContext(luxId, x, y, BePosition.BOTTOM),
          focused = false,
        )
      val tooltip = BeLabel(false).also { it.text.set("Next Difference") }
      popups = listOf(show(7, BeneluxView(9), 3, 20, 40), show(8, tooltip, 9, 150, 34))
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend {
      toolbar.position.set(LxPoint(0.0, 0.0))
      buttons.preferredSize.set(LxSize(200, 34))
      popups[0].loaded.fire(Unit)
    }
    fakeBackend.settle()
    showUi(
      600,
      300,
      {
        val state by session.state.collectAsState()
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.fillMaxSize()) {
            BackendOverlays(state, session, Modifier.fillMaxSize())
          }
        }
      },
    ) {
      waitForIdle()
      fakeBackend.settle()
      val place = buttons.position.valueOrNull!!
      assertEquals(20.0 to 40.0, place.x to place.y, "no margin round the backend's panel (675)")
      onRoot().performTouchInput {
        down(Offset((place.x.toFloat() + 50) * density, (place.y.toFloat() + 10) * density))
        up()
      }
      waitForIdle()
      fakeBackend.settle()
      assertEquals(
        listOf(
          LxMouseEventType.Entered,
          LxMouseEventType.Moved,
          LxMouseEventType.Moved,
          LxMouseEventType.Pressed,
          LxMouseEventType.Released,
          LxMouseEventType.Clicked,
          LxMouseEventType.Moved,
          LxMouseEventType.Exited,
        ),
        events.map { it.type },
      )
      assertEquals(50 to 10, events.last().let { it.x to it.y })
      fakeBackend.backend { popups[1].loaded.fire(Unit) }
      fakeBackend.settle()
      waitUntil { session.state.value.backendPopups.size == 2 }
      waitForIdle()
      val tooltip = boundsOfText("Next Difference")
      assertTrue(tooltip.left >= (place.x + 150).dp, "$tooltip")
      assertTrue(tooltip.top >= (place.y + 34).dp, "$tooltip")
    }
  }
}
