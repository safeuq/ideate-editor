package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeControlSizeCustom
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BePopupPositionDirectTransferContext
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxKeyEventType
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.LxPoint
import com.jetbrains.rd.ide.model.LxRect
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.LxWindowEvent
import com.jetbrains.rd.ide.model.LxWindowEventType
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showBackendPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.BackendOverlays
import io.github.safeuq.ideate.client.ui.LocalEditorTextInput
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/865
   *
   * "Add New Configuration" is 539 high. In a window 480 high the backend is told 480, so its list
   * scrolls to the last row; in a higher window the popup keeps its size and its place.
   */
  @Test
  fun aPopupHigherThanTheWindowGetsTheWindowsHeight() {
    lateinit var list: LxPanel
    lateinit var popup: BeAbstractPopup
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/work/alpha").projectId
      protocol.addLuxPanel(3).position.set(LxPoint(0.0, 0.0))
      list = protocol.addLuxPanel(9)
      popup =
        protocol.showBackendPopup(
          7,
          project,
          BeneluxView(9),
          BePopupPositionDirectTransferContext(3, 20, 40, BePosition.BOTTOM),
          focused = false,
        )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend {
      list.preferredSize.set(LxSize(252, 539))
      popup.loaded.fire(Unit)
    }
    fakeBackend.settle()
    var windowHeight by mutableStateOf(800)
    showUi(
      600,
      800,
      {
        val state by session.state.collectAsState()
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.fillMaxWidth().height(windowHeight.dp)) {
            BackendOverlays(state, session, Modifier.fillMaxSize())
          }
        }
      },
    ) {
      fun sizeAndTop(height: Int): Triple<Int, Int, Double> {
        windowHeight = height
        repeat(2) {
          waitForIdle()
          fakeBackend.settle()
        }
        val size = list.size.valueOrNull!!
        return Triple(size.width, size.height, list.position.valueOrNull!!.y)
      }
      assertEquals(Triple(252, 539, 40.0), sizeAndTop(800))
      assertEquals(Triple(252, 480, 0.0), sizeAndTop(480))
      assertEquals(Triple(252, 390, 0.0), sizeAndTop(390), "a phone held sideways")
      assertEquals(Triple(252, 539, 40.0), sizeAndTop(800), "the window is higher again")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/883
   *
   * Show Diagram Popup: the popup is 750 wide at least, the diagram's own width is 480. The backend
   * is told the popup's width inside its margins, and in a narrower window that window's.
   */
  @Test
  fun aPanelFillsAPopupWiderThanItself() {
    lateinit var diagram: LxPanel
    lateinit var popup: BeAbstractPopup
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/work/alpha").projectId
      protocol.addLuxPanel(3).position.set(LxPoint(0.0, 0.0))
      diagram = protocol.addLuxPanel(9)
      popup =
        protocol.showBackendPopup(
          7,
          project,
          BeneluxView(9),
          BePopupPositionDirectTransferContext(3, 20, 40, BePosition.BOTTOM),
          focused = false,
          title = "Diagram for Shape",
        )
      popup.minimumSize.set(BeControlSizeCustom(750, 525))
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend {
      diagram.preferredSize.set(LxSize(480, 480))
      popup.loaded.fire(Unit)
    }
    fakeBackend.settle()
    var windowWidth by mutableStateOf(900)
    showUi(
      900,
      800,
      {
        val state by session.state.collectAsState()
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.width(windowWidth.dp).fillMaxHeight()) {
            BackendOverlays(state, session, Modifier.fillMaxSize())
          }
        }
      },
    ) {
      fun size(width: Int): LxSize {
        windowWidth = width
        repeat(2) {
          waitForIdle()
          fakeBackend.settle()
        }
        return diagram.size.valueOrNull!!
      }
      val whole = size(900)
      assertEquals(480, whole.height)
      assertTrue(whole.width in 725..750, "$whole")
      val narrow = size(600)
      assertTrue(narrow.width in 560..600, "$narrow")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1043
   *
   * Run Inspection by Name's field is in a panel the backend paints: the panel gets the focus and
   * every key but Escape, which closes the popup (`StackingPopupDispatcherImpl.dispatchKeyEvent`).
   */
  @Test
  fun aFieldPaintedInThePopupTakesTheKeys() {
    val events = CopyOnWriteArrayList<LxEvent>()
    val popup = paintedPopup(events, focused = true)
    showPopups(popup) { session ->
      assertEquals(
        listOf(LxWindowEventType.GainedFocus),
        events.filterIsInstance<LxWindowEvent>().map { it.type },
      )
      onNodeWithTag(SOFT_KEYBOARD, useUnmergedTree = true).assertDoesNotExist()
      // The backend's field has a caret, so there is text to type.
      fakeBackend.backend { popup.panel.inputLocation.set(LxRect(12, 8, 1, 18)) }
      fakeBackend.settle()
      waitForIdle()
      onNodeWithTag(SOFT_KEYBOARD, useUnmergedTree = true).assertExists()
      onRoot().performKeyInput {
        pressKey(Key.S)
        pressKey(Key.Backspace)
        pressKey(Key.DirectionUp)
        pressKey(Key.DirectionDown)
        pressKey(Key.Enter)
      }
      waitForIdle()
      fakeBackend.settle()
      val keys = events.filterIsInstance<LxKeyEvent>()
      // AWT's VK_S, VK_BACK_SPACE, VK_UP, VK_DOWN and VK_ENTER.
      assertEquals(
        listOf(83, 8, 38, 40, 10),
        keys.filter { it.type == LxKeyEventType.Pressed }.map { it.keyCode },
      )
      assertEquals('s', keys.first { it.type == LxKeyEventType.Typed }.keyChar)
      assertEquals(1, session.state.value.backendPopups.size)
      onRoot().performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      fakeBackend.settle()
      assertTrue(session.state.value.backendPopups.isEmpty(), "Escape closes the popup")
      assertEquals(keys.size, events.filterIsInstance<LxKeyEvent>().size, "without the panel")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1043
   *
   * A painted popup without the focus, such as a toolbar's hidden buttons, gets no key, not even
   * after a press in it.
   */
  @Test
  fun aPaintedPopupWithoutTheFocusTakesNoKeys() {
    val events = CopyOnWriteArrayList<LxEvent>()
    val popup = paintedPopup(events, focused = false)
    showPopups(popup) {
      val place = popup.panel.position.valueOrNull!!
      onRoot().performMouseInput {
        click(Offset((place.x.toFloat() + 50) * density, (place.y.toFloat() + 10) * density))
      }
      onRoot().performKeyInput { pressKey(Key.S) }
      waitForIdle()
      fakeBackend.settle()
      onNodeWithTag(SOFT_KEYBOARD, useUnmergedTree = true).assertDoesNotExist()
      assertTrue(events.any { it is LxMouseEvent })
      assertTrue(events.none { it is LxKeyEvent || it is LxWindowEvent }, "$events")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1043
   *
   * Run Anything closes itself: its panel gets Escape, once, and the popup waits for the backend.
   */
  @Test
  fun aPopupThatClosesItselfGetsEscape() {
    val events = CopyOnWriteArrayList<LxEvent>()
    val popup = paintedPopup(events, focused = true, cancelKeyEnabled = false)
    showPopups(popup) { session ->
      onRoot().performKeyInput { pressKey(Key.Escape) }
      waitForIdle()
      fakeBackend.settle()
      assertEquals(
        listOf(LxKeyEventType.Pressed to 27, LxKeyEventType.Released to 27),
        events.filterIsInstance<LxKeyEvent>().map { it.type to it.keyCode },
      )
      assertEquals(1, session.state.value.backendPopups.size)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1043
   *
   * A press beside it closes it all the same.
   */
  @Test
  fun aPressBesideAPopupThatClosesItselfClosesIt() {
    val popup = paintedPopup(CopyOnWriteArrayList(), focused = true, cancelKeyEnabled = false)
    showPopups(popup) { session ->
      onRoot().performMouseInput { click(Offset(590 * density, 290 * density)) }
      waitForIdle()
      fakeBackend.settle()
      assertTrue(session.state.value.backendPopups.isEmpty())
    }
  }

  private companion object {
    const val SOFT_KEYBOARD = "soft keyboard"
  }

  private class PaintedPopup(val panel: LxPanel, val popup: BeAbstractPopup)

  /** A popup of one painted panel, 200 x 34, whose events go to [events]. */
  private fun paintedPopup(
    events: MutableList<LxEvent>,
    focused: Boolean,
    cancelKeyEnabled: Boolean = true,
  ): PaintedPopup {
    lateinit var painted: PaintedPopup
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/work/alpha").projectId
      protocol.addLuxPanel(3).position.set(LxPoint(0.0, 0.0))
      val panel = protocol.addLuxPanel(9)
      panel.events.advise(Lifetime.Eternal) { events += it }
      val position = BePopupPositionDirectTransferContext(3, 20, 40, BePosition.BOTTOM)
      painted =
        PaintedPopup(
          panel,
          protocol.showBackendPopup(
            7,
            project,
            BeneluxView(9),
            position,
            focused,
            cancelKeyEnabled = cancelKeyEnabled,
          ),
        )
    }
    return painted
  }

  private fun showPopups(painted: PaintedPopup, check: ComposeUiTest.(ClientSession) -> Unit) {
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend {
      painted.panel.preferredSize.set(LxSize(200, 34))
      painted.popup.loaded.fire(Unit)
    }
    fakeBackend.settle()
    showUi(
      600,
      300,
      {
        val state by session.state.collectAsState()
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalEditorTextInput provides { Modifier.testTag(SOFT_KEYBOARD) },
        ) {
          Box(Modifier.fillMaxSize()) {
            BackendOverlays(state, session, Modifier.fillMaxSize())
          }
        }
      },
    ) {
      waitForIdle()
      fakeBackend.settle()
      check(session)
    }
  }
}
