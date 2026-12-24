package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import com.jetbrains.rd.ide.model.LxMouseWheelEvent

/** A place outside any backend window: a button let go there runs nothing. */
internal const val OFF_WINDOW = -10000

/**
 * The mouse in everything the backend paints: dialogs, popups and panels. rd keeps what is sent
 * while the connection is down and delivers it afterwards, so a click on "Delete" would run after
 * the reconnect (issue 753). JetBrains Client's `LuxEventSynchronizer` sends it all the same
 * (deviation D78). The wheel and moves are dropped too, only "the pointer left" passes, so that
 * nothing stays highlighted. Keys pass: lost text is worse. On the rd thread.
 */
internal class PanelMouse(private val disconnected: () -> Boolean) {
  /** Buttons whose release and click the backend doesn't get, until their next press. */
  private val dropped = mutableSetOf<Int>()

  /** What to send for [event]; null when it is dropped. */
  fun toSend(event: LxEvent): LxEvent? {
    if (event is LxMouseWheelEvent) return event.takeUnless { disconnected() }
    if (event !is LxMouseEvent) return event
    return when (event.type) {
      LxMouseEventType.Pressed ->
        if (disconnected()) null.also { dropped += event.button }
        else event.also { dropped -= event.button }
      LxMouseEventType.Released ->
        when {
          event.button in dropped -> null
          // Its press was sent before the connection went: let go where nothing runs.
          disconnected() -> event.movedOff().also { dropped += event.button }
          else -> event
        }
      LxMouseEventType.Clicked -> event.takeIf { event.button !in dropped && !disconnected() }
      LxMouseEventType.Exited -> event
      else -> event.takeUnless { disconnected() }
    }
  }

  private fun LxMouseEvent.movedOff() =
    LxMouseEvent(
      type,
      OFF_WINDOW,
      OFF_WINDOW,
      xAbs - x + OFF_WINDOW,
      yAbs - y + OFF_WINDOW,
      clickCount,
      causedByTouchEvent,
      button,
      popupTrigger,
      modifiers,
    )
}
