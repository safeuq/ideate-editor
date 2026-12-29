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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKind
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.ui.lux.UsagePreviewEditor
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonElement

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
  titleStart: Dp = 16.dp,
  editor: @Composable (EditorFile, PreviewedReplacement?, Modifier) -> Unit =
    { previewed, replacement, editorModifier ->
      if (scheme != null) PreviewEditor(previewed, scheme, editorModifier, replacement)
    },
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
      Modifier.fillMaxWidth().height(TITLE_HEIGHT).padding(start = titleStart, end = 16.dp),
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
    key(previewed.path) { editor(previewed, replacement, Modifier.weight(1f).fillMaxWidth()) }
  }
}

/** The editor of Find in Files' preview: whose file it shows and where it is. */
@Stable
internal class PopupPreview {
  /** The [FindInFilesRow.fileId] of the editor [key]. */
  var fileId by mutableStateOf<JsonElement?>(null)
  /** Its key in [SessionState.embeddedEditors]; null until it is here. */
  var key by mutableStateOf<String?>(null)
  /** Whether the session has said if there is an editor. */
  var isAnswered by mutableStateOf(false)
  /** The file without an editor, e.g. one the backend has no document for. */
  var readOnly by mutableStateOf<EditorFile?>(null)
  var isUnavailable by mutableStateOf(false)
  var lookupShown = false
  /** The editor's text the rows were last moved for; null until it is here. */
  var followedText: String? = null
    private set

  /** Another file's editor comes. */
  fun left() {
    key = null
    isAnswered = false
    followedText = null
  }

  /** What was typed to get from [followedText] to [text]. */
  fun typed(text: String, caret: Int): TextChange? {
    val before = followedText
    followedText = text
    return before?.let { typedChange(it, text, caret) }
  }

  /** Replace moves the rows itself: what [typed] finds after it is without its [changes]. */
  fun replaced(changes: FileReplacement.Changes) {
    for ((row, made) in changes.made.asReversed()) {
      val change = made.change?.takeIf { row.fileId == fileId } ?: continue
      val text = followedText?.takeIf { it.startsWith(change.oldText, change.offset) } ?: return
      followedText =
        text.replaceRange(change.offset, change.offset + change.oldText.length, change.newText)
    }
  }

  /** Null until the text is here. */
  fun editor(state: SessionState): EditorFile? =
    key?.let(state.embeddedEditors::get)?.takeIf { it.editable || it.text.isNotEmpty() }
}

/**
 * Keeps an editor of [row]'s file open in [preview], its caret at the end of the first of the
 * [chosen] matches (`UsagePreviewPanel.highlight`). [onTyped] moves the rows of the file with what
 * was typed and gives the chosen ones as they are then; Replace moves them itself.
 */
@Composable
internal fun PreviewedFile(
  preview: PopupPreview,
  row: FindInFilesRow?,
  chosen: List<FindInFilesRow>,
  session: ClientSession,
  isReplacing: Boolean,
  onTyped: (fileId: JsonElement, TextChange) -> List<FindInFilesRow>,
) {
  LaunchedEffect(row?.fileId) {
    preview.left()
    preview.fileId = row?.fileId
    if (row != null)
      session.showPreviewEditor(row) { key ->
        preview.key = key
        preview.isAnswered = true
      }
  }
  val state by session.state.collectAsState()
  val file = preview.editor(state)
  LaunchedEffect(row?.fileId, preview.isAnswered, file != null) {
    preview.readOnly = null
    preview.isUnavailable = false
    if (row == null || !preview.isAnswered || file != null) return@LaunchedEffect
    if (preview.key != null) delay(EDITOR_WAIT_MS)
    preview.readOnly = session.findPreview(row)
    preview.isUnavailable = preview.readOnly == null
  }
  /** The editor and the chosen matches its caret was last put at; typing moves the matches only. */
  val shown = remember { mutableStateOf<Pair<String, List<FindInFilesRow>>?>(null) }
  LaunchedEffect(preview.key, file?.text, isReplacing) {
    val key = preview.key
    if (key == null || file == null || isReplacing) return@LaunchedEffect
    val change = preview.typed(file.text, file.caret) ?: return@LaunchedEffect
    shown.value = key to onTyped(requireNotNull(preview.fileId), change)
  }
  LaunchedEffect(preview.key, file?.editable, chosen) {
    val key = preview.key ?: return@LaunchedEffect
    if (file?.editable != true || shown.value == key to chosen) return@LaunchedEffect
    if (chosen.any { it.fileId != preview.fileId }) return@LaunchedEffect
    shown.value = key to chosen
    chosen
      .minOfOrNull { it.mergedOffsets.min() + it.length }
      ?.let { session.showInPreview(key, it) }
  }
}

/** [FindInFilesPreview] with the editor of [preview]. */
@Composable
internal fun PopupPreviewView(
  preview: PopupPreview,
  rows: List<FindInFilesRow>,
  scheme: EditorScheme?,
  session: ClientSession,
  query: FindInFilesQuery,
  modifier: Modifier,
  titleStart: Dp = 16.dp,
) {
  val state by session.state.collectAsState()
  // Until the next file is here, the match isn't marked in the last one's text.
  val isCurrent = preview.fileId == rows.firstOrNull()?.fileId
  val typedInto = preview.editor(state)
  SideEffect { preview.lookupShown = state.lookup?.path == preview.key && preview.key != null }
  FindInFilesPreview(
    (typedInto ?: preview.readOnly)?.takeIf { isCurrent },
    rows,
    scheme,
    modifier,
    preview.isUnavailable,
    query,
    titleStart,
  ) { file, replacement, editorModifier ->
    val key = preview.key
    if (typedInto != null && key != null)
      UsagePreviewEditor(key, file, state, session, editorModifier, replacement)
    else if (scheme != null) PreviewEditor(file, scheme, editorModifier, replacement)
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
@Composable
internal fun PreviewEditor(
  file: EditorFile,
  scheme: EditorScheme,
  modifier: Modifier,
  replacement: PreviewedReplacement? = null,
  typing: EditorActions =
    EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {}),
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
    // UsagePreviewPanel.customizeEditorSettings.
    emptyLines = 0,
    lookup = lookup,
    closeReadOnlyHint = closeReadOnlyHint,
    previewedReplacement = replacement,
  )

/**
 * [file] with the matches of [rows] marked. One that can be typed into keeps its caret; else it is
 * at the first match's end (`UsagePreviewPanel.highlight`).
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
        Highlight(-2L - index, start, end, MATCH_LAYER, style)
      }
  val highlights = highlightsWithMarks(file.highlights, matches)
  if (!file.editable) return file.previewAt(highlights, matches.minOfOrNull { it.end } ?: 0)
  // Never 0, which means "don't scroll".
  return file.copy(
    path = "find-preview:${file.path}",
    highlights = highlights,
    caretToShow = file.caretToShow + 1,
  )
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

/**
 * `HighlighterLayer.ADDITIONAL_SYNTAX`: the colour of the word at the caret (`ELEMENT_UNDER_CARET`,
 * 5500) covers the match, e.g. red-brown for a variable that is written.
 */
private const val MATCH_LAYER = 3000

private val TITLE_HEIGHT = 37.dp

/** How long the backend may take with the text before the file is shown without an editor. */
private const val EDITOR_WAIT_MS = 1_000L
