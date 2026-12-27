package io.github.safeuq.ideate.client.ui.console

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.safeuq.ideate.client.session.ConsoleText
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.ui.EditorActions
import io.github.safeuq.ideate.client.ui.EditorView
import io.github.safeuq.ideate.client.ui.SidewaysScroll

/**
 * A backend console (Run, Build Output) in IntelliJ's console editor, `ConsoleViewUtil.
 * setupConsoleEditor` (docs/terminal-and-consoles-spec.md 5.1). [kernelEditorId] is the console's
 * id from its text control, e.g. `g9ojv29tmj8vgr2tv7gf`.
 *
 * ponytail: the editor's font, not the scheme's console font (IntelliJ's `CONSOLE_FONT`); lift when
 * `EditorScheme` reads the console font.
 */
@Composable
fun ConsoleEditor(
  kernelEditorId: String,
  console: ConsoleText,
  scheme: EditorScheme,
  modifier: Modifier = Modifier,
  /** Text Ideate copied, e.g. for the backend's clipboard; nothing needs it for a console yet. */
  copied: (String) -> Unit = {},
  /**
   * The sideways scroll of the tool window the console is in, so the phone's page swiper lets a
   * sideways swipe scroll a long line instead of turning the page (ClientScreen asks it).
   */
  scroll: SidewaysScroll = remember { SidewaysScroll() },
  /** A click on a link, by [Highlight.id]. */
  followLink: (Long) -> Unit = {},
) {
  // The console is read-only, but its text can be selected and copied: the selection lives here
  // (an editor of a file keeps it in its edit session).
  var selection by remember(kernelEditorId) { mutableStateOf(0 to 0) }
  // The last link followed looks followed until another one is
  // (`EditorHyperlinkInteraction.onLinkFollowed`).
  var followedLink by remember(kernelEditorId) { mutableStateOf<Long?>(null) }
  val highlights =
    remember(console.highlights, followedLink, scheme) {
      val followed = scheme.style(listOf(listOf("FOLLOWED_HYPERLINK_ATTRIBUTES")))
      // Later ones paint over earlier ones. On one layer the shortest shows, then the leftmost,
      // then the first (`IterationState.LayerComparator`, `choosePreferredLink`): a stack trace's
      // `Main.java:9` has two equal links, and a click follows the first.
      console.highlights
        .asReversed()
        .sortedWith(compareBy({ it.layer }, { it.start - it.end }, { -it.start }))
        .map { if (it.link && it.id == followedLink) it.copy(style = followed) else it }
    }
  val file =
    EditorFile(
      path = "console:$kernelEditorId",
      text = console.text,
      highlights = highlights,
      indentGuides = emptyList(),
      caret = selection.first,
      selectionStart = selection.second,
      selectionEnd = selection.first,
      softWrap = console.softWrap,
      tabSize = console.tabSize,
    )
  EditorView(
    file,
    scheme,
    EditorActions(
      type = {},
      key = {},
      moveCaret = { offset, anchor, _ ->
        selection =
          offset.coerceIn(0, console.text.length) to anchor.coerceIn(0, console.text.length)
      },
      undo = {},
      redo = {},
      copied = copied,
      followLink = { id ->
        followedLink = id
        followLink(id)
      },
    ),
    modifier,
    scroll = scroll,
    kind = EditorKind.CONSOLE,
  )
}
