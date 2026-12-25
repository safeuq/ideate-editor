package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.ide.model.uiautomation.DialogResult
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BePopupPositionDirectTransferContext
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import com.jetbrains.rd.ide.model.LxPoint
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.LxWindowEvent
import com.jetbrains.rd.ide.model.LxWindowEventType
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showBackendPopup
import io.github.safeuq.ideate.client.testing.showLuxDialog
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.BackendOverlays
import io.github.safeuq.ideate.client.ui.lux.LuxDialogs
import io.github.safeuq.ideate.client.ui.overWindow
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The red balloon at a wrong value in a dialog the backend paints. */
@OptIn(ExperimentalTestApi::class)
class BalloonOverDialogTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/834
   *
   * The dialog under the balloon takes clicks. The first Escape closes the balloon, only the second
   * one goes to the dialog.
   */
  @Test
  fun theDialogStaysUsableAndEscapeClosesTheBalloonFirst() {
    lateinit var balloon: BeAbstractPopup
    val events = CopyOnWriteArrayList<LxEvent>()
    val results = CopyOnWriteArrayList<DialogResult>()
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.showLuxDialog(1, LxSize(400, 200)).events.advise(Lifetime.Eternal) { events += it }
      val text = BeLabel(false).also { it.text.set("Please enter a number") }
      balloon =
        protocol.showBackendPopup(
          7,
          protocol.addSolution(2, "/work/beta").projectId,
          text,
          BePopupPositionDirectTransferContext(1, 20, 20, BePosition.BOTTOM),
          focused = false,
          cancelOnClickOutside = false,
        )
      balloon.result.advise(Lifetime.Eternal) { results += it }
    }
    fakeBackend.settle()
    fakeBackend.backend { balloon.loaded.fire(Unit) }
    fakeBackend.settle()
    showUi(
      600,
      400,
      {
        val state by session.state.collectAsState()
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          LuxDialogs(state, session) { BackendOverlays(state, session, Modifier.overWindow()) }
        }
      },
    ) {
      waitUntil { session.state.value.backendPopups.isNotEmpty() }
      waitForIdle()
      val dialog = onAllNodes(isRoot()).onLast()
      dialog.performMouseInput { click(Offset(300f * density, 270f * density)) }
      waitForIdle()
      fakeBackend.settle()
      val pressed = events.filterIsInstance<LxMouseEvent>().map { it.type }
      assertTrue(LxMouseEventType.Pressed in pressed, "the click goes to the dialog: $pressed")
      assertEquals(emptyList(), results, "the balloon stays")

      dialog.performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      fakeBackend.settle()
      assertTrue(DialogResult.CANCEL in results, "the balloon is cancelled: $results")
      assertEquals(0, escapes(events), "the dialog doesn't get the first Escape")

      waitUntil { session.state.value.backendPopups.isEmpty() }
      waitForIdle()
      dialog.performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      fakeBackend.settle()
      assertTrue(escapes(events) > 0, "the dialog gets the second Escape")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/583
   *
   * The popup starts in the dialog and reaches over its lower edge. A press on that part is the
   * popup's; one beside both cancels the popup, and its release leaves the dialog open.
   */
  @Test
  fun aPopupTakesAPressPastTheDialogsEdge() {
    lateinit var popup: BeAbstractPopup
    val chosen = CopyOnWriteArrayList<LxMouseEventType>()
    val windowEvents = CopyOnWriteArrayList<LxWindowEventType>()
    val results = CopyOnWriteArrayList<DialogResult>()
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      // Drawn at (100, 100) to (500, 300), the popup at (120, 180) to (320, 380).
      protocol.showLuxDialog(1, LxSize(400, 200)).events.advise(Lifetime.Eternal) { event ->
        (event as? LxWindowEvent)?.let { windowEvents += it.type }
      }
      val list = protocol.addLuxPanel(9)
      list.preferredSize.set(LxSize(200, 200))
      list.events.advise(Lifetime.Eternal) { if (it is LxMouseEvent) chosen += it.type }
      popup =
        protocol.showBackendPopup(
          7,
          protocol.addSolution(2, "/work/beta").projectId,
          BeneluxView(9),
          null,
          focused = false,
        )
      popup.result.advise(Lifetime.Eternal) { results += it }
    }
    fakeBackend.settle()
    fakeBackend.backend { popup.loaded.fire(Unit) }
    fakeBackend.settle()
    session.state.value.backendPopups.single().anchor = LxPoint(120.0, 180.0)
    showUi(
      600,
      400,
      {
        val state by session.state.collectAsState()
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          LuxDialogs(state, session) { BackendOverlays(state, session, Modifier.overWindow()) }
        }
      },
    ) {
      waitForIdle()
      val dialog = onAllNodes(isRoot()).onLast()
      dialog.performMouseInput { click(Offset(200f * density, 350f * density)) }
      waitForIdle()
      fakeBackend.settle()
      assertEquals(emptyList(), results, "the popup stays")
      assertTrue(LxMouseEventType.Pressed in chosen, "the press goes to the popup: $chosen")

      val beside = Offset(550f * density.density, 350f * density.density)
      dialog.performMouseInput {
        moveTo(beside)
        press()
      }
      waitForIdle()
      fakeBackend.settle()
      waitUntil { session.state.value.backendPopups.isEmpty() }
      waitForIdle()
      assertTrue(DialogResult.CANCEL in results, "a press beside both cancels it: $results")
      dialog.performMouseInput { release() }
      waitForIdle()
      fakeBackend.settle()
      assertTrue(LxWindowEventType.Closing !in windowEvents, "the dialog stays: $windowEvents")

      // The next click is beside the dialog, which isn't modal.
      onAllNodes(isRoot())[0].performMouseInput { click(beside) }
      waitForIdle()
      fakeBackend.settle()
      assertTrue(LxWindowEventType.Closing in windowEvents, "it closes: $windowEvents")
    }
  }

  private fun escapes(events: List<LxEvent>) =
    events.filterIsInstance<LxKeyEvent>().count { it.keyCode == 27 && it.type.name == "Pressed" }
}
