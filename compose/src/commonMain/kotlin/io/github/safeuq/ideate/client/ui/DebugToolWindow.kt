package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DebugTab
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.ui.lux.LuxPaneView
import io.github.safeuq.ideate.client.ui.theme.Islands

/**
 * The Debug window's content for the selected session (IntelliJ's `XDebugSessionTab`), laid out as
 * measured in docs/plans/debug-tool-window.md section 3: the toolbar and the views' tabs in one
 * row, a line, then the view. Only the Console view so far (#508).
 */
@Composable
internal fun DebugToolWindow(
  state: SessionState,
  session: ClientSession,
  modifier: Modifier,
  scroll: SidewaysScroll,
  portrait: Boolean,
) {
  val tab = state.debug.selectedTab ?: return
  Column(modifier) {
    Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
      ToolWindowToolbar(debugToolbar(tab, session), Modifier.width(DEBUG_TOOLBAR_WIDTH))
      Spacer(Modifier.width(8.dp))
      HeaderTab(
        IdeateBundle.message("debug.console"),
        isSelected = true,
        isActive = false,
        onSelect = {},
        onClose = null,
        labelHeight = 34.dp,
      )
    }
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(Islands.toolbarSeparator))
    val consoleId = tab.consoleId
    val console = state.debugConsoles[consoleId]
    if (consoleId != null && console != null)
      // A new panel gets its size only when the pane is laid out anew.
      key(console) {
        LuxPaneView(
          console,
          state,
          onResize = { x, y, width, height ->
            session.resizeDebugConsole(consoleId, x, y, width, height)
          },
          onRepaint = { session.repaintDebugConsole(consoleId) },
          send = { event -> session.debugConsoleEvent(consoleId, event) },
          session = session,
          modifier = Modifier.fillMaxWidth().weight(1f),
          portrait = portrait,
          scroll = scroll,
        )
      }
  }
}

private val DEBUG_TOOLBAR_WIDTH = 105.dp

/** Stop, then Resume and Pause; each is there all the time and works when it can. */
internal fun debugToolbar(tab: DebugTab, session: ClientSession): List<MenuEntry> =
  listOf(
    MenuItem(
      IdeateBundle.message("debug.stop", tab.name),
      enabled = !tab.stopped,
      iconPath = "expui/run/stop.svg",
      onClick = { session.debugStop(tab.id) },
    ),
    MenuSeparator,
    MenuItem(
      IdeateBundle.message("debug.resume"),
      enabled = tab.paused,
      iconPath = "expui/run/resume.svg",
      onClick = { session.debugResume(tab.id) },
    ),
    MenuItem(
      IdeateBundle.message("debug.pause"),
      enabled = !tab.paused && !tab.stopped && tab.canPause,
      iconPath = "expui/run/pause.svg",
      onClick = { session.debugPause(tab.id) },
    ),
  )
