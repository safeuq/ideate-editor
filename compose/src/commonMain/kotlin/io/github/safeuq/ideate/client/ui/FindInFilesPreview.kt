package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/**
 * `FindPopupPanel`'s `UsagePreviewPanel`: the file's name and folder, then the file with the
 * matches of [rows] marked and the first one's line in the middle. [file] is null until its text is
 * here, and when it is [unavailable]. Rows of several files have no preview.
 */
@Composable
internal fun FindInFilesPreview(
  file: EditorFile?,
  rows: List<FindInFilesRow>,
  scheme: EditorScheme?,
  modifier: Modifier,
  unavailable: Boolean = false,
  query: FindInFilesQuery = FindInFilesQuery(""),
) {
  val fonts = LocalClientFonts.current
  val row = rows.firstOrNull() ?: return Spacer(modifier)
  if (rows.any { it.fileId != row.fileId })
    // StatusText: the first line, and the second in grey.
    return Column(modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally) {
      BasicText(IdeateBundle.message("find.in.files.several"), style = fonts.label(Islands.text))
      BasicText(
        IdeateBundle.message("find.in.files.several.hint"),
        style = fonts.label(Islands.textSecondary),
      )
    }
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
    val previewed = remember(file, rows, scheme) { previewOf(file, rows, scheme) }
    val replacement = remember(file, rows, query) { replacementInPreview(file.text, rows, query) }
    // A file of its own: the last one's scroll position must not stay.
    key(previewed.path) {
      PreviewEditor(previewed, scheme, Modifier.weight(1f).fillMaxWidth(), replacement)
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

/**
 * `UsagePreviewPanel`'s editor, in the Find in Files popup and the Find window. Typed into with
 * [typing] when [file] is editable.
 */
// shortcut: the popup's is read-only; JetBrains Client's can be typed in.
@Composable
internal fun PreviewEditor(
  file: EditorFile,
  scheme: EditorScheme,
  modifier: Modifier,
  replacement: PreviewedReplacement? = null,
  typing: EditorActions =
    EditorActions(type = {}, key = {}, moveCaret = { _, _ -> }, undo = {}, redo = {}),
  textFocus: FocusRequester = remember { FocusRequester() },
  lookup: Lookup? = null,
  closeReadOnlyHint: (() -> Unit)? = null,
) =
  EditorView(
    file,
    scheme,
    typing,
    modifier,
    textFocus = textFocus,
    kind = EditorKind.PREVIEW,
    lookup = lookup,
    closeReadOnlyHint = closeReadOnlyHint,
    previewedReplacement = replacement,
  )

/**
 * [file] with the matches of [rows] marked and the caret at the first one's end
 * (`UsagePreviewPanel.highlight`).
 */
internal fun previewOf(
  file: EditorFile,
  rows: List<FindInFilesRow>,
  scheme: EditorScheme,
): EditorFile {
  val style = scheme.style(listOf(listOf("SEARCH_RESULT_ATTRIBUTES")))
  val matches =
    rows
      .flatMap { row -> row.mergedOffsets.map { it to it + row.length } }
      // A file changed since the search may be shorter now.
      .filter { (_, end) -> end <= file.text.length }
      .mapIndexed { index, (start, end) ->
        Highlight(-2L - index, start, end, Int.MAX_VALUE - 1, style)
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
    editable = false,
  )

private val TITLE_HEIGHT = 37.dp
