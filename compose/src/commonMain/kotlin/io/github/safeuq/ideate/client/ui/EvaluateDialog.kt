package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DebugTab
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.EvaluateDialogState
import io.github.safeuq.ideate.client.session.EvaluationMode
import io.github.safeuq.ideate.client.session.FullText
import io.github.safeuq.ideate.client.session.FullValue
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.ui.component.DialogFrame
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.SplitPane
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
  val project = state.project.projectId
  val bounds = remember { project?.let { places?.dialog(it, DIMENSION_KEY) } }
  val window =
    DialogFrame(
      minimum = DpSize(474.dp, 182.dp),
      bounds,
      onClosed = { if (project != null) places?.saveDialog(project, DIMENSION_KEY, it) },
      toFront = dialog.asked,
      keys,
    )
  val isFragment = dialog.mode == EvaluationMode.CODE_FRAGMENT
  val editorActions =
    remember(session, isFragment) {
      expressionActions(session) {
        if (isFragment) session.key(EditorKey.ENTER) else session.evaluateInDialog()
      }
    }
  var proportion by remember {
    mutableStateOf(session.evaluateDialogProportion() ?: FIELD_PROPORTION)
  }
  val editor =
    expressionField(
      dialog.editor,
      state,
      editorActions,
      { session.recentEvaluations(dialog.mode) },
      session::replaceExpression,
      fieldName = "evaluateDialog",
    )
  val tab = state.debug.tabs.firstOrNull { it.id == dialog.id }
  val valueActions = treeActions(dialog.result, tab, state, session)
  EvaluateDialog(
    dialog,
    editor,
    state.scheme,
    session::fullDebugValue,
    evaluate = session::evaluateInDialog,
    addToWatches = session::addDialogToWatches,
    close = session::closeEvaluateDialog,
    window,
    switchMode = session::switchEvaluationMode,
    proportion,
    onProportion = {
      proportion = it
      session.saveEvaluateDialogProportion(it)
    },
    valueActions,
  )
}

/** What the menu and the keys do in [tree], which a dialog shows; nothing once [tab] is gone. */
@Composable
internal fun treeActions(
  tree: ValueTree?,
  tab: DebugTab?,
  state: SessionState,
  session: ClientSession,
): ValueActions {
  val clipboard = LocalClipboardManager.current
  val scope = rememberCoroutineScope()
  val past = tree?.past?.collectAsState()?.value == true
  return remember(tree, tab, state, past) {
    if (tab == null || tree == null) ValueActions()
    // The backend has forgotten the values: what shows can still be copied.
    else if (past) {
      fun shown(rows: List<Int>) =
        rows
          .mapNotNull { tree.variables.value.rows[it]?.raw }
          .takeIf { it.isNotEmpty() }
          ?.joinToString("\n")
      ValueActions(
        copy = { rows -> shown(rows)?.let { clipboard.setText(AnnotatedString(it)) } },
        compareWithClipboard = { rows ->
          shown(rows)?.let {
            session.compareValueWithClipboard(clipboard.getText()?.text.orEmpty(), it)
          }
        },
      )
    } else
      ValueActions(
        edit = { session.editDebugValue(tab.id, it, tree) },
        copy = { rows ->
          scope.launch {
            session.debugValuesToCopy(tab.id, rows, tree)?.let {
              clipboard.setText(AnnotatedString(it))
            }
          }
        },
        compareWithClipboard = {
          session.compareDebugValue(tab.id, it, clipboard.getText()?.text.orEmpty(), tree)
        },
        copyName = { clipboard.setText(AnnotatedString(it)) },
        evaluate =
          { row: Int? -> session.evaluateDebugValue(tab.id, row, tree) }.takeIf {
            tab.pause != null
          },
        focused = session.focusedValues,
        watch = { session.watchDebugValues(tab.id, it, tree) },
        jump = { row, type -> session.jumpToDebugSource(tab.id, row, type, tree) },
        createRenderer = { session.createRenderer(tab.id, it, tree) },
        setRenderer = { rows, renderer -> session.setRenderer(tab.id, rows, renderer, tree) },
        java = javaActions(session, tab, tree),
        pins = Pins(state.debug.pinned, session::togglePinned),
        viewText = { session.viewDebugText(tab.id, it, tree) },
        mark = { session.markObject(tab.id, it, tree) },
        inspect = { session.inspect(tab.id, it, tree) },
      ) { row, at, width, onClosed ->
        RowField(row, at, tab, state, session, width, tree, onClosed)
      }
  }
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
  switchMode: () -> Unit = {},
  /** The field's part of the dialog, for a code fragment. */
  proportion: Float = FIELD_PROPORTION,
  onProportion: (Float) -> Unit = {},
  valueActions: ValueActions = ValueActions(),
) {
  // Only the children of what is open: the expression itself isn't evaluated by being shown. Not
  // in the result, which each mode has its own of: a second load would add the children again.
  dialog.result?.let { tree -> LaunchedEffect(tree) { tree.load() } }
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
      DialogAction(
        IdeateBundle.message("debug.evaluate.dialog.close"),
        isCancel = true,
        onClick = close,
      ),
    ),
    onCancel = close,
    width = if (isPage) PHONE_SMALLEST_SIDE else 500.dp,
    maxHeight = if (isPage) PAGE_HEIGHT else 350.dp,
    contentPadding = PaddingValues(0.dp),
    scrollable = false,
    style = DialogStyle.NO_STYLE,
    ownWindow = window,
  ) {
    val content =
      Modifier.fillMaxSize()
        .padding(start = 12.dp, top = 8.dp, end = 12.dp)
        .addWatchKey(addToWatches)
        .onPreviewKeyEvent { event ->
          val switches = event.key == Key.M && event.isAltPressed
          if (switches && event.type == KeyEventType.KeyDown) switchMode()
          switches
        }
    if (dialog.mode == EvaluationMode.EXPRESSION)
      Column(content) {
        Label(IdeateBundle.message("debug.evaluate.dialog.expression"))
        BoxWithConstraints(
          Modifier.fillMaxWidth().padding(top = 5.dp).height(34.dp).padding(3.dp),
        ) {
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
                onExpand = switchMode,
              )
            }
          FieldFocus(dialog, editor, focus)
        }
        Hint(IdeateBundle.message("debug.evaluate.dialog.add.watch", ADD_WATCH_KEY), 22.dp, 2.dp)
        Label(IdeateBundle.message("debug.evaluate.dialog.result"))
        Result(dialog.result, scheme, fullText, valueActions)
      }
    else
      SplitPane(
        stacked = true,
        proportion,
        onProportion = { onProportion(it.coerceIn(LEAST_FIELD, MOST_FIELD)) },
        content,
        gap = 7.dp,
        gapColor = Color.Unspecified,
        first = {
          Column(Modifier.fillMaxSize()) {
            Label(IdeateBundle.message("debug.evaluate.dialog.code.fragment"))
            FragmentField(dialog, editor, focus, evaluate, switchMode)
            Hint(historyKeysHint(), 14.dp)
          }
        },
        second = {
          Column(Modifier.fillMaxSize()) {
            Label(IdeateBundle.message("debug.evaluate.dialog.result"))
            Result(dialog.result, scheme, fullText, valueActions)
          }
        },
      )
  }
}

/** Back to the field, also from the button (`requestFocusInEditor`), and with a new document. */
@Composable
private fun FieldFocus(
  dialog: EvaluateDialogState,
  editor: BreakpointFieldEditor?,
  focus: FocusRequester,
) =
  LaunchedEffect(editor?.key, dialog.result, dialog.asked) {
    if (editor != null) focus.requestFocus()
  }

/**
 * `CodeFragmentInputComponent`: Enter starts a line; Ctrl+Enter, which presses the default button
 * of a Swing dialog, evaluates.
 */
@Composable
private fun ColumnScope.FragmentField(
  dialog: EvaluateDialogState,
  editor: BreakpointFieldEditor?,
  focus: FocusRequester,
  evaluate: () -> Unit,
  collapse: () -> Unit,
) {
  val historyKey = rememberHistoryKey(editor, dialog.result)
  val background = Islands.color("TextField.background")
  Box(
    Modifier.fillMaxWidth()
      .padding(top = 5.dp)
      .weight(1f)
      .background(background)
      .border(1.dp, Islands.controlBorder)
      .padding(1.dp)
      .onPreviewKeyEvent { event ->
        val action =
          when {
            editor?.lookupShown == true -> null
            event.key == Key.Enter && event.isCtrlPressed && !event.isShiftPressed -> evaluate
            event.key == Key.Enter && event.isShiftPressed && !event.isMetaPressed -> collapse
            else -> historyKey(event)
          }
        if (event.type == KeyEventType.KeyDown) action?.invoke()
        action != null
      },
  ) {
    if (editor != null)
      key(editor.key) {
        editor.content(
          Modifier.fillMaxSize()
            .padding(end = 22.dp)
            .testTag("evaluateDialogField")
            .focusRequester(focus),
          background.toArgb().toLong() and 0xFFFFFFFF,
          true,
        )
      }
    FieldFocus(dialog, editor, focus)
    Box(Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 2.dp)) {
      ExpandIcon("collapse", IdeateBundle.message("expression.collapse"), collapse)
    }
  }
}

@Composable
private fun ColumnScope.Hint(text: String, height: Dp, top: Dp = 0.dp) =
  BasicText(
    text,
    Modifier.align(Alignment.End).height(height).padding(top = top),
    style = LocalClientFonts.current.label(Islands.textSecondary).copy(fontSize = 11.sp),
    maxLines = 1,
  )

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
  actions: ValueActions,
) =
  Box(Modifier.fillMaxWidth().weight(1f)) {
    if (tree == null)
      BasicText(
        IdeateBundle.message("popup.list.empty.text"),
        // StatusText: a third of the way down.
        Modifier.align(BiasAlignment(0f, -1 / 3f)),
        style = LocalClientFonts.current.label(Islands.textSecondary),
      )
    else key(tree) { ResultTree(tree, scheme, fullText, actions, "evaluateDialogResult") }
  }

/** The rows of [tree] in a dialog, with the values' menu and keys. */
@Composable
internal fun ResultTree(
  tree: ValueTree,
  scheme: EditorScheme?,
  fullText: (FullValue) -> Flow<FullText>,
  actions: ValueActions,
  tag: String,
  /** Takes the focus as soon as it is there. */
  takesFocus: Boolean = false,
) {
  val past by tree.past.collectAsState()
  val current by tree.variables.collectAsState()
  val variables = remember(current, past) { if (past) current.grey() else current }
  val pinned = actions.pins.members
  val shown = remember(variables, scheme, pinned) { variables.asTree(scheme, pinned) }
  val selected = shown.selectedRows.mapNotNull(variables.rows::get)
  val scope = rememberCoroutineScope()
  var origin by remember { mutableStateOf(Offset.Zero) }
  var reading by remember { mutableStateOf<Pair<Flow<FullText>, Offset>?>(null) }
  var menuRow by remember { mutableStateOf<Int?>(null) }
  val editing = variables.editing?.takeIf { it in variables.rows }
  /** The edited row's middle, and where its field starts. */
  var editedAt by remember(editing) { mutableStateOf<Offset?>(null) }
  val focus = remember { FocusRequester() }
  val density = LocalDensity.current
  BoxWithConstraints(
    Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() },
  ) {
    // In here: the tree isn't there before the layout.
    if (takesFocus) LaunchedEffect(Unit) { focus.requestFocus() }
    ProjectTreeView(
      shown,
      onToggle = { tree.toggle(it.id) },
      onSelect = { tree.select(it.id) },
      onOpen = { tree.more(it.id) },
      Modifier.fillMaxSize()
        .testTag(tag)
        .focusRequester(focus)
        .then(
          with(actions) { Modifier.evaluatesSelected(selected.firstOrNull()) },
        )
        .onPreviewKeyEvent { event ->
          val action = actions.ofKey(event, selected)
          if (event.type == KeyEventType.KeyDown) action?.invoke()
          action != null
        },
      onMenu = { node: TreeNode? -> menuRow = node?.id }.takeUnless { past },
      menuEntries = { actions.entries(variables.valuesFor(menuRow, shown), variables) },
      onIcon = { actions.pins.toggle(variables, it.id) },
      onSelectRows = tree::selectRows,
      onTrailingLink = { node, place ->
        variables.rows[node.id]?.fullValue?.let { value ->
          if (value.popup) reading = fullText(value) to place.center - origin
          else scope.launch { fullText(value).collect {} }
        }
      },
      placedRow = editing ?: shown.selected,
      onRowPlaced =
        editing?.let {
          { row, rendererX ->
            val top = row.positionInWindow() - origin
            editedAt = Offset(with(density) { rendererX.toPx() }, top.y + row.size.height / 2)
          }
        },
    )
    val at = editedAt
    if (editing != null && at != null)
      actions.field(variables.rows.getValue(editing), at, maxWidth) { focus.requestFocus() }
    reading?.let { (text, at) -> FullValuePopup(text, at, scheme) { reading = null } }
  }
}

/** `XDebuggerEvaluationDialog.getDimensionServiceKey`. */
private const val DIMENSION_KEY = "#xdebugger.evaluate"

/** `CodeFragmentInputComponent`'s splitter: its start, and how far it goes. */
private const val FIELD_PROPORTION = 0.5f
private const val LEAST_FIELD = 0.2f
private const val MOST_FIELD = 0.7f

/** Higher than any phone. */
private val PAGE_HEIGHT = 2_000.dp
