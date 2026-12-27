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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.BackendMenu
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DebugTab
import io.github.safeuq.ideate.client.session.EVALUATE_EXPRESSION
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.session.FORCE_RUN_TO_CURSOR
import io.github.safeuq.ideate.client.session.InlineWatchField
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.RUN_TO_CURSOR
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.ValueTree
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
    remember(session, tab.id) { expressionActions(session) { session.evaluate(tab.id) } }
  EvaluateField(
    state,
    actions,
    session::recentEvaluations,
    session::replaceExpression,
    onAddWatch = { session.addToWatches(tab.id) },
  )
}

internal fun expressionActions(session: ClientSession, onEnter: () -> Unit) =
  EditorActions(
    type = session::type,
    key = { if (it == EditorKey.ENTER) onEnter() else session.key(it) },
    moveCaret = session::moveCaret,
    undo = session::undo,
    redo = session::redo,
    complete = session::complete,
    deleteToWord = session::deleteToWord,
    lookupKey = session::lookupKey,
    chooseLookupItem = session::chooseLookupItem,
    paste = session::paste,
    pasteSimple = session::pasteSimple,
    insert = session::insert,
    correct = session::correct,
    replaceWord = session::replaceWord,
    copied = session::copied,
    focusEmbedded = session::focusEmbedded,
    openExpressionEditor = session::openExpressionEditor,
    closeExpressionEditor = session::closeExpressionEditor,
    inputOrder = session.inputOrder,
  )

/** The one-line editor of the document [key]; null until the document is there. */
@Composable
internal fun expressionField(
  key: String?,
  state: SessionState,
  actions: EditorActions,
  recentExpressions: () -> List<String>,
  replaceExpression: (key: String, text: String) -> Unit,
  hint: String? = null,
  fieldName: String? = key,
): BreakpointFieldEditor? {
  val document = key?.let(state.embeddedEditors::get) ?: return null
  val scheme = state.scheme ?: return null
  return BreakpointFieldEditor(
    key,
    document.text,
    lookupShown = state.lookup?.let { it.path == key && it.isShown } == true,
    hasError = hasError(document.highlights),
    lineHeight = EditorLineMetrics.of(editorFont.size, editorFont.lineSpacing).lineHeight.dp,
    recentExpressions = recentExpressions,
    replaceText = { replaceExpression(key, it) },
  ) { modifier, background, expanded ->
    ExpressionEditor(
      key,
      if (expanded) document else document.copy(foldRegions = foldNewLines(document.text)),
      remember(scheme) { scheme.withPlainFolds() },
      actions,
      state.lookup,
      modifier,
      hint = hint,
      background = background,
      fieldName = fieldName ?: key,
    )
  }
}

/**
 * The editor in a [row], for a watch or a new value (`WatchInplaceEditor`,
 * `SetValueInplaceEditor`).
 */
@Composable
internal fun WatchField(
  tab: DebugTab,
  row: Int,
  state: SessionState,
  session: ClientSession,
  width: Dp,
  modifier: Modifier,
  /** The popup's, when the row is in one. */
  tree: ValueTree? = null,
  /** Enter, Escape or a step closed it: the keys go back to the tree. */
  onClosed: () -> Unit,
) {
  DisposableEffect(session, tab.id, row, tree) {
    session.showWatchField(tab.id, row, tree)
    onDispose { session.hideWatchField() }
  }
  val finish = { session.finishWatch(tab.id, row, tree) }
  val currentClosed by rememberUpdatedState(onClosed)
  val actions =
    remember(session, tab.id, row, tree) {
      expressionActions(session) {
        finish()
        currentClosed()
      }
    }
  WatchField(
    state,
    actions,
    { session.recentInRow(tab.id, row, tree) },
    session::replaceExpression,
    width,
    modifier,
    onLeave = finish,
    onCancel = {
      session.cancelWatch(tab.id, tree)
      onClosed()
    },
    onGone = onClosed,
  )
}

@Composable
internal fun WatchField(
  state: SessionState,
  actions: EditorActions,
  recentExpressions: () -> List<String>,
  replaceExpression: (key: String, text: String) -> Unit,
  width: Dp,
  modifier: Modifier,
  /** The focus went elsewhere, e.g. with a click on another row: what is typed is kept. */
  onLeave: () -> Unit,
  onCancel: () -> Unit,
  /** It went with the focus in it, e.g. at a step. */
  onGone: () -> Unit,
) {
  // A picked expression ends the edit (`XDebuggerTreeInplaceEditor.doPopupOKAction`).
  val pick = { key: String, text: String ->
    replaceExpression(key, text)
    actions.key(EditorKey.ENTER)
  }
  val editor =
    expressionField(state.debug.watchEditor, state, actions, recentExpressions, pick) ?: return
  val focus = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }
  LaunchedEffect(editor.key) { focus.requestFocus() }
  val currentGone by rememberUpdatedState(onGone)
  // A field that goes loses the focus first: only one that is still there afterwards was left.
  var losing by remember { mutableStateOf(false) }
  LaunchedEffect(losing) {
    if (!losing) return@LaunchedEffect
    withFrameNanos {}
    losing = false
    onLeave()
  }
  DisposableEffect(editor.key) { onDispose { if (focused || losing) currentGone() } }
  var recentShown by remember { mutableStateOf(false) }
  Box(
    modifier.onPreviewKeyEvent {
      val cancels = it.key == Key.Escape && !editor.lookupShown
      if (cancels && it.type == KeyEventType.KeyDown) onCancel()
      cancels
    },
  ) {
    key(editor.key) {
      ExpressionComboBox(
        editor,
        focused,
        focus,
        Modifier.testTag("watchField").focusRequester(focus).onFocusChanged {
          if (focused && !it.hasFocus && !recentShown) losing = true
          focused = it.hasFocus
        },
        onDone = {},
        width = width,
        expands = false,
        onRecentShown = { shown -> recentShown = shown },
      )
    }
  }
}

/**
 * `InlineWatchInplaceEditor`: the field in a line of the editor (docs/deviations.md D74). Only
 * [onFinish] changes the watches, with `isLeft` when the focus went elsewhere: an edited watch
 * stays as it was with Escape and when the field goes, e.g. as the program stops.
 */
@Composable
internal fun InlineWatchFieldEditor(
  field: InlineWatchField,
  state: SessionState,
  actions: EditorActions,
  recentExpressions: () -> List<String>,
  replaceExpression: (key: String, text: String) -> Unit,
  onShown: () -> Unit,
  onFinish: (isLeft: Boolean) -> Unit,
  onClose: () -> Unit,
  width: Dp,
) {
  DisposableEffect(field) {
    onShown()
    onDispose(onClose)
  }
  WatchField(
    state,
    actions,
    recentExpressions,
    replaceExpression,
    width,
    Modifier,
    onLeave = { onFinish(true) },
    onCancel = onClose,
    onGone = {},
  )
}

internal val ADD_WATCH_KEY = if (IS_MAC) "⇧⌘⏎" else "Ctrl+Shift+Enter"

/** `XDebuggerEvaluationDialog.getAddWatchKeystroke`. */
internal fun Modifier.addWatchKey(onAddWatch: () -> Unit) = onPreviewKeyEvent {
  val main = if (IS_MAC) it.isMetaPressed else it.isCtrlPressed
  val adds = it.key == Key.Enter && it.isShiftPressed && main
  if (adds && it.type == KeyEventType.KeyDown) onAddWatch()
  adds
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
  BoxWithConstraints(Modifier.fillMaxWidth().height(32.dp).background(background)) {
    val editor =
      expressionField(
        state.debug.evaluateEditor,
        state,
        actions,
        recentExpressions,
        replaceExpression,
        IdeateBundle.message(
          "debug.evaluate.hint",
          if (IS_MAC) "⏎" else "Enter",
          ADD_WATCH_KEY,
        ),
        fieldName = "evaluate",
      ) ?: return@BoxWithConstraints
    val key = editor.key
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    // A step brings a new document: the keys stay with the field.
    val focusedBefore = remember(key) { focused }
    LaunchedEffect(key) { if (focusedBefore) focus.requestFocus() }
    var recent by remember { mutableStateOf<PopupList?>(null) }
    Row(
      Modifier.fillMaxSize().addWatchKey(onAddWatch),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(Modifier.weight(1f).padding(start = (11 - EMBEDDED_EDITOR_INSET).dp)) {
        // Made anew for each document: only an editor that gets the focus tells the session so.
        key(key) {
          editor.content(
            Modifier.fillMaxWidth()
              .height(editor.lineHeight)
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
          enabled = editor.text.isNotBlank(),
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

/**
 * The editor's menu with the debugger's items, which the backend leaves out: `EditorPopupMenuDebug`
 * is the client's, and stands before the run items. [run] gets an action's id. An action that can't
 * run isn't in a context menu (`XDebuggerActionBase.myHideDisabledInPopup`).
 */
internal fun BackendMenu.withDebugItems(
  canRunToCursor: Boolean,
  run: (actionId: String) -> Unit,
  onAdd: (inline: Boolean) -> Unit,
): List<MenuEntry>? {
  val entries = this.entries?.takeIf { isEditorPopup } ?: return this.entries
  fun action(id: String, label: String, icon: String) =
    MenuItem(label, ActionMenus.shortcutText(id), iconPath = "expui/run/$icon.svg") { run(id) }
  val above = entries.indexOfLast {
    val id = (it as? MenuItem)?.id ?: (it as? SubMenu)?.id
    id in setOf("RenameElement", "RefactoringMenu", "Generate")
  }
  val at = if (above < 0) entries.size else above + 1
  val items =
    listOfNotNull(
      MenuSeparator,
      action(
        EVALUATE_EXPRESSION,
        IdeateBundle.message("debug.evaluate.expression"),
        "evaluateExpression",
      ),
      action(RUN_TO_CURSOR, IdeateBundle.message("debug.run.to.cursor"), "runToCursor").takeIf {
        canRunToCursor
      },
      action(
          FORCE_RUN_TO_CURSOR,
          IdeateBundle.message("debug.run.to.cursor.force"),
          "forceRunToCursor",
        )
        .takeIf { canRunToCursor },
      MenuItem(IdeateBundle.message("debug.watch.add")) { onAdd(false) },
      MenuItem(
        IdeateBundle.message("debug.inline.watch.add"),
        iconPath = "expui/debugger/addToWatch.svg",
      ) {
        onAdd(true)
      },
    )
  return entries.take(at) + items + entries.drop(at)
}
