package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.terminal.TerminalPort
import io.github.safeuq.ideate.client.ui.DropDownLink
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/**
 * IntelliJ's `PortForwardingWidget`, above the terminal's output: the ports the programs started
 * there listen on, e.g. `8080 forwarded to 8081`. Nothing without a port.
 */
@Composable
internal fun TerminalPortsBar(
  ports: List<TerminalPort>,
  scheme: EditorScheme,
  forward: (remotePort: Int, onForwarded: (localPort: Int) -> Unit) -> Unit,
  stop: (remotePort: Int) -> Unit,
) {
  if (ports.isEmpty()) return
  val browser = LocalUriHandler.current
  // On this device only (D51), so never by the backend's name.
  fun browse(localPort: Int) {
    runCatching { browser.openUri("http://127.0.0.1:$localPort") }
  }
  val font = LocalClientFonts.current.label()
  Column(
    Modifier.fillMaxWidth()
      .background(Color(TerminalPalette(scheme).background))
      // The keys stay with the terminal.
      .focusProperties { canFocus = false },
  ) {
    Row(
      Modifier.padding(horizontal = 13.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BasicText(IdeateBundle.message("terminal.ports.listening"), style = font)
      // `WrapLayout` keeps its gaps around the ports too, not only between them.
      FlowRow(
        Modifier.padding(start = 10.dp, top = 4.dp, end = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        for ((remotePort, localPort) in ports) key(remotePort) {
          if (localPort == null)
            DropDownLink(
              "$remotePort",
              listOf(
                MenuItem(IdeateBundle.message("terminal.ports.forward")) {
                  forward(remotePort) {}
                },
                MenuItem(IdeateBundle.message("terminal.ports.forward.and.open")) {
                  forward(remotePort, ::browse)
                },
              ),
              keepsIconColumn = true,
            )
          else
            Row(
              horizontalArrangement = Arrangement.spacedBy(4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              BasicText("$remotePort", style = font.copy(color = Islands.link))
              BasicText(IdeateBundle.message("terminal.ports.forwarded.to"), style = font)
              DropDownLink(
                "$localPort",
                listOf(
                  MenuItem(IdeateBundle.message("terminal.ports.stop")) { stop(remotePort) },
                  MenuItem(IdeateBundle.message("terminal.ports.open")) { browse(localPort) },
                ),
                keepsIconColumn = true,
              )
            }
        }
      }
    }
    // `TerminalUi.promptSeparatorColor`.
    val line = scheme.color("BLOCK_TERMINAL_PROMPT_SEPARATOR_COLOR")
    Box(
      Modifier.fillMaxWidth().height(1.dp).background(line?.let { Color(it) } ?: Islands.separator),
    )
  }
}
