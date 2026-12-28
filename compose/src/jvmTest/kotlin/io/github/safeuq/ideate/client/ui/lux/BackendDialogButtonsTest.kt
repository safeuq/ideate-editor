package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import com.jetbrains.rd.ide.model.LxAffineTransform
import com.jetbrains.rd.ide.model.LxColorPaint
import com.jetbrains.rd.ide.model.LxDialog
import com.jetbrains.rd.ide.model.LxDrawOperation
import com.jetbrains.rd.ide.model.LxDrawShapeCommand
import com.jetbrains.rd.ide.model.LxDrawTextCommand
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxFillShapeCommand
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxKeyEventType
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import com.jetbrains.rd.ide.model.LxPaintStateChange
import com.jetbrains.rd.ide.model.LxRectShape
import com.jetbrains.rd.ide.model.LxRoundRectShape
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.LxTransformStateChange
import com.jetbrains.rd.ide.model.NamedColor
import com.jetbrains.rd.ide.model.RgbaColor
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showLuxDialog
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.LocalDialog
import io.github.safeuq.ideate.client.ui.LocalLandscapeRequest
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.MainScope

/** Update Project as the backend paints it, 594 by 136, in Ideate's window. */
@OptIn(ExperimentalTestApi::class)
class BackendDialogButtonsTest {
  private class Drawn(val left: Int, val width: Int, val text: String, val default: Boolean = false)

  private val fakeBackend = FakeBackend()
  private lateinit var dialog: LxDialog

  /** `Tab`, `Space` … for keys pressed, `click 543` for a click at that place. */
  private val received = CopyOnWriteArrayList<String>()

  private val mac =
    listOf(
      Drawn(197, 200, "Reset"),
      Drawn(423, 72, "Cancel"),
      Drawn(507, 72, "OK", default = true),
    )
  private val linux =
    listOf(
      Drawn(197, 200, "Reset"),
      Drawn(423, 72, "OK", default = true),
      Drawn(507, 72, "Cancel"),
    )

  @AfterTest fun closeBackend() = fakeBackend.close()

  /** What the dialog asked of the screen: true for sideways. */
  private var sideways = false

  /** [field] is a text field that reaches the dialog's right edge, as in Tag. */
  private fun paint(buttons: List<Drawn>, focused: String, field: Boolean = false) {
    fun color(name: String) =
      listOf(LxPaintStateChange(LxColorPaint(NamedColor(name, RgbaColor(90, 90, 90, 255)))))
    // The backend's transforms have the screen's scale in them.
    val scale = luxScreenScale.toDouble()
    val scaled = doubleArrayOf(scale, 0.0, 0.0, scale, 0.0, 0.0)
    val background = LxFillShapeCommand(LxRectShape(0.0, 0.0, 594.0, 136.0))
    val operations = buttons.flatMap { button ->
      val shape =
        LxRoundRectShape(button.left.toDouble(), 97.0, button.width.toDouble(), 28.0, 8.0, 8.0)
      val kind = if (button.default) "Button.default" else "Button"
      listOfNotNull(
        LxDrawOperation(LxFillShapeCommand(shape), color("$kind.startBackground")),
        LxDrawOperation(
          LxDrawTextCommand(button.text, button.left + 14f, 116f, 40f, 13f),
          color("$kind.foreground"),
        ),
        LxDrawOperation(LxDrawShapeCommand(shape), color("Component.focusColor")).takeIf {
          button.text == focused
        },
      )
    }
    fakeBackend.backend {
      dialog.graphics.drawOperations.fire(
        listOf(
          LxDrawOperation(
            background,
            listOf(LxTransformStateChange(LxAffineTransform(scaled))) + color("Panel.background"),
          ),
          LxDrawOperation(
            LxDrawTextCommand("Don't show again", 40f, 116f, 134f, 13f),
            color("CheckBox.foreground"),
          ),
        ) +
          listOfNotNull(
            LxDrawOperation(
                LxDrawShapeCommand(LxRectShape(122.0, 11.0, 460.0, 27.0)),
                color("Component.borderColor"),
              )
              .takeIf { field },
          ) +
          operations,
      )
    }
    fakeBackend.settle()
  }

  private fun show(
    buttons: List<Drawn>,
    width: Int = 413,
    height: Int = 400,
    field: Boolean = false,
    check: ComposeUiTest.() -> Unit,
  ) {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      dialog = protocol.showLuxDialog(1, LxSize(594, 136))
      dialog.minimumSize.set(LxSize(594, 136))
      dialog.events.advise(Lifetime.Eternal) { event ->
        if (event is LxKeyEvent && event.type == LxKeyEventType.Pressed)
          received += NAMES[event.keyCode] ?: "${event.keyCode}"
        if (event is LxMouseEvent && event.type == LxMouseEventType.Clicked)
          received += "click ${event.x}"
      }
    }
    fakeBackend.settle()
    showUi(
      width,
      height,
      content = {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalLandscapeRequest provides { sideways = it },
          LocalDialog provides { _, _, _, content -> Box(Modifier.fillMaxSize()) { content() } },
        ) {
          LuxDialogs(session.state.collectAsState().value, session) {}
        }
      },
    ) {
      waitForIdle()
      assertFalse(sideways, "before the backend painted")
      paint(buttons, "OK", field)
      waitForIdle()
      check()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/929
   *
   * On an upright phone Update Project, 594 wide, fits once its buttons are moved: no turning.
   */
  @Test
  fun aDialogWithOnlyItsButtonsTooFarRightStaysUpright() =
    show(mac, width = 393, height = 785) {
      assertTrue(hasArrow())
      assertFalse(sideways)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/929
   *
   * A text field that is cut off turns the phone, and it stays so until the dialog closes.
   */
  @Test
  fun aDialogWithACutOffFieldTurnsThePhoneOnce() =
    show(mac, width = 393, height = 785, field = true) {
      assertTrue(sideways)
      paint(mac, "OK")
      waitForIdle()
      assertTrue(sideways)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/929
   *
   * Buttons that can't be moved, here for want of a default one, turn it as well.
   */
  @Test
  fun aDialogWhoseButtonsCannotBeMovedTurnsThePhone() =
    show(mac.take(2), width = 393, height = 785) { assertTrue(sideways) }

  private fun ComposeUiTest.press(key: Key) {
    onAllNodes(isRoot()).onFirst().performKeyInput { pressKey(key) }
    waitForIdle()
    fakeBackend.settle()
  }

  /** The backend paints the focus on [button]; [millis] later. */
  private fun ComposeUiTest.answer(buttons: List<Drawn>, button: String, millis: Long = 300) {
    paint(buttons, button)
    waitForIdle()
    mainClock.advanceTimeBy(millis)
    waitForIdle()
    fakeBackend.settle()
  }

  private fun ComposeUiTest.isListOpen(text: String = "Reset") =
    onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

  private fun ComposeUiTest.hasArrow() =
    onAllNodesWithContentDescription(ARROW).fetchSemanticsNodes().isNotEmpty()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * In a phone's width the buttons are in the window, and each is pressed where the backend has it.
   * With a Mac backend the arrow is left of Cancel.
   */
  @Test fun aMacBackendsButtonsArePressedWhereItPaintedThem() = pressEach(mac, arrow = 0)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * The same with a Linux backend's order, where the arrow is right of Cancel.
   */
  @Test fun aLinuxBackendsButtonsArePressedWhereItPaintedThem() = pressEach(linux, arrow = 2)

  private fun pressEach(buttons: List<Drawn>, arrow: Int) =
    show(buttons) {
      // The dialog is 16 narrower than the window and at its left here. From its right edge: 12 to
      // the first cell, cells of 78 or the arrow's 34, 6 apart.
      val widths = MutableList(3) { 78 }.also { it[2 - arrow] = 34 }
      fun middle(place: Int): Float {
        val fromRight = 2 - place
        val cells = widths.take(fromRight).sum() + 6 * fromRight + widths[fromRight] / 2f
        return 413 - 16 - (12 + cells) * 0.75f
      }
      // In pixels: the button has the dialog's own density.
      val button = onNodeWithContentDescription(ARROW).fetchSemanticsNode().boundsInRoot
      assertEquals(middle(arrow), button.center.x / density.density, 1.5f)
      val y = button.center.y / density.density
      for (place in (0..2) - arrow) {
        onRoot().performTouchInput { click(Offset(middle(place), y) * density) }
        waitForIdle()
      }
      fakeBackend.settle()
      assertEquals(2, received.size, "$received")
      for ((place, event) in listOf(423, 507).zip(received)) assertEquals(
        place + 36f,
        event.removePrefix("click ").toFloat(),
        3f,
      )
      received.clear()
      onNodeWithContentDescription(ARROW).performClick()
      waitForIdle()
      onNodeWithText("Reset").performClick()
      waitForIdle()
      fakeBackend.settle()
      assertEquals(listOf("click 297"), received.toList())
      assertTrue(!isListOpen())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * Tab, Tab, Space faster than the backend answers: the second Tab lands on Reset, which nobody
   * sees, so Space opens the list instead of pressing it.
   */
  @Test fun aQuickSpaceNeverPressesAHiddenButton() = quickKeys(Key.Spacebar)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * The same with Enter.
   */
  @Test fun aQuickEnterNeverPressesAHiddenButton() = quickKeys(Key.Enter)

  private fun quickKeys(key: Key) =
    show(mac) {
      press(Key.Tab)
      press(Key.Tab)
      press(key)
      assertEquals(listOf("Tab"), received.toList())
      answer(mac, "Cancel")
      assertEquals(listOf("Tab", "Tab"), received.toList())
      answer(mac, "Reset")
      assertEquals(listOf("Tab", "Tab"), received.toList())
      assertTrue(isListOpen())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * On a button in sight the same quick keys press it, in the order typed.
   */
  @Test
  fun quickKeysOnAButtonInSightReachIt() =
    show(mac) {
      press(Key.Tab)
      press(Key.Spacebar)
      press(Key.A)
      assertEquals(listOf("Tab"), received.toList())
      answer(mac, "Cancel")
      assertEquals(listOf("Tab", "Space", "65"), received.toList())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * A backend that doesn't answer: Space is lost, for it could press anything. The mouse works
   * again after a second.
   */
  @Test
  fun withoutAnAnswerSpaceIsLostAndTheRestGoesOn() =
    show(mac) {
      press(Key.Tab)
      press(Key.Spacebar)
      press(Key.A)
      // A timeout runs on the real clock, also here.
      waitUntil(timeoutMillis = 10_000) {
        fakeBackend.settle()
        received.size > 1
      }
      press(Key.Spacebar)
      assertEquals(listOf("Tab", "65"), received.toList())
      answer(mac, "Cancel")
      press(Key.Spacebar)
      assertEquals(listOf("Tab", "65", "Space"), received.toList())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * The dialog changes while the list is open: the list closes, and nothing is pressed.
   */
  @Test
  fun aChangedDialogClosesTheListAndPressesNothing() =
    show(mac) {
      onNodeWithContentDescription(ARROW).performClick()
      waitForIdle()
      assertTrue(isListOpen())
      paint(listOf(Drawn(197, 200, "Abort")) + mac.drop(1), "OK")
      waitForIdle()
      assertTrue(!isListOpen() && !isListOpen("Abort"))
      assertEquals(emptyList(), received.toList())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * The same, chosen in the moment before the list closes: a button that is gone isn't pressed.
   */
  @Test
  fun aButtonThatIsGoneIsNotPressed() {
    val dialog = LuxDialog(1, false, false, true, "", 594, 136)
    val sent = mutableListOf<LxEvent>()
    val input = DialogRowInput(dialog, MainScope()) { sent += it }
    val place = Rect(197f, 97f, 397f, 125f)
    fun paintButton(text: String) {
      dialog.buttons.painted(LuxButtons.Kind.ROUND, place, null, "Button.startBackground")
      dialog.buttons.painted(
        LuxButtons.Kind.TEXT,
        Rect(211f, 106f, 251f, 119f),
        null,
        null,
        text,
      )
      dialog.buttons.publish()
    }
    paintButton("Reset")
    val reset = dialog.buttons.shown.single().button!!
    paintButton("Abort")
    input.press(reset)
    assertEquals(0, sent.size)
    paintButton("Reset")
    input.press(reset)
    assertEquals(3, sent.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * A window wide enough shows the dialog as the backend painted it, and keys don't wait.
   */
  @Test fun aDialogThatFitsStaysAsItIs() = staysAsItIs(mac, 700)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   *
   * So does a narrow one whose row isn't recognised, here for want of a default button.
   */
  @Test fun aRowThatIsNotRecognisedStaysAsItIs() = staysAsItIs(mac.take(2), 413)

  private fun staysAsItIs(buttons: List<Drawn>, width: Int) =
    show(buttons, width) {
      assertTrue(!hasArrow())
      press(Key.Tab)
      press(Key.Spacebar)
      assertEquals(listOf("Tab", "Space"), received.toList())
    }

  private companion object {
    const val ARROW = "Show drop-down menu"
    val NAMES = mapOf(9 to "Tab", 10 to "Enter", 32 to "Space")
  }
}
