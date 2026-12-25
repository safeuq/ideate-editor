package io.github.safeuq.ideate.client.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.awt.AWTEvent
import java.awt.Toolkit
import java.awt.event.AWTEventListener
import java.awt.event.WindowEvent

/**
 * Calls [deactivated] when the user switches to another app, as IntelliJ's
 * `ApplicationActivationStateManager.updateState`: a window is deactivated and none of ours takes
 * over. A popup or a dialog of Ideate's own doesn't count.
 */
internal class ApplicationDeactivation(private val deactivated: () -> Unit) : AWTEventListener {
  /** Whether a window of the app is the active one. */
  var isActive by mutableStateOf(false)
    private set

  override fun eventDispatched(event: AWTEvent) {
    if (event !is WindowEvent) return
    if (event.id == WindowEvent.WINDOW_ACTIVATED) isActive = true
    if (event.id != WindowEvent.WINDOW_DEACTIVATED || event.oppositeWindow != null) return
    isActive = false
    deactivated()
  }

  /** For every window of the app, until it ends. */
  fun install() = Toolkit.getDefaultToolkit().addAWTEventListener(this, AWTEvent.WINDOW_EVENT_MASK)
}
