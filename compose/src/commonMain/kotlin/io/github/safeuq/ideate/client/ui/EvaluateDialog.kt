package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.EvaluateDialogState
import io.github.safeuq.ideate.client.session.FullText
import io.github.safeuq.ideate.client.session.FullValue
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.ui.component.DialogFrame
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.WindowKeys
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.DialogStyle
import io.github.safeuq.ideate.client.ui.dialog.DialogWrapper
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@Composable
internal fun EvaluateDialog(
  dialog: EvaluateDialogState,
  state: SessionState,
  session: ClientSession,
  keys: WindowKeys,
) {
  val places = LocalWindowBounds.current
  val project = state.projectId
  val bounds = remember { project?.let { places?.dialog(it, DIMENSION_KEY) } }
  val window =
    DialogFrame(
      minimum = DpSize(474.dp, 182.dp),
      bounds,
      onClosed = { if (project != null) places?.saveDialog(project, DIMENSION_KEY, it) },
      toFront = dialog.asked,
      keys,
    )
  val editorActions =
    remember(session) { expressionActions(session, onEnter = session::evaluateInDialog) }
  val editor =
    expressionField(
      dialog.editor,
      state,
      editorActions,
      session::recentEvaluations,
      session::replaceExpression,
      fieldName = "evaluateDialog",
    )
  EvaluateDialog(
    dialog,
    editor,
    state.scheme,
    session::fullDebugValue,
    evaluate = session::evaluateInDialog,
    addToWatches = session::addDialogToWatches,
    close = session::closeEvaluateDialog,
    window,
  )
}

/**
 * `XDebuggerEvaluationDialog`: a field for an expression and the tree of its value below, which
 * stays while the program goes on. The sizes are measured in JetBrains Client 263.7307
 * (docs/plans/debug-tool-window.md).
 */
@Composable
internal fun EvaluateDialog(
  dialog: EvaluateDialogState,
  /** The field; null until the backend has made its document. */
  editor: BreakpointFieldEditor?,
  scheme: EditorScheme?,
  fullText: (FullValue) -> Flow<FullText>,
  evaluate: () -> Unit,
  addToWatches: () -> Unit,
  close: () -> Unit,
  window: DialogFrame? = null,
) {
  val focus = remember { FocusRequester() }
  val isFramed = window != null && LocalPopupHost.current.framesPopups
  val screen =
    with(LocalDensity.current) {
      LocalWindowInfo.current.containerSize.let { minOf(it.width, it.height).toDp() }
    }
  // On a phone it takes the page: the result needs the room beside the keyboard.
  val isPage = !isFramed && screen < PHONE_SMALLEST_SIDE
  DialogWrapper(
    IdeateBundle.message("debug.evaluate.dialog.title"),
    // shortcut: no Help button, as Ideate's other dialogs; add it once they open web pages.
    listOf(
      DialogAction(IdeateBundle.message("debug.evaluate.dialog.evaluate"), onClick = evaluate),
      DialogAction(IdeateBundle.message("debug.evaluate.dialog.close"), onClick = close),
    ),
    onCancel = close,
    width = if (isPage) PHONE_SMALLEST_SIDE else 500.dp,
    maxHeight = if (isPage) PAGE_HEIGHT else 350.dp,
    contentPadding = PaddingValues(0.dp),
    scrollable = false,
    style = DialogStyle.NO_STYLE,
    ownWindow = window,
  ) {
    Column(
      Modifier.fillMaxSize()
        .padding(start = 12.dp, top = 8.dp, end = 12.dp)
        .addWatchKey(addToWatches),
    ) {
      val fonts = LocalClientFonts.current
      Label(IdeateBundle.message("debug.evaluate.dialog.expression"))
      BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 5.dp).height(34.dp).padding(3.dp)) {
        var focused by remember { mutableStateOf(false) }
        // Made anew for each document: only an editor that gets the focus tells the session so.
        if (editor != null)
          key(editor.key) {
            ExpressionComboBox(
              editor,
              focused,
              focus,
              Modifier.testTag("evaluateDialogField").focusRequester(focus).onFocusChanged {
                focused = it.hasFocus
              },
              onDone = evaluate,
              width = maxWidth,
            )
          }
        // Back to the field, also from the button (`requestFocusInEditor`), and with a new
        // document.
        LaunchedEffect(editor?.key, dialog.result, dialog.asked) {
          if (editor != null) focus.requestFocus()
        }
      }
      BasicText(
        IdeateBundle.message("debug.evaluate.dialog.add.watch", ADD_WATCH_KEY),
        Modifier.align(Alignment.End).height(22.dp).padding(top = 2.dp),
        style = fonts.label(Islands.textSecondary).copy(fontSize = 11.sp),
        maxLines = 1,
      )
      Label(IdeateBundle.message("debug.evaluate.dialog.result"))
      Result(dialog.result, scheme, fullText)
    }
  }
}

@Composable
private fun Label(text: String) =
  BasicText(
    text,
    Modifier.height(17.dp),
    style = LocalClientFonts.current.label(),
    maxLines = 1,
  )

@Composable
private fun ColumnScope.Result(
  tree: ValueTree?,
  scheme: EditorScheme?,
  fullText: (FullValue) -> Flow<FullText>,
) =
  Box(Modifier.fillMaxWidth().weight(1f).background(Islands.color("Tree.background"))) {
    if (tree == null)
      BasicText(
        IdeateBundle.message("popup.list.empty.text"),
        // StatusText: a third of the way down.
        Modifier.align(BiasAlignment(0f, -1 / 3f)),
        style = LocalClientFonts.current.label(Islands.textSecondary),
      )
    else key(tree) { ResultTree(tree, scheme, fullText) }
  }

@Composable
private fun ResultTree(
  tree: ValueTree,
  scheme: EditorScheme?,
  fullText: (FullValue) -> Flow<FullText>,
) {
  // Only the children of what is open: the expression itself isn't evaluated by being shown.
  LaunchedEffect(tree) { tree.load() }
  val variables by tree.variables.collectAsState()
  val shown = remember(variables, scheme) { variables.asTree(scheme) }
  val scope = rememberCoroutineScope()
  var origin by remember { mutableStateOf(Offset.Zero) }
  var reading by remember { mutableStateOf<Pair<Flow<FullText>, Offset>?>(null) }
  Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
    ProjectTreeView(
      shown,
      onToggle = { tree.toggle(it.id) },
      onSelect = { tree.select(it.id) },
      onOpen = { tree.more(it.id) },
      Modifier.fillMaxSize().testTag("evaluateDialogResult"),
      onTrailingLink = { node, place ->
        variables.rows[node.id]?.fullValue?.let { value ->
          if (value.popup) reading = fullText(value) to place.center - origin
          else scope.launch { fullText(value).collect {} }
        }
      },
    )
    reading?.let { (text, at) -> FullValuePopup(text, at, scheme) { reading = null } }
  }
}

/** `XDebuggerEvaluationDialog.getDimensionServiceKey`. */
private const val DIMENSION_KEY = "#xdebugger.evaluate"

/** Higher than any phone. */
private val PAGE_HEIGHT = 2_000.dp
