package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ConsoleText
import io.github.safeuq.ideate.client.session.DiffTab
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.ui.console.ConsoleEditor
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/**
 * A diff tab's two sides next to each other, half the width each, read-only, with their titles
 * above (docs/plans/diff-viewer.md, step 1). The same in every screen layout for now.
 */
@Composable
fun DiffPanes(state: SessionState, diff: DiffTab, scheme: EditorScheme, modifier: Modifier) {
  val fonts = LocalClientFonts.current
  diff.notice?.let { notice ->
    BasicText(
      notice,
      style = fonts.label(Islands.textSecondary),
      modifier = modifier.padding(16.dp),
    )
    return
  }
  Row(modifier) {
    for (side in diff.sides) {
      val file =
        state.embeddedEditors[side.key] ?: state.editors.firstOrNull { it.path == side.filePath }
      Column(Modifier.weight(1f)) {
        // No title row when the backend sent no path label (none was seen in step 1's runs).
        if (side.title.isNotBlank())
          BasicText(
            side.title,
            style = fonts.label(Islands.textSecondary),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        // The console editor is IntelliJ's read-only editor: no caret, no typing, but it scrolls.
        if (file != null)
          ConsoleEditor(
            side.key,
            ConsoleText(file.text, highlightsWithMarks(file.highlights, state.diffMarks[side.key])),
            scheme,
            Modifier.fillMaxSize(),
          )
      }
    }
  }
}

/**
 * A side over a file tab: the tab's highlights plus the side's own change marks, in layer order (a
 * side without a tab has its marks in its own highlights already).
 */
private fun highlightsWithMarks(highlights: List<Highlight>, marks: List<Highlight>?) =
  if (marks.isNullOrEmpty()) highlights
  else (highlights + marks).sortedWith(compareBy({ it.layer }, { it.start }))
