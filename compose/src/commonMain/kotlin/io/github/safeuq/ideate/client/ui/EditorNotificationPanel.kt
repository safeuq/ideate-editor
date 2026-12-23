package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText

/**
 * A warning strip over an editor, IntelliJ's `EditorNotificationPanel(Status.Warning)`: 37 high on
 * one line (measured in JetBrains Client: 10 above and below, 12 at the sides, a 16 icon, 8, the
 * text). A narrow window wraps the text.
 */
@Composable
internal fun EditorNotificationPanel(text: String, modifier: Modifier = Modifier) {
  Row(
    modifier
      .fillMaxWidth()
      .background(Islands.bannerWarningBackground)
      .padding(horizontal = 12.dp, vertical = 10.dp),
  ) {
    LocalIcons.current.painter("expui/status/warning.svg")?.let {
      Image(it, null, Modifier.size(16.dp))
    }
    BasicText(
      text,
      Modifier.padding(start = 8.dp),
      style = LocalClientFonts.current.uiWrappedText(color = Islands.bannerForeground),
    )
  }
}
