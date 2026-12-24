package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.terminal.terminalIdOf

/**
 * IntelliJ's `SelectInAction` (Select In, ⌥F1): a numbered list, at the caret, of the windows that
 * can show the open file. Project View (`ProjectViewSelectInGroupTarget`) and File Structure
 * (`StructureViewSelectInTarget`) only; the other targets are left out
 * (docs/plans/frontend-actions.md).
 */
internal class SelectIn(
  private val state: () -> SessionState,
  private val openWindow: (ToolWindow) -> Unit,
  private val selectOpenedFile: () -> Unit,
) {
  /** The open list; null while it is closed. */
  var list by mutableStateOf<PopupList?>(null)
    private set

  /**
   * `SelectInContextImpl.createContext`: without a text file in the editor there is nothing to
   * select, and the key does nothing.
   */
  fun perform(actionId: String): Boolean {
    if (actionId != "SelectIn") return false
    val path = state().selectedEditor
    if (path != null && terminalIdOf(path) == null && path !in state().diffs)
      list =
        PopupList(
          listOf(
            PopupRow(
              ToolWindow.PROJECT.icon,
              IdeateBundle.message("select.in.project.view"),
              number = "1",
            ),
            PopupRow(
              ToolWindow.STRUCTURE.icon,
              IdeateBundle.message("select.in.file.structure"),
              number = "2",
            ),
          ),
          listPopup = true,
          searchEnabled = true,
        )
    return true
  }

  fun choose(row: PopupRow) {
    val isProject = list?.rows?.indexOf(row) == 0
    list = null
    openWindow(if (isProject) ToolWindow.PROJECT else ToolWindow.STRUCTURE)
    if (isProject) selectOpenedFile()
  }

  fun close() {
    list = null
  }
}
