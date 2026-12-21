package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.ui.input.pointer.PointerEventType
import com.jediterm.core.input.MouseEvent
import com.jediterm.terminal.Terminal
import com.jediterm.terminal.emulator.mouse.MouseEventProcessingSettings
import com.jediterm.terminal.emulator.mouse.MouseFormat
import com.jediterm.terminal.emulator.mouse.MouseMode
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TerminalMouseEventTest {
  // The encoder asks the terminal only for the wheel's arrow keys, which these tests don't reach.
  private val terminal =
    Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Terminal::class.java)) { _, _, _ ->
      null
    } as Terminal

  private fun report(
    type: PointerEventType,
    button: Int = 0,
    pressed: Boolean = type == PointerEventType.Press,
    modifiers: Int = 0,
    scrollY: Float = 0f,
  ): String? {
    val event = terminalMouseEvent(type, button, pressed, modifiers, scrollY) ?: return null
    return com.jediterm.terminal.emulator.mouse
      .TerminalMouseEventEncoder()
      .encode(
        event,
        2,
        3,
        MouseMode.MOUSE_REPORTING_BUTTON_MOTION,
        MouseFormat.MOUSE_FORMAT_SGR,
        terminal,
        MouseEventProcessingSettings(true, true, true),
      )
      ?.decodeToString()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Mouse events reach a program that asked for reports as JediTerm encodes AWT's (SGR, 1-based
   * cells): left press and release, a drag, the wheel; the right button and Shift are left to the
   * terminal (context menu, selection).
   */
  @Test
  fun mouseEventsAreReportedAsJediTermEncodesThem() {
    assertEquals("\u001b[<0;3;4M", report(PointerEventType.Press))
    assertEquals("\u001b[<0;3;4m", report(PointerEventType.Release))
    assertEquals("\u001b[<32;3;4M", report(PointerEventType.Move, pressed = true))
    assertEquals("\u001b[<65;3;4M", report(PointerEventType.Scroll, scrollY = 1f))
    assertEquals("\u001b[<64;3;4M", report(PointerEventType.Scroll, scrollY = -1f))
    assertNull(report(PointerEventType.Press, button = -1))
    assertNull(report(PointerEventType.Press, modifiers = 4))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A move is a drag only while a button is held; enter and exit have no JediTerm type.
   */
  @Test
  fun aMoveIsADragOnlyWithAButtonHeld() {
    assertEquals(
      MouseEvent.Type.MOVED,
      terminalMouseEvent(PointerEventType.Move, 0, pressed = false, 0, 0f)?.type,
    )
    assertEquals(
      MouseEvent.Type.DRAGGED,
      terminalMouseEvent(PointerEventType.Move, 0, pressed = true, 0, 0f)?.type,
    )
    assertNull(terminalMouseEvent(PointerEventType.Enter, 0, pressed = false, 0, 0f))
  }
}
