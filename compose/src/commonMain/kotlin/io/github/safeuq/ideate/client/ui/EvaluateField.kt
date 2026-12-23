package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DebugTab
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.editorFont

/**
 * The field above the variables (`XWatchesViewImpl`'s evaluate combo box): an editor on a document
 * of the backend's, so names complete as in the file. Enter evaluates it.
 */
@Composable
internal fun EvaluateField(tab: DebugTab, state: SessionState, session: ClientSession) {
  DisposableEffect(session) { onDispose { session.hideEvaluateField() } }
  // While the program runs the field stays as it was at the last pause.
  val position = tab.pause?.position
  LaunchedEffect(session, position) { position?.let { session.showEvaluateField(tab.id, it) } }
  val actions =
    remember(session, tab.id) {
      EditorActions(
        type = session::type,
        key = { if (it == EditorKey.ENTER) session.evaluate(tab.id) else session.key(it) },
        moveCaret = session::moveCaret,
        undo = session::undo,
        redo = session::redo,
        complete = session::complete,
        lookupKey = session::lookupKey,
        chooseLookupItem = session::chooseLookupItem,
        paste = session::paste,
        pasteSimple = session::pasteSimple,
        copied = session::copied,
        focusEmbedded = session::focusEmbedded,
      )
    }
  EvaluateField(
    state,
    actions,
    session::recentEvaluations,
    session::replaceExpression,
    onAddWatch = { session.addToWatches(tab.id) },
  )
}

@Composable
internal fun EvaluateField(
  state: SessionState,
  actions: EditorActions,
  recentExpressions: () -> List<String>,
  replaceExpression: (key: String, text: String) -> Unit,
  onAddWatch: () -> Unit,
) {
  val background = Islands.color("Debugger.EvaluateExpression.background")
  val key = state.evaluateEditor
  val document = key?.let(state.embeddedEditors::get)
  val scheme = state.scheme
  BoxWithConstraints(Modifier.fillMaxWidth().height(32.dp).background(background)) {
    if (document == null || scheme == null) return@BoxWithConstraints
    val lineHeight = EditorLineMetrics.of(editorFont.size, editorFont.lineSpacing).lineHeight.dp
    val editor =
      BreakpointFieldEditor(
        key,
        document.text,
        lookupShown = state.lookup?.path == key,
        lineHeight = lineHeight,
        recentExpressions = recentExpressions,
        replaceText = { replaceExpression(key, it) },
      ) { modifier, fieldBackground, _ ->
        ExpressionEditor(
          key,
          document.copy(foldRegions = foldNewLines(document.text)),
          remember(scheme) { scheme.withPlainFolds() },
          actions,
          state.lookup,
          modifier,
          hint =
            IdeateBundle.message(
              "debug.evaluate.hint",
              if (IS_MAC) "⏎" else "Enter",
              if (IS_MAC) "⇧⌘⏎" else "Ctrl+Shift+Enter",
            ),
          background = fieldBackground,
        )
      }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    // A step brings a new document: the keys stay with the field.
    val focusedBefore = remember(key) { focused }
    LaunchedEffect(key) { if (focusedBefore) focus.requestFocus() }
    var recent by remember { mutableStateOf<PopupList?>(null) }
    // XDebuggerEvaluationDialog.getAddWatchKeystroke.
    val addsWatch = Modifier.onPreviewKeyEvent {
      val main = if (IS_MAC) it.isMetaPressed else it.isCtrlPressed
      val adds = it.key == Key.Enter && it.isShiftPressed && main
      if (adds && it.type == KeyEventType.KeyDown) onAddWatch()
      adds
    }
    Row(Modifier.fillMaxSize().then(addsWatch), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.weight(1f).padding(start = (11 - EMBEDDED_EDITOR_INSET).dp)) {
        // Made anew for each document: only an editor that gets the focus tells the session so.
        key(key) {
          editor.content(
            Modifier.fillMaxWidth()
              .height(lineHeight)
              .testTag("evaluateField")
              .focusRequester(focus)
              .onFocusChanged { focused = it.hasFocus },
            background.toArgb().toLong() and 0xFFFFFFFF,
            false,
          )
        }
      }
      val add = IdeateBundle.message("debug.watch.add")
      HelpTooltip(add, TooltipAlignment.BOTTOM) {
        IconButton(
          "expui/debugger/addToWatch.svg",
          add,
          onAddWatch,
          size = 24.dp,
          width = 26.dp,
          enabled = document.text.isNotBlank(),
        )
      }
      RecentExpressionsArrow(editor, 30.dp) {
        focus.requestFocus()
        recent = it
      }
    }
    recent?.let { list ->
      // Once the popup is gone: before that it still holds the focus.
      DisposableEffect(Unit) { onDispose { focus.requestFocus() } }
      RecentExpressions(list, editor, maxWidth) { recent = null }
    }
  }
}
