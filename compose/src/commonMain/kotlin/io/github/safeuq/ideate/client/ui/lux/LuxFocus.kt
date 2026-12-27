package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxIdeFrameRef
import com.jetbrains.rd.ide.model.LxPopupWindowRef
import com.jetbrains.rd.ide.model.LxWindowEvent
import com.jetbrains.rd.ide.model.LxWindowEventType
import com.jetbrains.rd.ide.model.LxWindowRef
import io.github.safeuq.ideate.client.session.SessionState
import kotlinx.coroutines.launch

/**
 * Tells the backend which of a session's painted panels has the focus, as JetBrains Client's
 * `LuxEventSynchronizer.processFocusEvent`: a tree in it closes its search field when the focus
 * leaves (`SpeedSearchBase`) and its selected row turns grey. From one painted panel or window to
 * another nothing is sent: the backend moves the focus itself on the press. Used on the UI thread
 * only.
 */
class LuxFocus(private val state: () -> SessionState) {
  internal class Panel(private val send: (LxEvent) -> Unit) {
    fun tell(type: LxWindowEventType, opposite: LxWindowRef?) = send(LxWindowEvent(type, opposite))
  }

  private var current: Panel? = null

  internal fun enter(panel: Panel) {
    if (current == null) panel.tell(LxWindowEventType.GainedFocus, LxIdeFrameRef())
    current = panel
  }

  internal fun leave(panel: Panel) {
    if (current !== panel) return
    current = null
    val state = state()
    // shortcut: also while a dialog that isn't modal stays open and the focus goes to the editor;
    // let the dialogs report their focus here if one is ever painted.
    if (state.luxDialogs.any { !it.popup || it.focusableWindowState }) return
    // With the frame named instead of its popup, the backend would close the popup
    // (`IdePopupManager.maybeCloseAllPopups`). It finds the popup's window by the control's id.
    val popup = state.backendPopups.lastOrNull { !it.atCaret }?.model?.dataId?.valueOrNull
    panel.tell(
      LxWindowEventType.LostFocus,
      if (popup == null) LxIdeFrameRef() else LxPopupWindowRef(popup),
    )
  }

  /** The user went to another app or project, or came back: there is no opposite window then. */
  internal fun frameFocused(focused: Boolean) {
    current?.tell(
      if (focused) LxWindowEventType.GainedFocus else LxWindowEventType.LostFocus,
      null,
    )
  }
}

/** Reports the focus of panel [id], drawn in this place, to [focus]. */
@Composable
internal fun Modifier.reportsFocus(id: Int, focus: LuxFocus, send: (LxEvent) -> Unit): Modifier {
  val scope = rememberCoroutineScope()
  val panel = remember(id) { LuxFocus.Panel(send) }
  var hasFocus by remember { mutableStateOf(false) }
  DisposableEffect(panel) {
    // The next panel in the same place, e.g. another tab's.
    if (hasFocus) focus.enter(panel)
    onDispose { focus.leave(panel) }
  }
  return onFocusChanged {
      if (it.hasFocus == hasFocus) return@onFocusChanged
      hasFocus = it.hasFocus
      if (hasFocus) {
        focus.enter(panel)
        return@onFocusChanged
      }
      scope.launch {
        // The panel that takes the focus says so only after this one lost it.
        withFrameNanos {}
        if (!hasFocus) focus.leave(panel)
      }
    }
    // Under Ideate's Settings dialog a tool window keeps Compose's focus while a page of the dialog
    // has it for the backend. After the dialog the first press or key brings it back.
    .pointerInput(panel) {
      awaitPointerEventScope {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          if (event.type == PointerEventType.Press && hasFocus) focus.enter(panel)
        }
      }
    }
    .onPreviewKeyEvent {
      if (hasFocus) focus.enter(panel)
      false
    }
}
