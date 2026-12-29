package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.Breakpoints
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.EditorTab
import io.github.safeuq.ideate.client.session.EditorWindow
import io.github.safeuq.ideate.client.session.ErrorStripe
import io.github.safeuq.ideate.client.session.FocusedPane
import io.github.safeuq.ideate.client.session.ProblemsView
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TabPlacement
import io.github.safeuq.ideate.client.session.WatchPlace
import io.github.safeuq.ideate.client.session.previewOf
import io.github.safeuq.ideate.client.session.stripsIn
import io.github.safeuq.ideate.client.ui.component.IconButtonLook
import io.github.safeuq.ideate.client.ui.component.blankUnderDock
import io.github.safeuq.ideate.client.ui.popup.BackendBalloonView
import io.github.safeuq.ideate.client.ui.popup.CaretBackendPopups
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import io.github.safeuq.ideate.client.ui.popup.caretHint
import io.github.safeuq.ideate.client.ui.popup.codePopupFrame
import io.github.safeuq.ideate.client.ui.popup.isCodePopup
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlinx.coroutines.flow.map

/** The text editor of [selected] in [window], with its strips, toolbars and popups. */
@Composable
internal fun ColumnScope.TextEditorPane(
  window: EditorWindow,
  selected: EditorFile,
  scheme: EditorScheme,
  windowState: EditorWindowState,
  state: SessionState,
  session: ClientSession,
  /** The window the user works in: only it has popups, hints and what belongs to the caret. */
  isCurrent: Boolean,
  isPhoneWidth: Boolean,
  isCrowded: Boolean,
  breadcrumbsFooter: Boolean,
  stripsScroll: Boolean,
  onToggleProblems: () -> Unit,
  onStickyShown: (Boolean) -> Unit,
  selectIn: SelectIn,
) {
  val editorPlaces = windowState.places
  val editorFocus = windowState.focus
  val balloons by session.backendBalloons.collectAsState()
  val balloon = balloons.lastOrNull { isCurrent && it.path == selected.path }
  val hints by session.backendHints.collectAsState()
  val hint = hints.lastOrNull { isCurrent && it.path == selected.path }
  val caretBalloon =
    remember(balloon, hint) {
      hint?.let { caretHint(it, session) }
        ?: balloon?.let {
          CaretBalloon({ if (it.settings.hideOnKeyOutside) session.hideBalloon(it) }) {
            tip,
            height,
            _ ->
            BackendBalloonView(it, tip, height, session)
          }
        }
    }
  // The floating toolbar's auto-hiding boxes show on pointer moves and hide on Esc.
  var editorPointerMoves by remember { mutableIntStateOf(0) }
  var editorPointer by remember { mutableStateOf(Offset.Unspecified) }
  var editorOrigin by remember { mutableStateOf(Offset.Zero) }
  var editorEscapes by remember { mutableIntStateOf(0) }
  var editorKeys by remember { mutableIntStateOf(0) }
  val tab = EditorTab(window.id, selected.path)
  val floatingPreview =
    if (state.splitters.options.placement == TabPlacement.NONE) state.previewOf(tab) else null
  val actions =
    remember(session, selected.path, window.id) {
      editorActions(session, selected.path, window.id)
    }
  if (selected.path in state.connectionState.editedWhileDisconnected)
    EditorNotificationPanel(IdeateBundle.message("editor.waiting.for.network"))
  EditorStrips(
    state.stripsIn(window.id, selected.path).filter { it.top },
    state,
    session,
    stripsScroll,
    editorPlaces,
  )
  Box(
    Modifier.fillMaxWidth()
      .weight(1f)
      .onGloballyPositioned { editorOrigin = it.positionInRoot() }
      // Watched only, nothing consumed: EditorMouseMotionListener.mouseMoved.
      .pointerInput(Unit) {
        awaitPointerEventScope {
          var lastPosition: Offset? = null
          while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull()
            if (showsFloatingToolbar(event.type, change?.type, change?.position, lastPosition)) {
              change?.let { editorPointer = editorOrigin + it.position }
              editorPointerMoves++
            }
            lastPosition = change?.position
          }
        }
      }
      .onPreviewKeyEvent { event ->
        if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) editorEscapes++
        if (floatingPreview != null && event.type == KeyEventType.KeyDown) editorKeys++
        false
      },
  ) {
    // Not `state` in the callback: the editor would run again at every change.
    val contextMenu = state.contextMenu
    TextEditorWithPreviewView(
      tab,
      state,
      session,
      editorPlaces,
      isPhoneWidth,
      isCrowded,
      editorFocus,
    ) {
      EditorView(
        selected,
        scheme,
        actions,
        Modifier.fillMaxSize().onFocusChanged {
          if (it.hasFocus) session.paneFocused(FocusedPane.EDITOR)
        },
        state.lookup?.takeIf { isCurrent && it.path == selected.path },
        state.usages?.takeIf { isCurrent && it.path == selected.path },
        windowState.scroll,
        places = editorPlaces,
        textFocus = editorFocus,
        parameterInfo = state.parameterInfo?.takeIf { isCurrent && it.path == selected.path },
        closeReadOnlyHint =
          session::closeReadOnlyHint.takeIf {
            isCurrent && state.readOnlyHint == selected.path
          },
        caretBalloon = caretBalloon,
        closeNotFoundHint =
          session::closeNotFoundHint.takeIf {
            isCurrent && state.notFoundHint == selected.path
          },
        backendMenu = {
          val debugged = session.state.value.debug.selectedTab?.takeIf { it.paused }
          if (debugged == null) contextMenu?.entries
          else
            contextMenu?.withDebugItems(debugged.canRunToCursor, { session.debugAction(it) }) {
              inline ->
              session.addWatchFromEditor(selected.path, inline)
            }
        },
        onStickyShown = onStickyShown,
        shownEditor = windowState.shownEditor,
        caretPopup =
          if (!isCurrent) null
          else
            state.backendPopups
              .filter { it.atCaret }
              .takeIf { it.isNotEmpty() }
              ?.let { popups ->
                val isCode = popups.any(::isCodePopup)
                EditorCaretPopup(
                  {
                    CaretBackendPopups(popups, session, state.embeddedEditors, state.scheme)
                  },
                  isText = isCode,
                  isFocused = !isCode || popups.any { it.model.settings.isFocused },
                  frame =
                    popups.singleOrNull()?.let { codePopupFrame(it, state.project.projectId) },
                  onDismiss = {
                    // Not `state`: the editor would run again at every change.
                    session.state.value.backendPopups
                      .lastOrNull { it.atCaret }
                      ?.let(session::popupCancel)
                  },
                )
              }
              ?: selectIn.list?.let { list ->
                EditorCaretPopup(
                  {
                    ClientListPopupView(
                      list,
                      onChoose = selectIn::choose,
                      onCancel = selectIn::close,
                      title = IdeateBundle.message("select.in.title"),
                    )
                  },
                  onDismiss = selectIn::close,
                )
              }
              ?: state.smartStepIn(selected.path, isInText = false)?.let { step ->
                EditorCaretPopup(
                  { SmartStepPopup(step, checkNotNull(state.pausedTab), session) },
                  onDismiss = {
                    session.state.value.pausedTab?.let { session.chooseSmartStep(it.id) { null } }
                  },
                )
              }
              ?: state.quickDocumentation
                ?.takeIf { it.path == selected.path && !it.isHover }
                ?.let { documentation ->
                  EditorCaretPopup(
                    {
                      QuickDocumentationPopup(
                        documentation,
                        state.scheme,
                        session::changeDocumentation,
                        openLink = { session.openDocumentationLink(it) },
                        state.documentationOptions,
                        session::setDocumentationOptions,
                        openWindow = session::moveDocumentationToWindow,
                      )
                    },
                    isText = true,
                    isFocused = documentation.isFocused,
                    onDismiss = session::closeQuickDocumentation,
                  )
                },
        hoverDocumentation =
          state.quickDocumentation
            ?.takeIf { it.path == selected.path && it.isHover }
            ?.let { documentation ->
              { isJoint ->
                HoverDocumentation(
                  documentation,
                  isJoint,
                  state.scheme,
                  session::changeDocumentation,
                  openLink = { session.openDocumentationLink(it) },
                  state.documentationOptions,
                  session::setDocumentationOptions,
                  openWindow = session::moveDocumentationToWindow,
                )
              }
            },
        breakpoints =
          state.debug.selectedTab.let { tab ->
            remember(state.breakpoints.breakpoints, selected.path, tab?.stopped, tab?.muted) {
              state.breakpoints.breakpoints.values
                .filter { it.path == selected.path }
                .map { Breakpoints.inSession(it, tab) }
            }
          },
        executionPoint = state.debug.executionPoint?.takeIf { it.path == selected.path },
        inlineValues = inlineValues(state, selected.path, session, isCurrent),
        codeVision = state.codeVision,
        breakpointEditor = state.breakpoints.breakpointEditor.takeIf { isCurrent },
        logpointBoxes = state.breakpoints.logpointBoxes,
        addedLogpointBox = state.breakpoints.addedLogpointBox,
        isCurrentWindow = isCurrent,
        embeddedEditors = state.embeddedEditors,
        embeddedLookup = state.lookup?.takeIf { isCurrent && it.path in state.embeddedEditors },
        errorStripeTop = ErrorStripe.WIDGET_HEIGHT.dp,
        topEndOverlay = {
          InspectionsWidget(
            selected.path,
            remember(selected.highlights, state.problems.severities) {
              ProblemsView.statusItems(selected.highlights, state.problems.severities)
            },
            selected.daemon,
            onToggleProblems,
            { session.runEditorAction(listOf(it)) },
            { session.setInspectionsLevel(selected.path, it) },
            // Over the editor's top right corner, left of the scrollbar's marks strip. The code
            // stops in front of it (`EditorInspectionsActionToolbar.paintComponent`).
            Modifier.padding(end = ErrorStripe.THICKNESS.dp)
              .background(Color(scheme.background), IconButtonLook.shape),
          )
          EditorFloatingToolbars(
            state.floatingToolbars.filter { isCurrent && it.path == selected.path },
            editorPointerMoves,
            editorEscapes,
            // EditorFloatingToolbar: 20 from the pane's layout plus FlowLayout's 20 gap.
            Modifier.padding(top = 40.dp, end = ErrorStripe.THICKNESS.dp + 40.dp),
            editorPointer,
          )
        },
      )
    }
    if (floatingPreview != null)
      FloatingPreviewSwitch(
        { editorPointerMoves },
        { editorKeys },
        Modifier.align(Alignment.TopEnd).padding(top = 25.dp, end = 20.dp),
      ) {
        PreviewLayoutSwitch(floatingPreview, isPhoneWidth) {
          session.choosePreviewLayout(tab, it, isPhoneWidth)
        }
      }
  }
  EditorStrips(
    state.stripsIn(window.id, selected.path).filterNot { it.top },
    state,
    session,
    stripsScroll,
    editorPlaces,
  )
  if (breadcrumbsFooter && isCurrent)
    EditorBreadcrumbs(
      state,
      session,
      // EditorColors.BREADCRUMBS_BORDER_COLOR falls back to INDENT_GUIDE_COLOR.
      (scheme.color("BREADCRUMBS_BORDER_COLOR") ?: scheme.color("INDENT_GUIDE"))?.let(::Color)
        ?: Islands.popupBorder,
      Modifier.blankUnderDock(Color(scheme.background)),
    )
}

/** What the editor of [path] in [window] asks the session for. */
internal fun editorActions(session: ClientSession, path: String, window: Int) =
  EditorActions(
    session::type,
    session::key,
    session::moveCaret,
    session::undo,
    session::redo,
    session::complete,
    session::lookupKey,
    session::chooseLookupItem,
    session::paste,
    session::pasteSimple,
    session::insert,
    session::correct,
    session::replaceWord,
    session::copied,
    session::editorMenu,
    session::runEditorAction,
    { offset, found -> session.linkAt(path, offset, found) },
    session::usagesKey,
    session::chooseUsage,
    session::closeUsages,
    session::selectUsage,
    { file, fromTop, top -> session.caretFromTop(file, fromTop, top, window) },
    session::closeParameterInfo,
    { offset, found -> session.hoverFix(path, offset, found) },
    session::bulbAt,
    session::gutterAction,
    session::gutterMenu,
    session::gutterHover,
    session::gutterTooltip,
    session::lineMarkerClicked,
    session::gutterAreaMenu,
    session::changeMarkerOldContent,
    session::changeMarkerActionsEnabled,
    session::changeMarkerAction,
    { changes -> session.setFoldsExpanded(path, changes) },
    { providerId, line -> session.annotationAction(providerId, line) },
    { point -> session.annotationMenu(point) },
    session::breakpointClick,
    { actionId, toStart, camelWords ->
      session.deleteToWord(actionId, toStart, camelWords)
    },
    session::duplicateLine,
    session::deleteLine,
    session::startNewLine,
    session::splitLine,
    moveCarets = session::moveCarets,
    caretAction = session::caretAction,
    cutAtCarets = session::cut,
    dropText = { drop ->
      session.selectWindow(window)
      session.dropText(drop)
    },
    dropFrom = { drop ->
      session.selectWindow(window)
      session.dropText(drop)
    },
    selectRanges = session::selectRanges,
    placeCarets = session::placeCarets,
    toggleColumnMode = session::toggleColumnMode,
    leavesFor = session::leavesFor,
    toggleInsertMode = session::toggleInsertMode,
    cloneCarets = session::cloneCarets,
    hintClicked = session::hintClicked,
    hintMenu = session::hintMenu,
    codeVisionClicked = session::codeVisionClicked,
    hintTooltip = session::hintTooltip,
    hoverDocumentation = { session.hoverDocumentation(path, it) },
    inputOrder = session.inputOrder,
    lineTakesBreakpoint = { line, answer ->
      session.lineTakesBreakpoint(path, line, answer)
    },
    editBreakpoint = session::editBreakpoint,
    breakpointEnabled = session::setBreakpointEnabled,
    closeBreakpointEditor = session::closeBreakpointEditor,
    saveLogpointExpression = session::saveLogpointExpression,
    openExpressionEditor = session::openExpressionEditor,
    viewBreakpoints = session::viewBreakpoints,
    closeExpressionEditor = session::closeExpressionEditor,
    setFontSize = { size -> session.setFontSize(path, size) },
    recentExpressions = session::recentExpressions,
    replaceExpression = session::replaceExpression,
    focusEmbedded = session::focusEmbedded,
    replaceText = session::replaceText,
    replaceAll = session::replaceAll,
    saveScrollToResults = session::saveScrollToResults,
    openInFindWindow =
      if ('/' !in path) null
      else {
        { options -> session.openInFindWindow(options.inFile(path), false) }
      },
  )

/** The values to show in the file at [path]; asked for while it has the debugger's line. */
@Composable
private fun inlineValues(
  state: SessionState,
  path: String,
  session: ClientSession,
  isCurrentWindow: Boolean,
): InlineValueLinks {
  val variables = state.debug.selectedTab?.pause?.variables
  val isShown = state.debug.executionPoint?.path == path
  DisposableEffect(session, isShown) {
    session.showInlineValues(isShown)
    onDispose { session.showInlineValues(false) }
  }
  val values =
    remember(variables, isShown) { variables?.takeIf { isShown }?.inlineValues().orEmpty() }
  val tab = state.debug.selectedTab
  val field =
    state.debug.inlineWatchField?.takeIf { it.place.path == path && it.id == tab?.id && tab.paused }
  val links =
    rememberInlineValueLinks(
      path,
      values,
      remove = { value -> tab?.let { session.removeWatches(it.id, listOf(value)) } },
      fieldLine = field?.place?.line,
      field = { width ->
        if (field != null) {
          val finish = { isLeft: Boolean -> session.finishInlineWatch(field, isLeft) }
          InlineWatchFieldEditor(
            field,
            state,
            remember(session, field) { expressionActions(session) { finish(false) } },
            session::recentInlineWatches,
            session::replaceExpression,
            onShown = { session.showInlineWatchField(field) },
            onFinish = finish,
            onClose = { session.closeInlineWatchField(field) },
            width,
          )
        }
      },
      askQuick =
        if (tab?.paused != true) null
        else
          { offset, sideEffects, onAnswer ->
            session.quickValue(tab.id, path, offset, sideEffects, onAnswer)
          },
      frame = tab?.pause?.frame,
      runToCursor =
        if (tab?.paused != true) null
        else
          RunToCursorActions(
            state.debug.executionPoint?.takeIf { it.path == path }?.line,
            session::canRunTo,
            runTo = { line -> session.debugRunTo(tab.id, line) },
            resume = { session.debugResume(tab.id) },
          ),
      quickPopup = { value, position, close ->
        if (tab != null) ValuePopup(tab, value.tree, state, session, position, close)
      },
    ) { value, line, position, close ->
      InlineValuePopup(state, value, WatchPlace(path, line), session, position, close)
    }
  links.smartStep.step = state.smartStepIn(path, isInText = true)?.takeIf { isCurrentWindow }
  links.smartStep.change = { change -> tab?.let { session.chooseSmartStep(it.id, change) } }
  links.smartStep.stepInto = { target -> tab?.let { session.stepIntoTarget(it.id, target) } }
  LaunchedEffect(links, session) {
    session.quickEvaluations.collect { (at, caret) ->
      if (at == path) links.quick.showAtCaret(caret)
    }
  }
  return links
}
