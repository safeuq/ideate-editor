package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.safeuq.ideate.client.session.BackendPopup
import io.github.safeuq.ideate.client.session.BreakpointsDialogState
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.ValueWindow
import io.github.safeuq.ideate.client.ui.lux.closeWindow

/**
 * Which window of the system draws a dialog, a question or a popup: the one the user worked in when
 * it opened, until it closes. So a question asked from a dock doesn't come up behind it, and
 * nothing jumps to another window with the focus. When a dock closes, its dialogs go to the main
 * window, as they must be answered; its popups are cancelled ([cancelAbandoned]).
 */
internal class PopupOwners {
  private var owners by mutableStateOf(emptyMap<Any, Int?>())

  /** The open dialogs and popups that take the keyboard, in any window; not, e.g., a tooltip. */
  var withKeyboard by mutableStateOf(emptySet<Any>())
    private set

  /**
   * Gives what is new in [state], and in [hosts], the open popups the session doesn't know of, to
   * the window the user works in. Before any window asks.
   */
  fun settle(state: SessionState, hosts: List<Any>) {
    val docks = state.splitters.docked.keys
    val open =
      SINGLES.filter { it.isOpen(state) } +
        state.luxDialogs +
        state.debug.valueWindows +
        state.backendPopups.map(::keyOf) +
        hosts
    // shortcut: a Lux popup never counts, as a tooltip is a focusable one too; tell them apart when
    // one opened by a key has to close something.
    val leaveKeyboard =
      state.luxDialogs.filter { it.popup } +
        state.backendPopups.filterNot { it.model.settings.isFocused }.map(::keyOf)
    withKeyboard = open.toSet() - leaveKeyboard.toSet()
    // Unobserved: the composition that settles would else start again at each change.
    val before = Snapshot.withoutReadObservation { owners }
    owners = open.associateWith { item ->
      if (item !in before) state.splitters.activeDock
      else before[item]?.takeIf { it in docks || isPopup(item) }
    }
  }

  /** Whether the window [dock] (null: the main one) draws [host]. */
  fun isIn(dock: Int?, host: Any): Boolean = host in owners && owners[host] == dock

  /** [state] with only the dialogs and popups of [dock]. */
  fun shownIn(dock: Int?, state: SessionState): SessionState {
    if (owners.values.all { it == dock }) return state
    return SINGLES.filter { it.isOpen(state) && !isIn(dock, it) }
      .fold(state) { shown, single -> single.without(shown) }
      .let { shown ->
        val windows = state.debug.valueWindows.filter { isIn(dock, it) }
        shown.copy(debug = shown.debug.copy(valueWindows = windows))
      }
      .copy(
        luxDialogs = state.luxDialogs.filter { isIn(dock, it) },
        backendPopups = state.backendPopups.filter { isIn(dock, keyOf(it)) },
      )
  }

  /** Cancels the popups whose dock is gone, at the backend too; [close] closes one of the hosts. */
  fun cancelAbandoned(state: SessionState, session: ClientSession, close: (host: Any) -> Unit) {
    val docks = state.splitters.docked.keys
    val abandoned = owners.filterValues { it != null && it !in docks }.keys
    state.backendPopups.filter { keyOf(it) in abandoned }.forEach(session::popupCancel)
    for (item in abandoned) when (item) {
      is Single -> item.cancel?.invoke(session)
      is LuxDialog -> closeWindow { session.luxEvent(item.id, it) }
      !is PopupKey -> close(item)
    }
  }

  private fun isPopup(item: Any) =
    when (item) {
      is Single -> item.cancel != null
      is LuxDialog -> item.popup
      is ValueWindow -> false
      is ToolWindowLayoutActions -> false
      else -> true
    }

  /** A popup is a new object at each change of its content; its id stays. */
  private data class PopupKey(val id: Any)

  private fun keyOf(popup: BackendPopup) = PopupKey(popup.id)

  /**
   * One dialog or popup of the client's own: whether it is open, the state without it, and, for a
   * popup, what closes it.
   */
  private class Single(
    val isOpen: (SessionState) -> Boolean,
    val cancel: ((ClientSession) -> Unit)? = null,
    val without: (SessionState) -> SessionState,
  )

  private companion object {
    val SINGLES =
      listOf(
        Single({ it.exitQuestion != null }) { it.copy(exitQuestion = null) },
        Single({ it.project.projectClosing != null }) {
          it.copy(project = it.project.copy(projectClosing = null))
        },
        Single({ it.terminateQuestions.isNotEmpty() }) {
          it.copy(terminateQuestions = emptyList())
        },
        Single({ it.debug.closing != null }) { it.copy(debug = it.debug.copy(closing = null)) },
        Single({ it.debug.valueError != null }) {
          it.copy(debug = it.debug.copy(valueError = null))
        },
        Single({ it.debug.objectToMark != null }) {
          it.copy(debug = it.debug.copy(objectToMark = null))
        },
        Single({ it.breakpoints.breakpointsDialog.open }) {
          it.copy(breakpoints = it.breakpoints.copy(breakpointsDialog = BreakpointsDialogState()))
        },
        Single({ it.debug.evaluateDialog != null }) {
          it.copy(debug = it.debug.copy(evaluateDialog = null))
        },
        Single({ it.cannotFindFile != null }) { it.copy(cannotFindFile = null) },
        Single({ it.filesToDownload.isNotEmpty() }) { it.copy(filesToDownload = emptyList()) },
        Single({ it.urlsToOpen.isNotEmpty() }) { it.copy(urlsToOpen = emptyList()) },
        Single({ it.assignShortcut != null }) { it.copy(assignShortcut = null) },
        Single({ it.settings != null }) { it.copy(settings = null) },
        Single({ it.fileStructure != null }, ClientSession::closeFileStructure) {
          it.copy(fileStructure = null)
        },
        Single({ it.findInFiles != null }, ClientSession::closeFindInFiles) {
          it.copy(findInFiles = null)
        },
        Single({ it.search != null }, { it.searchEverywhere?.close() }) { it.copy(search = null) },
        Single({ it.contextMenu?.sentByBackend == true }, ClientSession::closeBackendMenu) {
          it.copy(contextMenu = null)
        },
      )
  }
}

/** The owners of the windows an editor belongs to; null outside the screen, e.g. in a dialog. */
internal val LocalPopupOwners = staticCompositionLocalOf<PopupOwners?> { null }

/**
 * For a popup that leaves the editor the keyboard: calls [close] when a dialog or another popup
 * opens and takes it, as `AbstractPopup.Canceller` does with `setCancelOnOtherWindowOpen`. One that
 * was open before doesn't count.
 */
@Composable
internal fun ClosesForNewWindow(close: () -> Unit) {
  val owners = LocalPopupOwners.current ?: return
  val closeNow by rememberUpdatedState(close)
  LaunchedEffect(owners) {
    var before = owners.withKeyboard
    snapshotFlow { owners.withKeyboard }
      .collect { open ->
        if ((open - before).isNotEmpty()) closeNow()
        before = open
      }
  }
}
