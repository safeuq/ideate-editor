package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.SmartStep
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView

/**
 * Smart Step Into's choice in the editor (`SmartStepData`): the calls of the paused line are
 * marked, and the keys and clicks below choose one of them. Here, as it needs no variable of
 * [EditorView].
 */
internal class SmartStepChoice {
  /** Null while nothing is to be chosen in this editor's text. */
  var step by mutableStateOf<SmartStep?>(null)
  var change: ((SmartStep) -> SmartStep?) -> Unit = {}
  var stepInto: (target: Int) -> Unit = {}

  /** The marks on the calls, the chosen one's in another colour. */
  fun marks(scheme: EditorScheme, textLength: Int): List<Highlight> {
    val shown = step ?: return emptyList()
    return shown.targets.mapIndexedNotNull { index, target ->
      val key = if (index == shown.chosen) "SELECTION" else "TARGET"
      Highlight(
          -1,
          target.start!!,
          target.end!!,
          Int.MAX_VALUE,
          scheme.style(listOf(listOf("DEBUGGER_SMART_STEP_INTO_$key"))),
        )
        .takeIf { it.end <= textLength }
    }
  }

  /**
   * Takes the editor's action [actionId] while the choice is open (`SmartStepEditorActionHandler`);
   * [placeOf] gives an offset's row and its x there. Escape closes the choice, and then does what
   * it does without one.
   */
  fun takes(actionId: String, placeOf: (offset: Int) -> Pair<Int, Float>): Boolean {
    val shown = step ?: return false
    when (actionId) {
      "EditorLeft",
      "PrevParameter" -> change { it.next(forward = false) }
      "EditorRight",
      "NextParameter" -> change { it.next(forward = true) }
      "EditorUp" -> change { it.nextLine(down = false, placeOf) }
      "EditorDown" -> change { it.nextLine(down = true, placeOf) }
      "EditorEnter" -> stepInto(shown.chosen)
      "EditorEscape" -> {
        change { null }
        return false
      }
      else -> return false
    }
    return true
  }

  /** A click on a marked call steps into it; elsewhere the choice stays, as in IntelliJ. */
  fun click(offset: Int): Boolean {
    stepInto(step?.at(offset) ?: return false)
    return true
  }

  /** The editor gets the keys when a choice opens. */
  @Composable
  fun TakesFocus(focus: FocusRequester) {
    val isOpen = step != null
    LaunchedEffect(isOpen) { if (isOpen) focus.requestFocus() }
  }
}

/** The open choice for the paused line in [path], [isInText] or for the popup; null without one. */
internal fun SessionState.smartStepIn(path: String, isInText: Boolean): SmartStep? =
  pausedTab?.pause?.smartStep?.takeIf {
    it.isInText == isInText && debug.executionPoint?.path == path
  }

/**
 * The popup for calls without a place in the text (`XDebuggerSmartStepIntoHandler.showPopup`).
 *
 * shortcut: at the caret, which the pause has put on the line, and it doesn't mark the selected
 * row's call. Upgrade when a debugger turns up that gives the place of some calls only.
 */
@Composable
internal fun SmartStepPopup(step: SmartStep, session: ClientSession) {
  val tab = checkNotNull(session.state.value.pausedTab) { "A choice without a paused program" }
  val list =
    remember(step.targets) {
      PopupList(step.targets.map { PopupRow(it.iconPath, it.text) }, listPopup = true)
    }
  // The action's shortcut takes the selected row too.
  LaunchedEffect(list) {
    snapshotFlow { list.selected }
      .collect { row -> session.chooseSmartStep(tab.id) { it.copy(chosen = maxOf(row, 0)) } }
  }
  ClientListPopupView(
    list,
    onChoose = { session.stepIntoTarget(tab.id, list.rows.indexOf(it)) },
    onCancel = { session.chooseSmartStep(tab.id) { null } },
    title = tab.smartStepTitle,
    onOtherKey = { event -> (event.key == Key.Tab).also { if (it) list.move(1) } },
  )
}
