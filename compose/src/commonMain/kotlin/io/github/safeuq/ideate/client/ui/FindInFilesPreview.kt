package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/**
 * `FindPopupPanel`'s `UsagePreviewPanel`: the file's name and folder, then the file with [row]'s
 * match marked and its line in the middle. [file] is null until its text is here, and when it is
 * [unavailable].
 */
@Composable
internal fun FindInFilesPreview(
  file: EditorFile?,
  row: FindInFilesRow,
  scheme: EditorScheme?,
  modifier: Modifier,
  unavailable: Boolean = false,
) {
  val fonts = LocalClientFonts.current
  Column(modifier.fillMaxWidth()) {
    Row(
      Modifier.fillMaxWidth().height(TITLE_HEIGHT).padding(horizontal = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BasicText(
        row.presentablePath.substringAfterLast('/'),
        style = fonts.label(Islands.text),
        maxLines = 1,
      )
      Spacer(Modifier.width(6.dp))
      BasicText(
        row.presentablePath.substringBeforeLast('/', ""),
        style = fonts.label(Islands.textSecondary),
        maxLines = 1,
        overflow = TextOverflow.StartEllipsis,
      )
    }
    if (unavailable) UnavailableFile(Modifier.weight(1f).fillMaxWidth())
    if (file == null || scheme == null) return@Column
    val previewed = previewOf(file, row, scheme)
    // A file of its own: the last one's scroll position must not stay.
    key(previewed.path) {
      PreviewEditor(previewed, scheme, Modifier.weight(1f).fillMaxWidth())
    }
  }
}

/** In the place of a file that can't be read or is too large (`DetailViewImpl.myLabel`). */
@Composable
internal fun UnavailableFile(modifier: Modifier) =
  Box(modifier, Alignment.Center) {
    BasicText(
      IdeateBundle.message("file.preview.unavailable"),
      style = LocalClientFonts.current.label(Islands.textSecondary),
    )
  }

/** `UsagePreviewPanel`'s editor, in the Find in Files popup and the Find window. */
// shortcut: read-only; JetBrains Client's preview can be typed in.
@Composable
internal fun PreviewEditor(file: EditorFile, scheme: EditorScheme, modifier: Modifier) =
  EditorView(
    file,
    scheme,
    EditorActions(type = {}, key = {}, moveCaret = { _, _ -> }, undo = {}, redo = {}),
    modifier,
    kind = EditorKind.PREVIEW,
  )

/**
 * [file] with [row]'s matches marked and the caret at the first one's end
 * (`UsagePreviewPanel.highlight`).
 */
internal fun previewOf(file: EditorFile, row: FindInFilesRow, scheme: EditorScheme): EditorFile {
  val style = scheme.style(listOf(listOf("SEARCH_RESULT_ATTRIBUTES")))
  val matches =
    row.mergedOffsets
      // A file changed since the search may be shorter now.
      .filter { it + row.length <= file.text.length }
      .mapIndexed { index, start ->
        Highlight(-2L - index, start, start + row.length, Int.MAX_VALUE - 1, style)
      }
  return file.previewAt(file.highlights + matches, matches.minOfOrNull { it.end } ?: 0)
}

/** This file in a preview, with the line of [caret] in the middle. */
internal fun EditorFile.previewAt(highlights: List<Highlight>, caret: Int) =
  copy(
    path = "find-preview:$path",
    highlights = highlights,
    caret = caret,
    selectionStart = caret,
    selectionEnd = caret,
    // Another value per match, never 0: the view centres the caret's line at each change.
    caretToShow = caret + 1,
    caretFromTop = null,
  )

private val TITLE_HEIGHT = 37.dp
