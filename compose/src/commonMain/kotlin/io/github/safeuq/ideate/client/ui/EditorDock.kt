package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.FILE_STATUS_WIDGETS
import io.github.safeuq.ideate.client.session.POSITION_WIDGET
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.editorIn
import io.github.safeuq.ideate.client.session.positionWidget
import io.github.safeuq.ideate.client.ui.terminal.TerminalFocus
import io.github.safeuq.ideate.client.ui.theme.Islands

/**
 * The windows of the system with only editors (`DockManagerImpl`'s containers,
 * docs/plans/editor-windows.md), one for each of the session's docks.
 */
@Composable
internal fun EditorDocks(state: SessionState, session: ClientSession, shared: SharedByFrames) {
  val host = LocalEditorDock.current ?: return
  for (dock in state.splitters.docked.keys) key(dock) {
    val shownPath = state.splitters.window(state.splitters.currentIn(dock)).selected
    val shownFile = state.editors.firstOrNull { it.path == shownPath }
    host.Window(
      shownFile?.let(::dockTitle).orEmpty(),
      // Another project's tab hid the window, or the app was started again.
      remember { session.dockPlaces[dock]?.invoke()?.bounds },
      { place -> session.dockPlaces[dock] = place },
      { session.closeDock(dock) },
    ) {
      DockScreen(dock, state, session, shared)
    }
  }
}

/**
 * `PlatformFrameTitleBuilder.doGetFileTitle`: `/Users/me/demo/A.java` → `~/demo/A.java`; a terminal
 * or a diff has the name on its tab, e.g. `Local`.
 */
internal fun dockTitle(file: EditorFile) =
  file.title ?: (fileLocation(file.path) + "/" + file.path.substringAfterLast('/'))

/** `DockWindow`'s content: the editors and a status bar with only the file's widgets. */
@Composable
private fun DockScreen(
  dock: Int,
  state: SessionState,
  session: ClientSession,
  shared: SharedByFrames,
) {
  val tree = state.splitters.docked[dock] ?: return
  // Opened by a press or a key in another window: with a mouse the keyboard goes along.
  val frame = remember { EditorFrame(dock).apply { fingerPress = LastPress.isFinger } }
  val keys = frameKeys(state, session, frame, shared) { false }
  LocalMainMenuBar.current?.let { SystemMainMenu(it, shared.mainMenu, session) }
  val editor = shared.editorWindows.of(state.splitters.currentIn(dock))
  FocusRequestedEditor(frame, editor)
  KeepEditorFocus(state, session, frame, editor, rememberSoftKeyboard()) {}
  val terminalFocus = remember { TerminalFocus() }
  val tabDrag = rememberTabDrag(shared, dock, session)
  BoxWithConstraints(
    Modifier.fillMaxSize()
      .editorFrame(frame, keys, state, session, shared) {
        (tabDrag.dragged != null).also { tabDrag.cancel() }
      }
      .placesTabDrag(tabDrag)
      .background(Islands.windowBackground),
  ) {
    val isPhoneWidth = maxWidth < 600.dp
    val shown = shared.popups.shownIn(dock, state)
    ScreenDialogs(shown, session, keys.window, frame.dock)
    Column(Modifier.fillMaxSize()) {
      Box(Modifier.weight(1f).fillMaxWidth().padding(start = 1.dp, top = 2.dp, end = 1.dp)) {
        EditorIsland(
          tree,
          state,
          session,
          shared.editorWindows,
          tabDrag,
          isPhoneWidth = isPhoneWidth,
          breadcrumbsFooter = false,
          stripsScroll = isPhoneWidth,
          onToggleProblems = { shared.showProblems() },
          Modifier.fillMaxSize().onFocusChanged { frame.inEditor = it.hasFocus },
          terminalFocus,
          shared.selectIn,
        )
      }
      StatusBar(
        withOwnFile(state, dock),
        session,
        info = frame.notice.orEmpty(),
        infoIsError = false,
        infoIsNotice = frame.notice != null,
        narrow = false,
        windowFocused = LocalWindowInfo.current.isWindowFocused,
        isOnlyFile = true,
      )
    }
    EditorTabDragOverlay(tabDrag)
    FrameOverlays(shown, session, frame, shared, screenHeight = maxHeight) {}
  }
}

/**
 * [state] for the status bar of the window [dock] (null: the main one). The backend tells only of
 * the file the user works on, so while that is in another window, this one goes on showing what it
 * last had of its own; after a restart that is nothing. The position is its own caret's: the
 * backend's last one can be from before a click that was followed by one in the other window.
 */
@Composable
internal fun withOwnFile(state: SessionState, dock: Int?): SessionState {
  val last = remember { arrayOfNulls<SessionState>(1) }
  if (state.splitters.activeDock == dock) {
    last[0] = state
    return state
  }
  val window = state.splitters.window(state.splitters.currentIn(dock))
  val own =
    last[0]
      ?: state.copy(
        selectedEditor = window.selected,
        breadcrumbs = state.breadcrumbs.take(1),
        statusWidgets = state.statusWidgets.filterNot { it.id in FILE_STATUS_WIDGETS },
      )
  val position = state.editorIn(window.id, own.selectedTextFile)?.let(::positionWidget)
  return state.copy(
    selectedEditor = own.selectedEditor,
    breadcrumbs = own.breadcrumbs,
    statusWidgets =
      listOfNotNull(position) +
        own.statusWidgets
          .filterNot { it.id == POSITION_WIDGET }
          .map { widget ->
            widget.takeIf { it.id in FILE_STATUS_WIDGETS }
              ?: state.statusWidgets.firstOrNull { it.id == widget.id }
              ?: widget
          },
  )
}
